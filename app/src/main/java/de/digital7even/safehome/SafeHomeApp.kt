package de.digital7even.safehome

import android.app.Application
import android.content.Context
import de.digital7even.safehome.data.AlarmRepository
import de.digital7even.safehome.data.HaAuth
import de.digital7even.safehome.data.HaSocket
import de.digital7even.safehome.data.MobileApp
import de.digital7even.safehome.data.Prefs
import de.digital7even.safehome.location.LocationTracker
import de.digital7even.safehome.service.AlarmNotifier
import de.digital7even.safehome.service.ConnectionService
import de.digital7even.safehome.service.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Alle Bausteine der App an einer Stelle. */
class Graph(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val prefs = Prefs(context)
    val auth = HaAuth(prefs)
    val socket = HaSocket(scope, prefs, auth)
    val repo = AlarmRepository(scope, prefs, socket)
    val mobileApp = MobileApp(prefs, auth)

    init {
        // Alarm erkannt, während die Dauerverbindung läuft -> Vollbild-Alarm (auch ohne Push von Safe Home)
        repo.onAlarmChanged = { now, before ->
            AlarmNotifier.onAlarmChanged(context, now, before)
            // Widgets auf dem Startbildschirm live mitführen
            de.digital7even.safehome.widget.SafeHomeWidgets.onAlarm(context, now)
        }
    }

    /** Beim Start der App und nach dem Neustart des Geräts: Hintergrundfunktionen wieder aufnehmen. */
    fun resumeBackground() {
        if (!prefs.isLoggedIn || !prefs.onboarded) return
        ConnectionService.sync(context)
        if (prefs.trackerEnabled) LocationTracker.start(context)
        scope.launch {
            try {
                mobileApp.ensureRegistered()
                mobileApp.updateRegistration()
            } catch (_: Exception) {
            }
        }
    }

    /** Abmelden: Hintergrunddienste stoppen, Schlüssel widerrufen, lokal alles löschen. */
    suspend fun logout() {
        ConnectionService.stop(context)
        de.digital7even.safehome.service.AlarmSound.stop(context)
        LocationTracker.stop(context)
        socket.release()
        auth.revoke()
        prefs.clearSession()
        de.digital7even.safehome.widget.SafeHomeWidgets.clear(context)
        socket.reconnectNow()
    }
}

class SafeHomeApp : Application() {
    lateinit var graph: Graph
        private set

    override fun onCreate() {
        super.onCreate()
        graph = Graph(this)
        Notifications.createChannels(this)
        de.digital7even.safehome.service.AlarmSound.releaseStuckDnd(this)
        graph.resumeBackground()
    }
}

val Context.graph: Graph get() = (applicationContext as SafeHomeApp).graph
