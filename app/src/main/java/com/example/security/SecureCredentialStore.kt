package com.example.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/**
 * Encrypted local vault backed by Android Keystore AES-256-GCM.
 * Passwords, passphrases, and raw private keys are stored encrypted inside noBackupFilesDir
 * and never persisted in Room database tables or logged.
 */
class SecureCredentialStore(
    private val context: Context,
    private val cryptoProvider: CryptoProvider = createPlatformCryptoProvider(context)
) {
    private val mutex = Mutex()
    private val vaultDir: File by lazy {
        File(context.noBackupFilesDir, "dristy_vault").apply { mkdirs() }
    }

    val isKeystoreBacked: Boolean
        get() = cryptoProvider.isKeystoreBacked

    val isHardwareBacked: Boolean
        get() = cryptoProvider.isHardwareBacked

    private fun safeFileName(token: String): String {
        val sanitized = token.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return "$sanitized.enc"
    }

    private fun secretFile(token: String): File = File(vaultDir, safeFileName(token))

    suspend fun saveServerPassword(serverId: String, password: String) {
        writeEncrypted("srv_pwd_$serverId", password.toByteArray(Charsets.UTF_8))
    }

    suspend fun getServerPassword(serverId: String): String? {
        return readEncrypted("srv_pwd_$serverId")?.toString(Charsets.UTF_8)
    }

    suspend fun deleteServerPassword(serverId: String) {
        deleteEntry("srv_pwd_$serverId")
    }

    suspend fun saveServerPassphrase(serverId: String, passphrase: String) {
        writeEncrypted("srv_pp_$serverId", passphrase.toByteArray(Charsets.UTF_8))
    }

    suspend fun getServerPassphrase(serverId: String): String? {
        return readEncrypted("srv_pp_$serverId")?.toString(Charsets.UTF_8)
    }

    suspend fun deleteServerPassphrase(serverId: String) {
        deleteEntry("srv_pp_$serverId")
    }

    suspend fun saveKeyPassphrase(keyId: String, passphrase: String) {
        writeEncrypted("key_pp_$keyId", passphrase.toByteArray(Charsets.UTF_8))
    }

    suspend fun getKeyPassphrase(keyId: String): String? {
        return readEncrypted("key_pp_$keyId")?.toString(Charsets.UTF_8)
    }

    suspend fun deleteKeyPassphrase(keyId: String) {
        deleteEntry("key_pp_$keyId")
    }

    suspend fun savePrivateKeyMaterial(keyId: String, rawKeyContent: String) {
        writeEncrypted("key_mat_$keyId", rawKeyContent.toByteArray(Charsets.UTF_8))
    }

    suspend fun getPrivateKeyMaterial(keyId: String): String? {
        return readEncrypted("key_mat_$keyId")?.toString(Charsets.UTF_8)
    }

    suspend fun deleteKeyMaterial(keyId: String) {
        deleteEntry("key_mat_$keyId")
        deleteEntry("key_pp_$keyId")
    }

    suspend fun clearServerSecrets(serverId: String) {
        deleteEntry("srv_pwd_$serverId")
        deleteEntry("srv_pp_$serverId")
    }

    suspend fun wipeAllSecrets() = mutex.withLock {
        vaultDir.listFiles()?.forEach { file ->
            runCatching {
                val len = file.length().toInt().coerceAtLeast(0)
                if (len > 0) {
                    file.writeBytes(ByteArray(len))
                }
                file.delete()
            }
        }
    }

    fun countStoredEntries(): Int {
        return vaultDir.listFiles()?.count { it.name.endsWith(".enc") } ?: 0
    }

    private suspend fun writeEncrypted(token: String, plainBytes: ByteArray) = mutex.withLock {
        val file = secretFile(token)
        val encrypted = cryptoProvider.encrypt(plainBytes)
        file.parentFile?.mkdirs()
        file.writeBytes(encrypted)
    }

    private suspend fun readEncrypted(token: String): ByteArray? = mutex.withLock {
        val file = secretFile(token)
        if (!file.exists()) return@withLock null
        return@withLock runCatching {
            cryptoProvider.decrypt(file.readBytes())
        }.getOrNull()
    }

    private suspend fun deleteEntry(token: String) = mutex.withLock {
        val file = secretFile(token)
        if (file.exists()) {
            runCatching {
                val len = file.length().toInt().coerceAtLeast(0)
                if (len > 0) file.writeBytes(ByteArray(len))
                file.delete()
            }
        }
    }
}

class SecureClipboardHelper(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var clearJob: Job? = null

    fun copyText(
        label: String,
        text: String,
        isSensitive: Boolean = false,
        autoClearSeconds: Int = 30
    ) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = ClipData.newPlainText(label, text)
        if (isSensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            clip.description.extras = PersistableBundle().apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                } else {
                    putBoolean("android.content.extra.IS_SENSITIVE", true)
                }
            }
        }
        clipboard.setPrimaryClip(clip)
        clearJob?.cancel()
        if (autoClearSeconds > 0) {
            clearJob = scope.launch {
                delay(autoClearSeconds * 1000L)
                clearClipboard()
            }
        }
    }

    fun clearClipboard() {
        clearJob?.cancel()
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }
}
