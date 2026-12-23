package io.github.itzaeksia.plutus

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.itzaeksia.plutus.remind.ReminderCentre
import io.github.itzaeksia.plutus.theme.PlutusTheme
import io.github.itzaeksia.plutus.ui.PlutusRoot

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) follow(intent)
        setContent {
            val settings by model.settings.collectAsState()
            val palette = settings.palette(isSystemInDarkTheme())
            LaunchedEffect(palette.dark) {
                val bars = if (palette.dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
            }
            PlutusTheme(settings, palette) { PlutusRoot(model, settings) }
        }
    }

    override fun onResume() {
        super.onResume()
        model.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    /** Opens what a tapped notification was about. */
    private fun follow(intent: Intent) {
        val id = intent.getLongExtra(ReminderCentre.ITEM, 0)
        if (id != 0L) model.openFromReminder(id)
    }
}
