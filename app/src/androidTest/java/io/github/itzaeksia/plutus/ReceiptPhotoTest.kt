package io.github.itzaeksia.plutus

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.ExifInterface
import android.net.Uri
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.itzaeksia.plutus.data.Backup
import io.github.itzaeksia.plutus.model.Category
import io.github.itzaeksia.plutus.model.Spending
import io.github.itzaeksia.plutus.receipt.Read
import java.io.File
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** A made-up receipt all the way through: saved as a photo, brought in, encrypted and read by the real networks. */
@RunWith(AndroidJUnit4::class)
class ReceiptPhotoTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as PlutusApp
    private val today = LocalDate.parse("2027-01-14")
    private val file = File(app.cacheDir, "test.jpg")

    @After
    fun tidyUp() {
        app.photos.keepOnly(emptySet())
        file.delete()
    }

    private fun draw(lines: List<String>, quarters: Int = 0) {
        val bitmap = Bitmap.createBitmap(1100, 180 + lines.size * 90, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap).apply { drawColor(Color.rgb(238, 236, 230)) }
        val ink = Paint().apply { color = Color.rgb(40, 40, 48); textSize = 52f; typeface = Typeface.MONOSPACE; isAntiAlias = true }
        lines.forEachIndexed { i, line -> canvas.drawText(line, 90f, 130f + i * 90, ink) }
        val turned = if (quarters == 0) bitmap else Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, android.graphics.Matrix().apply { postRotate(90f * quarters) }, true)
        file.outputStream().use { turned.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    }

    private val shopping = listOf("TESCO", "", "Milk              1.20", "Bread             1.05", "Coffee            3.40", "", "TOTAL            £5.65", "Visa Debit       £5.65", "", "12/01/2027 14:32")

    @Test
    fun aPhotoIsEncryptedAndRead() {
        draw(shopping)
        val photo = app.photos.import(Uri.fromFile(file))
        val stored = File(app.noBackupFilesDir, "receipts").listFiles()!!.single()
        val head = stored.readBytes().take(3)
        assertFalse("Stored as an ordinary photo", head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte())
        val started = System.currentTimeMillis()
        val found = app.photos.read(listOf(photo), today) { true }
        Log.i("Plutus", "Read a receipt in ${System.currentTimeMillis() - started} ms")
        assertEquals(Read("Tesco", true), found.shop)
        assertEquals(565L, found.total?.value?.pence)
        assertTrue(found.total!!.sure)
        assertEquals(LocalDate.parse("2027-01-12"), found.date?.value)
        app.photos.keepOnly(emptySet())
        assertNull(app.photos.open(photo))
    }

    @Test
    fun aSidewaysPhotoIsTurnedAndItsDetailsLeftBehind() {
        draw(shopping, quarters = 3)
        // As phones save them: the picture on its side, with a note saying which way is up, and where it was taken.
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "51/1,30/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            saveAttributes()
        }
        val photo = app.photos.import(Uri.fromFile(file))
        val picture = app.photos.open(photo)!!
        assertEquals(1100, picture.width)
        assertEquals(565L, app.photos.read(listOf(photo), today) { true }.total?.value?.pence)
    }

    /** With the phone's own key store and encrypted database, which the other backup tests don't have. */
    @Test
    fun aBackupComesBackOnTheRealDatabase() = kotlinx.coroutines.runBlocking {
        val dao = app.holder.open()!!.spending()
        val photo = app.photos.put(byteArrayOf(1, 2, 3))
        dao.save(Spending(shop = "Backed up", amount = 1, category = Category.OTHER, date = today), listOf(photo))
        val backup = Backup(app.holder.open()!!, app.photos, app.settings)
        val started = System.currentTimeMillis()
        val saved = java.io.ByteArrayOutputStream().also { backup.save(it, "a password", withPhotos = true) }.toByteArray()
        Log.i("Plutus", "Saved a backup in ${System.currentTimeMillis() - started} ms")
        dao.watchAll().first().forEach { dao.delete(it.spending.id) }
        backup.restore({ saved.inputStream() }, "a password")
        val bought = dao.watchAll().first().single { it.spending.shop == "Backed up" }
        org.junit.Assert.assertArrayEquals(byteArrayOf(1, 2, 3), app.photos.raw(bought.photos.single()))
        dao.delete(bought.spending.id)
    }

    @Test
    fun aLongReceiptInTwoPhotosReadsAsOne() {
        draw(shopping.take(5))
        val top = app.photos.import(Uri.fromFile(file))
        draw(shopping.drop(5))
        val bottom = app.photos.import(Uri.fromFile(file))
        val found = app.photos.read(listOf(top, bottom), today) { true }
        assertEquals("Tesco", found.shop?.value)
        assertEquals(565L, found.total?.value?.pence)
    }
}
