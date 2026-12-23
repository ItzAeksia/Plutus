package io.github.itzaeksia.plutus.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.EventType
import io.github.itzaeksia.plutus.model.Item
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.RepeatUnit
import io.github.itzaeksia.plutus.model.Status
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Same tables and queries as the app, without the encryption, which needs a real phone. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ItemDaoTest {
    private lateinit var database: PlutusDatabase
    private val dao get() = database.items()
    private val today = LocalDate.parse("2026-12-23")
    private val rent = Item(
        name = "Rent", kind = Kind.BILL, amount = 82_550, category = Category.HOUSING, repeatUnit = RepeatUnit.MONTH, repeatEvery = 1,
        anchor = LocalDate.parse("2027-01-31"), startsOnAnchor = true, paymentMethod = "Monzo", cancelLink = "https://example.com", notes = "Flat 2\n£ € 日本",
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
}
