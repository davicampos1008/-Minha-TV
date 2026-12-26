package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.ChannelStatus
import com.example.data.model.CurationStatus
import com.example.data.model.SecurityLevel
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType

class MinhaTvConverters {
    @TypeConverter
    fun fromStatus(status: ChannelStatus): String = status.name

    @TypeConverter
    fun toStatus(raw: String): ChannelStatus =
        runCatching { ChannelStatus.valueOf(raw) }.getOrDefault(ChannelStatus.UNCHECKED)

    @TypeConverter
    fun fromCurationStatus(status: CurationStatus): String = status.name

    @TypeConverter
    fun toCurationStatus(raw: String): CurationStatus =
        runCatching { CurationStatus.valueOf(raw) }.getOrDefault(CurationStatus.PENDING)

    @TypeConverter
    fun fromSecurity(level: SecurityLevel): String = level.name

    @TypeConverter
    fun toSecurity(raw: String): SecurityLevel =
        runCatching { SecurityLevel.valueOf(raw) }.getOrDefault(SecurityLevel.SAFE)

    @TypeConverter
    fun fromVodMediaType(type: VodMediaType): String = type.name

    @TypeConverter
    fun toVodMediaType(raw: String): VodMediaType =
        runCatching { VodMediaType.valueOf(raw) }.getOrDefault(VodMediaType.OTHER)

    @TypeConverter
    fun fromVodLinkKind(kind: VodLinkKind): String = kind.name

    @TypeConverter
    fun toVodLinkKind(raw: String): VodLinkKind =
        runCatching { VodLinkKind.valueOf(raw) }.getOrDefault(VodLinkKind.EXTERNAL_LINK)
}

@Database(
    entities = [
        PlaylistSourceEntity::class,
        ChannelEntity::class,
        CustomPlaylistEntity::class,
        CustomPlaylistEntryEntity::class,
        VodSourceEntity::class,
        VodItemEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
@TypeConverters(MinhaTvConverters::class)
abstract class MinhaTvDatabase : RoomDatabase() {
    abstract fun minhaTvDao(): MinhaTvDao

    companion object {
        @Volatile
        private var INSTANCE: MinhaTvDatabase? = null

        val MIGRATION_1_2 =
            object : Migration(1, 2) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `vod_sources` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `name` TEXT NOT NULL,
                            `sourceUrl` TEXT,
                            `customCookie` TEXT NOT NULL,
                            `detectedFormat` TEXT NOT NULL,
                            `autoUpdate` INTEGER NOT NULL,
                            `lastUpdatedAt` INTEGER NOT NULL,
                            `lastError` TEXT,
                            `itemCount` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `vod_items` (
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `sourceId` INTEGER NOT NULL,
                            `title` TEXT NOT NULL,
                            `rawTitle` TEXT NOT NULL,
                            `url` TEXT NOT NULL,
                            `posterUrl` TEXT NOT NULL,
                            `category` TEXT NOT NULL,
                            `synopsis` TEXT NOT NULL,
                            `mediaType` TEXT NOT NULL,
                            `linkKind` TEXT NOT NULL,
                            `year` TEXT NOT NULL,
                            `quality` TEXT NOT NULL,
                            `seasonEpisode` TEXT NOT NULL,
                            `fileSize` TEXT NOT NULL,
                            `userAgent` TEXT NOT NULL,
                            `referrer` TEXT NOT NULL,
                            `securityLevel` TEXT NOT NULL,
                            `securitySummary` TEXT NOT NULL,
                            `createdAt` INTEGER NOT NULL
                        )
                        """.trimIndent()
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_items_sourceId` ON `vod_items` (`sourceId`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_items_mediaType` ON `vod_items` (`mediaType`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_items_linkKind` ON `vod_items` (`linkKind`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_items_category` ON `vod_items` (`category`)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS `index_vod_items_title` ON `vod_items` (`title`)")
                }
            }

        val MIGRATION_2_3 =
            object : Migration(2, 3) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `custom_playlists` ADD COLUMN `divisionsRaw` TEXT NOT NULL DEFAULT ''")
                }
            }

        val MIGRATION_3_4 =
            object : Migration(3, 4) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `normKey` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `resolution` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `bandwidth` INTEGER")
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `bestUrl` TEXT NOT NULL DEFAULT ''")
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `score` REAL NOT NULL DEFAULT 0")
                    db.execSQL("ALTER TABLE `custom_playlists` ADD COLUMN `epgUrl` TEXT NOT NULL DEFAULT ''")
                }
            }

        val MIGRATION_4_5 =
            object : Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE `channels` ADD COLUMN `curationStatus` TEXT NOT NULL DEFAULT 'PENDING'")
                }
            }

        fun getInstance(context: Context): MinhaTvDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MinhaTvDatabase::class.java,
                    "minha_tv.db",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
