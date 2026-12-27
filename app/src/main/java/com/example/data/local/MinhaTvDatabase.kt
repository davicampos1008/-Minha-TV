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
import com.example.data.model.ContentKind
import com.example.data.model.CurationJobStatus
import com.example.data.model.CurationJobType
import com.example.data.model.CurationStatus
import com.example.data.model.DebridProvider
import com.example.data.model.SecurityLevel
import com.example.data.model.ServerKind
import com.example.data.model.ServerOrigin
import com.example.data.model.StreamDecision
import com.example.data.model.StreamStatus
import com.example.domain.VodLinkKind
import com.example.domain.VodMediaType
import java.io.File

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

    @TypeConverter
    fun fromServerKind(kind: ServerKind): String = kind.name

    @TypeConverter
    fun toServerKind(raw: String): ServerKind =
        runCatching { ServerKind.valueOf(raw) }.getOrDefault(ServerKind.M3U)

    @TypeConverter
    fun fromServerOrigin(origin: ServerOrigin): String = origin.name

    @TypeConverter
    fun toServerOrigin(raw: String): ServerOrigin =
        runCatching { ServerOrigin.valueOf(raw) }.getOrDefault(ServerOrigin.USER)

    @TypeConverter
    fun fromDebridProvider(provider: DebridProvider): String = provider.name

    @TypeConverter
    fun toDebridProvider(raw: String): DebridProvider =
        runCatching { DebridProvider.valueOf(raw) }.getOrDefault(DebridProvider.REAL_DEBRID)

    @TypeConverter
    fun fromContentKind(kind: ContentKind): String = kind.name

    @TypeConverter
    fun toContentKind(raw: String): ContentKind =
        runCatching { ContentKind.valueOf(raw) }.getOrDefault(ContentKind.MOVIE)

    @TypeConverter
    fun fromStreamStatus(status: StreamStatus): String = status.name

    @TypeConverter
    fun toStreamStatus(raw: String): StreamStatus =
        runCatching { StreamStatus.valueOf(raw) }.getOrDefault(StreamStatus.UNCHECKED)

    @TypeConverter
    fun fromStreamDecision(decision: StreamDecision): String = decision.name

    @TypeConverter
    fun toStreamDecision(raw: String): StreamDecision =
        runCatching { StreamDecision.valueOf(raw) }.getOrDefault(StreamDecision.AUTO)

    @TypeConverter
    fun fromJobType(jobType: CurationJobType): String = jobType.name

    @TypeConverter
    fun toJobType(raw: String): CurationJobType =
        runCatching { CurationJobType.valueOf(raw) }.getOrDefault(CurationJobType.INGEST)

    @TypeConverter
    fun fromJobStatus(jobStatus: CurationJobStatus): String = jobStatus.name

    @TypeConverter
    fun toJobStatus(raw: String): CurationJobStatus =
        runCatching { CurationJobStatus.valueOf(raw) }.getOrDefault(CurationJobStatus.QUEUED)
}

@Database(
    entities = [
        PlaylistSourceEntity::class,
        ChannelEntity::class,
        CustomPlaylistEntity::class,
        CustomPlaylistEntryEntity::class,
        VodSourceEntity::class,
        VodItemEntity::class,
        ServerEntity::class,
        DebridConfigEntity::class,
        PresetCatalogStateEntity::class,
        SchemaVersionEntity::class,
        ContentEntity::class,
        StreamEntity::class,
        CurationJobEntity::class,
        ServerLogEntity::class,
        ExportSnapshotEntity::class,
        PlaybackPositionEntity::class,
        UserProfileEntity::class,
        ProfileMyListEntity::class,
        ProfileWatchHistoryEntity::class,
    ],
    version = 8,
    exportSchema = false,
)
@TypeConverters(MinhaTvConverters::class)
abstract class MinhaTvDatabase : RoomDatabase() {
    abstract fun minhaTvDao(): MinhaTvDao
    abstract fun curationDao(): CurationDao
    abstract fun profileDao(): ProfileDao

    companion object {
        const val DB_NAME = "minha_tv.db"

        @Volatile
        private var INSTANCE: MinhaTvDatabase? = null

        @Volatile
        private var instanceDbPath: String? = null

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

        val MIGRATION_5_6 =
            object : Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    val report = SchemaMigrationEngine.runMigration(db, dryRun = false)
                    check(report.success) { report.details }
                }
            }

        val MIGRATION_6_7 =
            object : Migration(6, 7) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    val report = SchemaMigrationEngine.runMigration(db, dryRun = false)
                    check(report.success) { report.details }
                }
            }

        val MIGRATION_7_8 =
            object : Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    val report = SchemaMigrationEngine.runMigration(db, dryRun = false)
                    check(report.success) { report.details }
                }
            }

        fun getInstance(context: Context): MinhaTvDatabase {
            val appCtx = context.applicationContext
            val dbFile: File = appCtx.getDatabasePath(DB_NAME)
            val targetPath = dbFile.absolutePath
            val existing = INSTANCE
            if (existing != null && instanceDbPath == targetPath && existing.isOpen) {
                return existing
            }
            return synchronized(this) {
                val cached = INSTANCE
                if (cached != null && instanceDbPath == targetPath && cached.isOpen) {
                    cached
                } else {
                    runCatching { cached?.close() }
                    Room.databaseBuilder(
                        appCtx,
                        MinhaTvDatabase::class.java,
                        DB_NAME,
                    )
                        .addMigrations(
                            MIGRATION_1_2,
                            MIGRATION_2_3,
                            MIGRATION_3_4,
                            MIGRATION_4_5,
                            MIGRATION_5_6,
                            MIGRATION_6_7,
                            MIGRATION_7_8,
                        )
                        .addCallback(
                            object : Callback() {
                                override fun onCreate(db: SupportSQLiteDatabase) {
                                    super.onCreate(db)
                                    val now = System.currentTimeMillis()
                                    db.execSQL(
                                        """
                                        INSERT OR IGNORE INTO `user_profiles`
                                        (`name`, `avatar_key`, `accent_color_hex`, `is_kids`, `is_admin`, `pin_hash`, `preferred_playlist_id`, `auto_play_next`, `created_at`, `last_active_at`)
                                        VALUES
                                        ('Principal', 'cinema_red', '#E50914', 0, 1, '', NULL, 1, $now, $now),
                                        ('Kids', 'kids_cosmic', '#0EA5E9', 1, 0, '', NULL, 1, ${now + 1L}, $now)
                                        """.trimIndent()
                                    )
                                }

                                override fun onOpen(db: SupportSQLiteDatabase) {
                                    super.onOpen(db)
                                    val alreadyCurrent =
                                        runCatching {
                                            db.query("SELECT COALESCE(MAX(version), 0) FROM schema_version").use { c ->
                                                c.moveToFirst() && c.getInt(0) >= SchemaMigrationEngine.TARGET_VERSION
                                            }
                                        }.getOrDefault(false)
                                    if (!alreadyCurrent) {
                                        val report = SchemaMigrationEngine.runMigration(db, dbFile = dbFile, dryRun = false)
                                        if (!report.success) {
                                            throw IllegalStateException("Migração abortada: ${report.details}")
                                        }
                                    }
                                }
                            }
                        )
                        .build()
                        .also {
                            INSTANCE = it
                            instanceDbPath = targetPath
                        }
                }
            }
        }
    }
}
