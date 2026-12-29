package de.digital7even.safehome.ui

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import de.digital7even.safehome.R
import de.digital7even.safehome.graph
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Safe-Home-Einstellungsseite aus Home Assistant, eingebettet in die App (nur für Admins): eigene Kopfzeile mit
 * Zurück-Pfeil, ohne Menü von Home Assistant, auf Wunsch direkt an der passenden Stelle (z. B. Teilbereich „Garage“).
 * Die Anmeldung übernimmt die App über die „External Auth“-Schnittstelle des Home-Assistant-Frontends –
 * dieselbe, die auch die offizielle Companion App nutzt. Es ist keine zweite Anmeldung nötig.
 */
class SettingsWebActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_PAGE = "page"
        private const val EXTRA_ZONE = "zone"

        /** page: overview, house, zones, messages, people. zone: ID eines Teilbereichs. */
        fun open(ctx: Context, page: String, zone: String? = null) {
            ctx.startActivity(Intent(ctx, SettingsWebActivity::class.java).putExtra(EXTRA_PAGE, page).putExtra(EXTRA_ZONE, zone))
        }
    }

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
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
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
        val dp = resources.displayMetrics.density
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding((4 * dp).toInt(), 0, (16 * dp).toInt(), 0)
            addView(
                ImageButton(context).apply {
                    setImageResource(R.drawable.ic_arrow_back)
                    setBackgroundColor(Color.TRANSPARENT)
                    contentDescription = getString(R.string.back)
                    setOnClickListener { onBackPressedDispatcher.onBackPressed() }
                },
                LinearLayout.LayoutParams((48 * dp).toInt(), (48 * dp).toInt()),
            )
            addView(
                TextView(context).apply {
                    text = getString(R.string.admin_settings)
                    setTextColor(Color.parseColor("#EEF3FF"))
                    textSize = 20f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
            )
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#071538"))
            addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (56 * dp).toInt()))
            addView(web)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        setContentView(root)
        val url = Uri.parse("$base/safe-home").buildUpon()
            .appendQueryParameter("external_auth", "1")
            .appendQueryParameter("embed", "1")
        intent.getStringExtra(EXTRA_PAGE)?.let { url.appendQueryParameter("page", it) }
        intent.getStringExtra(EXTRA_ZONE)?.let { url.appendQueryParameter("zone", it) }
        web.loadUrl(url.build().toString())
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Erst fragt die Seite selbst (PIN-Abfrage, Teilbereich offen), dann nach ungespeicherten Änderungen
                web.evaluateJavascript(
                    "(function(){try{if(window.safeHomeBack&&window.safeHomeBack())return 'handled';return window.safeHomeDirty?'dirty':'close'}catch(e){return 'close'}})()",
                ) { res ->
                    when {
                        res.contains("handled") -> Unit
                        res.contains("dirty") -> AlertDialog.Builder(this@SettingsWebActivity)
                            .setTitle(R.string.unsaved_title)
                            .setMessage(R.string.unsaved_text)
                            .setPositiveButton(R.string.unsaved_discard) { _, _ -> finish() }
                            .setNegativeButton(R.string.unsaved_stay, null)
                            .show()
                        else -> finish()
                    }
                }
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
