package de.digital7even.safehome.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import de.digital7even.safehome.graph
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Eingebettete Safe-Home-Einstellungsseite (nur für Admins).
 * Die Anmeldung übernimmt die App über die „External Auth“-Schnittstelle des Home-Assistant-Frontends –
 * dieselbe, die auch die offizielle Companion App nutzt. Es ist keine zweite Anmeldung nötig.
 */
class SettingsWebActivity : ComponentActivity() {
    private lateinit var web: WebView

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val base = graph.prefs.baseUrl
        if (base == null || !graph.prefs.isAdmin) {
            finish()
            return
        }
        web = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setBackgroundColor(Color.parseColor("#071538"))
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                // Nur die eigene Home-Assistant-Instanz in der App öffnen
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val url = request.url.toString()
                    if (url.startsWith(base)) return false
                    try {
                        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, request.url))
                    } catch (_: Exception) {
                    }
                    return true
                }
            }
            addJavascriptInterface(ExternalAuthBridge(this@SettingsWebActivity), "externalApp")
        }
        ViewCompat.setOnApplyWindowInsetsListener(web) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(web)
        web.loadUrl("$base/safe-home?external_auth=1")
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (web.canGoBack()) web.goBack() else finish()
            }
        })
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }

    fun runJs(js: String) {
        web.post { web.evaluateJavascript(js, null) }
    }
}

/** JavaScript-Brücke: liefert dem Home-Assistant-Frontend den Zugangsschlüssel der App. */
class ExternalAuthBridge(private val activity: SettingsWebActivity) {
    @JavascriptInterface
    fun getExternalAuth(payload: String) {
        val p = try { JSONObject(payload) } catch (_: Exception) { JSONObject() }
        val callback = p.optString("callback").takeIf { it.matches(Regex("[A-Za-z0-9_.]+")) } ?: return
        val force = p.optBoolean("force", false)
        val g = activity.graph
        g.scope.launch {
            val token = try { g.auth.accessToken(force) } catch (_: Exception) { null }
            if (token != null) {
                val left = ((g.prefs.accessExpires - System.currentTimeMillis()) / 1000).coerceAtLeast(60)
                val data = JSONObject().put("access_token", token).put("expires_in", left)
                activity.runJs("$callback(true, $data);")
            } else {
                activity.runJs("$callback(false);")
            }
        }
    }

    @JavascriptInterface
    fun revokeExternalAuth(payload: String) {
        val p = try { JSONObject(payload) } catch (_: Exception) { JSONObject() }
        val callback = p.optString("callback").takeIf { it.matches(Regex("[A-Za-z0-9_.]+")) } ?: return
        // Abmelden passiert in der App selbst – hier nur die Seite schließen
        activity.runJs("$callback(true);")
        activity.runOnUiThread { activity.finish() }
    }

    /** Nachrichten des Frontends an die App. Nur die Abfrage der Fähigkeiten wird beantwortet. */
    @JavascriptInterface
    fun externalBus(message: String) {
        val m = try { JSONObject(message) } catch (_: Exception) { return }
        if (m.optString("type") == "config/get") {
            val result = JSONObject()
                .put("hasSettingsScreen", false)
                .put("canWriteTag", false)
                .put("hasExoPlayer", false)
                .put("canCommissionMatter", false)
                .put("canImportThreadCredentials", false)
                .put("hasAssist", false)
                .put("hasBarCodeScanner", 0)
            val reply = JSONObject().put("id", m.optInt("id")).put("type", "result").put("success", true).put("result", result)
            activity.runJs("window.externalBus($reply);")
        }
    }
}
