package io.github.itzaeksia.plutus.security

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Chunked AES-256-GCM for document files.
 *
 * Why chunked: Android's GCM CipherInputStream buffers the whole file before authenticating, which is
 * slow and memory-hungry for multi-page scans. Each chunk is authenticated on its own, and the nonce
 * encodes both the chunk index and a "final chunk" flag, so reordering, dropping or truncating chunks
 * is detected (the STREAM construction).
 *
 * File layout:
 *   magic "PLU1" (4) | nonce prefix (7) | chunk 0 | chunk 1 | ... | final chunk
 *   each chunk = ciphertext of up to [CHUNK_SIZE] plaintext bytes + 16-byte tag
 *   nonce(i) = prefix (7) | big-endian i (4) | final flag (1)
 * The header is bound into every chunk as additional authenticated data, together with caller AAD.
 */
class StreamingAead(private val random: SecureRandom = SecureRandom()) {

    fun newKey(): ByteArray = ByteArray(KEY_SIZE).also(random::nextBytes)

    fun encrypt(input: InputStream, output: OutputStream, key: ByteArray, associatedData: ByteArray = ByteArray(0)) {
        requireKey(key)
        val prefix = ByteArray(NONCE_PREFIX_SIZE).also(random::nextBytes)
        val header = MAGIC + prefix
        output.write(header)
        val aad = header + associatedData
        val source = PushbackInputStream(input, 1)
        val buffer = ByteArray(CHUNK_SIZE)
        var index = 0
        while (true) {
            val read = readFully(source, buffer)
            val isFinal = read < CHUNK_SIZE || isAtEnd(source)
            val cipher = cipher(Cipher.ENCRYPT_MODE, key, nonce(prefix, index, isFinal), aad)
            output.write(cipher.doFinal(buffer, 0, read))
            if (isFinal) break
            index = Math.addExact(index, 1)
        }
        output.flush()
    }

    /** Decrypts into [output]. Throws [DecryptionException] if the data was altered, truncated, or the key is wrong. */
    fun decrypt(input: InputStream, output: OutputStream, key: ByteArray, associatedData: ByteArray = ByteArray(0)) {
        requireKey(key)
        val data = DataInputStream(input)
        val header = ByteArray(HEADER_SIZE)
        try {
            data.readFully(header)
        } catch (e: EOFException) {
            throw DecryptionException("File is too short to be an encrypted document", e)
        }
        if (!header.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw DecryptionException("Not a Plutus encrypted file")
        val prefix = header.copyOfRange(MAGIC.size, HEADER_SIZE)
        val aad = header + associatedData
        val source = PushbackInputStream(input, 1)
        val buffer = ByteArray(CHUNK_SIZE + TAG_SIZE)
        var index = 0
        while (true) {
            val read = readFully(source, buffer)
            if (read < TAG_SIZE) throw DecryptionException("Encrypted file is truncated")
            val isFinal = read < buffer.size || isAtEnd(source)
            val plain = try {
                cipher(Cipher.DECRYPT_MODE, key, nonce(prefix, index, isFinal), aad).doFinal(buffer, 0, read)
            } catch (e: GeneralSecurityException) {
                throw DecryptionException("Encrypted file failed authentication", e)
            }
            output.write(plain)
            if (isFinal) break
            index = Math.addExact(index, 1)
        }
        output.flush()
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, aad: ByteArray): Cipher =
        Cipher.getInstance(TRANSFORMATION).apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_SIZE * 8, nonce))
            updateAAD(aad)
        }

    private fun nonce(prefix: ByteArray, index: Int, isFinal: Boolean): ByteArray =
        ByteBuffer.allocate(NONCE_SIZE).put(prefix).putInt(index).put(if (isFinal) 1 else 0).array()

    private fun requireKey(key: ByteArray) {
        require(key.size == KEY_SIZE) { "Key must be $KEY_SIZE bytes" }
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val n = input.read(buffer, total, buffer.size - total)
            if (n < 0) break
            total += n
        }
        return total
    }

    private fun isAtEnd(input: PushbackInputStream): Boolean {
        val next = input.read()
        if (next < 0) return true
        input.unread(next)
        return false
    }

    companion object {
        const val KEY_SIZE = 32
        const val CHUNK_SIZE = 64 * 1024
        const val TAG_SIZE = 16
        private const val NONCE_PREFIX_SIZE = 7
        private const val NONCE_SIZE = 12
        private val MAGIC = byteArrayOf('P'.code.toByte(), 'L'.code.toByte(), 'U'.code.toByte(), '1'.code.toByte())
        private val HEADER_SIZE = MAGIC.size + NONCE_PREFIX_SIZE
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

class DecryptionException(message: String, cause: Throwable? = null) : IOException(message, cause)
