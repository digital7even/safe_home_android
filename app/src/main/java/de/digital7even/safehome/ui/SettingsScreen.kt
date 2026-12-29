package de.digital7even.safehome.ui

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.digital7even.safehome.BuildConfig
import de.digital7even.safehome.R
import de.digital7even.safehome.graph
import de.digital7even.safehome.location.LocationTracker
import de.digital7even.safehome.service.AlarmSound
import de.digital7even.safehome.service.ConnectionService
import kotlinx.coroutines.launch

/*
 * Einstellungen: eine Übersicht mit drei Einträgen, jeder mit eigener Seite –
 * „Alarme auf diesem Handy“ (AlarmSettingsScreen.kt), „Standort und Gerät“, „Konto und Verbindung“.
 */

/** Seite mit Zurück-Pfeil und Titel. */
@Composable
internal fun SettingsPage(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ShBackground {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), tint = SH.text) }
                Text(title, color = SH.text, fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 26.sp)
            }
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Zählt bei jeder Rückkehr in die App hoch – z. B. um Berechtigungen neu zu prüfen. */
@Composable
internal fun rememberResumeTick(): Int {
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    return tick
}

/** Großer Eintrag mit Symbol, Titel und einem Satz darunter. */
@Composable
private fun MenuRow(icon: ImageVector, title: String, text: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SH.surface)
            .border(1.dp, SH.line, shape)
            .clickable(onClick = onClick)
            .heightIn(min = 88.dp)
            .padding(16.dp),
    ) {
        Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF1B3674)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = SH.text, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = SH.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text(text, color = SH.muted, fontSize = 14.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = SH.muted)
    }
}

/** Alarme in einem Satz, z. B. „3 von 5 klingeln laut“. */
private fun alarmsSummary(ctx: Context): String {
    val p = ctx.graph.prefs
    if (!p.pushEnabled) return ctx.getString(R.string.alarms_sum_off)
    val loud = AlarmSound.ALL_TYPES.count { p.alarmLevel(it) == 3 }
    return if (loud == 0) ctx.getString(R.string.alarms_sum_none) else ctx.getString(R.string.alarms_sum, loud, AlarmSound.ALL_TYPES.size)
}

@Composable
fun SettingsScreen(onBack: () -> Unit, onAlarms: () -> Unit, onDevice: () -> Unit, onAccount: () -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    SettingsPage(stringResource(R.string.settings), onBack) {
        MenuRow(Icons.Rounded.NotificationsActive, stringResource(R.string.set_alarms), alarmsSummary(ctx), onAlarms)
        MenuRow(
            Icons.Rounded.LocationOn,
            stringResource(R.string.set_device),
            stringResource(if (g.prefs.trackerEnabled) R.string.set_device_on else R.string.set_device_off),
            onDevice,
        )
        MenuRow(Icons.Rounded.Person, stringResource(R.string.set_account), stringResource(R.string.signed_in_as, g.prefs.userName ?: "–"), onAccount)
        Text(
            "Safe Home ${BuildConfig.VERSION_NAME} · " + stringResource(R.string.made_by),
            color = SH.muted,
            fontSize = 12.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            textAlign = TextAlign.Center,
        )
    }
}

// =================================================================== Standort und Gerät
@Composable
fun DeviceSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val scope = rememberCoroutineScope()
    val state by g.repo.state.collectAsState()
    val isAdmin = state.user?.isAdmin ?: g.prefs.isAdmin
    var tracker by remember { mutableStateOf(g.prefs.trackerEnabled) }
    var assign by remember { mutableStateOf(g.prefs.trackerAssign) }
    var live by remember { mutableStateOf(g.prefs.widgetLive) }
    var name by remember { mutableStateOf(g.prefs.deviceName) }
    var saved by remember { mutableStateOf(false) }
    val tick = rememberResumeTick()
    var granted by remember { mutableIntStateOf(0) }

    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted++; LocationTracker.start(ctx) }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        granted++
        if (res.values.any { it }) {
            g.prefs.trackerEnabled = true
            tracker = true
            LocationTracker.start(ctx)
        } else {
            tracker = false
            g.prefs.trackerEnabled = false
        }
    }

    SettingsPage(stringResource(R.string.set_device), onBack) {
        ShCard {
            OptionRow(Icons.Rounded.LocationOn, stringResource(R.string.opt_tracker), stringResource(R.string.opt_tracker_text), tracker) { on ->
                if (on) {
                    if (LocationTracker.hasForeground(ctx)) {
                        tracker = true
                        g.prefs.trackerEnabled = true
                        LocationTracker.start(ctx)
                    } else {
                        locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                    }
                } else {
                    tracker = false
                    g.prefs.trackerEnabled = false
                    LocationTracker.stop(ctx)
                }
            }
            if (tracker && tick + granted >= 0 && !LocationTracker.hasBackground(ctx)) {
                Hint(stringResource(R.string.hint_background_location), stringResource(R.string.grant)) {
                    if (Build.VERSION.SDK_INT >= 29) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            }
            if (tracker && isAdmin) {
                Spacer(Modifier.height(6.dp))
                AssignRow(assign) { on ->
                    assign = on
                    g.prefs.trackerAssign = on
                    g.prefs.trackerAssigned = false
                    if (on) g.repo.assignTrackerToPerson(g.prefs.deviceName)
                }
            }
            if (tracker && !isAdmin) {
                Text(stringResource(R.string.hint_assign_person, g.prefs.deviceName), color = SH.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
        ShCard {
            OptionRow(Icons.Rounded.Refresh, stringResource(R.string.opt_widget_live), stringResource(R.string.opt_widget_live_text), live) { on ->
                live = on
                g.prefs.widgetLive = on
                ConnectionService.sync(ctx)
            }
        }
        ShCard {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40); saved = false },
                label = { Text(stringResource(R.string.device_name)) },
                supportingText = { Text(if (saved) stringResource(R.string.saved) else stringResource(R.string.device_name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (name.trim() != g.prefs.deviceName && name.isNotBlank()) {
                TextButton(onClick = {
                    g.prefs.deviceName = name
                    g.prefs.trackerAssigned = false
                    scope.launch { g.mobileApp.updateRegistration() }
                    saved = true
                }) { Text(stringResource(R.string.save)) }
            }
        }
    }
    LaunchedEffect(Unit) { LocationTracker.sendNow(ctx) }
}

// =================================================================== Konto und Verbindung
@Composable
fun AccountSettingsScreen(onBack: () -> Unit, onLoggedOut: () -> Unit, onRelogin: (String) -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val scope = rememberCoroutineScope()
    val state by g.repo.state.collectAsState()
    val isAdmin = state.user?.isAdmin ?: g.prefs.isAdmin
    var serverDialog by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }

    SettingsPage(stringResource(R.string.set_account), onBack) {
        ShCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Person, null, tint = SH.accent, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.signed_in_as, g.prefs.userName ?: "–"), color = SH.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(stringResource(if (isAdmin) R.string.role_admin else R.string.role_user), color = SH.muted, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(stringResource(R.string.connected_to, g.prefs.baseUrl ?: "–"), color = SH.muted, fontSize = 13.sp)
            TextButton(onClick = { serverDialog = true }) { Text(stringResource(R.string.server_change)) }
        }

        // Safe Home einrichten (nur Admins): die Seite aus Home Assistant, gleich an der passenden Stelle
        if (isAdmin) {
            ShCard {
                Text(stringResource(R.string.admin_settings), color = SH.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.admin_settings_text), color = SH.muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                for ((page, icon, label) in listOf(
                    Triple("house", Icons.Rounded.Home, MainArea.name(ctx, state.selected?.mainArea)),
                    Triple("zones", Icons.Rounded.Lock, stringResource(R.string.zones)),
                    Triple("messages", Icons.Rounded.NotificationsActive, stringResource(R.string.adm_messages)),
                    Triple("people", Icons.Rounded.Person, stringResource(R.string.adm_people)),
                    Triple("overview", Icons.Rounded.Security, stringResource(R.string.adm_overview)),
                )) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { SettingsWebActivity.open(ctx, page) }
                            .heightIn(min = 48.dp),
                    ) {
                        Icon(icon, null, tint = SH.accent, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Text(label, color = SH.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = SH.muted)
                    }
                }
            }
        }

        // Auswahl bei mehreren Anlagen
        if (state.alarms.size > 1) {
            ShCard {
                Text(stringResource(R.string.select_alarm), color = SH.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                state.alarms.forEach { a ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { g.repo.select(a.entityId) },
                    ) {
                        RadioButton(selected = state.selected?.entityId == a.entityId, onClick = { g.repo.select(a.entityId) })
                        Text(a.name, color = SH.text)
                    }
                }
            }
        }

        OutlinedButton(onClick = { confirmLogout = true }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
            Icon(Icons.Rounded.PowerSettingsNew, null, tint = SH.alarm)
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.logout), color = SH.alarm, fontWeight = FontWeight.Bold)
        }
    }

    if (confirmLogout) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmLogout = false },
            title = { Text(stringResource(R.string.logout)) },
            text = { Text(stringResource(R.string.logout_text)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    scope.launch {
                        g.logout()
                        onLoggedOut()
                    }
                }) { Text(stringResource(R.string.logout), color = SH.alarm) }
            },
            dismissButton = { TextButton(onClick = { confirmLogout = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    if (serverDialog) {
        ServerDialog(onDismiss = { serverDialog = false }, onNeedsLogin = { base ->
            serverDialog = false
            onRelogin(base)
        })
    }
}

@Composable
internal fun Hint(text: String, button: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
    ) {
        Icon(Icons.Rounded.Warning, null, tint = SH.pending, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, color = SH.text, fontSize = 13.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onClick) { Text(button) }
    }
}

/** Name eines Wecktons – null, wenn es ihn nicht mehr gibt. */
internal fun toneTitle(ctx: Context, uri: String?): String? = uri?.let {
    try {
        android.media.RingtoneManager.getRingtone(ctx, Uri.parse(it))?.getTitle(ctx)
    } catch (_: Exception) {
        null
    }
}
