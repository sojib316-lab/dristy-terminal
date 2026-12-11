package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ServerProfileDao {
    @Query("SELECT * FROM server_profiles ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<ServerProfileEntity>>

    @Query("SELECT * FROM server_profiles WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ServerProfileEntity?

    @Query("SELECT * FROM server_profiles ORDER BY updatedAt DESC")
    suspend fun getAllSnapshot(): List<ServerProfileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(profile: ServerProfileEntity)

    @Query("DELETE FROM server_profiles WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ServerGroupDao {
    @Query("SELECT * FROM server_groups ORDER BY sortOrder ASC, name ASC")
    fun observeAll(): Flow<List<ServerGroupEntity>>

    @Query("SELECT * FROM server_groups ORDER BY sortOrder ASC, name ASC")
    suspend fun getAllSnapshot(): List<ServerGroupEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(group: ServerGroupEntity)

    @Query("DELETE FROM server_groups WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface ConnectionHistoryDao {
    @Query("SELECT * FROM connection_history ORDER BY connectedAt DESC LIMIT 150")
    fun observeRecent(): Flow<List<ConnectionHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ConnectionHistoryEntity)

    @Update
    suspend fun update(entry: ConnectionHistoryEntity)

    @Query("DELETE FROM connection_history")
    suspend fun clearAll()
}

@Dao
interface KnownHostDao {
    @Query("SELECT * FROM known_hosts ORDER BY lastVerifiedAt DESC")
    fun observeAll(): Flow<List<KnownHostEntity>>

    @Query("SELECT * FROM known_hosts WHERE host = :host AND port = :port LIMIT 1")
    suspend fun findHost(host: String, port: Int): KnownHostEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(knownHost: KnownHostEntity)

    @Query("DELETE FROM known_hosts WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM known_hosts")
    suspend fun clearAll()
}

@Dao
interface KeyMetadataDao {
    @Query("SELECT * FROM key_metadata ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<KeyMetadataEntity>>

    @Query("SELECT * FROM key_metadata WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): KeyMetadataEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(key: KeyMetadataEntity)

    @Query("DELETE FROM key_metadata WHERE id = :id")
    suspend fun deleteById(id: String)
}

@Dao
interface FavoriteServerDao {
    @Query("SELECT * FROM favorite_servers ORDER BY sortOrder ASC, pinnedAt DESC")
    fun observeAll(): Flow<List<FavoriteServerEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(favorite: FavoriteServerEntity)

    @Query("DELETE FROM favorite_servers WHERE serverId = :serverId")
    suspend fun removeFavorite(serverId: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_servers WHERE serverId = :serverId)")
    suspend fun isFavorite(serverId: String): Boolean
}

@Dao
interface TerminalSettingsDao {
    @Query("SELECT * FROM terminal_settings WHERE id = 1 LIMIT 1")
    fun observeSettings(): Flow<TerminalSettingsEntity?>

    @Query("SELECT * FROM terminal_settings WHERE id = 1 LIMIT 1")
    suspend fun getSettingsSnapshot(): TerminalSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: TerminalSettingsEntity)
}

@Dao
interface TransferHistoryDao {
    @Query("SELECT * FROM transfer_history ORDER BY createdAt DESC LIMIT 100")
    fun observeAll(): Flow<List<TransferHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(transfer: TransferHistoryEntity)

    @Query("DELETE FROM transfer_history WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM transfer_history")
    suspend fun clearAll()
}

@Dao
interface PortForwardRuleDao {
    @Query("SELECT * FROM port_forward_rules ORDER BY label ASC")
    fun observeAll(): Flow<List<PortForwardRuleEntity>>

    @Query("SELECT * FROM port_forward_rules WHERE serverId = :serverId ORDER BY label ASC")
    fun observeForServer(serverId: String): Flow<List<PortForwardRuleEntity>>

    @Query("SELECT * FROM port_forward_rules WHERE serverId = :serverId")
    suspend fun getForServerSnapshot(serverId: String): List<PortForwardRuleEntity>

    @Query("SELECT * FROM port_forward_rules")
    suspend fun getAllSnapshot(): List<PortForwardRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: PortForwardRuleEntity)

    @Query("DELETE FROM port_forward_rules WHERE id = :id")
    suspend fun deleteById(id: String)
}
