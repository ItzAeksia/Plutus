package io.github.itzaeksia.plutus

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.service.notification.StatusBarNotification
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.itzaeksia.plutus.data.PlutusDatabase
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.Item
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Schedule
import io.github.itzaeksia.plutus.model.Status
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate

/** Real notifications, their buttons, and a real alarm. */
@RunWith(AndroidJUnit4::class)
class NotificationsTest {
    private val device = InstrumentationRegistry.getInstrumentation()
    private val app = device.targetContext.applicationContext as PlutusApp
    private val shown = app.getSystemService(NotificationManager::class.java)
    private val today = LocalDate.now()
    private val added = mutableListOf<Long>()
    private lateinit var database: PlutusDatabase

    @Before
    fun setUp() = runBlocking {
        device.uiAutomation.grantRuntimePermission(app.packageName, "android.permission.POST_NOTIFICATIONS")
        database = app.holder.open()!!
        // Lets a button pressed at the end of the last test finish, so it can't move the clock set below.
        Thread.sleep(1_500)
        app.reminders.check()
        // Reminders go out at the first minute of the day, and the last check was two days ago, so today's are due.
        app.settings.change { it.copy(remindAt = 0) }
        app.getSharedPreferences("reminders", Context.MODE_PRIVATE).edit().putLong("lastCheck", System.currentTimeMillis() - 2 * 86_400_000L).commit()
        shown.cancelAll()
    }

    @After
    fun tidyUp() = runBlocking {
        for (id in added) database.items().delete(id)
        app.settings.change { it.copy(remindAt = 9 * 60) }
        shown.cancelAll()
    }

    private suspend fun add(name: String, due: LocalDate, trial: LocalDate? = null): Long =
        database.items().add(Item(name = name, kind = Kind.BILL, amount = 1299, category = Category.OTHER, schedule = Schedule(anchor = due, startsOnAnchor = true), trialEnds = trial), today)
            .also { added += it }

    private fun find(title: String): StatusBarNotification? =
        shown.activeNotifications.firstOrNull { title in it.notification.extras.getString(Notification.EXTRA_TITLE).orEmpty() }

    private fun <T : Any> waitFor(what: String, seconds: Int = 20, look: () -> T?): T {
        repeat(seconds * 5) {
            look()?.let { return it }
            Thread.sleep(200)
        }
        throw AssertionError("Gave up waiting for $what")
    }

    private fun press(notification: StatusBarNotification, label: String) =
        notification.notification.actions.first { it.title == label }.actionIntent.send()

    @Test
    fun aBillRemindsOnceAndCanBeTickedOff() = runBlocking {
        val id = add("Water bill", today.plusDays(1))
        app.reminders.check()
        val note = waitFor("the reminder") { find("Water bill") }
        assertEquals("Water bill: £12.99 tomorrow", note.notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(listOf("Paid", "Snooze", "Cancelled"), note.notification.actions.map { it.title.toString() })
        // On a lock screen that hides details, the name and amount don't show.
        assertEquals("A reminder", note.notification.publicVersion.extras.getString(Notification.EXTRA_TEXT))
        press(note, "Paid")
        waitFor("it to be ticked off") { runBlocking { database.items().watchAll().first() }.first { it.item.id == id }.paid.singleOrNull() }
        waitFor("it to go away") { if (find("Water bill") == null) true else null }
        app.reminders.check()
        Thread.sleep(500)
        assertNull(find("Water bill"))
    }

    @Test
    fun aTrialUsesTheAlarmSoundThenSnoozesOrCancels() = runBlocking {
        val id = add("Streaming", today.plusDays(2), trial = today.plusDays(1))
        app.reminders.check()
        val note = waitFor("the trial alarm") { find("Cancel Streaming by tomorrow") }
        val channel = shown.getNotificationChannel(note.notification.channelId)
        assertEquals(android.media.AudioAttributes.USAGE_ALARM, channel.audioAttributes.usage)
        shoot()
        press(note, "Snooze")
        waitFor("the snooze") { runBlocking { database.cards().snoozes() }.singleOrNull() }
        waitFor("it to go away") { if (find("Streaming") == null) true else null }
        // Snoozed until later, so checking again brings nothing back yet.
        app.reminders.check()
        assertNull(find("Streaming"))
        press(note, "Cancelled")
        waitFor("it to be cancelled") { runBlocking { database.items().find(id) }?.takeIf { it.status == Status.CANCELLED } }
        waitFor("the snooze to be dropped") { if (runBlocking { database.cards().snoozes() }.isEmpty()) true else null }
        Unit
    }

    @Test
    fun aRealAlarmWakesTheApp() {
        app.reminders.testIn(3_000)
        assertNotNull(waitFor("the test alarm", 90) { find("Reminders are working") })
    }

    @Test
    fun restartingThePhoneDoesNotRepeatOrBreakAnything() = runBlocking {
        add("Gas bill", today.plusDays(1))
        app.reminders.handle(Intent(Intent.ACTION_BOOT_COMPLETED))
        waitFor("the missed reminder") { find("Gas bill") }
        shown.cancelAll()
        app.reminders.handle(Intent(Intent.ACTION_BOOT_COMPLETED))
        Thread.sleep(500)
        assertNull(find("Gas bill"))
        assertTrue(app.reminders.health().notifications)
    }

    private fun shoot() {
        val folder = InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: return
        device.uiAutomation.executeShellCommand("cmd statusbar expand-notifications").close()
        Thread.sleep(2_000)
        device.uiAutomation.takeScreenshot()?.let { picture ->
            File(folder, "notification.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        device.uiAutomation.executeShellCommand("cmd statusbar collapse").close()
    }
}
