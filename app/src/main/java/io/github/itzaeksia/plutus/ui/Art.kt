package io.github.itzaeksia.plutus.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.itzaeksia.plutus.theme.LocalShades

/** The letter pi built from coins, which drop into place one after another. */
@Composable
fun CoinPi(modifier: Modifier = Modifier) {
    val shades = LocalShades.current
    val still = LocalInspectionMode.current
    val drop = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { drop.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    Canvas(modifier) {
        val unit = size.width / 100f
        val brush = Brush.linearGradient(listOf(shades.link, shades.main, shades.pop), Offset(0f, size.height), Offset(size.width, 0f))
        val pieces = 11
        fun piece(order: Int, x: Float, y: Float, wide: Float) {
            val start = order.toFloat() / (pieces + 3)
            val part = ((drop.value - start) / (3f / (pieces + 3))).coerceIn(0f, 1f)
            if (part <= 0f) return
            drawRoundRect(
                brush = brush,
                topLeft = Offset(x * unit, (y - (1f - part) * 30f) * unit),
                size = Size(wide * unit, 11f * unit),
                cornerRadius = CornerRadius(5.5f * unit),
                alpha = part,
            )
        }
        for (row in 0 until 5) {
            val y = 86f - row * 15f
            // A nudge left and right, as if stacked by hand.
            val lean = if (row % 2 == 0) 0f else 1.8f
            piece(row * 2, 14f + lean, y, 27f)
            piece(row * 2 + 1, 59f - lean, y, 27f)
        }
        piece(pieces - 1, 0f, 8f, 100f)
    }
}

@Composable
fun EmptyScreen(title: String, about: String, action: String? = null, onAction: () -> Unit = {}) {
    val shades = LocalShades.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CoinPi(Modifier.size(150.dp))
        Spacer(Modifier.height(16.dp))
        Text(title, color = shades.text, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Text(about, Modifier.widthIn(max = 320.dp), color = shades.muted, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(10.dp))
            BigButton(action, glyph = Glyph.PLUS, onClick = onAction)
        }
    }
}
