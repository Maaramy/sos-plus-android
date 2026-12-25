package com.sosplus.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updatePadding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.snackbar.Snackbar
import com.sosplus.app.notifications.NotificationHelper
import com.sosplus.app.util.AppPrefs
import org.json.JSONObject
import java.io.File
import java.util.Locale

/**
 * Écran principal : WebView sur la plateforme SOS Plus existante (page de
 * connexion / inscription), sans barre de navigation native.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private lateinit var webContainer: FrameLayout
    private lateinit var mainRoot: FrameLayout
    private lateinit var pageProgress: LinearProgressIndicator
    private lateinit var offlineOverlay: View
    private lateinit var offlineIcon: ImageView
    private lateinit var offlineTitle: TextView
    private lateinit var offlineMessage: TextView
    private lateinit var offlineHint: TextView
    private lateinit var prefs: AppPrefs
    private lateinit var connectivityManager: ConnectivityManager
    private lateinit var downloads: WebDownloads

    private var overlayShowing = false
    private var lastFailed = false
    private var lastTargetUrl: String = START_URL
    private var currentWebColor: Int = Color.parseColor("#101318")

    private var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    private var pendingChooserParams: WebChromeClient.FileChooserParams? = null
    private var cameraOutputUri: Uri? = null
    private var cameraOutputFile: File? = null
    private var cameraPermissionDenied = false
    private var pendingCameraContinuation: ((Boolean) -> Unit)? = null
    private var pendingPermissionRequest: PermissionRequest? = null

    private var locationRequestInFlight = false
    private val pendingGeoCallbacks = mutableListOf<Pair<String, GeolocationPermissions.Callback>>()

    private var pendingWriteAction: (() -> Unit)? = null
    private var pendingUnreadNotification = false

    private val handler = Handler(Looper.getMainLooper())
    private var triplePressActive = false
    private val triplePressRunnable = Runnable {
        triplePressActive = false
        if (!isFinishing && !isDestroyed) showAppMenu()
    }

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            locationRequestInFlight = false
            val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
                result[Manifest.permission.ACCESS_COARSE_LOCATION] == true ||
                AppPrefs.hasLocationPermission(this)
            val callbacks = pendingGeoCallbacks.toList()
            pendingGeoCallbacks.clear()
            callbacks.forEach { (origin, callback) -> callback.invoke(origin, granted, false) }
            if (!granted && callbacks.isNotEmpty()) {
                Snackbar.make(webContainer, R.string.geo_denied, Snackbar.LENGTH_LONG)
                    .setAction(R.string.snackbar_settings) { openAppSettings() }
                    .show()
            }
        }

    private val cameraPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) cameraPermissionDenied = true
            val continuation = pendingCameraContinuation
            pendingCameraContinuation = null
            continuation?.invoke(granted)
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && pendingUnreadNotification) {
                val count = prefs.lastUnreadCount
                if (count > 0) notifyUnread(count)
            }
            pendingUnreadNotification = false
        }

    private val writePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            val action = pendingWriteAction
            pendingWriteAction = null
            if (granted) {
                action?.invoke()
            } else {
                Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
            }
        }

    private val fileChooserLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val data = result.data
            var uris: Array<Uri>? = null
            if (result.resultCode == RESULT_OK) {
                val clip = data?.clipData
                when {
                    clip != null -> {
                        val list = ArrayList<Uri>()
                        for (i in 0 until clip.itemCount) {
                            clip.getItemAt(i).uri?.let { list.add(it) }
                        }
                        uris = list.toTypedArray().takeIf { it.isNotEmpty() }
                    }
                    data != null && data.data != null -> uris = arrayOf(data.data!!)
                    cameraOutputUri != null && (cameraOutputFile?.length() ?: 0L) > 0L ->
                        uris = arrayOf(cameraOutputUri!!)
                }
            }
            cleanupEmptyCameraFile()
            cameraOutputUri = null
            cameraOutputFile = null
            pendingChooserParams = null
            val callback = pendingFileCallback
            pendingFileCallback = null
            callback?.onReceiveValue(uris)
        }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread { onNetworkChanged() }
        }

        override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
            if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
                runOnUiThread { onNetworkChanged() }
            }
        }

        override fun onLost(network: Network) {
            runOnUiThread {
                if (!isNetworkAvailable()) showOffline()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_main)

        prefs = AppPrefs(this)
        webView = findViewById(R.id.webView)
        webContainer = findViewById(R.id.webContainer)
        mainRoot = findViewById(R.id.mainRoot)
        pageProgress = findViewById(R.id.pageProgress)
        offlineOverlay = findViewById(R.id.offlineOverlay)
        offlineIcon = findViewById(R.id.offlineIcon)
        offlineTitle = findViewById(R.id.offlineTitle)
        offlineMessage = findViewById(R.id.offlineMessage)
        offlineHint = findViewById(R.id.offlineHint)
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }

        setupInsets()
        setupWebView()
        downloads = WebDownloads(this, webView) { action ->
            pendingWriteAction = action
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        setupOverlay()
        setupBackHandling()
        applyWebTheme("#101318")

        if (isNetworkAvailable()) {
            webView.loadUrl(START_URL)
        } else {
            showOffline()
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } catch (e: Exception) {
            Log.w(TAG, "Surveillance réseau indisponible", e)
        }
    }

    override fun onResume() {
        super.onResume()
        if (prefs.clearCacheOnResume) {
            prefs.clearCacheOnResume = false
            webView.clearCache(true)
            Toast.makeText(this, R.string.settings_cache_cleared, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
            // Déjà retiré.
        }
        CookieManager.getInstance().flush()
    }

    override fun onDestroy() {
        handler.removeCallbacks(triplePressRunnable)
        super.onDestroy()
    }

    // ---------------------------------------------------------------------
    // Mise en page, barres système et thème
    // ---------------------------------------------------------------------

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(mainRoot) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
            )
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = maxOf(bars.bottom, ime.bottom),
            )
            insets
        }
    }

    /** Appelé par la page (thème sombre, clair, admin) pour accorder les barres système. */
    fun applyWebTheme(color: String) {
        val parsed = parseColor(color) ?: return
        currentWebColor = parsed
        if (!overlayShowing) applySystemBarsColor(parsed)
    }

    private fun applySystemBarsColor(color: Int) {
        mainRoot.setBackgroundColor(color)
        @Suppress("DEPRECATION")
        window.statusBarColor = color
        @Suppress("DEPRECATION")
        window.navigationBarColor = color
        val lightIcons = ColorUtils.calculateLuminance(color) > 0.55
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = lightIcons
            isAppearanceLightNavigationBars = lightIcons
        }
    }

    private fun parseColor(color: String?): Int? = try {
        if (color.isNullOrBlank()) null else Color.parseColor(color.trim())
    } catch (e: Exception) {
        null
    }

    // ---------------------------------------------------------------------
    // WebView
    // ---------------------------------------------------------------------

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadWithOverviewMode = true
        settings.useWideViewPort = true
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.setSupportZoom(false)
        settings.setSupportMultipleWindows(false)
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.allowFileAccess = false
        settings.allowContentAccess = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.setGeolocationEnabled(true)
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.userAgentString = settings.userAgentString + " SOSPlusAndroid/1.0"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.safeBrowsingEnabled = true
        }

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(webView, true)
        }
        webView.setBackgroundColor(Color.parseColor("#101318"))
        webView.addJavascriptInterface(WebAppBridge(this), "SosAndroid")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                return handleNavigation(request.url)
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank() && url.startsWith("http")) lastTargetUrl = url
                pageProgress.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                pageProgress.visibility = View.GONE
                if (!url.isNullOrBlank() && url.startsWith("http")) lastTargetUrl = url
                if (!lastFailed && overlayShowing) hideOverlay()
                injectPageScripts()
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                error: WebResourceError,
            ) {
                if (!request.isForMainFrame) return
                lastFailed = true
                request.url?.toString()?.let { if (it.startsWith("http")) lastTargetUrl = it }
                if (!isNetworkAvailable()) {
                    showOffline()
                } else {
                    showLoadError(
                        R.drawable.ic_triangle_alert,
                        R.string.error_title,
                        R.string.error_message,
                    )
                }
            }

            override fun onReceivedHttpError(
                view: WebView,
                request: WebResourceRequest,
                errorResponse: WebResourceResponse,
            ) {
                if (!request.isForMainFrame) return
                if (errorResponse.statusCode >= 500) {
                    lastFailed = true
                    request.url?.toString()?.let { if (it.startsWith("http")) lastTargetUrl = it }
                    showLoadError(
                        R.drawable.ic_triangle_alert,
                        R.string.error_service_title,
                        R.string.error_service_message,
                    )
                }
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: android.net.http.SslError) {
                handler.cancel()
                lastFailed = true
                showLoadError(R.drawable.ic_lock, R.string.error_ssl_title, R.string.error_ssl_message)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress in 1..99) {
                    pageProgress.visibility = View.VISIBLE
                    pageProgress.setProgressCompat(newProgress, true)
                } else if (newProgress >= 100) {
                    pageProgress.visibility = View.GONE
                }
            }

            override fun onGeolocationPermissionsShowPrompt(
                origin: String,
                callback: GeolocationPermissions.Callback,
            ) {
                if (AppPrefs.hasLocationPermission(this@MainActivity)) {
                    callback.invoke(origin, true, false)
                    return
                }
                pendingGeoCallbacks.add(origin to callback)
                if (!locationRequestInFlight) {
                    locationRequestInFlight = true
                    prefs.locationPermissionRequested = true
                    try {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                            ),
                        )
                    } catch (e: Exception) {
                        locationRequestInFlight = false
                        pendingGeoCallbacks.clear()
                        callback.invoke(origin, false, false)
                    }
                }
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                val wantsVideo = request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                if (!wantsVideo) {
                    request.deny()
                    return
                }
                if (AppPrefs.hasCameraPermission(this@MainActivity)) {
                    request.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
                    return
                }
                pendingPermissionRequest?.deny()
                pendingPermissionRequest = request
                if (cameraPermissionDenied) {
                    request.deny()
                    pendingPermissionRequest = null
                    return
                }
                pendingCameraContinuation = { granted ->
                    val pending = pendingPermissionRequest
                    pendingPermissionRequest = null
                    if (granted) {
                        pending?.grant(arrayOf(PermissionRequest.RESOURCE_VIDEO_CAPTURE))
                    } else {
                        pending?.deny()
                    }
                }
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>,
                fileChooserParams: WebChromeClient.FileChooserParams,
            ): Boolean {
                pendingFileCallback?.onReceiveValue(null)
                pendingFileCallback = filePathCallback
                launchFileChooser(fileChooserParams)
                return true
            }
        }

        webView.setDownloadListener(
            DownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                downloads.handle(url, userAgent, contentDisposition, mimetype)
            },
        )
    }

    /** Navigation interne = même site. Liens externes, appels et schémas spéciaux = natif. */
    private fun handleNavigation(uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT) ?: ""
        if (scheme == "http" || scheme == "https") {
            return if (isAppHost(host)) {
                false
            } else {
                openExternal(uri)
                true
            }
        }
        return handleSpecialScheme(uri, scheme)
    }

    private fun isAppHost(host: String): Boolean = host == APP_HOST || host.endsWith(".$APP_HOST")

    private fun openExternal(uri: Uri) {
        try {
            CustomTabsIntent.Builder()
                .setShowTitle(true)
                .setUrlBarHidingEnabled(true)
                .build()
                .launchUrl(this, uri)
        } catch (e: Exception) {
            openExternalApp(uri)
        }
    }

    private fun openExternalApp(uri: Uri) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_app_found, Toast.LENGTH_SHORT).show()
        }
    }

    private fun handleSpecialScheme(uri: Uri, scheme: String): Boolean {
        if (scheme == "about" || scheme == "javascript" || scheme == "blob" || scheme == "data") {
            return false
        }
        return try {
            when (scheme) {
                "tel" -> startActivity(Intent(Intent.ACTION_DIAL, uri))
                "mailto", "sms", "smsto", "whatsapp", "tg", "geo", "market" -> openExternalApp(uri)
                "intent" -> {
                    val intent = Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME)
                    if (intent.component != null || intent.selector != null) {
                        Toast.makeText(this, R.string.no_app_found, Toast.LENGTH_SHORT).show()
                    } else {
                        intent.addCategory(Intent.CATEGORY_BROWSABLE)
                        startActivity(intent)
                    }
                }
                else -> openExternalApp(uri)
            }
            true
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_app_found, Toast.LENGTH_SHORT).show()
            true
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_app_found, Toast.LENGTH_SHORT).show()
            true
        }
    }

    private fun injectPageScripts() {
        webView.evaluateJavascript(WebScripts.INJECTED_SCRIPTS, null)
    }

    // ---------------------------------------------------------------------
    // Connexion Internet : écran natif, réessai et rechargement automatique
    // ---------------------------------------------------------------------

    private fun isNetworkAvailable(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun isNetworkValidated(): Boolean {
        val network = connectivityManager.activeNetwork ?: return false
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun onNetworkChanged() {
        if (overlayShowing && isNetworkValidated()) hideOverlayAndReload()
    }

    private fun setupOverlay() {
        findViewById<View>(R.id.btnRetry).setOnClickListener {
            if (isNetworkAvailable()) {
                if (overlayShowing) lastFailed = true
                hideOverlayAndReload()
            } else {
                Toast.makeText(this, R.string.offline_still, Toast.LENGTH_SHORT).show()
                offlineIcon.animate().scaleX(0.88f).scaleY(0.88f).setDuration(90L).withEndAction {
                    offlineIcon.animate().scaleX(1f).scaleY(1f).setDuration(130L).start()
                }.start()
            }
        }
    }

    private fun showOffline() {
        showLoadError(R.drawable.ic_wifi_off, R.string.offline_title, R.string.offline_message)
    }

    private fun showLoadError(iconRes: Int, titleRes: Int, messageRes: Int) {
        overlayShowing = true
        webView.visibility = View.INVISIBLE
        webView.stopLoading()
        pageProgress.visibility = View.GONE
        offlineIcon.setImageResource(iconRes)
        offlineTitle.setText(titleRes)
        offlineMessage.setText(messageRes)
        offlineHint.visibility = if (titleRes == R.string.offline_title) View.VISIBLE else View.GONE
        offlineOverlay.visibility = View.VISIBLE
        applySystemBarsColor(Color.parseColor("#F7F8FC"))
    }

    private fun hideOverlay() {
        overlayShowing = false
        offlineOverlay.visibility = View.GONE
        webView.visibility = View.VISIBLE
        applySystemBarsColor(currentWebColor)
    }

    private fun hideOverlayAndReload() {
        val target = if (lastFailed || webView.url.isNullOrBlank()) {
            lastTargetUrl.ifBlank { START_URL }
        } else {
            webView.url ?: START_URL
        }
        lastFailed = false
        hideOverlay()
        webView.loadUrl(target)
    }

    // ---------------------------------------------------------------------
    // Retour Android, menu (trois doigts), paramètres
    // ---------------------------------------------------------------------

    private fun setupBackHandling() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (webView.canGoBack()) {
                    webView.goBack()
                } else {
                    finish()
                }
            }
        })
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_POINTER_DOWN -> if (ev.pointerCount >= 3) scheduleTriplePress()
            MotionEvent.ACTION_POINTER_UP -> if (ev.pointerCount <= 3) cancelTriplePress()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> cancelTriplePress()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun scheduleTriplePress() {
        if (triplePressActive) return
        triplePressActive = true
        handler.postDelayed(triplePressRunnable, 650L)
    }

    private fun cancelTriplePress() {
        triplePressActive = false
        handler.removeCallbacks(triplePressRunnable)
    }

    private fun showAppMenu() {
        val dialog = BottomSheetDialog(this, R.style.SosBottomSheetDialog)
        val content = layoutInflater.inflate(R.layout.sheet_menu, null)
        content.findViewById<View>(R.id.menuGuide).setOnClickListener {
            dialog.dismiss()
            startActivity(
                Intent(this, GuideActivity::class.java).putExtra(GuideActivity.EXTRA_REPLAY, true),
            )
        }
        content.findViewById<View>(R.id.menuSettings).setOnClickListener {
            dialog.dismiss()
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        content.findViewById<View>(R.id.menuReload).setOnClickListener {
            dialog.dismiss()
            if (!isNetworkAvailable()) {
                showOffline()
            } else {
                if (overlayShowing) lastFailed = true
                hideOverlayAndReload()
            }
        }
        dialog.setContentView(content)
        dialog.show()
    }

    private fun openAppSettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:$packageName"),
                ),
            )
        } catch (e: Exception) {
            Toast.makeText(this, R.string.no_app_found, Toast.LENGTH_SHORT).show()
        }
    }

    // ---------------------------------------------------------------------
    // Caméra, galerie et fichiers
    // ---------------------------------------------------------------------

    private fun launchFileChooser(params: WebChromeClient.FileChooserParams) {
        pendingChooserParams = params
        val accepts = params.acceptTypes?.filter { it.isNotBlank() } ?: emptyList()
        val wantsImage = accepts.isEmpty() ||
            accepts.any { it == "*/*" || it.startsWith("image/") }

        if (wantsImage && !cameraPermissionDenied && !AppPrefs.hasCameraPermission(this)) {
            pendingCameraContinuation = { launchFileChooser(params) }
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            return
        }

        val canUseCamera = wantsImage && !cameraPermissionDenied && AppPrefs.hasCameraPermission(this)
        val allowMultiple = params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        val chooser = buildChooser(accepts, allowMultiple, canUseCamera)
        try {
            fileChooserLauncher.launch(chooser)
        } catch (e: Exception) {
            cancelFileChooser()
        }
    }

    private fun buildChooser(accepts: List<String>, allowMultiple: Boolean, withCamera: Boolean): Intent {
        val content = Intent(Intent.ACTION_GET_CONTENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            when {
                accepts.isEmpty() || accepts.contains("*/*") -> type = "*/*"
                accepts.size == 1 -> type = accepts[0]
                else -> {
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, accepts.toTypedArray())
                }
            }
            if (allowMultiple) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        val chooser = Intent.createChooser(content, getString(R.string.chooser_title))
        if (withCamera) {
            createCameraIntent()?.let { chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, arrayOf(it)) }
        }
        return chooser
    }

    private fun createCameraIntent(): Intent? {
        return try {
            val dir = File(cacheDir, "images").apply { mkdirs() }
            val file = File(dir, "IMG_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            cameraOutputFile = file
            cameraOutputUri = uri
            Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                clipData = ClipData.newRawUri("photo", uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (e: Exception) {
            cameraOutputFile = null
            cameraOutputUri = null
            null
        }
    }

    private fun cleanupEmptyCameraFile() {
        try {
            cameraOutputFile?.let { if (it.exists() && it.length() == 0L) it.delete() }
        } catch (_: Exception) {
            // Rien à nettoyer.
        }
    }

    private fun cancelFileChooser() {
        cleanupEmptyCameraFile()
        cameraOutputUri = null
        cameraOutputFile = null
        pendingChooserParams = null
        val callback = pendingFileCallback
        pendingFileCallback = null
        callback?.onReceiveValue(null)
    }

    // ---------------------------------------------------------------------
    // Téléchargements PDF et fichiers
    // ---------------------------------------------------------------------

    fun handleBlobDownload(name: String, mime: String, base64: String) {
        downloads.saveBlob(name, mime, base64)
    }

    fun onDownloadFailed() {
        downloads.onFailed()
    }

    // ---------------------------------------------------------------------
    // Notifications : compte des notifications non lues de la plateforme
    // ---------------------------------------------------------------------

    /** Appelé par la page quand le compteur de notifications non lues change. */
    fun handleUnreadCount(raw: String) {
        val value = raw.trim().removeSuffix("+").toIntOrNull() ?: return
        if (value <= 0) {
            prefs.lastUnreadCount = 0
            return
        }
        if (value <= prefs.lastUnreadCount) return
        prefs.lastUnreadCount = value
        if (!prefs.notificationsEnabled) return

        if (!AppPrefs.hasNotificationPermission(this)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !prefs.notificationPermissionRequested
            ) {
                pendingUnreadNotification = true
                prefs.notificationPermissionRequested = true
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            return
        }
        notifyUnread(value)
    }

    private fun notifyUnread(count: Int) {
        val message = if (count > 1) {
            getString(R.string.notification_unread_many, count)
        } else {
            getString(R.string.notification_unread_one)
        }
        NotificationHelper.showAlert(this, getString(R.string.app_name), message)
    }

    companion object {
        private const val TAG = "SosWeb"
        const val START_URL = "https://sosplus.freebuff.site/auth"
        private const val APP_HOST = "sosplus.freebuff.site"

    }
}
