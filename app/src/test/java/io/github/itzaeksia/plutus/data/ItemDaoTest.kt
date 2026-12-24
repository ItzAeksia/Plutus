package io.github.itzaeksia.plutus.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.itzaeksia.plutus.model.Balance
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.Change
import io.github.itzaeksia.plutus.model.EventType
import io.github.itzaeksia.plutus.model.Income
import io.github.itzaeksia.plutus.model.Item
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Paid
import io.github.itzaeksia.plutus.model.PayCard
import io.github.itzaeksia.plutus.model.Photo
import io.github.itzaeksia.plutus.model.Price
import io.github.itzaeksia.plutus.model.Schedule
import io.github.itzaeksia.plutus.model.ScheduleType
import io.github.itzaeksia.plutus.model.Snooze
import io.github.itzaeksia.plutus.model.Spending
import io.github.itzaeksia.plutus.model.Split
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.model.WeekendRule
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Same tables and queries as the app, without the encryption, which needs a real phone. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ItemDaoTest {
    private lateinit var database: PlutusDatabase
    private val dao get() = database.items()
    private val today = LocalDate.parse("2026-12-23")
    private val rent = Item(
        name = "Rent", kind = Kind.BILL, amount = 82_550, category = Category.HOUSING,
        schedule = Schedule(ScheduleType.TWICE, anchor = LocalDate.parse("2027-01-31"), startsOnAnchor = true, dayA = 3, weekend = WeekendRule.AFTER, skipMonths = 6), paymentMethod = "Monzo", cancelLink = "https://example.com", notes = "Flat 2\n£ € 日本",
    )

    @Before
    fun open() {
        database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), PlutusDatabase::class.java).allowMainThreadQueries().build()
    }

    @After
    fun close() = database.close()

    @Test
    fun `everything saved comes back the same`() = runTest {
        val id = dao.add(rent, today)
        val entry = dao.watchAll().first().single()
        assertEquals(rent.copy(id = id), entry.item)
        assertEquals(listOf(EventType.ADDED to today), entry.events.map { it.type to it.date })
    }

    @Test
    fun `pausing, resuming, cancelling, archiving and restarting are all kept`() = runTest {
        val id = dao.add(rent, today)
        dao.setStatus(id, Status.PAUSED, today)
        dao.setStatus(id, Status.PAUSED, today)
        dao.setStatus(id, Status.ACTIVE, today.plusDays(1))
        dao.setStatus(id, Status.CANCELLED, today.plusDays(2))
        dao.setArchived(id, true, today.plusDays(3))
        assertTrue(dao.find(id)!!.archived)
        dao.setStatus(id, Status.ACTIVE, today.plusDays(4))
        assertFalse(dao.find(id)!!.archived)
        assertEquals(
            listOf(EventType.ADDED, EventType.PAUSED, EventType.RESUMED, EventType.CANCELLED, EventType.ARCHIVED, EventType.RESTARTED),
            dao.watchAll().first().single().events.sortedBy { it.id }.map { it.type },
        )
    }

    @Test
    fun `editing keeps the history, and deleting takes it too`() = runTest {
        val id = dao.add(rent, today)
        dao.update(dao.find(id)!!.copy(amount = 90_000))
        assertEquals(1, dao.watchAll().first().single().events.size)
        dao.delete(id)
        assertEquals(emptyList(), dao.watchAll().first())
        database.query("SELECT COUNT(*) FROM events", null).use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test
    fun `pay, its changes and the main choice are kept`() = runTest {
        val pay = database.pay()
        val monthly = Income(name = "School", amount = null, schedule = Schedule(anchor = today))
        pay.save(monthly, null)
        pay.save(monthly.copy(name = "Casual", schedule = Schedule(ScheduleType.TYPED, anchor = today)), today.plusDays(9))
        val (school, casual) = pay.watchIncomes().first()
        assertEquals(monthly.copy(id = school.income.id), school.income)
        assertEquals(listOf(today.plusDays(9)), casual.changes.map { it.date })
        pay.setMain(casual.income.id)
        assertEquals(listOf(false, true), pay.watchIncomes().first().map { it.income.isMain })
        // Changing the same payday twice leaves one change.
        pay.put(Change(incomeId = school.income.id, nominal = today, date = today.minusDays(1)))
        pay.put(Change(incomeId = school.income.id, nominal = today, date = today, amount = 0))
        assertEquals(listOf<Long?>(0), pay.watchIncomes().first().first().changes.map { it.amount })
        pay.delete(school.income.id)
        assertEquals(1, pay.watchIncomes().first().single().changes.size)
    }

    @Test
    fun `there's only ever one balance`() = runTest {
        val pay = database.pay()
        pay.put(Balance(amount = 500, currency = "GBP", date = today))
        pay.put(Balance(amount = -200, currency = "GBP", date = today))
        assertEquals(-200, pay.watchBalance().first()?.amount)
        pay.clearBalance()
        assertNull(pay.watchBalance().first())
    }

    @Test
    fun `renaming a card renames it on everything it pays for`() = runTest {
        val id = dao.add(rent, today)
        dao.add(rent.copy(paymentMethod = " MONZO "), today)
        dao.add(rent.copy(paymentMethod = "Bank"), today)
        val cards = database.cards()
        cards.save(PayCard(name = "Monzo", expires = today))
        val card = cards.watchAll().first().single()
        cards.save(card.copy(name = "Monzo joint"))
        assertEquals(1, cards.watchAll().first().size)
        assertEquals("Monzo joint", dao.find(id)?.paymentMethod)
        assertEquals(1, dao.watchAll().first().count { it.item.paymentMethod == "Bank" })
    }

    @Test
    fun `prices, ticks and snoozes are kept, and go when the item does`() = runTest {
        val id = dao.add(rent, today)
        dao.put(Price(itemId = id, start = today, amount = 5))
        dao.put(Price(itemId = id, start = today, amount = 6))
        dao.put(Paid(id, today, 9))
        val entry = dao.watchAll().first().single()
        assertEquals(listOf(6L), entry.prices.map { it.amount })
        assertEquals(listOf(Paid(id, today, 9)), entry.paid)
        val snooze = Snooze("x", today.atTime(9, 5))
        database.cards().put(snooze)
        assertEquals(listOf(snooze), database.cards().snoozes())
        dao.delete(id)
        database.query("SELECT (SELECT COUNT(*) FROM prices) + (SELECT COUNT(*) FROM paid)", null).use { it.moveToFirst(); assertEquals(0, it.getInt(0)) }
    }

    @Test
    fun `a receipt keeps its photos in order, and they go with it`() = runTest {
        val spending = database.spending()
        val bought = Spending(shop = "Tesco", amount = 4083, category = Category.GROCERIES, date = today, addedAt = 5)
        val photos = listOf(Photo("b", byteArrayOf(1, 2)), Photo("a", byteArrayOf(3)))
        spending.save(bought, photos)
        val saved = spending.watchAll().first().single()
        assertEquals(bought.copy(id = saved.spending.id), saved.spending)
        assertEquals(listOf("b", "a"), saved.photos.sortedBy { it.place }.map { it.file })
        assertEquals(listOf<Byte>(1, 2), saved.photos.first { it.file == "b" }.key.toList())
        val parts = listOf(Split(0, 0, Category.HOME, 100), Split(0, 1, Category.CLOTHES, 50))
        spending.save(saved.spending.copy(amount = 1_000), photos, parts)
        assertEquals(
            listOf(Category.GROCERIES to 850L, Category.HOME to 100L, Category.CLOTHES to 50L),
            spending.watchAll().first().single().parts.map { it.first to it.second.pence },
        )
        spending.save(saved.spending.copy(amount = 1), listOf(photos[1]))
        assertEquals(emptyList(), spending.watchAll().first().single().splits)
        assertEquals(listOf("a"), spending.photoFiles())
        spending.delete(saved.spending.id)
        assertEquals(emptyList(), spending.photoFiles())
    }
}
