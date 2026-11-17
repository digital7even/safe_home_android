package de.digital7even.safehome.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.digital7even.safehome.R
import de.digital7even.safehome.data.HaAuth
import de.digital7even.safehome.data.HaException
import de.digital7even.safehome.graph
import de.digital7even.safehome.location.LocationTracker
import de.digital7even.safehome.service.ConnectionService
import kotlinx.coroutines.launch

@Composable
private fun EntryFrame(onBack: (() -> Unit)? = null, content: @Composable () -> Unit) {
    ShBackground {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth().height(48.dp)) {
                if (onBack != null) {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.back), tint = SH.muted) }
                }
            }
            Image(painterResource(R.drawable.logo_white), contentDescription = null, modifier = Modifier.size(88.dp))
            Spacer(Modifier.height(14.dp))
            Text("Safe Home", color = SH.text, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            Text(stringResource(R.string.tagline), color = SH.muted, fontSize = 15.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(28.dp))
            content()
            Spacer(Modifier.height(32.dp))
        }
    }
}

@Composable
fun PrimaryButton(text: String, busy: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth().height(54.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = SH.accent, contentColor = androidx.compose.ui.graphics.Color.White),
    ) {
        if (busy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp, color = androidx.compose.ui.graphics.Color.White)
        else Text(text, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

// ------------------------------------------------------------------ Startbildschirm: Adresse
@Composable
fun SetupScreen(initialUrl: String, onNext: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(initialUrl) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val go: () -> Unit = {
        busy = true
        error = null
        scope.launch {
            try {
                onNext(ctx.graph.auth.discover(url))
            } catch (e: HaException) {
                error = when (e.code) {
                    "empty" -> ctx.getString(R.string.err_url_empty)
                    "no_password_login" -> ctx.getString(R.string.err_no_password_login)
                    else -> ctx.getString(R.string.err_unreachable)
                }
            } catch (e: Exception) {
                error = ctx.getString(R.string.err_unreachable)
            }
            busy = false
        }
    }
    EntryFrame {
        ShCard {
            Text(stringResource(R.string.setup_title), color = SH.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.setup_text), color = SH.muted, fontSize = 14.sp)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = url,
                onValueChange = { url = it; error = null },
                label = { Text(stringResource(R.string.setup_url)) },
                placeholder = { Text("http://homeassistant.local:8123") },
                leadingIcon = { Icon(Icons.Rounded.Dns, null) },
                singleLine = true,
                isError = error != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onGo = { go() }),
                modifier = Modifier.fillMaxWidth(),
            )
            if (error != null) Text(error!!, color = SH.alarm, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Spacer(Modifier.height(16.dp))
            PrimaryButton(stringResource(R.string.next), busy = busy, enabled = url.isNotBlank(), onClick = go)
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.setup_hint), color = SH.muted, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

// ------------------------------------------------------------------ Login (mit Zwei-Faktor)
@Composable
fun LoginScreen(base: String, onBack: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<HaAuth.Step?>(null) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val values = remember { mutableStateMapOf<String, String>() }
    var showPw by remember { mutableStateOf(false) }

    suspend fun begin() {
        busy = true
        error = null
        values.clear()
        try {
            step = g.auth.startLogin(base)
        } catch (e: Exception) {
            error = ctx.getString(R.string.err_unreachable)
        }
        busy = false
    }
    LaunchedEffect(base) { begin() }

    fun errorText(key: String): String = when (key) {
        "invalid_auth" -> ctx.getString(R.string.err_invalid_auth)
        "invalid_code" -> ctx.getString(R.string.err_invalid_code)
        "invalid_login" -> ctx.getString(R.string.err_invalid_auth)
        "login_expired" -> ctx.getString(R.string.err_login_expired)
        "too_many_retry" -> ctx.getString(R.string.err_too_many)
        else -> key
    }

    val submit: () -> Unit = submit@{
        val s = step ?: return@submit
        busy = true
        error = null
        scope.launch {
            try {
                val next = g.auth.submit(base, s.flowId, values.toMap())
                when {
                    next.code != null -> {
                        g.auth.finishLogin(base, next.code)
                        onDone()
                        return@launch
                    }
                    next.type == "abort" -> {
                        error = errorText(next.abortReason ?: "login_expired")
                        begin()
                    }
                    else -> {
                        if (next.stepId != s.stepId) values.clear()
                        step = next
                        next.errors.values.firstOrNull()?.let { error = errorText(it) }
                    }
                }
            } catch (e: Exception) {
                error = e.message ?: ctx.getString(R.string.err_unreachable)
            }
            busy = false
        }
    }

    EntryFrame(onBack = onBack) {
        ShCard {
            val s = step
            val mfa = s?.stepId == "mfa"
            Text(stringResource(if (mfa) R.string.login_mfa_title else R.string.login_title), color = SH.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                if (mfa) stringResource(R.string.login_mfa_text, s?.mfaName ?: "") else stringResource(R.string.login_text, base.substringAfter("://")),
                color = SH.muted,
                fontSize = 14.sp,
            )
            Spacer(Modifier.height(16.dp))
            if (s == null) {
                if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
            } else {
                s.fields.forEach { f ->
                    if (f.options.isNotEmpty()) {
                        // Auswahl, z. B. welches Zwei-Faktor-Verfahren
                        f.options.forEach { (key, label) ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                RadioButton(selected = values[f.name] == key, onClick = { values[f.name] = key })
                                Text(label, color = SH.text)
                            }
                        }
                        if (values[f.name] == null) values[f.name] = f.options.first().first
                    } else {
                        val isPw = f.name == "password"
                        val isCode = f.name == "code"
                        OutlinedTextField(
                            value = values[f.name] ?: "",
                            onValueChange = { values[f.name] = it; error = null },
                            label = {
                                Text(
                                    when (f.name) {
                                        "username" -> stringResource(R.string.login_user)
                                        "password" -> stringResource(R.string.login_password)
                                        "code" -> stringResource(R.string.login_code)
                                        else -> f.name
                                    },
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (isPw && !showPw) PasswordVisualTransformation() else VisualTransformation.None,
                            trailingIcon = if (isPw) {
                                {
                                    IconButton(onClick = { showPw = !showPw }) {
                                        Icon(if (showPw) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility, null)
                                    }
                                }
                            } else null,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = when {
                                    isPw -> KeyboardType.Password
                                    isCode -> KeyboardType.NumberPassword
                                    else -> KeyboardType.Text
                                },
                                imeAction = ImeAction.Next,
                                autoCorrectEnabled = false,
                            ),
                            modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                        )
                    }
                }
            }
            if (error != null) Text(error!!, color = SH.alarm, fontSize = 13.sp, modifier = Modifier.padding(bottom = 8.dp))
            Spacer(Modifier.height(6.dp))
            PrimaryButton(stringResource(R.string.login_button), busy = busy, enabled = s != null, onClick = submit)
        }
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.login_hint), color = SH.muted, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

// ------------------------------------------------------------------ Erste Einrichtung: Gerät, Standort, Benachrichtigungen
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(g.prefs.deviceName) }
    var tracker by remember { mutableStateOf(false) }
    var assign by remember { mutableStateOf(false) }
    val repoState by g.repo.state.collectAsState()
    val admin = repoState.user?.isAdmin ?: g.prefs.isAdmin
    var push by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var askBackground by remember { mutableStateOf(false) }

    fun finish() {
        busy = true
        scope.launch {
            g.prefs.deviceName = name
            g.prefs.trackerEnabled = tracker && LocationTracker.hasForeground(ctx)
            g.prefs.trackerAssign = tracker && assign && admin
            g.prefs.trackerAssigned = false
            g.prefs.pushEnabled = push
            g.prefs.onboarded = true
            try {
                g.mobileApp.ensureRegistered()
            } catch (_: Exception) {
                // wird beim nächsten Start erneut versucht
            }
            if (g.prefs.pushEnabled) ConnectionService.start(ctx)
            if (g.prefs.trackerEnabled) LocationTracker.start(ctx)
            busy = false
            onDone()
        }
    }

    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { finish() }
    val locLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it } && Build.VERSION.SDK_INT >= 29) askBackground = true else finish()
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (tracker) locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) else finish()
    }

    fun start() {
        when {
            push && Build.VERSION.SDK_INT >= 33 -> notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            tracker -> locLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            else -> finish()
        }
    }

    EntryFrame {
        ShCard {
            Text(stringResource(R.string.onb_title, g.prefs.userName ?: ""), color = SH.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.onb_text), color = SH.muted, fontSize = 14.sp)
            Spacer(Modifier.height(16.dp))
            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(40) },
                label = { Text(stringResource(R.string.device_name)) },
                supportingText = { Text(stringResource(R.string.device_name_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            OptionRow(Icons.Rounded.LocationOn, stringResource(R.string.opt_tracker), stringResource(R.string.opt_tracker_text), tracker) { tracker = it }
            // Zuordnung zur eigenen Person nur auf ausdrücklichen Wunsch (geht nur als Admin)
            if (tracker && admin) {
                Spacer(Modifier.height(8.dp))
                AssignRow(assign) { assign = it }
            }
            Spacer(Modifier.height(12.dp))
            OptionRow(Icons.Rounded.NotificationsActive, stringResource(R.string.opt_push), stringResource(R.string.opt_push_text), push) { push = it }
            Spacer(Modifier.height(18.dp))
            PrimaryButton(stringResource(R.string.onb_go), busy = busy, enabled = name.isNotBlank(), onClick = { start() })
        }
    }

    if (askBackground) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {},
            title = { Text(stringResource(R.string.bg_title)) },
            text = { Text(stringResource(R.string.bg_text)) },
            confirmButton = {
                TextButton(onClick = {
                    askBackground = false
                    if (Build.VERSION.SDK_INT >= 29) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else finish()
                }) { Text(stringResource(R.string.bg_ok)) }
            },
            dismissButton = { TextButton(onClick = { askBackground = false; finish() }) { Text(stringResource(R.string.later)) } },
        )
    }
}

/** Kästchen: Device Tracker der eigenen Person zuordnen. */
@Composable
fun AssignRow(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 26.dp)
            .clickable { onChange(!checked) },
    ) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = onChange)
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.opt_assign), color = SH.text, fontSize = 14.sp)
            Text(stringResource(R.string.opt_assign_text), color = SH.muted, fontSize = 12.sp)
        }
    }
}

@Composable
fun OptionRow(icon: ImageVector, title: String, text: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        Icon(icon, null, tint = if (checked) SH.accent else SH.muted, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = SH.text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (text.isNotEmpty()) Text(text, color = SH.muted, fontSize = 13.sp)
        }
        Spacer(Modifier.width(4.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
