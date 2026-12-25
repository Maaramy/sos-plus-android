package com.sosplus.app

import android.webkit.JavascriptInterface

/** Pont JavaScript → Android, exposé à la page sous le nom `SosAndroid`. */
class WebAppBridge(private val activity: MainActivity) {

    @JavascriptInterface
    fun setThemeColor(color: String?) {
        if (color.isNullOrBlank()) return
        activity.runOnUiThread { activity.applyWebTheme(color) }
    }

    @JavascriptInterface
    fun onUnreadCount(value: String?) {
        val raw = value ?: return
        activity.runOnUiThread { activity.handleUnreadCount(raw) }
    }

    @JavascriptInterface
    fun saveBlob(name: String?, mime: String?, base64: String?) {
        val safeName = name ?: "document.pdf"
        val safeMime = mime ?: "application/octet-stream"
        val content = base64 ?: ""
        activity.runOnUiThread { activity.handleBlobDownload(safeName, safeMime, content) }
    }

    @JavascriptInterface
    fun downloadFailed() {
        activity.runOnUiThread { activity.onDownloadFailed() }
    }
}
