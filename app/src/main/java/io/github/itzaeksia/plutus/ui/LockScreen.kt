package io.github.itzaeksia.plutus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.itzaeksia.plutus.theme.LocalShades

/**
 * Covers everything until it's unlocked. The screen underneath is kept, so a half-typed form or a photo on
 * its way from the camera isn't lost. It's a window of its own because an open pop-up would show over anything less.
 */
@Composable
fun LockCover(onUnlock: () -> Unit, onLeave: () -> Unit) {
    Box(Modifier.fillMaxSize().background(LocalShades.current.bg))
    Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BackHandler(onBack = onLeave)
        LockPage(onUnlock)
    }
}

@Composable
fun LockPage(onUnlock: () -> Unit) {
    val shades = LocalShades.current
    Column(
        Modifier.fillMaxSize().background(shades.bg).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        GlyphIcon(Glyph.LOCK, shades.main, size = 56.dp)
        Text("Plutus is locked", color = shades.text, style = MaterialTheme.typography.headlineMedium)
        BigButton("Unlock", onClick = onUnlock)
    }
}
