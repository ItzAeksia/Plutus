package io.github.itzaeksia.plutus.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import io.github.itzaeksia.plutus.MainActivity
import io.github.itzaeksia.plutus.PlutusApp
import io.github.itzaeksia.plutus.R
import io.github.itzaeksia.plutus.model.WidgetState
import io.github.itzaeksia.plutus.model.widgetState
import io.github.itzaeksia.plutus.theme.Palette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

/** The home screen widget. It's redrawn when something changes, and every hour so the date is right. */
class PlutusWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AppWidgetManager.ACTION_APPWIDGET_UPDATE && intent.action != SHOW && intent.action != HIDE) return
        val app = context.applicationContext as? PlutusApp ?: return
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                withTimeoutOrNull(9_000) { draw(app, showing = intent.action == SHOW) }
            } finally {
                result.finish()
            }
        }
    }

    companion object {
        private const val SHOW = "io.github.itzaeksia.plutus.WIDGET_SHOW"
        private const val HIDE = "io.github.itzaeksia.plutus.WIDGET_HIDE"
        private const val SHOWN_FOR = 60_000L

        suspend fun draw(app: PlutusApp, showing: Boolean = false) {
            val manager = AppWidgetManager.getInstance(app) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(app, PlutusWidget::class.java))
            if (ids.isEmpty()) return
            val settings = app.settings.settings.value
            val database = app.holder.open()
            val state = if (database == null) WidgetState("Plutus", "", "Open Plutus to unlock it", "") else widgetState(
                database.items().watchAll().first(), database.pay().watchIncomes().first(), database.pay().watchBalance().first(),
                database.spending().watchAll().first().map { it.spending }, LocalDate.now(), settings.currency, settings.region,
            )
            val hide = settings.widgetHides && !showing && state.amount.isNotEmpty()
            val dark = app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            manager.updateAppWidget(ids, views(app, if (hide) state.hidden() else state, settings.palette(dark), hide))
            if (settings.widgetHides && showing) {
                app.getSystemService(AlarmManager::class.java).set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + SHOWN_FOR, broadcast(app, HIDE))
            }
        }

        fun views(context: Context, state: WidgetState, palette: Palette, hidden: Boolean): RemoteViews =
            RemoteViews(context.packageName, R.layout.widget).apply {
                fun colour(value: Long) = value.toInt()
                setInt(R.id.widget_back, "setColorFilter", colour(palette.surface))
                setInt(R.id.widget_snap_back, "setColorFilter", colour(palette.main))
                setInt(R.id.widget_snap_icon, "setColorFilter", colour(palette.onAccent))
                for ((id, text, tint) in listOf(
                    Triple(R.id.widget_label, state.label, palette.muted), Triple(R.id.widget_amount, state.amount, palette.text),
                    Triple(R.id.widget_line, state.line, palette.muted), Triple(R.id.widget_left, state.left, palette.main),
                )) {
                    setTextViewText(id, text)
                    setTextColor(id, colour(tint))
                    setViewVisibility(id, if (text.isEmpty()) View.GONE else View.VISIBLE)
                }
                if (hidden) setContentDescription(R.id.widget_amount, "Amount hidden")
                val open = PendingIntent.getActivity(context, 10, Intent(context, MainActivity::class.java).setFlags(OPEN), FLAGS)
                setOnClickPendingIntent(R.id.widget_body, if (hidden) broadcast(context, SHOW) else open)
                val snap = Intent(context, MainActivity::class.java).setAction(MainActivity.SNAP).setFlags(OPEN)
                setOnClickPendingIntent(R.id.widget_snap, PendingIntent.getActivity(context, 11, snap, FLAGS))
            }

        private const val OPEN = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        private fun broadcast(context: Context, action: String) = PendingIntent.getBroadcast(context, 12, Intent(context, PlutusWidget::class.java).setAction(action), FLAGS)
    }
}
