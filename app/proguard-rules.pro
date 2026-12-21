# Keep WebView JS bridge interface
-keepclassmembers class com.menryyx.chessassistant.ChessJsBridge {
    @android.webkit.JavascriptInterface <methods>;
}
