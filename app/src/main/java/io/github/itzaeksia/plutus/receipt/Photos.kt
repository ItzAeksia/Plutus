package io.github.itzaeksia.plutus.receipt

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import io.github.itzaeksia.plutus.model.Photo
import io.github.itzaeksia.plutus.security.EncryptedFileStore
import io.github.itzaeksia.plutus.security.StreamingAead
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlin.math.max

/** Brings photos in, keeps them encrypted, and reads them. Everything here is slow, so never on the main thread. */
class Photos(private val context: Context) {
    private val store = EncryptedFileStore(File(context.noBackupFilesDir, "receipts"), StreamingAead())
    private val snaps = File(context.cacheDir, "snaps")

    /** An empty file for the phone's camera app to fill. */
    fun newSnap(): File {
        snaps.mkdirs()
        return File(snaps, "receipt.jpg").apply { delete() }
    }

    /**
     * Shrinks a photo, turns it the right way up and stores it encrypted. Redrawing it also leaves behind
     * where and when it was taken, and which phone took it.
     */
    fun import(uri: Uri): Photo {
        val raw = context.contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > LARGEST) throw IOException("Photo too large")
            }
            out.toByteArray()
        } ?: throw IOException("Photo not found")
        dropSnaps()
        val bitmap = decode(raw, LONGEST) ?: throw IOException("Not a photo")
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
        bitmap.recycle()
        val stored = store.write(ByteArrayInputStream(jpeg))
        return Photo(stored.id, stored.key)
    }

    fun open(photo: Photo, longest: Int = LONGEST): Bitmap? = try {
        decode(store.readAll(photo.file, photo.key), longest)
    } catch (e: Exception) {
        null
    }

    /** The picture itself, for a backup. */
    fun raw(photo: Photo): ByteArray? = try {
        store.readAll(photo.file, photo.key)
    } catch (e: Exception) {
        null
    }

    /** One from a backup, stored under a new key. */
    fun put(picture: ByteArray): Photo = store.write(ByteArrayInputStream(picture)).let { Photo(it.id, it.key) }

    fun forget(photos: Collection<Photo>) = forgetFiles(photos.map { it.file })

    fun forgetFiles(files: Collection<String>) = files.forEach { store.delete(it) }

    /** Snaps aren't encrypted until they're brought in, so none are left lying about. */
    fun dropSnaps() {
        snaps.listFiles()?.forEach { it.delete() }
    }

    fun keepOnly(files: Set<String>) {
        store.keepOnly(files)
        // One from the last hour may still be on its way in from the camera app.
        snaps.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 60 * 60 * 1000 }?.forEach { it.delete() }
    }

    fun deleteAll() {
        store.deleteAll()
        dropSnaps()
    }

    /** Reads photos of one receipt, top to bottom, as if they were a single long one. */
    fun read(photos: List<Photo>, today: LocalDate, stillWanted: () -> Boolean): ReceiptReading {
        val snippets = mutableListOf<Snippet>()
        val files = ReaderFiles(asset("find.onnx"), asset("read.onnx"), asset("letters.txt").toString(Charsets.UTF_8))
        TextReader(files).use { reader ->
            var down = 0f
            for (photo in photos) {
                val bitmap = open(photo) ?: continue
                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
                val picture = Picture(bitmap.width, bitmap.height, pixels)
                bitmap.recycle()
                val found = reader.read(picture, stillWanted)
                snippets += found.map { it.copy(leftY = it.leftY + down, rightY = it.rightY + down) }
                down += (found.maxOfOrNull { it.centreY } ?: 0f) + 0.1f
            }
        }
        return ReceiptReader.read(snippets, today)
    }

    private fun asset(name: String) = context.assets.open("reader/$name").use { it.readBytes() }

    private fun decode(bytes: ByteArray, longest: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 0 || size.outHeight <= 0) return null
        var sample = 1
        while (max(size.outWidth, size.outHeight) / (sample * 2) >= longest) sample *= 2
        val rough = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = minOf(1f, longest / max(rough.width, rough.height).toFloat())
        val turn = Matrix().apply { postScale(scale, scale) }
        when (ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> turn.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> turn.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> turn.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> turn.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> turn.postScale(1f, -1f)
        }
        val turned = Bitmap.createBitmap(rough, 0, 0, rough.width, rough.height, turn, true)
        if (!turned.hasAlpha()) return turned
        // See-through pictures, such as downloaded receipts, are put on white or the text could vanish.
        return Bitmap.createBitmap(turned.width, turned.height, Bitmap.Config.ARGB_8888).also {
            it.setHasAlpha(false)
            Canvas(it).apply { drawColor(Color.WHITE); drawBitmap(turned, 0f, 0f, null) }
        }
    }

    private companion object {
        const val LONGEST = 2000
        const val LARGEST = 60 * 1024 * 1024
    }
}
