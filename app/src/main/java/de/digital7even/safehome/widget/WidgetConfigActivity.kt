package de.digital7even.safehome.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.digital7even.safehome.R
import de.digital7even.safehome.ui.OptionRow
import de.digital7even.safehome.ui.PrimaryButton
import de.digital7even.safehome.ui.SH
import de.digital7even.safehome.ui.SafeTheme
import de.digital7even.safehome.ui.ShBackground
import de.digital7even.safehome.ui.ShCard

/** Einstellungen eines Widgets – dieselben Optionen wie bei den Dashboard-Karten Kompakt und Quadrat. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val info = AppWidgetManager.getInstance(this).getAppWidgetInfo(id)
        val square = info?.provider?.className == SquareWidget::class.java.name
        val provider: Class<*> = SafeHomeWidgets.providerOf(this, id)
        val bar = provider == BarWidget::class.java
        val start = SafeHomeWidgets.config(this, id)
        enableEdgeToEdge()
        setContent {
            SafeTheme {
                var title by remember { mutableStateOf(start.title) }
                var status by remember { mutableStateOf(start.status) }
                var persons by remember { mutableStateOf(start.persons) }
                var panic by remember { mutableStateOf(start.panic) }
                ShBackground {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .safeDrawingPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Image(painterResource(R.drawable.logo_white), null, modifier = Modifier.size(36.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(stringResource(R.string.cfg_head), color = SH.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                                Text(
                                    stringResource(if (square) R.string.widget_square_name else if (bar) R.string.widget_bar_name else R.string.widget_compact_name),
                                    color = SH.muted,
                                    fontSize = 13.sp,
                                )
                            }
                        }
                        ShCard {
                            OutlinedTextField(
                                value = title,
                                onValueChange = { title = it.take(40) },
                                label = { Text(stringResource(R.string.cfg_title)) },
                                supportingText = { Text(stringResource(R.string.cfg_title_hint)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (square) {
                            ShCard(title = stringResource(R.string.cfg_mid)) {
                                OptionRow(Icons.Rounded.Home, stringResource(R.string.cfg_status), "", status) { status = it }
                                Spacer(Modifier.height(10.dp))
                                OptionRow(Icons.Rounded.Group, stringResource(R.string.cfg_persons), "", persons) { persons = it }
                                Spacer(Modifier.height(10.dp))
                                OptionRow(Icons.Rounded.Warning, stringResource(R.string.cfg_panic), stringResource(R.string.cfg_panic_hint), panic) { panic = it }
                            }
                        }
                        PrimaryButton(stringResource(R.string.cfg_save), onClick = {
                            SafeHomeWidgets.saveConfig(this@WidgetConfigActivity, id, WidgetConfig(title.trim(), status, persons, panic))
                            SafeHomeWidgets.update(this@WidgetConfigActivity, provider, id)
                            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                            finish()
                        })
                    }
                }
            }
        }
    }
}
