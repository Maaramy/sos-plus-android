package com.sosplus.app

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sosplus.app.notifications.NotificationHelper
import org.json.JSONObject
import java.io.File

/**
 * Téléchargements PDF et fichiers :
 *  - liens http(s) : DownloadManager (dossier Téléchargements/SOS Plus) ;
 *  - PDF générés dans le navigateur (blob / data URL) : enregistrement natif.
 */
class WebDownloads(
    private val activity: MainActivity,
    private val webView: WebView,
    private val requestWritePermission: ((() -> Unit) -> Unit),
) {

    fun handle(url: String, userAgent: String?, contentDisposition: String?, mimetype: String?) {
        if (url.startsWith("blob:", true) || url.startsWith("data:", true)) {
            val guessed = URLUtil.guessFileName(url, contentDisposition, mimetype)
            val fileName = guessed.ifBlank { "SOS-Plus-${System.currentTimeMillis()}.pdf" }
            val mime = mimetype?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
            val typeExpr = "(b.type||" + JSONObject.quote(mime) + ")"
            val script = "(function(){" +
                "fetch(" + JSONObject.quote(url) + ")" +
                ".then(function(r){return r.blob();})" +
                ".then(function(b){var fr=new FileReader();" +
                "fr.onloadend=function(){var s=String(fr.result||'');var i=s.indexOf(',');" +
                "var b64=i>=0?s.substring(i+1):'';" +
                "try{SosAndroid.saveBlob(" + JSONObject.quote(fileName) + "," + typeExpr + ",b64);}" +
                "catch(e){try{SosAndroid.downloadFailed();}catch(e2){}}};" +
                "fr.readAsDataURL(b);})" +
                ".catch(function(){try{SosAndroid.downloadFailed();}catch(e){}});" +
                "})();"
            webView.evaluateJavascript(script, null)
            return
        }

        val uri = Uri.parse(url)
        if (uri.scheme != "http" && uri.scheme != "https") return

        if (needsWritePermission()) {
            requestWritePermission { enqueueSystemDownload(url, userAgent, contentDisposition, mimetype) }
            return
        }
        enqueueSystemDownload(url, userAgent, contentDisposition, mimetype)
    }

    /** Appelé par la page pour enregistrer un PDF généré dans le navigateur (blob / data URL). */
    fun saveBlob(name: String, mime: String, base64: String) {
        val safeName = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { "document.pdf" }
        if (needsWritePermission()) {
            requestWritePermission { saveBlobInternal(safeName, mime, base64) }
        } else {
            saveBlobInternal(safeName, mime, base64)
        }
    }

    fun onFailed() {
        Toast.makeText(activity, R.string.download_failed, Toast.LENGTH_SHORT).show()
    }

    private fun needsWritePermission(): Boolean =
        Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(activity, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED

    private fun enqueueSystemDownload(
        url: String,
        userAgent: String?,
        contentDisposition: String?,
        mimetype: String?,
    ) {
        val mime = mimetype?.takeIf { it.isNotBlank() } ?: "application/octet-stream"
        val fileName = URLUtil.guessFileName(url, contentDisposition, mime)
        try {
            val request = android.app.DownloadManager.Request(Uri.parse(url))
                .setMimeType(mime)
                .setTitle(fileName)
                .setDescription(activity.getString(R.string.download_in_progress))
                .setNotificationVisibility(
                    android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED,
                )
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)
                .setDestinationInExternalPublicDir(
                    Environment.DIRECTORY_DOWNLOADS,
                    "SOS Plus/$fileName",
                )
            userAgent?.let { request.addRequestHeader("User-Agent", it) }
            CookieManager.getInstance().getCookie(url)?.let { request.addRequestHeader("Cookie", it) }
            val manager = activity.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
            manager.enqueue(request)
            Toast.makeText(activity, R.string.download_started, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.w("SosDownload", "Téléchargement impossible", e)
            Toast.makeText(activity, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveBlobInternal(name: String, mime: String, base64: String) {
        val bytes = try {
            Base64.decode(base64, Base64.DEFAULT)
        } catch (e: Exception) {
            null
        }
        if (bytes == null || bytes.isEmpty()) {
            onFailed()
            return
        }
        val safeMime = mime.ifBlank { "application/pdf" }
        try {
            val uri: Uri
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                    put(MediaStore.MediaColumns.MIME_TYPE, safeMime)
                    put(
                        MediaStore.MediaColumns.RELATIVE_PATH,
                        Environment.DIRECTORY_DOWNLOADS + "/SOS Plus",
                    )
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                val resolver = activity.contentResolver
                val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                val item = resolver.insert(collection, values)
                    ?: throw IllegalStateException("MediaStore indisponible")
                resolver.openOutputStream(item)?.use { it.write(bytes) }
                    ?: throw IllegalStateException("Flux indisponible")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(item, values, null, null)
                uri = item
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    "SOS Plus",
                ).apply { mkdirs() }
                val file = File(dir, name)
                file.writeBytes(bytes)
                android.media.MediaScannerConnection.scanFile(
                    activity,
                    arrayOf(file.absolutePath),
                    arrayOf(safeMime),
                ) { _, _ -> }
                uri = FileProvider.getUriForFile(activity, activity.packageName + ".fileprovider", file)
            }
            NotificationHelper.showDownloadDone(activity, name, uri, safeMime)
            Toast.makeText(
                activity,
                activity.getString(R.string.download_saved, name),
                Toast.LENGTH_LONG,
            ).show()
        } catch (e: Exception) {
            Log.w("SosDownload", "Enregistrement impossible", e)
            onFailed()
        }
    }
}
