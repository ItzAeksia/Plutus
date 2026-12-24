package io.github.itzaeksia.plutus.security

import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class PasswordBoxTest {
    /** Far fewer rounds than the real thing, so the tests are quick. */
    private val box = PasswordBox(rounds = 1_000)

    private fun seal(contents: ByteArray, password: String = "correct horse") = ByteArrayOutputStream().also { out -> box.seal(out, password) { it.write(contents) } }.toByteArray()
    private fun open(file: ByteArray, password: String = "correct horse") = box.open(file.inputStream(), password) { it.readBytes() }

    @Test
    fun `what goes in comes out, whatever its size`() {
        for (size in listOf(0, 1, 65_536, 1_000_003)) {
            val contents = Random(size).nextBytes(size)
            val file = seal(contents)
            box.verify(file.inputStream(), "correct horse")
            assertContentEquals(contents, open(file), "$size")
        }
    }

    @Test
    fun `nothing readable is left in the file`() = assertFalse(String(seal("Netflix".repeat(1_000).toByteArray()), Charsets.ISO_8859_1).contains("Netflix"))

    @Test
    fun `the wrong password is told apart from a damaged file`() {
        val file = seal(ByteArray(200_000))
        assertFailsWith<WrongPasswordException> { open(file, "Correct horse") }
        assertFailsWith<WrongPasswordException> { box.verify(file.inputStream(), "") }
        assertFailsWith<DamagedBackupException> { box.verify(file.copyOf(file.size - 1).inputStream(), "correct horse") }
        assertFailsWith<DamagedBackupException> { open(file.copyOf(100_000)) }
        assertFailsWith<DamagedBackupException> { open(file.copyOf().also { it[150_000] = (it[150_000] + 1).toByte() }) }
        assertFailsWith<DamagedBackupException> { open("a photo of a cat, not a backup, and longer than the start of one".toByteArray()) }
        assertFailsWith<DamagedBackupException> { open(ByteArray(3)) }
        // An absurd number of rounds is refused rather than tried.
        assertFailsWith<DamagedBackupException> { open(file.copyOf().also { it[8] = 0x7F }) }
    }

    @Test
    fun `accents work however they're typed`() = assertContentEquals(byteArrayOf(1), open(seal(byteArrayOf(1), "caf\u00E9 \uD83D\uDD12"), "cafe\u0301 \uD83D\uDD12"))

    @Test
    fun `a problem while writing isn't mistaken for a finished backup`() {
        assertFailsWith<IOException> { box.seal(ByteArrayOutputStream(), "a") { it.write(1); throw IllegalStateException() } }
    }

    @Test
    fun `stopping half way through reading doesn't hang`() {
        val file = seal(ByteArray(2_000_000))
        assertFailsWith<IllegalStateException> { box.open(file.inputStream(), "correct horse") { it.read(); throw IllegalStateException() } }
    }
}
