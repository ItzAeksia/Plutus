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
import io.github.itzaeksia.plutus.model.Paid
import io.github.itzaeksia.plutus.model.PayCard
import io.github.itzaeksia.plutus.model.Price
import io.github.itzaeksia.plutus.model.Snooze
import io.github.itzaeksia.plutus.model.Photo
import io.github.itzaeksia.plutus.model.Spending
import io.github.itzaeksia.plutus.model.SpendingWithPhotos
import io.github.itzaeksia.plutus.model.Split
import io.github.itzaeksia.plutus.model.Status
import io.github.itzaeksia.plutus.security.DatabaseKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.time.LocalDate
import java.time.LocalDateTime

/** Dates are stored as days since 1970, so they never shift with the clocks or a time zone. */
class Converters {
    @TypeConverter
    fun dateToDay(date: LocalDate?): Long? = date?.toEpochDay()

    @TypeConverter
    fun dayToDate(day: Long?): LocalDate? = day?.let(LocalDate::ofEpochDay)

    @TypeConverter
    fun timeToText(time: LocalDateTime?): String? = time?.toString()

    @TypeConverter
    fun textToTime(text: String?): LocalDateTime? = text?.let(LocalDateTime::parse)
}

@Dao
abstract class ItemDao {
    @Transaction
    @Query("SELECT * FROM items ORDER BY name COLLATE NOCASE, id")
    abstract fun watchAll(): Flow<List<ItemWithEvents>>

    @Query("SELECT * FROM items WHERE id = :id")
    abstract suspend fun find(id: Long): Item?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun put(price: Price)

    @Query("DELETE FROM prices WHERE id = :id")
    abstract suspend fun deletePrice(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun put(paid: Paid)

    @Query("DELETE FROM paid WHERE itemId = :itemId AND nominal = :nominal")
    abstract suspend fun unpay(itemId: Long, nominal: LocalDate)

    @Transaction
    open suspend fun save(item: Item, price: Price?) {
        update(item)
        if (price != null) put(price)
    }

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

@Dao
abstract class CardDao {
    @Query("SELECT * FROM cards ORDER BY expires, name")
    abstract fun watchAll(): Flow<List<PayCard>>

    @Insert
    abstract suspend fun insert(card: PayCard): Long

    @Update
    abstract suspend fun update(card: PayCard)

    @Query("SELECT * FROM cards WHERE id = :id")
    abstract suspend fun find(id: Long): PayCard?

    @Query("DELETE FROM cards WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Query("UPDATE items SET paymentMethod = :new WHERE TRIM(paymentMethod) = TRIM(:old) COLLATE NOCASE")
    abstract suspend fun rename(old: String, new: String)

    /** Renaming a card renames it on everything it pays for, so nothing comes adrift. */
    @Transaction
    open suspend fun save(card: PayCard) {
        val old = find(card.id)
        if (old == null) {
            insert(card.copy(id = 0))
            return
        }
        if (old.name != card.name) rename(old.name, card.name)
        update(card)
    }

    @Query("SELECT * FROM snoozes")
    abstract suspend fun snoozes(): List<Snooze>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun put(snooze: Snooze)

    @Query("DELETE FROM snoozes WHERE name = :name")
    abstract suspend fun unsnooze(name: String)
}

@Dao
abstract class SpendingDao {
    @Transaction
    @Query("SELECT * FROM spending ORDER BY date DESC, id DESC")
    abstract fun watchAll(): Flow<List<SpendingWithPhotos>>

    @Insert
    abstract suspend fun insert(spending: Spending): Long

    @Update
    abstract suspend fun update(spending: Spending)

    @Query("DELETE FROM spending WHERE id = :id")
    abstract suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun put(photo: Photo)

    @Query("DELETE FROM photos WHERE spendingId = :id")
    abstract suspend fun clearPhotos(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun put(split: Split)

    @Query("DELETE FROM splits WHERE spendingId = :id")
    abstract suspend fun clearSplits(id: Long)

    @Query("SELECT file FROM photos")
    abstract suspend fun photoFiles(): List<String>

    @Transaction
    open suspend fun save(spending: Spending, photos: List<Photo>, splits: List<Split> = emptyList()) {
        val id = if (spending.id == 0L) insert(spending) else spending.id.also { update(spending) }
        clearPhotos(id)
        photos.forEachIndexed { index, photo -> put(photo.copy(spendingId = id, place = index)) }
        clearSplits(id)
        splits.forEach { put(it.copy(spendingId = id)) }
    }
}

@Database(
    entities = [Item::class, Event::class, Income::class, Change::class, Balance::class, Price::class, Paid::class, PayCard::class, Snooze::class, Spending::class, Photo::class, Split::class],
    version = 5,
    autoMigrations = [AutoMigration(from = 1, to = 2), AutoMigration(from = 2, to = 3), AutoMigration(from = 3, to = 4), AutoMigration(from = 4, to = 5)],
)
@TypeConverters(Converters::class)
abstract class PlutusDatabase : RoomDatabase() {
    abstract fun items(): ItemDao
    abstract fun pay(): PayDao
    abstract fun cards(): CardDao
    abstract fun spending(): SpendingDao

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
