package io.github.itzaeksia.plutus.data

import android.database.Cursor
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.itzaeksia.plutus.model.Photo
import io.github.itzaeksia.plutus.receipt.Photos
import io.github.itzaeksia.plutus.security.DamagedBackupException
import io.github.itzaeksia.plutus.security.PasswordBox
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Made by a later version of Plutus, so there may be things in it this one would lose. */
class NewerBackupException : IOException("Made by a newer version")

/**
 * Saves everything to one locked file, and puts it back. The tables are copied as they are, so nothing is
 * forgotten when a new one is added. A backup from an older version is missing newer columns, which then get
 * the same starting values as they do when the app updates.
 */
class Backup(private val database: PlutusDatabase, private val photos: Photos, private val settings: SettingsStore, private val box: PasswordBox = PasswordBox()) {

    fun save(output: OutputStream, password: String, withPhotos: Boolean) = box.seal(output, password) { plain ->
        ZipOutputStream(plain).use { zip ->
            // Photos are already squeezed.
            zip.setLevel(1)
            val db = database.openHelper.writableDatabase
            val tables = JSONObject()
            for (table in tables(db)) if (table != PHOTOS || withPhotos) tables.put(table, rows(db, table))
            val all = JSONObject().put("format", 1).put("version", db.version).put("settings", JSONObject(settings.export())).put("tables", tables)
            zip.putNextEntry(ZipEntry(DATA))
            zip.write(all.toString().toByteArray())
            zip.closeEntry()
            if (withPhotos) for (photo in stored(db)) {
                val picture = photos.raw(photo) ?: continue
                zip.putNextEntry(ZipEntry("$PHOTOS/${photo.file}.jpg"))
                zip.write(picture)
                zip.closeEntry()
            }
        }
    }

    /** Replaces everything. The file is read right through first, so a bad one changes nothing. */
    fun restore(source: () -> InputStream, password: String) {
        source().use { box.verify(it.buffered(), password) }
        val db = database.openHelper.writableDatabase
        val before = stored(db).map { it.file }.toSet()
        val moved = mutableMapOf<String, Photo>()
        try {
            val all = source().use { file -> box.open(file.buffered(), password) { unpack(it, moved) } }
            if (all.getInt("format") > 1 || all.getInt("version") > db.version) throw NewerBackupException()
            val tables = all.getJSONObject("tables")
            database.runInTransaction {
                // Rows go in table by table, so links between them are only checked at the end.
                db.execSQL("PRAGMA defer_foreign_keys = ON")
                val known = tables(db)
                for (table in known) db.execSQL("DELETE FROM `$table`")
                for (table in known) tables.optJSONArray(table)?.let { fill(db, table, it, moved) }
            }
            all.optJSONObject("settings")?.let { saved -> settings.restore(saved.keys().asSequence().associateWith { saved.get(it) }) }
        } catch (e: JSONException) {
            photos.forget(moved.values)
            throw DamagedBackupException("Can't be read", e)
        } catch (e: Exception) {
            photos.forget(moved.values)
            throw e
        }
        photos.forgetFiles(before)
    }

    private fun unpack(input: InputStream, moved: MutableMap<String, Photo>): JSONObject {
        val zip = ZipInputStream(input)
        var data: JSONObject? = null
        while (true) {
            val entry = zip.nextEntry ?: break
            if (entry.name == DATA) data = JSONObject(read(zip).toString(Charsets.UTF_8))
            else PICTURE.matchEntire(entry.name)?.let { moved[it.groupValues[1]] = photos.put(read(zip)) }
        }
        return data ?: throw DamagedBackupException("Nothing in it")
    }

    private fun read(input: InputStream): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(buffer, 0, n)
            if (out.size() > LARGEST) throw DamagedBackupException("Too large")
        }
        return out.toByteArray()
    }

    private fun tables(db: SupportSQLiteDatabase): List<String> =
        db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ('room_master_table', 'android_metadata') ORDER BY name").use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }

    private fun rows(db: SupportSQLiteDatabase, table: String) = JSONArray().also { rows ->
        db.query("SELECT * FROM `$table`").use { cursor ->
            while (cursor.moveToNext()) {
                val row = JSONObject()
                for (i in 0 until cursor.columnCount) when (cursor.getType(i)) {
                    Cursor.FIELD_TYPE_INTEGER -> row.put(cursor.getColumnName(i), cursor.getLong(i))
                    Cursor.FIELD_TYPE_STRING -> row.put(cursor.getColumnName(i), cursor.getString(i))
                    Cursor.FIELD_TYPE_NULL -> row.put(cursor.getColumnName(i), JSONObject.NULL)
                    // Only photo keys, which are made afresh when it's put back.
                    else -> Unit
                }
                rows.put(row)
            }
        }
    }

    /** Names come from the database, never from the file. Values are only ever passed as values. */
    private fun fill(db: SupportSQLiteDatabase, table: String, rows: JSONArray, moved: Map<String, Photo>) {
        val columns = db.query("PRAGMA table_info(`$table`)").use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            buildList { while (cursor.moveToNext()) add(cursor.getString(name)) }
        }
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val values = columns.filter { row.has(it) }.associateWithTo(mutableMapOf<String, Any?>()) { column ->
                when (val value = row.get(column)) {
                    JSONObject.NULL -> null
                    is Number -> value.toLong()
                    else -> value.toString()
                }
            }
            if (table == PHOTOS) {
                val photo = moved[values["file"]] ?: continue
                values["file"] = photo.file
                values["key"] = photo.key
            }
            if (values.isEmpty()) continue
            db.execSQL(
                "INSERT INTO `$table` (${values.keys.joinToString { "`$it`" }}) VALUES (${values.keys.joinToString { "?" }})",
                values.values.toTypedArray(),
            )
        }
    }

    private fun stored(db: SupportSQLiteDatabase): List<Photo> = db.query("SELECT file, `key` FROM $PHOTOS").use { cursor ->
        buildList { while (cursor.moveToNext()) add(Photo(cursor.getString(0), cursor.getBlob(1))) }
    }

    private companion object {
        const val DATA = "plutus.json"
        const val PHOTOS = "photos"
        const val LARGEST = 60 * 1024 * 1024
        val PICTURE = Regex("""photos/([0-9a-f-]{36})\.jpg""")
    }
}
