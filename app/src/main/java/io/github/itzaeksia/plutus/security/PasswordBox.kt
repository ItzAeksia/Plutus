package io.github.itzaeksia.plutus.security

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.concurrent.thread

class WrongPasswordException : IOException("Wrong password")

/** Not a backup at all, or one that has been cut short or changed. */
class DamagedBackupException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * A file locked with a password, for backups. The password is stretched with PBKDF2, slowly on purpose so
 * guessing is slow too, and the contents are locked with [StreamingAead].
 *
 * Layout: magic "PLUTUSB1" (8) | rounds (4) | salt (16) | password check (16) | locked contents.
 * Everything before the contents is tied to them, so none of it can be changed unnoticed.
 */
class PasswordBox(private val rounds: Int = 600_000, private val random: SecureRandom = SecureRandom(), private val aead: StreamingAead = StreamingAead()) {

    /** Nothing readable is ever written to storage: [write]'s output is locked on its way through. */
    fun seal(output: OutputStream, password: String, write: (OutputStream) -> Unit) {
        val salt = ByteArray(SALT).also(random::nextBytes)
        val keys = keys(password, salt, rounds)
        val header = MAGIC + int(rounds) + salt + keys.check
        output.write(header)
        val pipe = PipedInputStream(PIPE)
        val end = PipedOutputStream(pipe)
        var failed: Throwable? = null
        val writer = thread(name = "backup") {
            try {
                BufferedOutputStream(end).use(write)
            } catch (e: Throwable) {
                failed = e
                runCatching { end.close() }
            }
        }
        try {
            pipe.use { aead.encrypt(it, output, keys.contents, header) }
        } finally {
            writer.join()
        }
        failed?.let { throw IOException("Couldn't write the backup", it) }
        output.flush()
    }

    /** Reads the whole file through without keeping any of it, to be sure of it before anything is replaced. */
    fun verify(input: InputStream, password: String) = unlock(input, password, object : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    })

    fun <T> open(input: InputStream, password: String, read: (InputStream) -> T): T {
        val pipe = PipedInputStream(PIPE)
        val end = PipedOutputStream(pipe)
        var failed: Throwable? = null
        val unlocker = thread(name = "restore") {
            try {
                end.use { unlock(input, password, it) }
            } catch (e: Throwable) {
                failed = e
            }
        }
        val result = try {
            val stream = BufferedInputStream(pipe)
            read(stream).also {
                // Anything after what was wanted still has to check out.
                val rest = ByteArray(8192)
                while (stream.read(rest) >= 0) Unit
            }
        } catch (e: Throwable) {
            pipe.close()
            unlocker.join()
            throw failed?.takeIf { it is WrongPasswordException || it is DamagedBackupException } ?: e
        }
        unlocker.join()
        failed?.let { throw it }
        return result
    }

    private fun unlock(input: InputStream, password: String, output: OutputStream) {
        val header = ByteArray(HEADER)
        try {
            DataInputStream(input).readFully(header)
        } catch (e: EOFException) {
            throw DamagedBackupException("Too short", e)
        }
        if (!header.copyOf(MAGIC.size).contentEquals(MAGIC)) throw DamagedBackupException("Not a Plutus backup")
        val rounds = DataInputStream(header.inputStream(MAGIC.size, 4)).readInt()
        // A made-up number could otherwise keep the phone busy for hours.
        if (rounds !in 1_000..5_000_000) throw DamagedBackupException("Unknown settings")
        val salt = header.copyOfRange(MAGIC.size + 4, MAGIC.size + 4 + SALT)
        val keys = keys(password, salt, rounds)
        if (!MessageDigest.isEqual(keys.check, header.copyOfRange(HEADER - CHECK, HEADER))) throw WrongPasswordException()
        try {
            aead.decrypt(input, output, keys.contents, header)
        } catch (e: DecryptionException) {
            throw DamagedBackupException("Changed or cut short", e)
        }
    }

    private class Keys(val contents: ByteArray, val check: ByteArray)

    private fun keys(password: String, salt: ByteArray, rounds: Int): Keys {
        // An accented letter can be typed in two ways that look the same.
        val spec = PBEKeySpec(Normalizer.normalize(password, Normalizer.Form.NFC).toCharArray(), salt, rounds, 256)
        val master = try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
        fun part(name: String) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(master, "HmacSHA256")); doFinal(name.toByteArray()) }
        return Keys(part("contents"), part("check").copyOf(CHECK))
    }

    private fun int(value: Int): ByteArray = java.io.ByteArrayOutputStream().also { DataOutputStream(it).writeInt(value) }.toByteArray()

    private companion object {
        val MAGIC = "PLUTUSB1".toByteArray()
        const val SALT = 16
        const val CHECK = 16
        const val HEADER = 8 + 4 + SALT + CHECK
        const val PIPE = 256 * 1024
    }
}
