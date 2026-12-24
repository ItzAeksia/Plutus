package io.github.itzaeksia.plutus.data

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.Income
import io.github.itzaeksia.plutus.model.Item
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.Schedule
import io.github.itzaeksia.plutus.model.Spending
import io.github.itzaeksia.plutus.model.Split
import io.github.itzaeksia.plutus.receipt.Photos
import io.github.itzaeksia.plutus.security.PasswordBox
import io.github.itzaeksia.plutus.security.WrongPasswordException
import io.github.itzaeksia.plutus.theme.Palette
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

/** A backup has to work on the day it's needed. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class BackupTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val today = LocalDate.parse("2027-01-14")
    private val photos = Photos(context)
    private val settings = SettingsStore(context)
    private val box = PasswordBox(rounds = 1_000)
    private val open = mutableListOf<PlutusDatabase>()

    private fun database() = Room.inMemoryDatabaseBuilder(context, PlutusDatabase::class.java).allowMainThreadQueries().build().also { open += it }

    @After
    fun close() {
        open.forEach { it.close() }
        photos.deleteAll()
    }

    private suspend fun filled() = database().also { database ->
        database.items().add(Item(name = "Rent; DROP TABLE items", kind = Kind.BILL, amount = 82_500, currency = "GBP", category = Category.HOUSING, schedule = Schedule(anchor = today), notes = "\uD83C\uDFE0 £"), today)
        database.pay().save(Income(name = "Shop", amount = 150_000, schedule = Schedule(anchor = today)), null)
        database.spending().save(Spending(shop = "Tesco", amount = 1_000, category = Category.GROCERIES, date = today, returnBy = today.plusDays(28)), listOf(photos.put(byteArrayOf(7, 8, 9))), listOf(Split(0, 0, Category.HOME, 400)))
    }

    private fun save(database: PlutusDatabase, withPhotos: Boolean = true) = ByteArrayOutputStream().also { Backup(database, photos, settings, box).save(it, "a password", withPhotos) }.toByteArray()
    private fun restore(database: PlutusDatabase, file: ByteArray, password: String = "a password") = Backup(database, photos, settings, box).restore({ file.inputStream() }, password)

    @Test
    fun `everything comes back on another phone`() = runTest {
        val old = filled()
        settings.change { it.copy(night = Palette.POSEIDON, textScale = 1.2f, remind = "3", lock = true) }
        val file = save(old)
        settings.change { Settings() }
        val new = database()
        new.items().add(Item(name = "In the way", kind = Kind.BILL, amount = 1, currency = "GBP", category = Category.OTHER, schedule = Schedule(anchor = today)), today)
        restore(new, file)
        assertEquals(old.items().watchAll().first(), new.items().watchAll().first())
        assertEquals(old.pay().watchIncomes().first(), new.pay().watchIncomes().first())
        val bought = new.spending().watchAll().first().single()
        assertEquals(old.spending().watchAll().first().single().let { it.spending to it.splits }, bought.spending to bought.splits)
        assertContentEquals(byteArrayOf(7, 8, 9), photos.raw(bought.photos.single()))
        assertEquals(Settings(night = Palette.POSEIDON, textScale = 1.2f, remind = "3"), settings.settings.value)
    }

    @Test
    fun `photos can be left out`() = runTest {
        val new = database()
        restore(new, save(filled(), withPhotos = false))
        assertEquals(emptyList(), new.spending().watchAll().first().single().photos)
    }

    @Test
    fun `a bad file or password changes nothing`() = runTest {
        val database = filled()
        val before = database.items().watchAll().first()
        val file = save(database)
        assertFailsWith<WrongPasswordException> { restore(database, file, "not it") }
        assertFailsWith<Exception> { restore(database, file.copyOf(file.size - 5)) }
        val rubbish = ByteArrayOutputStream().also { box.seal(it, "a password") { out -> out.write("not a zip".toByteArray()) } }.toByteArray()
        assertFailsWith<Exception> { restore(database, rubbish) }
        assertEquals(before, database.items().watchAll().first())
        assertContentEquals(byteArrayOf(7, 8, 9), photos.raw(database.spending().watchAll().first().single().photos.single()))
    }

    private fun handmade(version: Int, tables: String) = ByteArrayOutputStream().also { out ->
        box.seal(out, "a password") { plain ->
            java.util.zip.ZipOutputStream(plain).use { zip ->
                zip.putNextEntry(java.util.zip.ZipEntry("plutus.json"))
                zip.write("""{"format":1,"version":$version,"tables":$tables}""".toByteArray())
            }
        }
    }.toByteArray()

    @Test
    fun `an older backup gets starting values for what's new, and a newer one is refused`() = runTest {
        val database = filled()
        val old = """{"items":[{"id":7,"name":"Rent","kind":"BILL","amount":82550,"currency":"GBP","category":"HOUSING","repeatUnit":"MONTH","repeatEvery":1,"anchor":20845,"startsOnAnchor":0,"paymentMethod":"","cancelLink":"","notes":"","status":"ACTIVE","archived":0}],"nonsense":[{"a":1}]}"""
        assertFailsWith<NewerBackupException> { restore(database, handmade(99, old)) }
        assertEquals("Rent; DROP TABLE items", database.items().watchAll().first().single().item.name)
        restore(database, handmade(1, old))
        val item = database.items().watchAll().first().single().item
        assertEquals(Item(7, "Rent", Kind.BILL, 82_550, "GBP", Category.HOUSING, Schedule(anchor = LocalDate.ofEpochDay(20_845))), item)
        assertEquals(emptyList(), database.spending().watchAll().first())
    }
}
