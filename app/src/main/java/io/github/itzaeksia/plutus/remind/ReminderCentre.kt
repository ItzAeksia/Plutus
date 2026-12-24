package io.github.itzaeksia.plutus.remind

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import io.github.itzaeksia.plutus.MainActivity
import io.github.itzaeksia.plutus.PlutusApp
import io.github.itzaeksia.plutus.R
import io.github.itzaeksia.plutus.model.Paid
import io.github.itzaeksia.plutus.model.Reminder
import io.github.itzaeksia.plutus.model.ReminderKind
import io.github.itzaeksia.plutus.model.Snooze
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.model.reminders
import io.github.itzaeksia.plutus.model.snoozeUntil
import io.github.itzaeksia.plutus.widget.PlutusWidget
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What stands between a reminder and the person, as Android sees it. */
data class Health(val notifications: Boolean = true, val exact: Boolean = true, val battery: Boolean = true) {
    val good: Boolean get() = notifications && exact && battery
}

/**
 * Works out reminders and hands Android the next one. Nothing runs in between: when an alarm goes off,
 * [check] shows whatever has come due since last time and sets the next. That also catches up after a
 * restart, or if the phone held an alarm back.
 */
class ReminderCentre(private val app: PlutusApp) {
    private val lock = Mutex()
    private val prefs = app.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    private val alarms = app.getSystemService(AlarmManager::class.java)
    private val notifications = app.getSystemService(NotificationManager::class.java)

    fun health() = Health(
        notifications = canNotify(),
        exact = canBeExact(),
        battery = app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName),
    )

    private fun canNotify() = notifications.areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private fun canBeExact() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    suspend fun check() = lock.withLock {
        withContext(Dispatchers.Default) {
            val database = app.holder.open() ?: return@withContext
            val settings = app.settings.settings.value
            val clock = Instant.now()
            val now = LocalDateTime.ofInstant(clock, ZoneId.systemDefault())
            // The first run starts from now, so an update doesn't bring a pile of old reminders.
            val stored = prefs.getLong(LAST, clock.toEpochMilli())
            val last = LocalDateTime.ofInstant(Instant.ofEpochMilli(minOf(stored, clock.toEpochMilli())), ZoneId.systemDefault())

            val all = reminders(
                database.items().watchAll().first(), database.cards().watchAll().first(), settings.remind, settings.remindTime,
                now.minusDays(LOOK_BACK), now.plusDays(LOOK_AHEAD), settings.region,
                database.spending().watchAll().first().map { it.spending },
            )
            val snoozed = database.cards().snoozes().associateBy { it.name }
            val due = mutableListOf<Reminder>()
            val coming = mutableListOf<Reminder>()
            for (reminder in all) {
                val again = snoozed[reminder.name]
                if (again != null) (if (again.at <= now) due else coming) += reminder.copy(at = again.at)
                else if (reminder.at > now) coming += reminder
                else if (reminder.at > last) due += reminder
            }
            due.filter { it.until >= now.toLocalDate() }.forEach(::show)
            // Finished with, or about something that has since been paid, cancelled or changed.
            snoozed.values.filter { it.at <= now || all.none { reminder -> reminder.name == it.name } }.forEach { database.cards().unsnooze(it.name) }
            prefs.edit().putLong(LAST, clock.toEpochMilli()).commit()

            setAlarm(coming.minOfOrNull { it.at } ?: now.plusDays(LOOK_AHEAD / 2), exact = false)
            setAlarm(coming.filter { it.loud }.minOfOrNull { it.at }, exact = true)
            // The same things change both.
            PlutusWidget.draw(app)
        }
    }

    /** Ordinary reminders can drift a little to save battery. Trial alarms are exact, if that's allowed. */
    @SuppressLint("MissingPermission")
    private fun setAlarm(at: LocalDateTime?, exact: Boolean) {
        val intent = pending(ACTION_CHECK, if (exact) 2 else 1)
        if (at == null) {
            alarms.cancel(intent)
            return
        }
        val time = at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (exact && canBeExact()) alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
    }

    private fun pending(action: String, code: Int, name: String? = null, item: Long? = null, nominal: LocalDate? = null): PendingIntent {
        val intent = Intent(app, ReminderReceiver::class.java).setAction(action)
        // Extras alone don't tell two pending intents apart, so the reminder's name goes in the address too.
        if (name != null) intent.setData(Uri.fromParts("plutus", name, null)).putExtra(NAME, name)
        if (item != null) intent.putExtra(ITEM, item)
        if (nominal != null) intent.putExtra(NOMINAL, nominal.toEpochDay())
        return PendingIntent.getBroadcast(app, code, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun show(reminder: Reminder) {
        val actions = buildList {
            if (reminder.kind == ReminderKind.PAYMENT) add("Paid" to pending(ACTION_PAID, 0, reminder.name, reminder.itemId, reminder.nominal))
            add("Snooze" to pending(ACTION_SNOOZE, 0, reminder.name))
            if (reminder.itemId != null && reminder.kind in CANCELLABLE) add("Cancelled" to pending(ACTION_CANCELLED, 0, reminder.name, reminder.itemId))
        }
        post(reminder.name, reminder.title, reminder.text, reminder.loud, reminder.itemId, actions, reminder.spendingId)
    }

    private fun post(tag: String, title: String, text: String, loud: Boolean, item: Long?, actions: List<Pair<String, PendingIntent>>, spent: Long? = null) {
        if (!canNotify()) return
        makeChannels()
        val open = Intent(app, MainActivity::class.java).setData(Uri.fromParts("plutus", tag, null)).setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (item != null) open.putExtra(ITEM, item)
        if (spent != null) open.putExtra(SPENT, spent)
        val channel = if (loud) LOUD else ORDINARY
        val hidden = Notification.Builder(app, channel).setSmallIcon(R.drawable.ic_notification).setContentTitle("Plutus").setContentText("A reminder").build()
        val builder = Notification.Builder(app, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF7F4FF0.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(if (loud) Notification.CATEGORY_ALARM else Notification.CATEGORY_REMINDER)
            // Names and amounts stay off the lock screen when the phone hides sensitive notifications.
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setPublicVersion(hidden)
            .setAutoCancel(true)
            .setContentIntent(PendingIntent.getActivity(app, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        for ((label, intent) in actions) builder.addAction(Notification.Action.Builder(null, label, intent).build())
        notifications.notify(tag, 1, builder.build())
    }

    private fun makeChannels() {
        notifications.createNotificationChannel(
            NotificationChannel(ORDINARY, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply { description = "Payments, contracts, cards and price changes" },
        )
        notifications.createNotificationChannel(
            NotificationChannel(LOUD, "Free trial alarm", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "The day before a free trial starts charging. Uses your alarm sound and volume."
                val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
            },
        )
    }

    /** Goes through the same alarm as a real reminder, so it shows whether the phone holds them back. */
    fun testIn(millis: Long) {
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + millis, pending(ACTION_TEST, 3))
    }

    fun testLoud() = post("test loud", "This is the free trial alarm", "It uses your alarm volume, so it sounds even when notifications are quiet.", true, null, emptyList())

    /** Buttons on a notification, and Android's own messages about restarts and clock changes. */
    suspend fun handle(intent: Intent) {
        val name = intent.getStringExtra(NAME)
        val item = intent.getLongExtra(ITEM, 0)
        val database = app.holder.open() ?: return
        when (intent.action) {
            ACTION_TEST -> post("test", "Reminders are working", "This one was sent a minute ago, the same way as a real one.", false, null, emptyList())
            ACTION_PAID -> database.items().put(Paid(item, LocalDate.ofEpochDay(intent.getLongExtra(NOMINAL, 0)), System.currentTimeMillis()))
            ACTION_CANCELLED -> database.items().setStatus(item, Status.CANCELLED, LocalDate.now())
            ACTION_SNOOZE -> if (name != null) database.cards().put(Snooze(name, snoozeUntil(LocalDateTime.now(), app.settings.settings.value.remindTime)))
        }
        if (name != null) notifications.cancel(name, 1)
        check()
    }

    companion object {
        const val ITEM = "item"
        const val SPENT = "spent"
        private const val NAME = "name"
        private const val NOMINAL = "nominal"
        private const val LAST = "lastCheck"
        private const val ORDINARY = "reminders"
        private const val LOUD = "trials"
        private const val ACTION_CHECK = "io.github.itzaeksia.plutus.CHECK"
        private const val ACTION_TEST = "io.github.itzaeksia.plutus.TEST"
        private const val ACTION_PAID = "io.github.itzaeksia.plutus.PAID"
        private const val ACTION_SNOOZE = "io.github.itzaeksia.plutus.SNOOZE"
        private const val ACTION_CANCELLED = "io.github.itzaeksia.plutus.CANCELLED"

        /** Snoozed reminders have to be found again, so this covers a snooze carried over a few days. */
        private const val LOOK_BACK = 5L
        private const val LOOK_AHEAD = 62L
        private val CANCELLABLE = setOf(
            ReminderKind.PAYMENT, ReminderKind.TRIAL_SOON, ReminderKind.TRIAL_ALARM, ReminderKind.TRIAL_LAST_DAY,
            ReminderKind.UPGRADE, ReminderKind.NOTICE, ReminderKind.CONTRACT_END, ReminderKind.PRICE,
        )
    }
}
