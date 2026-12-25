# OfoqSmart ProGuard / R8 rules
-keepattributes *Annotation*
-keepattributes JavascriptInterface

# Keep WebView JavaScript bridge methods (OfoqBridge)
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}

# Keep AccessibilityService & Activity entry points
-keep public class com.ofoq.imagedownloader.KeyboardTapAccessibilityService { *; }
-keep public class * extends androidx.appcompat.app.AppCompatActivity { *; }

# Keep ML Kit Image Labeling classes if minification is enabled
-keep class com.google.mlkit.** { *; }
-dontwarn com.google.mlkit.**
