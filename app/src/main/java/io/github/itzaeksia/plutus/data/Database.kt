package io.github.itzaeksia.plutus.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import io.github.itzaeksia.plutus.model.Balance
import io.github.itzaeksia.plutus.model.Change
import io.github.itzaeksia.plutus.model.Event
import io.github.itzaeksia.plutus.model.EventType
import io.github.itzaeksia.plutus.model.Income
import io.github.itzaeksia.plutus.model.IncomeWithChanges
import io.github.itzaeksia.plutus.model.Item
import io.github.itzaeksia.plutus.model.ItemWithEvents
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.security.DatabaseKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.time.LocalDate

/** Dates are stored as days since 1970, so they never shift with the clocks or a time zone. */
class Converters {
    @TypeConverter
    fun dateToDay(date: LocalDate?): Long? = date?.toEpochDay()

    @TypeConverter
    fun dayToDate(day: Long?): LocalDate? = day?.let(LocalDate::ofEpochDay)
}

@Dao
abstract class ItemDao {
    @Transaction
    @Query("SELECT * FROM items ORDER BY name COLLATE NOCASE, id")
    abstract fun watchAll(): Flow<List<ItemWithEvents>>

    @Query("SELECT * FROM items WHERE id = :id")
    abstract suspend fun find(id: Long): Item?

    @Insert
    abstract suspend fun insert(item: Item): Long

    @Update
    abstract suspend fun update(item: Item)

    @Insert
    abstract suspend fun insert(event: Event)

    @Query("DELETE FROM items WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Transaction
    open suspend fun add(item: Item, today: LocalDate): Long {
        val id = insert(item)
        insert(Event(itemId = id, type = EventType.ADDED, date = today))
        return id
    }

    /** Changes the status and records it. Restarting something archived also takes it out of the archive. */
    @Transaction
    open suspend fun setStatus(id: Long, status: Status, today: LocalDate) {
        val item = find(id) ?: return
        if (item.status == status) return
        val event = when (status) {
            Status.PAUSED -> EventType.PAUSED
            Status.CANCELLED -> EventType.CANCELLED
            Status.ACTIVE -> if (item.status == Status.PAUSED) EventType.RESUMED else EventType.RESTARTED
        }
        update(item.copy(status = status, archived = item.archived && status != Status.ACTIVE))
        insert(Event(itemId = id, type = event, date = today))
    }

    @Transaction
    open suspend fun setArchived(id: Long, archived: Boolean, today: LocalDate) {
        val item = find(id) ?: return
        if (item.archived == archived) return
        update(item.copy(archived = archived))
        insert(Event(itemId = id, type = if (archived) EventType.ARCHIVED else EventType.UNARCHIVED, date = today))
    }
}

/** Pay, and changes to single payments or paydays. */
@Dao
abstract class PayDao {
    @Transaction
    @Query("SELECT * FROM incomes ORDER BY id")
    abstract fun watchIncomes(): Flow<List<IncomeWithChanges>>

    @Query("SELECT * FROM balance WHERE id = 1")
    abstract fun watchBalance(): Flow<Balance?>

    @Insert
    abstract suspend fun insert(income: Income): Long

    @Update
    abstract suspend fun update(income: Income)

    @Query("DELETE FROM incomes WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("UPDATE incomes SET isMain = (id = :id)")
    abstract suspend fun setMain(id: Long)

    /** Replaces any earlier change to the same payment. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun put(change: Change)

    @Query("DELETE FROM changes WHERE id = :id")
    abstract suspend fun deleteChange(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun put(balance: Balance)

    @Query("DELETE FROM balance")
    abstract suspend fun clearBalance()

    /** [typed] is the first payday of irregular pay, which has no dates of its own. */
    @Transaction
    open suspend fun save(income: Income, typed: LocalDate?) {
        val id = if (income.id == 0L) insert(income) else income.id.also { update(income) }
        if (typed != null) put(Change(incomeId = id, nominal = typed, date = typed))
    }
}

@Database(
    entities = [Item::class, Event::class, Income::class, Change::class, Balance::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
@TypeConverters(Converters::class)
abstract class PlutusDatabase : RoomDatabase() {
    abstract fun items(): ItemDao
    abstract fun pay(): PayDao

    companion object {
        const val NAME = "plutus.db"
    }
}

/**
 * Opens the encrypted database once, off the main thread. If it can't be read, such as when its key has
 * gone, the app says so instead of crashing or quietly starting again.
 */
class DatabaseHolder(private val context: Context, private val keyStore: DatabaseKeyStore) {
    private var database: PlutusDatabase? = null

    /** The open database, or null if it can't be decrypted. */
    suspend fun open(): PlutusDatabase? = withContext(Dispatchers.IO) {
        synchronized(this@DatabaseHolder) { database ?: build().also { database = it } }
    }

    private fun build(): PlutusDatabase? {
        if (context.getDatabasePath(PlutusDatabase.NAME).exists() && !keyStore.exists()) return null
        val passphrase = try {
            keyStore.getOrCreate()
        } catch (e: Exception) {
            return null
        }
        return try {
            System.loadLibrary("sqlcipher")
            Room.databaseBuilder(context, PlutusDatabase::class.java, PlutusDatabase.NAME)
                .openHelperFactory(SupportOpenHelperFactory(passphrase))
                .build()
                .also { it.openHelper.writableDatabase }
        } catch (e: Exception) {
            null
        }
    }

    /** Deletes the data and its key for good, so a new, empty database can be made. */
    suspend fun wipe() = withContext(Dispatchers.IO) {
        synchronized(this@DatabaseHolder) {
            database?.close()
            database = null
            context.deleteDatabase(PlutusDatabase.NAME)
            keyStore.destroy()
        }
    }
}
