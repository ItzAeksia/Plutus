package io.github.itzaeksia.plutus.security

import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class StreamingAeadTest {

    private val aead = StreamingAead()
    private val key = aead.newKey()
    private val chunk = StreamingAead.CHUNK_SIZE

    private fun encrypt(plain: ByteArray, k: ByteArray = key, aad: ByteArray = ByteArray(0)): ByteArray =
        ByteArrayOutputStream().also { aead.encrypt(ByteArrayInputStream(plain), it, k, aad) }.toByteArray()

    private fun decrypt(cipher: ByteArray, k: ByteArray = key, aad: ByteArray = ByteArray(0)): ByteArray =
        ByteArrayOutputStream().also { aead.decrypt(ByteArrayInputStream(cipher), it, k, aad) }.toByteArray()

    @Test
    fun roundTripsAllChunkBoundaries() {
        listOf(0, 1, 100, chunk - 1, chunk, chunk + 1, 2 * chunk, 3 * chunk + 5).forEach { size ->
            val plain = Random(size).nextBytes(size)
            assertContentEquals(plain, decrypt(encrypt(plain)), "size $size")
        }
    }

    @Test
    fun ciphertextDoesNotContainPlaintext() {
        val plain = "PAYE 241.30 NI 98.12 Tax code 1257L".repeat(50).toByteArray()
        val cipher = encrypt(plain)
        assertFalse(String(cipher, Charsets.ISO_8859_1).contains("PAYE"))
    }

    @Test
    fun sameInputEncryptsDifferentlyEachTime() {
        val plain = ByteArray(1000)
        assertFalse(encrypt(plain).contentEquals(encrypt(plain)))
    }

    @Test
    fun detectsBitFlips() {
        val cipher = encrypt(Random(1).nextBytes(2 * chunk + 10))
        listOf(0, 5, 20, chunk, cipher.size - 1).forEach { position ->
            val tampered = cipher.copyOf().also { it[position] = (it[position].toInt() xor 1).toByte() }
            assertFailsWith<DecryptionException>("flip at $position") { decrypt(tampered) }
        }
    }

    @Test
    fun detectsTruncationAtChunkBoundary() {
        // Two full chunks + a final one; dropping the final chunk must fail, not return a shorter file.
        val plain = Random(2).nextBytes(2 * chunk + 10)
        val cipher = encrypt(plain)
        val header = 11
        val twoChunks = header + 2 * (chunk + StreamingAead.TAG_SIZE)
        assertFailsWith<DecryptionException> { decrypt(cipher.copyOf(twoChunks)) }
        assertFailsWith<DecryptionException> { decrypt(cipher.copyOf(cipher.size - 3)) }
        assertFailsWith<DecryptionException> { decrypt(cipher.copyOf(header)) }
        assertFailsWith<DecryptionException> { decrypt(cipher.copyOf(4)) }
    }

    @Test
    fun detectsReorderedChunks() {
        val plain = Random(3).nextBytes(3 * chunk)
        val cipher = encrypt(plain)
        val header = 11
        val c = chunk + StreamingAead.TAG_SIZE
        val swapped = cipher.copyOfRange(0, header) +
            cipher.copyOfRange(header + c, header + 2 * c) +
            cipher.copyOfRange(header, header + c) +
            cipher.copyOfRange(header + 2 * c, cipher.size)
        assertFailsWith<DecryptionException> { decrypt(swapped) }
    }

    @Test
    fun rejectsWrongKeyAndWrongAssociatedData() {
        val cipher = encrypt(ByteArray(10), aad = "doc-1".toByteArray())
        assertFailsWith<DecryptionException> { decrypt(cipher, k = aead.newKey(), aad = "doc-1".toByteArray()) }
        assertFailsWith<DecryptionException> { decrypt(cipher, aad = "doc-2".toByteArray()) }
    }

    @Test
    fun rejectsForeignFiles() {
        assertFailsWith<DecryptionException> { decrypt("%PDF-1.7 not encrypted at all".toByteArray()) }
    }

    @Test
    fun rejectsBadKeySize() {
        assertFailsWith<IllegalArgumentException> { encrypt(ByteArray(1), k = ByteArray(16)) }
    }
}
