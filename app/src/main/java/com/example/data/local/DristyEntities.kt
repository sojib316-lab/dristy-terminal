package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

enum class AuthType {
    PASSWORD,
    PRIVATE_KEY,
    KEYBOARD_INTERACTIVE,
    PASSWORD_AND_KEY
}

enum class ProxyType {
    NONE,
    HTTP,
    SOCKS5
}

enum class ConnectionStatus {
    SUCCESS,
    FAILED,
    DISCONNECTED
}

enum class KeySourceType {
    IMPORTED_PEM,
    EC2_PEM,
    IMPORTED_PPK,
    GENERATED
}

enum class TransferDirection {
    UPLOAD,
    DOWNLOAD
}

enum class TransferStatus {
    QUEUED,
    IN_PROGRESS,
    COMPLETED,
    FAILED,
    CANCELLED
}

enum class PortForwardType {
    LOCAL,
    REMOTE,
    DYNAMIC_SOCKS
}

enum class TerminalThemeId {
    DRISTY_DARK,
    DRISTY_LIGHT,
    SOLARIZED_DARK,
    MONOKAI
}

enum class CursorStyle {
    BLOCK,
    BAR,
    UNDERLINE
}

enum class AiLanguage {
    ENGLISH,
    BENGALI,
    BILINGUAL
}

@Serializable
@Entity(tableName = "server_profiles")
data class ServerProfileEntity(
    @PrimaryKey val id: String,
    val name: String,
    val hostname: String,
    val port: Int = 22,
    val username: String,
    val authType: AuthType = AuthType.PASSWORD,
    val keyId: String? = null,
    val hasPassword: Boolean = false,
    val hasPassphrase: Boolean = false,
    val connectionTimeoutSec: Int = 15,
    val keepAliveIntervalSec: Int = 30,
    val autoReconnect: Boolean = true,
    val startupCommand: String = "",
    val tagsCsv: String = "",
    val notes: String = "",
    val groupId: String? = null,
    val jumpHostId: String? = null,
    val proxyType: ProxyType = ProxyType.NONE,
    val proxyHost: String = "",
    val proxyPort: Int = 1080,
    val isEc2Preset: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Serializable
@Entity(tableName = "server_groups")
data class ServerGroupEntity(
    @PrimaryKey val id: String,
    val name: String,
    val colorHex: String = "#10B981",
    val description: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "connection_history")
data class ConnectionHistoryEntity(
    @PrimaryKey val id: String,
    val serverId: String?,
    val serverName: String,
    val hostname: String,
    val port: Int,
    val username: String,
    val authType: AuthType,
    val status: ConnectionStatus,
    val errorMessage: String? = null,
    val durationMs: Long = 0L,
    val connectedAt: Long = System.currentTimeMillis(),
    val disconnectedAt: Long? = null
)

@Entity(tableName = "known_hosts")
data class KnownHostEntity(
    @PrimaryKey val id: String, // "$host:$port"
    val host: String,
    val port: Int,
    val keyType: String,
    val fingerprintSha256: String,
    val publicKeyBase64: String,
    val firstSeenAt: Long = System.currentTimeMillis(),
    val lastVerifiedAt: Long = System.currentTimeMillis(),
    val trustedByUser: Boolean = true
)

@Entity(tableName = "key_metadata")
data class KeyMetadataEntity(
    @PrimaryKey val id: String,
    val alias: String,
    val keyType: String,     // RSA, ED25519, ECDSA
    val keyFormat: String,   // OPENSSH, PEM, PKCS8, PPK
    val bitLength: Int,
    val fingerprintSha256: String,
    val hasPassphrase: Boolean,
    val sourceType: KeySourceType,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "favorite_servers")
data class FavoriteServerEntity(
    @PrimaryKey val serverId: String,
    val pinnedAt: Long = System.currentTimeMillis(),
    val sortOrder: Int = 0
)

@Entity(tableName = "terminal_settings")
data class TerminalSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val fontSizeSp: Float = 13f,
    val themeId: TerminalThemeId = TerminalThemeId.DRISTY_DARK,
    val appDarkTheme: Boolean = true,
    val scrollbackLines: Int = 2500,
    val cursorStyle: CursorStyle = CursorStyle.BLOCK,
    val bellVibrate: Boolean = true,
    val keepScreenOn: Boolean = true,
    val biometricLockEnabled: Boolean = false,
    val autoLockTimeoutSec: Int = 60,
    val autoClearClipboardSec: Int = 30,
    val aiLanguage: AiLanguage = AiLanguage.BILINGUAL,
    val onboardingCompleted: Boolean = false
)

@Entity(tableName = "transfer_history")
data class TransferHistoryEntity(
    @PrimaryKey val id: String,
    val serverId: String,
    val serverName: String,
    val direction: TransferDirection,
    val localUriOrPath: String,
    val remotePath: String,
    val fileName: String,
    val totalBytes: Long,
    val transferredBytes: Long,
    val status: TransferStatus,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val completedAt: Long? = null
)

@Serializable
@Entity(tableName = "port_forward_rules")
data class PortForwardRuleEntity(
    @PrimaryKey val id: String,
    val serverId: String,
    val label: String,
    val type: PortForwardType,
    val bindHost: String = "127.0.0.1",
    val localPort: Int,
    val remoteHost: String = "127.0.0.1",
    val remotePort: Int = 0,
    val autoStart: Boolean = false
)
