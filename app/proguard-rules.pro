# Project-specific ProGuard / R8 rules for YouSeries

# Preserve WebView JavaScript bridge classes and all @JavascriptInterface methods
# so future R8 minification (isMinifyEnabled = true) never breaks JS-to-native calls.
-keepattributes JavascriptInterface
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keep class com.example.util.TamashaNotificationBridge { *; }
-keep class com.example.util.TamashaDownloadBridge { *; }
-keep class com.example.util.MedianOneSignalBridge { *; }
-keep class com.example.util.YouSeriesNativeUIBridge { *; }
-keep class com.example.util.YouSeriesAppIconBridge { *; }

# Keep OneSignal SDK models/callbacks intact under minification
-keep class com.onesignal.** { *; }
-dontwarn com.onesignal.**
