# OkHttp / Okio
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
# JavaScript-Brücke der eingebetteten Einstellungen
-keepclassmembers class de.digital7even.safehome.ui.ExternalAuthBridge {
    @android.webkit.JavascriptInterface <methods>;
}
# Tink (EncryptedSharedPreferences)
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
