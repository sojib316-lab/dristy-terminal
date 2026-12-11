package com.example.data.local

import com.example.security.SecureCredentialStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

@Serializable
data class ExportedServerConfigBundle(
    val formatVersion: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val containsSecrets: Boolean = false,
    val groups: List<ServerGroupEntity> = emptyList(),
    val servers: List<ServerProfileEntity> = emptyList(),
    val portForwards: List<PortForwardRuleEntity> = emptyList()
)

class DristyRepository(
    private val db: DristyDatabase,
    private val credentialStore: SecureCredentialStore
) {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    val servers: Flow<List<ServerProfileEntity>> = db.serverProfileDao().observeAll()
    val groups: Flow<List<ServerGroupEntity>> = db.serverGroupDao().observeAll()
    val favorites: Flow<Set<String>> = db.favoriteServerDao().observeAll().map { list ->
        list.map { it.serverId }.toSet()
    }
    val connectionHistory: Flow<List<ConnectionHistoryEntity>> = db.connectionHistoryDao().observeRecent()
    val knownHosts: Flow<List<KnownHostEntity>> = db.knownHostDao().observeAll()
    val keys: Flow<List<KeyMetadataEntity>> = db.keyMetadataDao().observeAll()
    val transfers: Flow<List<TransferHistoryEntity>> = db.transferHistoryDao().observeAll()
    val portForwardRules: Flow<List<PortForwardRuleEntity>> = db.portForwardRuleDao().observeAll()
    val settings: Flow<TerminalSettingsEntity> = db.terminalSettingsDao().observeSettings().map {
        it ?: TerminalSettingsEntity()
    }

    suspend fun getSettingsSnapshot(): TerminalSettingsEntity {
        return db.terminalSettingsDao().getSettingsSnapshot() ?: TerminalSettingsEntity().also {
            db.terminalSettingsDao().upsert(it)
        }
    }

    suspend fun updateSettings(transform: (TerminalSettingsEntity) -> TerminalSettingsEntity) {
        val current = getSettingsSnapshot()
        db.terminalSettingsDao().upsert(transform(current))
    }

    suspend fun getServerById(id: String): ServerProfileEntity? = db.serverProfileDao().getById(id)

    suspend fun saveServer(
        profile: ServerProfileEntity,
        password: String?,
        passphrase: String?
    ) {
        if (password != null) {
            if (password.isNotEmpty()) {
                credentialStore.saveServerPassword(profile.id, password)
            } else {
                credentialStore.deleteServerPassword(profile.id)
            }
        }
        if (passphrase != null) {
            if (passphrase.isNotEmpty()) {
                credentialStore.saveServerPassphrase(profile.id, passphrase)
            } else {
                credentialStore.deleteServerPassphrase(profile.id)
            }
        }
        val finalProfile = profile.copy(
            hasPassword = credentialStore.getServerPassword(profile.id) != null,
            hasPassphrase = credentialStore.getServerPassphrase(profile.id) != null,
            updatedAt = System.currentTimeMillis()
        )
        db.serverProfileDao().upsert(finalProfile)
    }

    suspend fun duplicateServer(sourceId: String): ServerProfileEntity? {
        val source = db.serverProfileDao().getById(sourceId) ?: return null
        val newId = UUID.randomUUID().toString()
        val copy = source.copy(
            id = newId,
            name = "${source.name} (Copy)",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        val pwd = credentialStore.getServerPassword(sourceId)
        val pp = credentialStore.getServerPassphrase(sourceId)
        saveServer(copy, pwd, pp)
        return copy
    }

    suspend fun deleteServer(serverId: String) {
        credentialStore.clearServerSecrets(serverId)
        db.favoriteServerDao().removeFavorite(serverId)
        db.serverProfileDao().deleteById(serverId)
    }

    suspend fun toggleFavorite(serverId: String) {
        if (db.favoriteServerDao().isFavorite(serverId)) {
            db.favoriteServerDao().removeFavorite(serverId)
        } else {
            db.favoriteServerDao().addFavorite(FavoriteServerEntity(serverId = serverId))
        }
    }

    suspend fun saveGroup(group: ServerGroupEntity) {
        db.serverGroupDao().upsert(group)
    }

    suspend fun deleteGroup(groupId: String) {
        db.serverGroupDao().deleteById(groupId)
    }

    suspend fun recordConnection(entry: ConnectionHistoryEntity) {
        db.connectionHistoryDao().insert(entry)
    }

    suspend fun updateConnection(entry: ConnectionHistoryEntity) {
        db.connectionHistoryDao().update(entry)
    }

    suspend fun clearConnectionHistory() {
        db.connectionHistoryDao().clearAll()
    }

    suspend fun findKnownHost(host: String, port: Int): KnownHostEntity? {
        return db.knownHostDao().findHost(host, port)
    }

    suspend fun saveKnownHost(knownHost: KnownHostEntity) {
        db.knownHostDao().upsert(knownHost)
    }

    suspend fun deleteKnownHost(id: String) {
        db.knownHostDao().deleteById(id)
    }

    suspend fun clearKnownHosts() {
        db.knownHostDao().clearAll()
    }

    suspend fun saveKeyMetadata(meta: KeyMetadataEntity, rawPrivateKey: String, passphrase: String?) {
        credentialStore.savePrivateKeyMaterial(meta.id, rawPrivateKey)
        if (!passphrase.isNullOrEmpty()) {
            credentialStore.saveKeyPassphrase(meta.id, passphrase)
        } else {
            credentialStore.deleteKeyPassphrase(meta.id)
        }
        db.keyMetadataDao().upsert(meta)
    }

    suspend fun getKeyMetadata(id: String): KeyMetadataEntity? = db.keyMetadataDao().getById(id)

    suspend fun getKeyMaterial(keyId: String): String? = credentialStore.getPrivateKeyMaterial(keyId)

    suspend fun getKeyPassphrase(keyId: String): String? = credentialStore.getKeyPassphrase(keyId)

    suspend fun getServerPassword(serverId: String): String? = credentialStore.getServerPassword(serverId)

    suspend fun getServerPassphrase(serverId: String): String? = credentialStore.getServerPassphrase(serverId)

    suspend fun deleteKey(keyId: String) {
        credentialStore.deleteKeyMaterial(keyId)
        db.keyMetadataDao().deleteById(keyId)
    }

    suspend fun savePortForwardRule(rule: PortForwardRuleEntity) {
        db.portForwardRuleDao().upsert(rule)
    }

    suspend fun deletePortForwardRule(id: String) {
        db.portForwardRuleDao().deleteById(id)
    }

    suspend fun getPortForwardsForServer(serverId: String): List<PortForwardRuleEntity> {
        return db.portForwardRuleDao().getForServerSnapshot(serverId)
    }

    suspend fun upsertTransfer(transfer: TransferHistoryEntity) {
        db.transferHistoryDao().upsert(transfer)
    }

    suspend fun deleteTransfer(id: String) {
        db.transferHistoryDao().deleteById(id)
    }

    /**
     * Exports server profiles, groups, and port forward rules as JSON WITHOUT exporting any secrets
     * (passwords, passphrases, or private key bytes are stripped by default).
     */
    suspend fun exportServerConfigJson(): String {
        val servers = db.serverProfileDao().getAllSnapshot().map {
            it.copy(hasPassword = false, hasPassphrase = false, keyId = null)
        }
        val groups = db.serverGroupDao().getAllSnapshot()
        val forwards = db.portForwardRuleDao().getAllSnapshot()
        val bundle = ExportedServerConfigBundle(
            containsSecrets = false,
            groups = groups,
            servers = servers,
            portForwards = forwards
        )
        return json.encodeToString(bundle)
    }

    suspend fun importServerConfigJson(rawJson: String): Int {
        val bundle = json.decodeFromString<ExportedServerConfigBundle>(rawJson)
        bundle.groups.forEach { db.serverGroupDao().upsert(it) }
        bundle.servers.forEach { srv ->
            db.serverProfileDao().upsert(
                srv.copy(
                    hasPassword = false,
                    hasPassphrase = false,
                    keyId = null,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        bundle.portForwards.forEach { db.portForwardRuleDao().upsert(it) }
        return bundle.servers.size
    }
}
