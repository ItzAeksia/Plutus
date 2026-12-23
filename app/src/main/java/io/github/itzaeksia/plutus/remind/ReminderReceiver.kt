package io.github.itzaeksia.plutus.remind

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.itzaeksia.plutus.PlutusApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Wakes up for alarms, notification buttons, restarts, updates and clock changes. Other apps can't call it. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as PlutusApp
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                // Android stops a receiver that takes over ten seconds.
                withTimeoutOrNull(9_000) { app.reminders.handle(intent) }
            } finally {
                result.finish()
            }
        }
    }
}
