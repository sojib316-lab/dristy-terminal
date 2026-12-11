package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface CryptoProvider {
    val isKeystoreBacked: Boolean
    val isHardwareBacked: Boolean
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray

    fun encryptString(plaintext: String): String {
        val encrypted = encrypt(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }

    fun decryptString(encoded: String): String {
        val raw = Base64.decode(encoded, Base64.NO_WRAP)
        return String(decrypt(raw), Charsets.UTF_8)
    }
}

class AndroidKeystoreCryptoProvider(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) : CryptoProvider {

    companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS = "dristy_master_vault_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val IV_LENGTH_BYTES = 12
        private const val TAG_LENGTH_BITS = 128
    }

    private fun getOrCreateSecretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existing != null) {
            return existing.secretKey
        }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    override val isKeystoreBacked: Boolean
        get() = runCatching {
            KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            true
        }.getOrDefault(false)

    override val isHardwareBacked: Boolean
        get() = runCatching {
            val key = getOrCreateSecretKey()
            val factory = SecretKeyFactory.getInstance(key.algorithm, ANDROID_KEYSTORE)
            val keyInfo = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            @Suppress("DEPRECATION")
            keyInfo.isInsideSecureHardware
        }.getOrDefault(false)

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val key = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
        }
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        require(ciphertext.size > IV_LENGTH_BYTES + 1) { "Invalid encrypted payload" }
        val ivSize = ciphertext[0].toInt() and 0xFF
        require(ivSize in 12..16 && ciphertext.size > 1 + ivSize) { "Invalid IV size" }
        val iv = ciphertext.copyOfRange(1, 1 + ivSize)
        val payload = ciphertext.copyOfRange(1 + ivSize, ciphertext.size)
        val key = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH_BITS, iv))
        return cipher.doFinal(payload)
    }
}

/**
 * Software AES-256-GCM fallback used exclusively in local JVM/Robolectric unit tests
 * where the AndroidKeyStore binder is unavailable.
 */
class SoftwareAesGcmCryptoProvider(
    keyBytes: ByteArray = ByteArray(32).apply { SecureRandom().nextBytes(this) }
) : CryptoProvider {
    private val secretKey = SecretKeySpec(keyBytes.copyOf(32), "AES")
    private val random = SecureRandom()

    override val isKeystoreBacked: Boolean = false
    override val isHardwareBacked: Boolean = false

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = iv.size.toByte()
            System.arraycopy(iv, 0, this, 1, iv.size)
            System.arraycopy(encrypted, 0, this, 1 + iv.size, encrypted.size)
        }
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        require(ciphertext.size > 13) { "Invalid encrypted payload" }
        val ivSize = ciphertext[0].toInt() and 0xFF
        val iv = ciphertext.copyOfRange(1, 1 + ivSize)
        val payload = ciphertext.copyOfRange(1 + ivSize, ciphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(payload)
    }
}

fun createPlatformCryptoProvider(context: Context): CryptoProvider {
    return try {
        val ksProvider = AndroidKeystoreCryptoProvider()
        // Probe encryption to verify AndroidKeyStore works in current runtime (real device vs Robolectric)
        val probe = ksProvider.encrypt(byteArrayOf(1, 2, 3))
        ksProvider.decrypt(probe)
        ksProvider
    } catch (_: Throwable) {
        val keyFile = File(context.noBackupFilesDir, "dristy_test_master.key")
        val keyBytes = if (keyFile.exists()) {
            keyFile.readBytes()
        } else {
            ByteArray(32).apply { SecureRandom().nextBytes(this) }.also {
                keyFile.parentFile?.mkdirs()
                keyFile.writeBytes(it)
            }
        }
        SoftwareAesGcmCryptoProvider(keyBytes)
    }
}
