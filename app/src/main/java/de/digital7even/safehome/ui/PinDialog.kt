package de.digital7even.safehome.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import de.digital7even.safehome.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** PIN-Eingabe wie auf den Karten: Ziffernblock (bei Text-PINs ein Eingabefeld). */
@Composable
fun PinDialog(title: String, numeric: Boolean, error: String?, lockedUntil: Long?, onDismiss: () -> Unit, onSubmit: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .clip(RoundedCornerShape(24.dp))
                .background(SH.bg2)
                .border(1.dp, SH.line, RoundedCornerShape(24.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(title, color = SH.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            if (lockedUntil != null) {
                Text(
                    stringResource(R.string.pin_locked, SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(lockedUntil))),
                    color = SH.pending,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
                return@Column
            }
            if (numeric) {
                // Punkte für die eingegebenen Ziffern
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.height(20.dp)) {
                    repeat(code.length.coerceAtMost(10)) { Box(Modifier.size(12.dp).clip(CircleShape).background(SH.text)) }
                }
                if (error != null) Text(error, color = SH.alarm, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(14.dp))
                val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "del", "0", "ok")
                keys.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        row.forEach { k ->
                            val bg = when (k) {
                                "ok" -> SH.accent
                                else -> SH.surface2
                            }
                            Box(
                                Modifier
                                    .size(68.dp)
                                    .clip(CircleShape)
                                    .background(bg)
                                    .clickable {
                                        when (k) {
                                            "del" -> code = code.dropLast(1)
                                            "ok" -> if (code.isNotEmpty()) onSubmit(code)
                                            else -> if (code.length < 12) code += k
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                when (k) {
                                    "del" -> Icon(Icons.AutoMirrored.Rounded.Backspace, stringResource(R.string.delete), tint = SH.text)
                                    "ok" -> Icon(Icons.Rounded.Check, stringResource(R.string.ok), tint = Color.White)
                                    else -> Text(k, color = SH.text, fontSize = 26.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = code,
                    onValueChange = { code = it },
                    label = { Text(stringResource(R.string.pin)) },
                    singleLine = true,
                    isError = error != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) Text(error, color = SH.alarm, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Spacer(Modifier.height(12.dp))
                Row {
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                    TextButton(onClick = { if (code.isNotEmpty()) onSubmit(code) }) { Text(stringResource(R.string.ok)) }
                }
            }
            if (numeric) {
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), color = SH.muted) }
            }
        }
    }
}
