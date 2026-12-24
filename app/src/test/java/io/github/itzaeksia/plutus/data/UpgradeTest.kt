package io.github.itzaeksia.plutus.data

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.EventType
import io.github.itzaeksia.plutus.model.Item
import io.github.itzaeksia.plutus.model.Kind
import io.github.itzaeksia.plutus.model.RepeatUnit
import io.github.itzaeksia.plutus.model.Schedule
import io.github.itzaeksia.plutus.model.Spending
import java.io.File
import java.time.LocalDate
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Updating the app must never lose or change what someone has entered. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class UpgradeTest {
    @Test
    fun `data from 0_1_0 comes through unchanged`() = upgrade(1)

    @Test
    fun `data from 0_2_0 comes through unchanged`() = upgrade(2, ::withPay)

    @Test
    fun `data from 0_3_0 comes through unchanged`() = upgrade(3) { old ->
        withPay(old)
        old.execSQL("INSERT INTO prices (id, itemId, start, amount) VALUES (1, 7, 21000, 90000)")
        old.execSQL("INSERT INTO cards (id, name, expires) VALUES (1, 'Monzo', 21000)")
    }

    @Test
    fun `data from 0_4_0 comes through unchanged`() = upgrade(4) { old ->
        withPay(old)
        old.execSQL("INSERT INTO spending (id, shop, amount, currency, category, date, paymentMethod, notes, addedAt) VALUES (2, 'Tesco', 4083, 'GBP', 'GROCERIES', 20811, 'Monzo', '', 5)")
        old.execSQL("INSERT INTO photos (file, `key`, spendingId, place) VALUES ('a', x'0102', 2, 0)")
    }

    private fun withPay(old: SQLiteDatabase) {
        old.execSQL("INSERT INTO incomes (id, name, amount, currency, isMain, repeatUnit, repeatEvery, anchor, startsOnAnchor) VALUES (4, 'Shop', 150000, 'GBP', 1, 'WEEK', 4, 20845, 0)")
        old.execSQL("INSERT INTO changes (id, incomeId, nominal, date, amount) VALUES (1, 4, 20845, 20844, 0)")
        old.execSQL("INSERT INTO balance (id, amount, currency, date) VALUES (1, -500, 'GBP', 20850)")
    }

    private fun upgrade(version: Int, more: (SQLiteDatabase) -> Unit = {}) = runTest {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val file = context.getDatabasePath("old.db").apply { parentFile!!.mkdirs() }
        val schema = JSONObject(File("schemas/io.github.itzaeksia.plutus.data.PlutusDatabase/$version.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { old ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) {
                val table = tables.getJSONObject(i)
                val name = table.getString("tableName")
                old.execSQL(table.getString("createSql").replace("\${TABLE_NAME}", name))
                val indices = table.optJSONArray("indices") ?: continue
                for (j in 0 until indices.length()) old.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", name))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) old.execSQL(setup.getString(i))
            old.execSQL(
                "INSERT INTO items (id, name, kind, amount, currency, category, repeatUnit, repeatEvery, anchor, startsOnAnchor, paymentMethod, cancelLink, notes, status, archived) " +
                    "VALUES (7, 'Rent', 'BILL', 82550, 'GBP', 'HOUSING', 'WEEK', 4, 20845, 1, 'Monzo', '', 'Flat 2', 'ACTIVE', 0)",
            )
            old.execSQL("INSERT INTO events (id, itemId, type, date) VALUES (3, 7, 'ADDED', 20810)")
            more(old)
            old.version = version
        }
        val database = Room.databaseBuilder(context, PlutusDatabase::class.java, "old.db").allowMainThreadQueries().build()
        val entry = database.items().watchAll().first().single()
        assertEquals(
            Item(
                7, "Rent", Kind.BILL, 82_550, "GBP", Category.HOUSING,
                Schedule(repeatUnit = RepeatUnit.WEEK, repeatEvery = 4, anchor = LocalDate.ofEpochDay(20_845), startsOnAnchor = true),
                paymentMethod = "Monzo", notes = "Flat 2",
            ),
            entry.item,
        )
        assertEquals(listOf(EventType.ADDED), entry.events.map { it.type })
        val incomes = database.pay().watchIncomes().first()
        if (version == 1) assertEquals(emptyList(), incomes) else {
            assertEquals("Shop", incomes.single().income.name)
            assertEquals(listOf<Long?>(0), incomes.single().changes.map { it.amount })
            assertEquals(-500, database.pay().watchBalance().first()?.amount)
        }
        assertEquals(if (version == 3) listOf(90_000L) else emptyList(), entry.prices.map { it.amount })
        assertEquals(if (version == 3) 1 else 0, database.cards().watchAll().first().size)
        val bought = database.spending().watchAll().first()
        if (version < 4) assertEquals(emptyList(), bought) else {
            assertEquals(Spending(2, "Tesco", 4_083, "GBP", Category.GROCERIES, LocalDate.ofEpochDay(20_811), "Monzo", "", 5), bought.single().spending)
            assertEquals(listOf<Byte>(1, 2), bought.single().photos.single().key.toList())
        }
        database.close()
    }
}
