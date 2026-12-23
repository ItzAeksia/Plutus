package io.github.itzaeksia.plutus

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
import io.github.itzaeksia.plutus.theme.PlutusTheme
import io.github.itzaeksia.plutus.ui.PlutusRoot

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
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
        model.refreshToday()
    }
}
