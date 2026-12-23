package io.github.itzaeksia.plutus.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.itzaeksia.plutus.BuildConfig
import io.github.itzaeksia.plutus.data.ReadingFont
import io.github.itzaeksia.plutus.data.Settings
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.theme.Fonts
import io.github.itzaeksia.plutus.theme.LocalShades
import io.github.itzaeksia.plutus.theme.Palette
import io.github.itzaeksia.plutus.theme.Shades
import kotlin.math.roundToInt

const val SOURCE_CODE = "https://github.com/ItzAeksia/Plutus"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(settings: Settings, onChange: ((Settings) -> Settings) -> Unit, onBack: () -> Unit, onLink: (String) -> Unit) {
    val shades = LocalShades.current
    var pickingCurrency by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TopBar("Settings", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            SectionTitle("Theme", Modifier.padding(top = 6.dp))
            Row(
                Modifier.fillMaxWidth().clip(TileShape).toggleable(settings.followPhone, role = Role.Switch) { on -> onChange { it.copy(followPhone = on) } }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 14.dp)) {
                    Text("Match my phone", color = shades.text, style = MaterialTheme.typography.bodyLarge)
                    Text("One theme for day and one for night", color = shades.muted, style = MaterialTheme.typography.bodySmall)
                }
                Switch(settings.followPhone, onCheckedChange = null)
            }
            if (settings.followPhone) {
                Samples("By day", Palette.lightOnes + Palette.darkOnes, settings.day) { picked -> onChange { it.copy(day = picked) } }
                Samples("By night", Palette.darkOnes + Palette.lightOnes, settings.night) { picked -> onChange { it.copy(night = picked) } }
            } else {
                Samples("Dark", Palette.darkOnes, settings.single) { picked -> onChange { it.copy(single = picked) } }
                Samples("Light", Palette.lightOnes, settings.single) { picked -> onChange { it.copy(single = picked) } }
            }

            SectionTitle("Text", Modifier.padding(top = 14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (font in ReadingFont.entries) {
                    val on = font == settings.font
                    Row(
                        Modifier.fillMaxWidth().clip(TileShape).background(shades.surface)
                            .border(if (on) 2.dp else 1.dp, if (on) shades.main else shades.line, TileShape)
                            .selectable(on, role = Role.RadioButton) { onChange { it.copy(font = font) } }.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(font.label, Modifier.weight(1f), color = shades.text, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = Fonts.of(font)))
                        if (on) GlyphIcon(Glyph.CHECK, shades.main, size = 20.dp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Text size", Modifier.weight(1f), color = shades.text, style = MaterialTheme.typography.bodyLarge)
                Text("${(settings.textScale * 100).roundToInt()}%", color = shades.muted, style = MaterialTheme.typography.bodyLarge)
            }
            // Applied when the finger lifts, so the slider doesn't move about under it.
            var size by remember(settings.textScale) { mutableStateOf(settings.textScale) }
            Slider(
                value = size,
                onValueChange = { size = it },
                modifier = Modifier.semantics { contentDescription = "Text size" },
                valueRange = 0.8f..1.6f,
                steps = 7,
                onValueChangeFinished = { onChange { it.copy(textScale = (size * 10).roundToInt() / 10f) } },
            )

            SectionTitle("Money", Modifier.padding(top = 6.dp))
            Row(
                Modifier.fillMaxWidth().clip(TileShape).background(shades.surface).clickable { pickingCurrency = true }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Main currency", color = shades.text, style = MaterialTheme.typography.bodyLarge)
                    Text("Shown first, and used for anything new", color = shades.muted, style = MaterialTheme.typography.bodySmall)
                }
                Text(settings.currency, color = shades.main, style = MaterialTheme.typography.titleMedium)
            }

            SectionTitle("About", Modifier.padding(top = 14.dp))
            Card {
                Text("Plutus ${BuildConfig.VERSION_NAME}", color = shades.text, style = MaterialTheme.typography.titleMedium)
                Text(
                    "Made by ItzAeksia. Free and open source under the GPL, version 3 or later. No ads, no accounts, and no permission to use the internet, so what you enter stays on this phone.",
                    Modifier.padding(top = 6.dp), color = shades.muted, style = MaterialTheme.typography.bodyMedium,
                )
                Box(Modifier.padding(top = 4.dp).clip(TileShape).clickable { onLink(SOURCE_CODE) }.heightIn(min = 48.dp), contentAlignment = Alignment.CenterStart) {
                    Text("Source code", color = shades.link, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    if (pickingCurrency) PickCurrency(settings.currency, { pickingCurrency = false }) { code -> onChange { it.copy(currency = code) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Samples(title: String, palettes: List<Palette>, chosen: Palette, onPick: (Palette) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = LocalShades.current.muted, style = MaterialTheme.typography.labelMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = 4,
        ) {
            for (palette in palettes) Sample(palette, palette == chosen, Modifier.weight(1f)) { onPick(palette) }
        }
    }
}

/** A tiny home screen in the theme's own colours. */
@Composable
private fun Sample(palette: Palette, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val own = remember(palette) { Shades(palette) }
    val shades = LocalShades.current
    Column(
        modifier.clip(TileShape).background(own.bg)
            .border(if (on) 3.dp else 1.dp, if (on) shades.main else shades.line, TileShape)
            .selectable(on, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = "${palette.label}. ${palette.feel}" }
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(24.dp).clip(CircleShape).background(own.shadedGradient))
        for (colour in listOf(own.main, own.link, own.pop)) {
            Row(Modifier.fillMaxWidth().clip(CircleShape).background(own.surface).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(colour))
                Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(own.raised))
            }
        }
        Text(palette.label, color = own.text, style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, letterSpacing = (-0.2).sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PickCurrency(chosen: String, onClose: () -> Unit, onPick: (String) -> Unit) {
    val shades = LocalShades.current
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text("Close", color = shades.text, style = MaterialTheme.typography.labelLarge) } },
        title = { Text("Currency", style = MaterialTheme.typography.headlineSmall) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(Currencies.all, key = { it.code }) { currency ->
                    val on = currency.code == chosen
                    Row(
                        Modifier.fillMaxWidth().clip(TileShape).selectable(on, role = Role.RadioButton) {
                            onPick(currency.code)
                            onClose()
                        }.padding(horizontal = 6.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(currency.code, color = if (on) shades.main else shades.text, style = MaterialTheme.typography.titleSmall)
                        Text(currency.name, Modifier.weight(1f), color = shades.text, style = MaterialTheme.typography.bodyLarge)
                        if (on) GlyphIcon(Glyph.CHECK, shades.main, size = 20.dp)
                    }
                }
            }
        },
        containerColor = shades.surface,
        titleContentColor = shades.text,
    )
}
