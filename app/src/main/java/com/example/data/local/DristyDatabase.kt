package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class DristyTypeConverters {
    @TypeConverter fun toAuthType(value: String): AuthType = AuthType.valueOf(value)
    @TypeConverter fun fromAuthType(value: AuthType): String = value.name

    @TypeConverter fun toProxyType(value: String): ProxyType = ProxyType.valueOf(value)
    @TypeConverter fun fromProxyType(value: ProxyType): String = value.name

    @TypeConverter fun toConnectionStatus(value: String): ConnectionStatus = ConnectionStatus.valueOf(value)
    @TypeConverter fun fromConnectionStatus(value: ConnectionStatus): String = value.name

    @TypeConverter fun toKeySourceType(value: String): KeySourceType = KeySourceType.valueOf(value)
    @TypeConverter fun fromKeySourceType(value: KeySourceType): String = value.name

    @TypeConverter fun toTransferDirection(value: String): TransferDirection = TransferDirection.valueOf(value)
    @TypeConverter fun fromTransferDirection(value: TransferDirection): String = value.name

    @TypeConverter fun toTransferStatus(value: String): TransferStatus = TransferStatus.valueOf(value)
    @TypeConverter fun fromTransferStatus(value: TransferStatus): String = value.name

    @TypeConverter fun toPortForwardType(value: String): PortForwardType = PortForwardType.valueOf(value)
    @TypeConverter fun fromPortForwardType(value: PortForwardType): String = value.name

    @TypeConverter fun toTerminalThemeId(value: String): TerminalThemeId = TerminalThemeId.valueOf(value)
    @TypeConverter fun fromTerminalThemeId(value: TerminalThemeId): String = value.name

    @TypeConverter fun toCursorStyle(value: String): CursorStyle = CursorStyle.valueOf(value)
    @TypeConverter fun fromCursorStyle(value: CursorStyle): String = value.name

    @TypeConverter fun toAiLanguage(value: String): AiLanguage = AiLanguage.valueOf(value)
    @TypeConverter fun fromAiLanguage(value: AiLanguage): String = value.name
}

@Database(
    entities = [
        ServerProfileEntity::class,
        ServerGroupEntity::class,
        ConnectionHistoryEntity::class,
        KnownHostEntity::class,
        KeyMetadataEntity::class,
        FavoriteServerEntity::class,
        TerminalSettingsEntity::class,
        TransferHistoryEntity::class,
        PortForwardRuleEntity::class,
    ],
    version = 1,
    exportSchema = false
)
@TypeConverters(DristyTypeConverters::class)
abstract class DristyDatabase : RoomDatabase() {
    abstract fun serverProfileDao(): ServerProfileDao
    abstract fun serverGroupDao(): ServerGroupDao
    abstract fun connectionHistoryDao(): ConnectionHistoryDao
    abstract fun knownHostDao(): KnownHostDao
    abstract fun keyMetadataDao(): KeyMetadataDao
    abstract fun favoriteServerDao(): FavoriteServerDao
    abstract fun terminalSettingsDao(): TerminalSettingsDao
    abstract fun transferHistoryDao(): TransferHistoryDao
    abstract fun portForwardRuleDao(): PortForwardRuleDao

    companion object {
        @Volatile
        private var INSTANCE: DristyDatabase? = null

        fun getInstance(context: Context): DristyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DristyDatabase::class.java,
                    "dristy_terminal.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
