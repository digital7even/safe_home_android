package de.digital7even.safehome.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.digital7even.safehome.R
import de.digital7even.safehome.graph
import de.digital7even.safehome.service.AlarmSound
import de.digital7even.safehome.service.ConnectionService
import de.digital7even.safehome.service.Notifications

/** Alarme auf diesem Handy: je Ereignis Aus, Nachricht, Vollbild oder Vollbild mit Ton. Seltenes unter „Feinheiten“. */
@SuppressLint("BatteryLife")
@Composable
fun AlarmSettingsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val state by g.repo.state.collectAsState()
    var push by remember { mutableStateOf(g.prefs.pushEnabled) }
    var fine by remember { mutableStateOf(false) }
    val levels = remember { mutableStateMapOf<String, Int>().apply { AlarmSound.ALL_TYPES.forEach { put(it, g.prefs.alarmLevel(it)) } } }
    val resumeTick = rememberResumeTick()
    var granted by remember { mutableIntStateOf(0) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted++ }

    fun enable(on: Boolean) {
        push = on
        g.prefs.pushEnabled = on
        // Läuft beim Ausschalten weiter, falls die Widgets live gehalten werden – dann nur ohne Meldungen
        ConnectionService.sync(ctx)
        if (!on) Notifications.cancelAlarm(ctx)
        else if (Build.VERSION.SDK_INT >= 33 && !Notifications.canPost(ctx)) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    SettingsPage(stringResource(R.string.set_alarms), onBack) {
        if (!push) {
            ShCard(tint = SH.pending) {
                Text(stringResource(R.string.alarms_off_title), color = SH.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.alarms_off_text), color = SH.muted, fontSize = 14.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp))
                OutlinedButton(onClick = { enable(true) }, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
                    Text(stringResource(R.string.alarms_turn_on), color = SH.text, fontWeight = FontWeight.Bold)
                }
            }
            return@SettingsPage
        }

        // Kommt ein Alarm wirklich an? Fehlende Freigaben – sonst ein grüner Haken
        val fullUsed = levels.values.any { it >= 2 }
        val missing = remember(resumeTick, granted, fullUsed) { missingPermissions(ctx, fullUsed) }
        if (missing.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0C3A35)).padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Icon(ShIcons.check, null, tint = Color(0xFFB9F5DD), modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.alarms_ready), color = Color(0xFFB9F5DD), fontSize = 15.sp)
            }
        } else {
            ShCard(tint = SH.pending) {
                Text(stringResource(R.string.alarms_missing), color = SH.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                missing.forEach { (text, intents) ->
                    Hint(stringResource(text), stringResource(R.string.grant)) {
                        for (i in intents) {
                            try {
                                ctx.startActivity(i)
                                break
                            } catch (_: Exception) {
                            }
                        }
                    }
                }
            }
        }

        val names = mapOf(
            AlarmSound.T_ALARM to MainArea.breakIn(ctx, state.selected?.mainArea),
            AlarmSound.T_ZONE to stringResource(R.string.ev_zone),
            AlarmSound.T_PENDING to stringResource(R.string.ev_pending),
            AlarmSound.T_HOUSEHOLD to stringResource(R.string.ev_household),
            AlarmSound.T_CRITICAL to stringResource(R.string.ev_critical),
        )
        for (t in AlarmSound.ALL_TYPES) {
            val level = levels[t] ?: 1
            ShCard {
                Text(names.getValue(t), color = SH.text, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 10.dp))
                LevelPicker(level) { v ->
                    levels[t] = v
                    g.prefs.setAlarmLevel(t, v)
                }
                if (level == 0 && (t == AlarmSound.T_ALARM || t == AlarmSound.T_ZONE)) {
                    Text(stringResource(R.string.ev_off_warning), color = SH.pending, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
                if (t == AlarmSound.T_CRITICAL) {
                    Text(stringResource(R.string.ev_critical_hint), color = SH.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        Text(stringResource(R.string.alarms_legend), color = SH.muted, fontSize = 14.sp)

        ShCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { fine = !fine }.heightIn(min = 48.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.fine), color = SH.text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.fine_text), color = SH.muted, fontSize = 14.sp)
                }
                Text(stringResource(if (fine) R.string.fine_done else R.string.fine_change), color = Color(0xFF9DC0FF), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
            if (fine) FineSettings(resumeTick) { enable(false) }
        }
    }
}

/** Fehlende Freigaben: Text und die Einstellungsseiten, die sie erteilen (die erste passende wird geöffnet). */
@SuppressLint("BatteryLife")
private fun missingPermissions(ctx: Context, fullScreen: Boolean): List<Pair<Int, List<Intent>>> = buildList {
    val pkg = Uri.parse("package:${ctx.packageName}")
    if (!Notifications.canPost(ctx)) {
        add(R.string.hint_notifications to listOf(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)))
    }
    if (!ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName)) {
        add(R.string.hint_battery to listOf(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg), Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)))
    }
    if (fullScreen && Build.VERSION.SDK_INT >= 34 && !ctx.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()) {
        add(R.string.hint_fullscreen to listOf(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg)))
    }
}

/** Aus · Nachricht · Vollbild · Mit Ton */
@Composable
private fun LevelPicker(level: Int, onPick: (Int) -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0A1C47)).padding(4.dp).selectableGroup(),
    ) {
        listOf(R.string.lv_off, R.string.lv_message, R.string.lv_full, R.string.lv_loud).forEachIndexed { i, label ->
            val on = i == level
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (on) SH.accent else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton) { onPick(i) },
            ) {
                Text(stringResource(label), color = if (on) Color.White else Color(0xFFC3D2F5), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 1)
            }
        }
    }
}

@Composable
private fun PickChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(if (on) SH.accent else Color(0xFF1B3674))
            .toggleable(value = on, role = Role.Checkbox) { onClick() }
            .padding(horizontal = 14.dp),
    ) {
        Text(label, color = if (on) Color.White else Color(0xFFB7C7EE), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipGroup(title: String, content: @Composable () -> Unit) {
    Text(title, color = SH.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** Wann der Warnton laut wird, welcher Ton, Vibration, Verbindung. */
@Composable
private fun FineSettings(tick: Int, onDisable: () -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val state by g.repo.state.collectAsState()
    val playing by AlarmSound.playing.collectAsState()
    var modes by remember { mutableStateOf(g.prefs.loudModes) }
    var time by remember { mutableStateOf(g.prefs.loudTime) }
    var from by remember { mutableStateOf(g.prefs.loudFrom) }
    var to by remember { mutableStateOf(g.prefs.loudTo) }
    var zonesOff by remember { mutableStateOf(g.prefs.loudZonesOff) }
    var zoneMode by remember { mutableStateOf(g.prefs.loudZoneMode) }
    var override by remember { mutableStateOf(g.prefs.loudOverrideSilent) }
    var vibrate by remember { mutableStateOf(g.prefs.loudVibrate) }
    var sound by remember { mutableStateOf(g.prefs.loudSound) }

    ChipGroup(MainArea.toneModes(ctx, state.selected?.mainArea)) {
        for ((m, label) in listOf("disarmed" to R.string.mode_home, "away" to R.string.mode_away, "night" to R.string.mode_night)) {
            PickChip(stringResource(label), m in modes) {
                modes = if (m in modes) modes - m else modes + m
                g.prefs.loudModes = modes
            }
        }
    }
    val zones = state.selected?.zones.orEmpty()
    if (zones.isNotEmpty()) {
        ChipGroup(stringResource(R.string.fine_zones)) {
            zones.forEach { z ->
                PickChip(z.name, z.id !in zonesOff) {
                    zonesOff = if (z.id in zonesOff) zonesOff - z.id else zonesOff + z.id
                    g.prefs.loudZonesOff = zonesOff
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        OptionRow(Icons.Rounded.Security, stringResource(R.string.fine_zone_modes), stringResource(R.string.fine_zone_modes_text), zoneMode == "modes") { on ->
            zoneMode = if (on) "modes" else "always"
            g.prefs.loudZoneMode = zoneMode
        }
    }
    val win = state.selected?.sirenWindow
    ChipGroup(stringResource(R.string.loud_time)) {
        for ((k, label) in listOf("always" to R.string.loud_time_always, "custom" to R.string.loud_time_custom, "siren" to R.string.fine_like_siren)) {
            PickChip(stringResource(label), time == k) {
                time = k
                g.prefs.loudTime = k
            }
        }
    }
    if (time == "siren") {
        Text(
            when {
                win == null -> stringResource(R.string.loud_time_siren_unknown)
                !win.first -> stringResource(R.string.loud_time_siren_off)
                else -> stringResource(R.string.loud_time_siren_now, win.second, win.third)
            },
            color = SH.muted,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    if (time == "custom") {
        fun pick(cur: String, set: (String) -> Unit) {
            val (h, m) = cur.split(":").map { it.toIntOrNull() ?: 0 }
            android.app.TimePickerDialog(ctx, { _, hh, mm -> set("%02d:%02d".format(hh, mm)) }, h, m, true).show()
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { pick(from) { from = it; g.prefs.loudFrom = it } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(R.string.loud_from, from), color = SH.text)
            }
            OutlinedButton(onClick = { pick(to) { to = it; g.prefs.loudTo = it } }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                Text(stringResource(R.string.loud_to, to), color = SH.text)
            }
        }
    }
    Text(stringResource(R.string.fine_outside), color = SH.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp, bottom = 14.dp))

    OptionRow(Icons.Rounded.Warning, stringResource(R.string.loud_override), stringResource(R.string.loud_override_text), override) { on ->
        override = on
        g.prefs.loudOverrideSilent = on
    }
    if (override && tick >= 0 && !AlarmSound.hasDndAccess(ctx)) {
        Hint(stringResource(R.string.hint_dnd), stringResource(R.string.grant)) {
            ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
        }
    }
    Spacer(Modifier.height(10.dp))
    OptionRow(Icons.Rounded.NotificationsActive, stringResource(R.string.loud_vibrate), "", vibrate) { on ->
        vibrate = on
        g.prefs.loudVibrate = on
    }

    // Warnton aus den Wecktönen des Telefons
    val pickTone = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode != android.app.Activity.RESULT_OK) return@rememberLauncherForActivityResult
        @Suppress("DEPRECATION")
        val picked: Uri? = res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        // „Standard“ gewählt (oder nichts) -> Standard-Weckton des Telefons
        val v = picked?.takeIf { it != Settings.System.DEFAULT_ALARM_ALERT_URI }?.toString()
        sound = v
        g.prefs.loudSound = v
    }
    val title = remember(sound) { toneTitle(ctx, sound) }
    Text(stringResource(R.string.loud_sound), color = SH.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 8.dp))
    OutlinedButton(
        onClick = {
            val i = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALARM)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, ctx.getString(R.string.loud_sound))
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_DEFAULT_URI, Settings.System.DEFAULT_ALARM_ALERT_URI)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, sound?.let { Uri.parse(it) } ?: Settings.System.DEFAULT_ALARM_ALERT_URI)
            try {
                pickTone.launch(i)
            } catch (_: Exception) {
            }
        },
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(title ?: stringResource(R.string.loud_sound_default), color = SH.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(
        onClick = { if (playing) AlarmSound.stop(ctx) else AlarmSound.start(ctx, test = true) },
        modifier = Modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(12.dp),
    ) {
        Text(stringResource(if (playing) R.string.loud_stop else R.string.loud_test), color = SH.text)
    }

    Spacer(Modifier.height(18.dp))
    OptionRow(Icons.Rounded.NotificationsActive, stringResource(R.string.fine_receive), stringResource(R.string.fine_receive_text), true) { on -> if (!on) onDisable() }
    Text(stringResource(R.string.hint_push_safe_home, g.prefs.deviceName), color = SH.muted, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp))
}
