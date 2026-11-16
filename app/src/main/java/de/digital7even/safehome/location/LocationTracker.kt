package de.digital7even.safehome.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import de.digital7even.safehome.graph
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

/**
 * Device Tracker: meldet den Standort an Home Assistant (device_tracker.<gerätename>).
 * - laufende Standort-Updates mit geringem Akkuverbrauch (alle paar Minuten, bei Bewegung)
 * - Geofence um die Home-Zone: Ankommen und Gehen werden sofort gemeldet – wichtig für „Anwesenheit“
 */
object LocationTracker {
    private const val GEOFENCE_ID = "safe_home_home"

    fun hasForeground(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackground(ctx: Context) =
        Build.VERSION.SDK_INT < 29 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun updatesIntent(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 21, Intent(ctx, LocationReceiver::class.java).setAction(LocationReceiver.ACTION_UPDATE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

    private fun geofenceIntent(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, 22, Intent(ctx, LocationReceiver::class.java).setAction(LocationReceiver.ACTION_GEOFENCE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

    @SuppressLint("MissingPermission")
    fun start(ctx: Context) {
        if (!hasForeground(ctx)) return
        val app = ctx.applicationContext
        val client = LocationServices.getFusedLocationProviderClient(app)
        val req = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 10 * 60_000L)
            .setMinUpdateIntervalMillis(2 * 60_000L)
            .setMinUpdateDistanceMeters(50f)
            .build()
        try {
            client.requestLocationUpdates(req, updatesIntent(app))
        } catch (e: Exception) {
            Log.w("SafeHome", "location updates", e)
        }
        updateGeofence(app)
        sendNow(app)
    }

    @SuppressLint("MissingPermission")
    fun updateGeofence(ctx: Context) {
        val zone = ctx.graph.prefs.homeZone ?: return
        if (!hasForeground(ctx) || !hasBackground(ctx)) return
        val geo = LocationServices.getGeofencingClient(ctx)
        val fence = Geofence.Builder()
            .setRequestId(GEOFENCE_ID)
            .setCircularRegion(zone.first, zone.second, zone.third.coerceAtLeast(100f))
            .setExpirationDuration(Geofence.NEVER_EXPIRE)
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setNotificationResponsiveness(30_000)
            .build()
        val request = GeofencingRequest.Builder()
            .setInitialTrigger(0)
            .addGeofence(fence)
            .build()
        try {
            geo.removeGeofences(listOf(GEOFENCE_ID))
            geo.addGeofences(request, geofenceIntent(ctx))
        } catch (e: Exception) {
            Log.w("SafeHome", "geofence", e)
        }
    }

    fun stop(ctx: Context) {
        val app = ctx.applicationContext
        try {
            LocationServices.getFusedLocationProviderClient(app).removeLocationUpdates(updatesIntent(app))
            LocationServices.getGeofencingClient(app).removeGeofences(listOf(GEOFENCE_ID))
        } catch (_: Exception) {
        }
    }

    /** Aktuellen Standort sofort senden (beim Start, auf Anfrage von Home Assistant, im Vordergrund). */
    @SuppressLint("MissingPermission")
    fun sendNow(ctx: Context) {
        val g = ctx.graph
        if (!g.prefs.trackerEnabled || !hasForeground(ctx)) return
        g.scope.launch {
            try {
                val client = LocationServices.getFusedLocationProviderClient(ctx.applicationContext)
                val loc = client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null).await()
                    ?: client.lastLocation.await()
                if (loc != null) send(ctx, loc, null)
            } catch (e: Exception) {
                Log.w("SafeHome", "send now", e)
            }
        }
    }

    suspend fun send(ctx: Context, loc: Location, locationName: String?) {
        val g = ctx.graph
        if (!g.prefs.trackerEnabled) return
        g.mobileApp.updateLocation(loc.latitude, loc.longitude, if (loc.hasAccuracy()) loc.accuracy else 50f, battery(ctx), locationName)
        // Admins: Tracker einmalig der eigenen Person zuordnen
        g.repo.assignTrackerToPerson(g.prefs.deviceName)
    }

    private fun battery(ctx: Context): Int? = try {
        val bm = ctx.getSystemService(BatteryManager::class.java)
        bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
    } catch (_: Exception) { null }
}

class LocationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val g = context.graph
        if (!g.prefs.trackerEnabled) return
        val pending = goAsync()
        g.scope.launch {
            try {
                when (intent.action) {
                    ACTION_UPDATE -> {
                        val loc = LocationResult.extractResult(intent)?.lastLocation
                        // Nicht häufiger als jede Minute senden
                        if (loc != null && System.currentTimeMillis() - g.prefs.lastLocationSent > 60_000) {
                            LocationTracker.send(context, loc, null)
                        }
                    }
                    ACTION_GEOFENCE -> {
                        val ev = GeofencingEvent.fromIntent(intent)
                        if (ev != null && !ev.hasError()) {
                            val name = when (ev.geofenceTransition) {
                                Geofence.GEOFENCE_TRANSITION_ENTER -> "home"
                                Geofence.GEOFENCE_TRANSITION_EXIT -> "not_home"
                                else -> null
                            }
                            val loc = ev.triggeringLocation
                            if (loc != null && name != null) LocationTracker.send(context, loc, name)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w("SafeHome", "location receiver", e)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_UPDATE = "de.digital7even.safehome.LOCATION_UPDATE"
        const val ACTION_GEOFENCE = "de.digital7even.safehome.GEOFENCE"
    }
}
