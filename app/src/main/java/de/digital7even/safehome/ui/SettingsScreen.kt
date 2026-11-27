package de.digital7even.safehome.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import de.digital7even.safehome.BuildConfig
import de.digital7even.safehome.R
import de.digital7even.safehome.graph
import de.digital7even.safehome.location.LocationTracker
import de.digital7even.safehome.service.ConnectionService
import de.digital7even.safehome.service.Notifications
import kotlinx.coroutines.launch

@SuppressLint("BatteryLife")
@Composable
fun SettingsScreen(onBack: () -> Unit, onLoggedOut: () -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val scope = rememberCoroutineScope()
    val state by g.repo.state.collectAsState()
    var tracker by remember { mutableStateOf(g.prefs.trackerEnabled) }
    var assign by remember { mutableStateOf(g.prefs.trackerAssign) }
    var push by remember { mutableStateOf(g.prefs.pushEnabled) }
    var name by remember { mutableStateOf(g.prefs.deviceName) }
    var saved by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    // nach Rückkehr aus den Systemeinstellungen Berechtigungen neu prüfen
    var refresh by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) refresh++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++; LocationTracker.start(ctx) }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        refresh++
        if (res.values.any { it }) {
            g.prefs.trackerEnabled = true
            tracker = true
            LocationTracker.start(ctx)
        } else {
            tracker = false
            g.prefs.trackerEnabled = false
        }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    val isAdmin = state.user?.isAdmin ?: g.prefs.isAdmin

    ShBackground {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back), tint = SH.text) }
                Text(stringResource(R.string.settings), color = SH.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }

            // ------------------------------------------------------------ Konto
            ShCard(title = stringResource(R.string.account)) {
                InfoRow(Icons.Rounded.Person, g.prefs.userName ?: "–", if (isAdmin) stringResource(R.string.role_admin) else stringResource(R.string.role_user))
                Spacer(Modifier.height(6.dp))
                Text(g.prefs.baseUrl ?: "", color = SH.muted, fontSize = 13.sp)
            }

            // ------------------------------------------------------------ Safe-Home-Einstellungen (nur Admins)
            if (isAdmin) {
                ShCard(title = stringResource(R.string.admin_settings)) {
                    Text(stringResource(R.string.admin_settings_text), color = SH.muted, fontSize = 13.sp)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { ctx.startActivity(Intent(ctx, SettingsWebActivity::class.java)) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SH.accent, contentColor = Color.White),
                    ) {
                        Icon(Icons.Rounded.Tune, null)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.admin_settings_open), fontWeight = FontWeight.Bold)
                    }
                }
            }

            // ------------------------------------------------------------ Auswahl bei mehreren Anlagen
            if (state.alarms.size > 1) {
                ShCard(title = stringResource(R.string.select_alarm)) {
                    state.alarms.forEach { a ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { g.repo.select(a.entityId) },
                        ) {
                            RadioButton(selected = state.selected?.entityId == a.entityId, onClick = { g.repo.select(a.entityId) })
                            Icon(Icons.Rounded.Security, null, tint = SH.muted, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(a.name, color = SH.text)
                        }
                    }
                }
            }

            // ------------------------------------------------------------ Gerät & Standort
            ShCard(title = stringResource(R.string.device)) {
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
                Spacer(Modifier.height(10.dp))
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
                val permTick = refresh
                if (tracker && permTick >= 0 && !LocationTracker.hasBackground(ctx)) {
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

            // ------------------------------------------------------------ Widgets live (abschaltbar)
            ShCard(title = stringResource(R.string.widgets)) {
                var live by remember { mutableStateOf(g.prefs.widgetLive) }
                OptionRow(Icons.Rounded.Refresh, stringResource(R.string.opt_widget_live), stringResource(R.string.opt_widget_live_text), live) { on ->
                    live = on
                    g.prefs.widgetLive = on
                    ConnectionService.sync(ctx)
                }
            }

            // ------------------------------------------------------------ Alarm-Benachrichtigungen (Variante A, abschaltbar)
            ShCard(title = stringResource(R.string.notifications)) {
                OptionRow(Icons.Rounded.NotificationsActive, stringResource(R.string.opt_push), stringResource(R.string.opt_push_text), push) { on ->
                    push = on
                    g.prefs.pushEnabled = on
                    if (on) {
                        if (Build.VERSION.SDK_INT >= 33 && !Notifications.canPost(ctx)) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        ConnectionService.sync(ctx)
                    } else {
                        // Läuft weiter, falls die Widgets live gehalten werden – dann nur ohne Push
                        ConnectionService.sync(ctx)
                        Notifications.cancelAlarm(ctx)
                    }
                }
                if (push) {
                    val notifTick = refresh
                    if (notifTick >= 0 && !Notifications.canPost(ctx)) {
                        Hint(stringResource(R.string.hint_notifications), stringResource(R.string.grant)) {
                            ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }
                    }
                    val pm = ctx.getSystemService(PowerManager::class.java)
                    if (!pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                        Hint(stringResource(R.string.hint_battery), stringResource(R.string.grant)) {
                            try {
                                ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                            } catch (_: Exception) {
                                ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                    }
                    if (Build.VERSION.SDK_INT >= 34) {
                        val nm = ctx.getSystemService(NotificationManager::class.java)
                        if (!nm.canUseFullScreenIntent()) {
                            Hint(stringResource(R.string.hint_fullscreen), stringResource(R.string.grant)) {
                                ctx.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}")))
                            }
                        }
                    }
                    Text(stringResource(R.string.hint_push_safe_home, g.prefs.deviceName), color = SH.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
                } else {
                    Text(stringResource(R.string.push_off_text), color = SH.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }

            // ------------------------------------------------------------ Warnton im Vollbild (auch im Stumm-Modus)
            ShCard(title = stringResource(R.string.loud_title)) {
                var loud by remember { mutableStateOf(g.prefs.loudEnabled) }
                var types by remember { mutableStateOf(g.prefs.loudTypes) }
                var override by remember { mutableStateOf(g.prefs.loudOverrideSilent) }
                var vibrate by remember { mutableStateOf(g.prefs.loudVibrate) }
                val playing by de.digital7even.safehome.service.AlarmSound.playing.collectAsState()
                OptionRow(Icons.Rounded.Warning, stringResource(R.string.loud_enable), stringResource(R.string.loud_enable_text), loud) { on ->
                    loud = on
                    g.prefs.loudEnabled = on
                }
                if (loud) {
                    if (!push) Text(stringResource(R.string.loud_needs_push), color = SH.pending, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                    Text(stringResource(R.string.loud_types), color = SH.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                    val labels = mapOf(
                        de.digital7even.safehome.service.AlarmSound.T_ALARM to R.string.loud_t_alarm,
                        de.digital7even.safehome.service.AlarmSound.T_ZONE to R.string.loud_t_zone,
                        de.digital7even.safehome.service.AlarmSound.T_PENDING to R.string.loud_t_pending,
                        de.digital7even.safehome.service.AlarmSound.T_HOUSEHOLD to R.string.loud_t_household,
                        de.digital7even.safehome.service.AlarmSound.T_CRITICAL to R.string.loud_t_critical,
                    )
                    for (t in de.digital7even.safehome.service.AlarmSound.ALL_TYPES) {
                        val on = t in types
                        Row(
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                types = if (on) types - t else types + t
                                g.prefs.loudTypes = types
                            },
                        ) {
                            androidx.compose.material3.Checkbox(checked = on, onCheckedChange = {
                                types = if (on) types - t else types + t
                                g.prefs.loudTypes = types
                            })
                            Text(stringResource(labels.getValue(t)), color = SH.text, fontSize = 14.sp)
                        }
                    }
                    // Teilbereiche: immer oder nur in den gewählten Modi – und einzelne Teilbereiche abwählbar
                    if (de.digital7even.safehome.service.AlarmSound.T_ZONE in types) {
                        var zoneMode by remember { mutableStateOf(g.prefs.loudZoneMode) }
                        var zonesOff by remember { mutableStateOf(g.prefs.loudZonesOff) }
                        Text(stringResource(R.string.loud_zone_title), color = SH.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                        for ((k, label) in listOf("always" to R.string.loud_zone_always, "modes" to R.string.loud_zone_modes)) {
                            Row(
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable { zoneMode = k; g.prefs.loudZoneMode = k },
                            ) {
                                androidx.compose.material3.RadioButton(selected = zoneMode == k, onClick = { zoneMode = k; g.prefs.loudZoneMode = k })
                                Text(stringResource(label), color = SH.text, fontSize = 14.sp)
                            }
                        }
                        val zones = state.selected?.zones.orEmpty()
                        if (zones.isNotEmpty()) {
                            Text(stringResource(R.string.loud_zone_which), color = SH.muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                            for (z in zones) {
                                val on = z.id !in zonesOff
                                Row(
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        zonesOff = if (on) zonesOff + z.id else zonesOff - z.id
                                        g.prefs.loudZonesOff = zonesOff
                                    },
                                ) {
                                    androidx.compose.material3.Checkbox(checked = on, onCheckedChange = {
                                        zonesOff = if (on) zonesOff + z.id else zonesOff - z.id
                                        g.prefs.loudZonesOff = zonesOff
                                    })
                                    Text(z.name, color = SH.text, fontSize = 14.sp)
                                }
                            }
                        }
                    }

                    // Nur in bestimmten Modi (untereinander, damit die Namen nicht abgeschnitten werden)
                    var modes by remember { mutableStateOf(g.prefs.loudModes) }
                    Text(stringResource(R.string.loud_modes), color = SH.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                    for ((m, label) in listOf("disarmed" to R.string.mode_home, "away" to R.string.mode_away, "night" to R.string.mode_night)) {
                        val on = m in modes
                        Row(
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                modes = if (on) modes - m else modes + m
                                g.prefs.loudModes = modes
                            },
                        ) {
                            androidx.compose.material3.Checkbox(checked = on, onCheckedChange = {
                                modes = if (on) modes - m else modes + m
                                g.prefs.loudModes = modes
                            })
                            Text(stringResource(label), color = SH.text, fontSize = 14.sp)
                        }
                    }
                    Text(stringResource(R.string.loud_modes_hint), color = SH.muted, fontSize = 11.sp)

                    // Zeitraum
                    var time by remember { mutableStateOf(g.prefs.loudTime) }
                    var from by remember { mutableStateOf(g.prefs.loudFrom) }
                    var to by remember { mutableStateOf(g.prefs.loudTo) }
                    Text(stringResource(R.string.loud_time), color = SH.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                    val win = state.selected?.sirenWindow
                    for ((k, label) in listOf("always" to R.string.loud_time_always, "custom" to R.string.loud_time_custom, "siren" to R.string.loud_time_siren)) {
                        Row(
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable {
                                time = k
                                g.prefs.loudTime = k
                            },
                        ) {
                            androidx.compose.material3.RadioButton(selected = time == k, onClick = {
                                time = k
                                g.prefs.loudTime = k
                            })
                            Column {
                                Text(stringResource(label), color = SH.text, fontSize = 14.sp)
                                if (k == "siren") {
                                    Text(
                                        when {
                                            win == null -> stringResource(R.string.loud_time_siren_unknown)
                                            !win.first -> stringResource(R.string.loud_time_siren_off)
                                            else -> stringResource(R.string.loud_time_siren_now, win.second, win.third)
                                        },
                                        color = SH.muted,
                                        fontSize = 11.sp,
                                    )
                                }
                            }
                        }
                    }
                    if (time == "custom") {
                        fun pick(cur: String, set: (String) -> Unit) {
                            val (h, m) = cur.split(":").map { it.toIntOrNull() ?: 0 }
                            android.app.TimePickerDialog(ctx, { _, hh, mm -> set("%02d:%02d".format(hh, mm)) }, h, m, true).show()
                        }
                        Row(Modifier.fillMaxWidth().padding(start = 12.dp, top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { pick(from) { from = it; g.prefs.loudFrom = it } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                Text(stringResource(R.string.loud_from, from), color = SH.text)
                            }
                            OutlinedButton(onClick = { pick(to) { to = it; g.prefs.loudTo = it } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                Text(stringResource(R.string.loud_to, to), color = SH.text)
                            }
                        }
                    }
                    Text(stringResource(R.string.loud_outside_hint), color = SH.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))

                    Spacer(Modifier.height(8.dp))
                    OptionRow(Icons.Rounded.NotificationsActive, stringResource(R.string.loud_override), stringResource(R.string.loud_override_text), override) { on ->
                        override = on
                        g.prefs.loudOverrideSilent = on
                    }
                    val dndTick = refresh
                    if (override && dndTick >= 0 && !de.digital7even.safehome.service.AlarmSound.hasDndAccess(ctx)) {
                        Hint(stringResource(R.string.hint_dnd), stringResource(R.string.grant)) {
                            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        }
                    }
                    // Eigener Warnton: Auswahl aus den Wecktönen des Telefons
                    var sound by remember { mutableStateOf(g.prefs.loudSound) }
                    val soundTitle = remember(sound) {
                        if (sound == null) null
                        else try {
                            android.media.RingtoneManager.getRingtone(ctx, Uri.parse(sound))?.getTitle(ctx)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    val pickTone = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
                        if (res.resultCode != android.app.Activity.RESULT_OK) return@rememberLauncherForActivityResult
                        @Suppress("DEPRECATION")
                        val picked: Uri? = res.data?.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
                        // „Standard“ gewählt (oder nichts) -> Standard-Weckton des Telefons
                        val v = picked?.takeIf { it != Settings.System.DEFAULT_ALARM_ALERT_URI }?.toString()
                        sound = v
                        g.prefs.loudSound = v
                    }
                    Text(stringResource(R.string.loud_sound), color = SH.muted, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                    OutlinedButton(
                        onClick = {
                            val i = Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALARM)
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, ctx.getString(R.string.loud_sound))
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
                                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                .putExtra(
                                    android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI,
                                    sound?.let { Uri.parse(it) } ?: Settings.System.DEFAULT_ALARM_ALERT_URI,
                                )
                            try {
                                pickTone.launch(i)
                            } catch (_: Exception) {
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            soundTitle ?: stringResource(R.string.loud_sound_default),
                            color = SH.text,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        )
                    }
                    Text(stringResource(R.string.loud_sound_hint), color = SH.muted, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))

                    Spacer(Modifier.height(8.dp))
                    OptionRow(Icons.Rounded.Security, stringResource(R.string.loud_vibrate), "", vibrate) { on ->
                        vibrate = on
                        g.prefs.loudVibrate = on
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            if (playing) de.digital7even.safehome.service.AlarmSound.stop(ctx)
                            else de.digital7even.safehome.service.AlarmSound.start(ctx, test = true)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(stringResource(if (playing) R.string.loud_stop else R.string.loud_test), color = SH.text)
                    }
                }
            }

            // ------------------------------------------------------------ Abmelden
            OutlinedButton(onClick = { confirmLogout = true }, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)) {
                Icon(Icons.Rounded.PowerSettingsNew, null, tint = SH.alarm)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.logout), color = SH.alarm, fontWeight = FontWeight.Bold)
            }
            Text(
                "Safe Home ${BuildConfig.VERSION_NAME} · " + stringResource(R.string.made_by),
                color = SH.muted,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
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

    LaunchedEffect(Unit) { LocationTracker.sendNow(ctx) }
}

@Composable
private fun InfoRow(icon: ImageVector, title: String, sub: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = SH.accent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, color = SH.text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Text(sub, color = SH.muted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Hint(text: String, button: String, onClick: () -> Unit) {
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
