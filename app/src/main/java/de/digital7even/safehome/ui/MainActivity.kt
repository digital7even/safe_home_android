package de.digital7even.safehome.ui

import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import de.digital7even.safehome.data.HaSocket
import de.digital7even.safehome.graph
import de.digital7even.safehome.service.NotificationActionReceiver
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    companion object {
        const val EXTRA_ALARM = "alarm"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent { SafeTheme { AppRoot() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        graph.socket.acquire()
    }

    override fun onStop() {
        graph.socket.release()
        super.onStop()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        // Alarm: auch über dem Sperrbildschirm anzeigen und Bildschirm einschalten
        if (intent.getBooleanExtra(EXTRA_ALARM, false)) {
            if (Build.VERSION.SDK_INT >= 27) {
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            }
        }
        // Benachrichtigungs-Taste mit Entsperren (z. B. „Entschärfen“)
        // Widget-Knopf, der einen PIN braucht: Startseite fragt danach
        intent.getStringExtra(de.digital7even.safehome.widget.WidgetLaunch.EXTRA_MODE)?.let {
            intent.removeExtra(de.digital7even.safehome.widget.WidgetLaunch.EXTRA_MODE)
            de.digital7even.safehome.widget.WidgetLaunch.mode.value = it
        }
        val action = intent.getStringExtra(NotificationActionReceiver.EXTRA_ACTION) ?: return
        val extra = buildMap {
            intent.getStringExtra(NotificationActionReceiver.EXTRA_TAG)?.let { put("tag", it) }
            intent.getStringExtra(NotificationActionReceiver.EXTRA_TITLE)?.let { put("title", it) }
            intent.getStringExtra(NotificationActionReceiver.EXTRA_MESSAGE)?.let { put("message", it) }
        }
        intent.removeExtra(NotificationActionReceiver.EXTRA_ACTION)
        val fire = { graph.scope.launch { graph.mobileApp.notificationAction(action, extra) } }
        val km = getSystemService(KeyguardManager::class.java)
        if (km.isKeyguardLocked) {
            km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    fire()
                }
            })
        } else {
            fire()
        }
    }
}

enum class Screen { SETUP, LOGIN, ONBOARDING, HOME, SETTINGS, ALARMS, DEVICE, ACCOUNT }

@Composable
fun AppRoot() {
    val ctx = LocalContext.current
    val g = ctx.graph
    val initial = when {
        g.prefs.baseUrl == null -> Screen.SETUP
        !g.prefs.isLoggedIn -> Screen.LOGIN
        !g.prefs.onboarded -> Screen.ONBOARDING
        else -> Screen.HOME
    }
    var screen by rememberSaveable { mutableStateOf(initial) }
    var pendingUrl by rememberSaveable { mutableStateOf(g.prefs.baseUrl ?: "") }
    // Neue Server-Adresse, an der die bisherige Anmeldung nicht gilt: Login für die neue Adresse, zurück in die App
    var relogin by rememberSaveable { mutableStateOf(false) }
    val reloginTo: (String) -> Unit = { base ->
        pendingUrl = base
        relogin = true
        screen = Screen.LOGIN
    }
    val status by g.socket.status.collectAsState()

    // Schlüssel ungültig (z. B. in Home Assistant gelöscht) -> neu anmelden
    LaunchedEffect(status) {
        if (status == HaSocket.Status.AUTH_FAILED && screen !in setOf(Screen.SETUP, Screen.LOGIN)) screen = Screen.LOGIN
    }

    when (screen) {
        Screen.SETUP -> SetupScreen(initialUrl = pendingUrl) { url ->
            pendingUrl = url
            screen = Screen.LOGIN
        }
        Screen.LOGIN -> LoginScreen(
            base = pendingUrl.ifEmpty { g.prefs.baseUrl ?: "" },
            onBack = {
                if (relogin && g.prefs.isLoggedIn) {
                    // Abgebrochen: alte Adresse und Anmeldung bleiben
                    relogin = false
                    pendingUrl = g.prefs.baseUrl ?: ""
                    screen = Screen.ACCOUNT
                } else {
                    screen = Screen.SETUP
                }
            },
            onDone = {
                relogin = false
                g.socket.reconnectNow()
                de.digital7even.safehome.widget.SafeHomeWidgets.updateAll(ctx)
                screen = if (g.prefs.onboarded) Screen.HOME else Screen.ONBOARDING
            },
        )
        Screen.ONBOARDING -> OnboardingScreen { screen = Screen.HOME }
        Screen.HOME -> HomeScreen(onSettings = { screen = Screen.SETTINGS }, onRelogin = reloginTo)
        Screen.SETTINGS -> SettingsScreen(
            onBack = { screen = Screen.HOME },
            onAlarms = { screen = Screen.ALARMS },
            onDevice = { screen = Screen.DEVICE },
            onAccount = { screen = Screen.ACCOUNT },
        )
        Screen.ALARMS -> AlarmSettingsScreen(onBack = { screen = Screen.SETTINGS })
        Screen.DEVICE -> DeviceSettingsScreen(onBack = { screen = Screen.SETTINGS })
        Screen.ACCOUNT -> AccountSettingsScreen(
            onBack = { screen = Screen.SETTINGS },
            onLoggedOut = { screen = Screen.SETUP },
            onRelogin = reloginTo,
        )
    }
    // Zurück-Taste in den Einstellungen
    if (screen == Screen.SETTINGS) {
        androidx.activity.compose.BackHandler { screen = Screen.HOME }
    }
    if (screen == Screen.ALARMS || screen == Screen.DEVICE || screen == Screen.ACCOUNT) {
        androidx.activity.compose.BackHandler { screen = Screen.SETTINGS }
    }
}
