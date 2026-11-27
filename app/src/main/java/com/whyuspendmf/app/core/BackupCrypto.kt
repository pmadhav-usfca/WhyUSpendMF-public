package com.whyuspendmf.app.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Backup file format (.wusmf), so a backup can move to a new phone:
 *
 *   "WUSMF1" | iterations (int32) | salt (16) | nonce (12) | AES-256-GCM(gzip(json))
 *
 * The key comes from your passphrase with PBKDF2-HMAC-SHA256 (600,000 rounds). The
 * header is authenticated too, so any change to the file is detected on import.
 * Uses only the JDK, so it is tested on the JVM and works the same on every phone.
 */
object BackupCrypto {
    private val MAGIC = "WUSMF1".toByteArray(Charsets.US_ASCII)
    const val ITERATIONS = 600_000
    const val MIN_PASSPHRASE = 12

    class WrongPassphraseOrDamaged : Exception("Wrong passphrase, or the backup file is damaged.")
    class NotABackup : Exception("This isn't a WhyUSpendMF backup file.")

    fun encrypt(plain: ByteArray, passphrase: CharArray, iterations: Int = ITERATIONS): ByteArray {
        require(passphrase.size >= MIN_PASSPHRASE) { "Passphrase must be at least $MIN_PASSPHRASE characters." }
        val rnd = SecureRandom()
        val salt = ByteArray(16).also(rnd::nextBytes)
        val nonce = ByteArray(12).also(rnd::nextBytes)
        val header = ByteBuffer.allocate(MAGIC.size + 4 + 16 + 12)
            .put(MAGIC).putInt(iterations).put(salt).put(nonce).array()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(128, nonce))
        cipher.updateAAD(header)
        return header + cipher.doFinal(gzip(plain))
    }

    fun decrypt(file: ByteArray, passphrase: CharArray): ByteArray {
        val headerLen = MAGIC.size + 4 + 16 + 12
        if (file.size < headerLen + 16 || !file.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw NotABackup()
        val buf = ByteBuffer.wrap(file, MAGIC.size, 4 + 16 + 12)
        val iterations = buf.int
        if (iterations < 100_000 || iterations > 10_000_000) throw NotABackup()
        val salt = ByteArray(16).also { buf.get(it) }
        val nonce = ByteArray(12).also { buf.get(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(passphrase, salt, iterations), GCMParameterSpec(128, nonce))
        cipher.updateAAD(file, 0, headerLen)
        val compressed = try {
            cipher.doFinal(file, headerLen, file.size - headerLen)
        } catch (e: AEADBadTagException) {
            throw WrongPassphraseOrDamaged()
        }
        return gunzip(compressed)
    }

    private fun key(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, 256)
        try {
            val raw = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(raw, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    private fun gzip(b: ByteArray): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(b) } }.toByteArray()

    private fun gunzip(b: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(b)).use { it.readBytes() }
}
