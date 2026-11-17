package de.digital7even.safehome.widget

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import de.digital7even.safehome.R
import de.digital7even.safehome.graph
import de.digital7even.safehome.ui.PinDialog
import de.digital7even.safehome.ui.SafeTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Kleines PIN-Fenster direkt über dem Startbildschirm – für das 1×1-Widget (kein Platz für einen Ziffernblock)
 * und für Text-Codes. Die App selbst öffnet sich dabei nicht.
 */
class WidgetPinActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val cmd = intent.getStringExtra(SafeHomeWidgets.EXTRA_CMD) ?: return finish()
        val target = intent.getStringExtra(SafeHomeWidgets.EXTRA_TARGET)
        val title = intent.getStringExtra(SafeHomeWidgets.EXTRA_TITLE) ?: ""
        val numeric = intent.getBooleanExtra(SafeHomeWidgets.EXTRA_NUMERIC, true)
        setContent {
            SafeTheme {
                val scope = rememberCoroutineScope()
                var error by remember { mutableStateOf<String?>(null) }
                PinDialog(
                    title = getString(R.string.w_pin_for, title),
                    numeric = numeric,
                    error = error,
                    lockedUntil = null,
                    onDismiss = { finish() },
                    onSubmit = { code ->
                        scope.launch {
                            if (SafeHomeWidgets.call(this@WidgetPinActivity, cmd, target, code)) {
                                SafeHomeWidgets.toast(this@WidgetPinActivity, R.string.w_sent)
                                val app = applicationContext
                                app.graph.scope.launch {
                                    delay(1_500)
                                    SafeHomeWidgets.refresh(app)
                                }
                                finish()
                            } else {
                                error = getString(R.string.w_pin_wrong)
                            }
                        }
                    },
                )
            }
        }
    }
}
