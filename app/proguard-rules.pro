# Rules for release builds (minification is disabled by default).
# Keep the JavaScript bridge used by the WebView.
-keepclassmembers class com.sosplus.app.WebAppBridge {
    @android.webkit.JavascriptInterface <methods>;
}
