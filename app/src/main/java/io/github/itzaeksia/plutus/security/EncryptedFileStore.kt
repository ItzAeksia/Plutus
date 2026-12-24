package io.github.itzaeksia.plutus.security

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID

/**
 * Stores receipt photos encrypted at rest.
 *
 * Each file has its own random key, which the caller stores in the encrypted database alongside the
 * document record. Deleting the record (or the database key) makes the file unreadable even if the
 * file deletion fails. The file id is bound to the ciphertext as associated data, so files can't be
 * swapped between records.
 */
class EncryptedFileStore(
    private val directory: File,
    private val aead: StreamingAead,
) {
    data class StoredFile(val id: String, val key: ByteArray, val sizeBytes: Long) {
        override fun equals(other: Any?) = other is StoredFile && other.id == id
        override fun hashCode() = id.hashCode()
        override fun toString() = "StoredFile($id)"
    }

    fun write(input: InputStream): StoredFile {
        directory.mkdirs()
        val id = UUID.randomUUID().toString()
        val key = aead.newKey()
        val target = fileFor(id)
        val tmp = File(directory, "$id.tmp")
        try {
            tmp.outputStream().buffered().use { out -> aead.encrypt(input, out, key, id.toByteArray()) }
            if (!tmp.renameTo(target)) throw IOException("Could not store document")
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
        return StoredFile(id, key, target.length())
    }

    /** Decrypts a whole document into memory. Documents are size-limited at import, so this is bounded. */
    fun readAll(id: String, key: ByteArray): ByteArray {
        val file = fileFor(id)
        if (!file.exists()) throw IOException("Document not found")
        return ByteArrayOutputStream().also { out ->
            file.inputStream().buffered().use { aead.decrypt(it, out, key, id.toByteArray()) }
        }.toByteArray()
    }

    fun exists(id: String): Boolean = fileFor(id).exists()

    fun delete(id: String): Boolean = fileFor(id).delete()

    /** Removes anything not in [keep], such as photos left behind when the app was closed half way through. */
    fun keepOnly(keep: Set<String>) {
        directory.listFiles()?.forEach { if (it.name.removeSuffix(".enc") !in keep) it.delete() }
    }

    /** Removes every stored document, including stray temp files. */
    fun deleteAll() {
        directory.listFiles()?.forEach { it.delete() }
    }

    private fun fileFor(id: String): File {
        require(ID_PATTERN.matches(id)) { "Invalid document id" }
        return File(directory, "$id.enc")
    }

    private companion object {
        val ID_PATTERN = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
    }
}
