package de.digital7even.safehome.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.digital7even.safehome.R
import de.digital7even.safehome.data.HaAuth
import de.digital7even.safehome.data.HaException
import de.digital7even.safehome.graph
import de.digital7even.safehome.widget.SafeHomeWidgets
import kotlinx.coroutines.launch

/**
 * Server-Adresse ändern (z. B. neue Domain oder IP). Die App meldet sich mit der bisherigen Anmeldung
 * an der neuen Adresse an. Gilt sie dort nicht, geht es mit [onNeedsLogin] zur Login-Maske für die neue Adresse.
 */
@Composable
fun ServerDialog(onDismiss: () -> Unit, onNeedsLogin: (String) -> Unit) {
    val ctx = LocalContext.current
    val g = ctx.graph
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(g.prefs.baseUrl ?: "") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val go: () -> Unit = {
        if (!busy) {
            busy = true
            error = null
            scope.launch {
                try {
                    when (val r = g.auth.changeServer(url)) {
                        is HaAuth.Move.Unchanged -> onDismiss()
                        is HaAuth.Move.Moved -> {
                            g.socket.reconnectNow()
                            SafeHomeWidgets.updateAll(ctx)
                            android.widget.Toast.makeText(ctx, ctx.getString(R.string.server_moved, r.base), android.widget.Toast.LENGTH_LONG).show()
                            onDismiss()
                        }
                        is HaAuth.Move.NeedsLogin -> onNeedsLogin(r.base)
                    }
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
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(Icons.Rounded.Dns, null) },
        title = { Text(stringResource(R.string.server_change)) },
        text = {
            Column {
                Text(stringResource(R.string.server_change_text), fontSize = 14.sp)
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { Text(stringResource(R.string.setup_url)) },
                    placeholder = { Text("https://ha.example.com") },
                    singleLine = true,
                    enabled = !busy,
                    isError = error != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go, autoCorrectEnabled = false),
                    keyboardActions = KeyboardActions(onGo = { go() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) Text(error!!, color = SH.alarm, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                if (busy) {
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = { TextButton(onClick = go, enabled = !busy && url.isNotBlank()) { Text(stringResource(R.string.server_connect)) } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(R.string.cancel)) } },
    )
}
