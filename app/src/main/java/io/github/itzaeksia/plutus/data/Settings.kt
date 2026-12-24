package io.github.itzaeksia.plutus.data

import android.content.Context
import io.github.itzaeksia.plutus.model.HolidayRegion
import io.github.itzaeksia.plutus.model.RemindRule
import io.github.itzaeksia.plutus.money.Currencies
import io.github.itzaeksia.plutus.theme.Palette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalTime

enum class ReadingFont(val label: String) { PHONE("Phone font"), LITERATA("Literata"), ATKINSON("Atkinson Hyperlegible"), JETBRAINS("JetBrains Mono") }

data class Settings(
    /** On: [day], always a light theme, and [night], always a dark one, follow the phone. Off: [single] all the time. */
    val followPhone: Boolean = true,
    val day: Palette = Palette.LIGHT,
    val night: Palette = Palette.NIGHT,
    val single: Palette = Palette.NIGHT,
    val font: ReadingFont = ReadingFont.PHONE,
    val textScale: Float = 1f,
    val currency: String = Currencies.DEFAULT,
    /** Whose bank holidays move payments. */
    val region: HolidayRegion = HolidayRegion.ENGLAND_WALES,
    /** Days before a payment to remind, for anything without its own. See [RemindRule]. */
    val remind: String = "1",
    /** Minutes after midnight. */
    val remindAt: Int = 9 * 60,
    /** Whether the offer to turn on notifications has been closed. */
    val remindersOffered: Boolean = false,
    val keepPhotos: Boolean = true,
    /** Asks for a fingerprint, face or phone PIN to open the app. */
    val lock: Boolean = false,
    /** Whether the widget hides amounts until it's tapped. */
    val widgetHides: Boolean = false,
) {
    val remindTime: LocalTime get() = LocalTime.of(remindAt / 60, remindAt % 60)

    fun palette(phoneIsDark: Boolean): Palette = if (!followPhone) single else if (phoneIsDark) night else day
}

/** Looks and defaults only. Nothing about spending is kept here, so this file isn't encrypted. */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val settings: StateFlow<Settings> = state

    fun change(edit: (Settings) -> Settings) {
        val new = edit(state.value)
        state.value = new
        prefs.edit()
            .putBoolean("followPhone", new.followPhone)
            .putString("day", new.day.name)
            .putString("night", new.night.name)
            .putString("single", new.single.name)
            .putString("font", new.font.name)
            .putFloat("textScale", new.textScale)
            .putString("currency", new.currency)
            .putString("region", new.region.name)
            .putString("remind", new.remind)
            .putInt("remindAt", new.remindAt)
            .putBoolean("remindersOffered", new.remindersOffered)
            .putBoolean("keepPhotos", new.keepPhotos)
            .putBoolean("lock", new.lock)
            .putBoolean("widgetHides", new.widgetHides)
            .apply()
    }

    /** For a backup. The lock belongs to this phone, and so does whether it has asked about notifications. */
    fun export(): Map<String, Any?> {
        change { it }
        return prefs.all.filterKeys { it !in STAYS }
    }

    /** Anything missing, or of the wrong kind, is left as it is. */
    fun restore(saved: Map<String, Any>) {
        // Writes every setting first, so each has a kind to check against.
        change { it }
        val now = prefs.all
        val edit = prefs.edit()
        for ((name, value) in saved) {
            if (name in STAYS) continue
            when (now[name]) {
                is Boolean -> (value as? Boolean)?.let { edit.putBoolean(name, it) }
                is Int -> (value as? Number)?.let { edit.putInt(name, it.toInt()) }
                is Float -> (value as? Number)?.let { edit.putFloat(name, it.toFloat()) }
                is String -> (value as? String)?.let { edit.putString(name, it) }
            }
        }
        edit.commit()
        state.value = load()
    }

    private companion object {
        val STAYS = setOf("lock", "remindersOffered")
    }

    private fun load(): Settings {
        val base = Settings()
        return Settings(
            followPhone = prefs.getBoolean("followPhone", base.followPhone),
            day = Palette.named(prefs.getString("day", null), base.day).takeIf { !it.dark } ?: base.day,
            night = Palette.named(prefs.getString("night", null), base.night).takeIf { it.dark } ?: base.night,
            single = Palette.named(prefs.getString("single", null), base.single),
            font = ReadingFont.entries.firstOrNull { it.name == prefs.getString("font", null) } ?: base.font,
            textScale = prefs.getFloat("textScale", base.textScale).coerceIn(0.8f, 1.6f),
            currency = prefs.getString("currency", null) ?: base.currency,
            region = HolidayRegion.entries.firstOrNull { it.name == prefs.getString("region", null) } ?: base.region,
            remind = prefs.getString("remind", null) ?: base.remind,
            remindAt = prefs.getInt("remindAt", base.remindAt).coerceIn(0, 24 * 60 - 1),
            remindersOffered = prefs.getBoolean("remindersOffered", false),
            keepPhotos = prefs.getBoolean("keepPhotos", true),
            lock = prefs.getBoolean("lock", false),
            widgetHides = prefs.getBoolean("widgetHides", false),
        )
    }
}
