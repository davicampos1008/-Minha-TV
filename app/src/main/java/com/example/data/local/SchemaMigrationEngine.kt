package com.example.data.local

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.curation.IdentityResolver
import com.example.data.model.ContentKind
import com.example.data.model.MigrationExecutionReport
import com.example.data.model.MigrationPlan
import com.example.data.model.ServerKind
import com.example.data.model.ServerOrigin
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Idempotent & reversible schema migration engine:
 * 1. Inspects current tables & columns via PRAGMA table_info.
 * 2. Generates an explicit MigrationPlan (tables to create, columns to add, _backup_* tables, legacy mappings).
 * 3. Creates a timestamped DB file backup before any write (when disk DB file is provided).
 * 4. Runs everything inside a single transaction with total rollback on error or post-check failure.
 * 5. Supports dry-run mode printing/returning the full plan without modifying data.
 * 6. Maps legacy tables containing (name/nome, url, group/grupo) -> contents + streams via IdentityResolver.
 * 7. Never discards data destructively without copying to _backup_<name> first.
 * 8. Verifies post-migration integrity (row counts, orphan check, duplicate keys, PRAGMA integrity_check).
 * 9. Records applied version + checksum + backup path in schema_version.
 */
object SchemaMigrationEngine {
    const val TARGET_VERSION = 8

    private data class ColumnSpec(
        val name: String,
        val sqlDef: String,
    )

    private val coreTableNames =
        setOf(
            "servers",
            "debrid_configs",
            "preset_catalog_state",
            "schema_version",
            "contents",
            "streams",
            "curation_jobs",
            "server_logs",
            "export_snapshots",
            "playback_positions",
            "user_profiles",
            "profile_my_list",
            "profile_watch_history",
            "playlist_sources",
            "channels",
            "custom_playlists",
            "playlist_entries",
            "vod_sources",
            "vod_items",
            "android_metadata",
            "sqlite_sequence",
            "room_master_table",
        )

    private val serversExtraColumns =
        listOf(
            ColumnSpec("origin", "TEXT NOT NULL DEFAULT 'USER'"),
            ColumnSpec("preset_id", "TEXT"),
            ColumnSpec("preset_tags", "TEXT NOT NULL DEFAULT ''"),
            ColumnSpec("needs_debrid", "INTEGER NOT NULL DEFAULT 0"),
            ColumnSpec("preset_note", "TEXT NOT NULL DEFAULT ''"),
            ColumnSpec("preset_obsolete", "INTEGER NOT NULL DEFAULT 0"),
            ColumnSpec("user_adopted", "INTEGER NOT NULL DEFAULT 1"),
            ColumnSpec("debrid_config_id", "INTEGER"),
            ColumnSpec("base_url_template", "TEXT NOT NULL DEFAULT ''"),
        )

    private val requiredTablesDdl: LinkedHashMap<String, List<String>> =
        linkedMapOf(
            "servers" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `servers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `label` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `base_url` TEXT NOT NULL,
                        `username` TEXT NOT NULL DEFAULT '',
                        `password` TEXT NOT NULL DEFAULT '',
                        `mac` TEXT NOT NULL DEFAULT '',
                        `headers_json` TEXT NOT NULL DEFAULT '',
                        `enabled` INTEGER NOT NULL DEFAULT 1,
                        `priority` INTEGER NOT NULL DEFAULT 50,
                        `max_connections` INTEGER NOT NULL DEFAULT 20,
                        `global_score` REAL NOT NULL DEFAULT 0.0,
                        `success_rate` REAL NOT NULL DEFAULT 1.0,
                        `ok_count` INTEGER NOT NULL DEFAULT 0,
                        `total_checked` INTEGER NOT NULL DEFAULT 0,
                        `last_check_summary` TEXT NOT NULL DEFAULT '',
                        `last_check_at` INTEGER,
                        `created_at` INTEGER NOT NULL DEFAULT 0,
                        `origin` TEXT NOT NULL DEFAULT 'USER',
                        `preset_id` TEXT,
                        `preset_tags` TEXT NOT NULL DEFAULT '',
                        `needs_debrid` INTEGER NOT NULL DEFAULT 0,
                        `preset_note` TEXT NOT NULL DEFAULT '',
                        `preset_obsolete` INTEGER NOT NULL DEFAULT 0,
                        `user_adopted` INTEGER NOT NULL DEFAULT 1,
                        `debrid_config_id` INTEGER,
                        `base_url_template` TEXT NOT NULL DEFAULT ''
                    )
                    """.trimIndent(),
                    "CREATE INDEX IF NOT EXISTS `index_servers_kind` ON `servers` (`kind`)",
                    "CREATE INDEX IF NOT EXISTS `index_servers_enabled` ON `servers` (`enabled`)",
                    "CREATE INDEX IF NOT EXISTS `index_servers_global_score` ON `servers` (`global_score`)",
                    "CREATE INDEX IF NOT EXISTS `index_servers_origin` ON `servers` (`origin`)",
                    "CREATE INDEX IF NOT EXISTS `index_servers_preset_id` ON `servers` (`preset_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_servers_debrid_config_id` ON `servers` (`debrid_config_id`)",
                ),
            "debrid_configs" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `debrid_configs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `api_key_enc` TEXT NOT NULL,
                        `quality_filters` TEXT NOT NULL,
                        `language_filters` TEXT NOT NULL,
                        `username` TEXT NOT NULL,
                        `plan_name` TEXT NOT NULL,
                        `expires_at_ms` INTEGER,
                        `last_status` TEXT NOT NULL,
                        `last_validated_at` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                    "CREATE INDEX IF NOT EXISTS `index_debrid_configs_provider` ON `debrid_configs` (`provider`)",
                ),
            "preset_catalog_state" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `preset_catalog_state` (
                        `id` INTEGER NOT NULL,
                        `version` INTEGER NOT NULL,
                        `checksum` TEXT NOT NULL,
                        `imported_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                ),
            "schema_version" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `schema_version` (
                        `version` INTEGER NOT NULL,
                        `checksum` TEXT NOT NULL,
                        `migration_summary` TEXT NOT NULL,
                        `backup_path` TEXT NOT NULL,
                        `applied_at` INTEGER NOT NULL,
                        PRIMARY KEY(`version`)
                    )
                    """.trimIndent(),
                ),
            "contents" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `contents` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `canonical_key` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `year` INTEGER,
                        `season` INTEGER,
                        `episode` INTEGER,
                        `duration_sec` INTEGER,
                        `imdb_id` TEXT,
                        `tmdb_id` INTEGER,
                        `poster` TEXT NOT NULL DEFAULT '',
                        `plot` TEXT NOT NULL DEFAULT '',
                        `group_title` TEXT NOT NULL DEFAULT '',
                        `normalized_title` TEXT NOT NULL DEFAULT '',
                        `match_confidence` REAL NOT NULL DEFAULT 1.0,
                        `match_reason` TEXT NOT NULL DEFAULT '',
                        `possible_duplicate_of` INTEGER,
                        `preferred_server_id` INTEGER,
                        `updated_at` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent(),
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_contents_canonical_key` ON `contents` (`canonical_key`)",
                    "CREATE INDEX IF NOT EXISTS `index_contents_kind` ON `contents` (`kind`)",
                    "CREATE INDEX IF NOT EXISTS `index_contents_normalized_title` ON `contents` (`normalized_title`)",
                    "CREATE INDEX IF NOT EXISTS `index_contents_imdb_id` ON `contents` (`imdb_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_contents_tmdb_id` ON `contents` (`tmdb_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_contents_possible_duplicate_of` ON `contents` (`possible_duplicate_of`)",
                ),
            "streams" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `streams` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `content_id` INTEGER NOT NULL,
                        `server_id` INTEGER NOT NULL,
                        `raw_url` TEXT NOT NULL,
                        `resolved_url` TEXT NOT NULL DEFAULT '',
                        `container` TEXT NOT NULL DEFAULT '',
                        `height` INTEGER,
                        `bitrate_kbps` INTEGER,
                        `audio_lang` TEXT NOT NULL DEFAULT '',
                        `subs_lang` TEXT NOT NULL DEFAULT '',
                        `status` TEXT NOT NULL DEFAULT 'UNCHECKED',
                        `latency_ms` INTEGER,
                        `score` REAL NOT NULL DEFAULT 0.0,
                        `decision` TEXT NOT NULL DEFAULT 'AUTO',
                        `note` TEXT NOT NULL DEFAULT '',
                        `score_reason` TEXT NOT NULL DEFAULT '',
                        `consecutive_failures` INTEGER NOT NULL DEFAULT 0,
                        `group_title` TEXT NOT NULL DEFAULT '',
                        `raw_title` TEXT NOT NULL DEFAULT '',
                        `tvg_id` TEXT NOT NULL DEFAULT '',
                        `tvg_logo` TEXT NOT NULL DEFAULT '',
                        `checked_at` INTEGER,
                        FOREIGN KEY(`content_id`) REFERENCES `contents`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`server_id`) REFERENCES `servers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_streams_server_id_raw_url` ON `streams` (`server_id`, `raw_url`)",
                    "CREATE INDEX IF NOT EXISTS `index_streams_content_id` ON `streams` (`content_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_streams_server_id` ON `streams` (`server_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_streams_status` ON `streams` (`status`)",
                    "CREATE INDEX IF NOT EXISTS `index_streams_decision` ON `streams` (`decision`)",
                    "CREATE INDEX IF NOT EXISTS `index_streams_score` ON `streams` (`score`)",
                    "CREATE INDEX IF NOT EXISTS `index_streams_group_title` ON `streams` (`group_title`)",
                    "CREATE INDEX IF NOT EXISTS `index_streams_checked_at` ON `streams` (`checked_at`)",
                ),
            "curation_jobs" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `curation_jobs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `job_type` TEXT NOT NULL,
                        `server_id` INTEGER,
                        `status` TEXT NOT NULL,
                        `processed_items` INTEGER NOT NULL,
                        `total_items` INTEGER NOT NULL,
                        `offset_cursor` INTEGER NOT NULL,
                        `last_error` TEXT,
                        `payload_json` TEXT NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                    "CREATE INDEX IF NOT EXISTS `index_curation_jobs_server_id` ON `curation_jobs` (`server_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_curation_jobs_status` ON `curation_jobs` (`status`)",
                    "CREATE INDEX IF NOT EXISTS `index_curation_jobs_job_type` ON `curation_jobs` (`job_type`)",
                ),
            "server_logs" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `server_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `server_id` INTEGER,
                        `level` TEXT NOT NULL,
                        `message` TEXT NOT NULL,
                        `detail` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                    "CREATE INDEX IF NOT EXISTS `index_server_logs_server_id` ON `server_logs` (`server_id`)",
                    "CREATE INDEX IF NOT EXISTS `index_server_logs_created_at` ON `server_logs` (`created_at`)",
                ),
            "export_snapshots" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `export_snapshots` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `format` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `item_count` INTEGER NOT NULL,
                        `output_uri` TEXT NOT NULL,
                        `payload_summary` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                    "CREATE INDEX IF NOT EXISTS `index_export_snapshots_created_at` ON `export_snapshots` (`created_at`)",
                ),
            "playback_positions" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `playback_positions` (
                        `content_id` INTEGER NOT NULL,
                        `position_ms` INTEGER NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`content_id`)
                    )
                    """.trimIndent(),
                ),
            "user_profiles" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `user_profiles` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `avatar_key` TEXT NOT NULL,
                        `accent_color_hex` TEXT NOT NULL,
                        `is_kids` INTEGER NOT NULL,
                        `is_admin` INTEGER NOT NULL,
                        `pin_hash` TEXT NOT NULL,
                        `preferred_playlist_id` INTEGER,
                        `auto_play_next` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        `last_active_at` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                    "CREATE INDEX IF NOT EXISTS `index_user_profiles_last_active_at` ON `user_profiles` (`last_active_at`)",
                ),
            "profile_my_list" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `profile_my_list` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `profile_id` INTEGER NOT NULL,
                        `item_key` TEXT NOT NULL,
                        `media_category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `poster_url` TEXT NOT NULL,
                        `group_title` TEXT NOT NULL,
                        `stream_url` TEXT NOT NULL,
                        `channel_id` INTEGER,
                        `vod_id` INTEGER,
                        `content_id` INTEGER,
                        `added_at` INTEGER NOT NULL,
                        FOREIGN KEY(`profile_id`) REFERENCES `user_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_profile_my_list_profile_id_item_key` ON `profile_my_list` (`profile_id`, `item_key`)",
                    "CREATE INDEX IF NOT EXISTS `index_profile_my_list_profile_id` ON `profile_my_list` (`profile_id`)",
                ),
            "profile_watch_history" to
                listOf(
                    """
                    CREATE TABLE IF NOT EXISTS `profile_watch_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `profile_id` INTEGER NOT NULL,
                        `item_key` TEXT NOT NULL,
                        `media_category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT NOT NULL,
                        `poster_url` TEXT NOT NULL,
                        `group_title` TEXT NOT NULL,
                        `stream_url` TEXT NOT NULL,
                        `channel_id` INTEGER,
                        `vod_id` INTEGER,
                        `content_id` INTEGER,
                        `position_ms` INTEGER NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        `watched_at` INTEGER NOT NULL,
                        FOREIGN KEY(`profile_id`) REFERENCES `user_profiles`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent(),
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_profile_watch_history_profile_id_item_key` ON `profile_watch_history` (`profile_id`, `item_key`)",
                    "CREATE INDEX IF NOT EXISTS `index_profile_watch_history_profile_id_watched_at` ON `profile_watch_history` (`profile_id`, `watched_at`)",
                ),
        )

    fun readExistingTables(db: SupportSQLiteDatabase): Set<String> {
        val tables = LinkedHashSet<String>()
        db.query("SELECT name FROM sqlite_master WHERE type='table' AND name NOT LIKE 'sqlite_%'").use { cursor ->
            while (cursor.moveToNext()) {
                tables += cursor.getString(0)
            }
        }
        return tables
    }

    fun readTableColumns(db: SupportSQLiteDatabase, tableName: String): List<String> {
        val safeName = tableName.replace("`", "")
        val cols = ArrayList<String>()
        db.query("PRAGMA table_info(`$safeName`)").use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0) cols += cursor.getString(nameIdx)
            }
        }
        return cols
    }

    fun buildMigrationPlan(db: SupportSQLiteDatabase): MigrationPlan {
        val existingTables = readExistingTables(db)
        val currentVersion =
            if ("schema_version" in existingTables) {
                queryScalarInt(db, "SELECT COALESCE(MAX(version), 0) FROM schema_version")
            } else {
                db.version
            }

        val tablesToCreate = requiredTablesDdl.keys.filter { it !in existingTables }
        val columnsToAdd = ArrayList<String>()
        if ("servers" in existingTables) {
            val serverCols = readTableColumns(db, "servers").toSet()
            serversExtraColumns.forEach { col ->
                if (col.name !in serverCols) {
                    columnsToAdd += "servers.${col.name}"
                }
            }
        }

        val legacyTablesToMigrate = ArrayList<String>()
        val backupTablesToCreate = ArrayList<String>()
        val notes = ArrayList<String>()
        val rowCountsBefore = LinkedHashMap<String, Int>()

        existingTables.forEach { tbl ->
            if (tbl.startsWith("_backup_")) return@forEach
            rowCountsBefore[tbl] = queryScalarInt(db, "SELECT COUNT(*) FROM `${tbl.replace("`", "")}`")
            val cols = readTableColumns(db, tbl)
            if (isMappableLegacyTable(tbl, cols)) {
                val targetBackup = "_backup_$tbl"
                if (tbl !in coreTableNames) {
                    legacyTablesToMigrate += tbl
                    if (targetBackup !in existingTables) {
                        backupTablesToCreate += targetBackup
                    }
                    notes += "Tabela legada '$tbl' será copiada para '$targetBackup' e mapeada para contents + streams."
                } else if (tbl == "channels" && ("streams" !in existingTables || rowCountsBefore.getOrDefault("streams", 0) == 0) && rowCountsBefore.getOrDefault("channels", 0) > 0) {
                    legacyTablesToMigrate += tbl
                    notes += "Tabela 'channels' existente será sincronizada para contents + streams."
                }
            } else if (tbl !in coreTableNames) {
                val targetBackup = "_backup_$tbl"
                if (targetBackup !in existingTables) {
                    backupTablesToCreate += targetBackup
                    notes += "Tabela não-mapeada '$tbl' preservada integralmente em '$targetBackup'."
                }
            }
        }

        return MigrationPlan(
            fromVersion = currentVersion,
            toVersion = TARGET_VERSION,
            tablesToCreate = tablesToCreate,
            columnsToAdd = columnsToAdd,
            backupTablesToCreate = backupTablesToCreate,
            legacyTablesToMigrate = legacyTablesToMigrate,
            estimatedRowsBefore = rowCountsBefore,
            notes = notes,
        )
    }

    fun createTimestampedFileBackup(dbFile: File?): String {
        if (dbFile == null || !dbFile.exists() || dbFile.length() == 0L) return ""
        val backupDir = File(dbFile.parentFile, "backups").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val dest = File(backupDir, "${dbFile.nameWithoutExtension}_backup_$stamp.db")
        dbFile.copyTo(dest, overwrite = true)
        return dest.absolutePath
    }

    /**
     * Executes idempotent migration. In dry-run mode returns the computed MigrationPlan without writes.
     * On any SQL exception OR post-check integrity failure, rolls back the entire transaction cleanly.
     */
    fun runMigration(
        db: SupportSQLiteDatabase,
        dbFile: File? = null,
        dryRun: Boolean = false,
        simulateFailureAfterWrite: Boolean = false,
    ): MigrationExecutionReport {
        val plan = buildMigrationPlan(db)
        if (dryRun) {
            return MigrationExecutionReport(
                dryRun = true,
                success = true,
                appliedVersion = plan.fromVersion,
                backupFilePath = "",
                legacyRowsMigrated = 0,
                plan = plan,
                integrityOk = true,
                details = plan.formatReport(),
            )
        }

        val existingTablesBefore = readExistingTables(db)
        val alreadyAtTarget =
            !plan.hasWork &&
                "schema_version" in existingTablesBefore &&
                queryScalarInt(db, "SELECT COALESCE(MAX(version), 0) FROM schema_version") >= TARGET_VERSION

        if (alreadyAtTarget && !simulateFailureAfterWrite) {
            val integrityOk = verifyPostMigrationIntegrity(db, preLegacyRows = 0, migratedLegacyRows = 0)
            return MigrationExecutionReport(
                dryRun = false,
                success = integrityOk,
                appliedVersion = TARGET_VERSION,
                backupFilePath = "",
                legacyRowsMigrated = 0,
                plan = plan,
                integrityOk = integrityOk,
                details = "Schema já atualizado na versão v$TARGET_VERSION (verificado via PRAGMA).",
            )
        }

        val backupFilePath = if (plan.hasWork) createTimestampedFileBackup(dbFile) else ""
        var migratedRows = 0
        var preLegacyTotalRows = 0

        db.beginTransaction()
        try {
            // 1. Create any missing tables & indexes
            plan.tablesToCreate.forEach { tbl ->
                requiredTablesDdl[tbl].orEmpty().forEach { ddl ->
                    db.execSQL(ddl)
                }
            }

            // 2. Add missing columns on existing servers table
            if ("servers" in existingTablesBefore) {
                val existingCols = readTableColumns(db, "servers").toSet()
                serversExtraColumns.forEach { col ->
                    if (col.name !in existingCols) {
                        db.execSQL("ALTER TABLE `servers` ADD COLUMN `${col.name}` ${col.sqlDef}")
                    }
                }
                // Ensure indexes exist after adding columns
                requiredTablesDdl["servers"].orEmpty().drop(1).forEach { idxSql ->
                    db.execSQL(idxSql)
                }
            }

            // 3. Copy unmapped / non-core tables to _backup_<name> BEFORE any transformation
            plan.backupTablesToCreate.forEach { backupName ->
                val sourceName = backupName.removePrefix("_backup_").replace("`", "")
                val safeBackup = backupName.replace("`", "")
                db.execSQL("CREATE TABLE IF NOT EXISTS `$safeBackup` AS SELECT * FROM `$sourceName`")
            }

            // 4. Map legacy tables with (name/nome, url, group/grupo) -> contents + streams
            plan.legacyTablesToMigrate.forEach { legacyTbl ->
                preLegacyTotalRows += plan.estimatedRowsBefore.getOrDefault(legacyTbl, 0)
                migratedRows += migrateLegacyTableToCuration(db, legacyTbl)
                if (legacyTbl !in coreTableNames) {
                    val safeTbl = legacyTbl.replace("`", "")
                    db.execSQL("DROP TABLE IF EXISTS `$safeTbl`")
                }
            }

            if (simulateFailureAfterWrite) {
                throw IllegalStateException("Falha simulada durante migração para testar rollback.")
            }

            // 5. Strict post-migration integrity check BEFORE commit
            val integrityOk = verifyPostMigrationIntegrity(db, preLegacyTotalRows, migratedRows)
            if (!integrityOk) {
                throw IllegalStateException("Falha na verificação de integridade pós-migração. Abortando e revertendo.")
            }

            // 6. Record applied version in schema_version
            val summary = plan.formatReport()
            val checksum = sha256(summary + "|v$TARGET_VERSION")
            val svValues =
                ContentValues().apply {
                    put("version", TARGET_VERSION)
                    put("checksum", checksum)
                    put("migration_summary", summary.take(1500))
                    put("backup_path", backupFilePath)
                    put("applied_at", System.currentTimeMillis())
                }
            db.insert("schema_version", SQLiteDatabase.CONFLICT_REPLACE, svValues)

            db.setTransactionSuccessful()
            return MigrationExecutionReport(
                dryRun = false,
                success = true,
                appliedVersion = TARGET_VERSION,
                backupFilePath = backupFilePath,
                legacyRowsMigrated = migratedRows,
                plan = plan,
                integrityOk = true,
                details = summary,
            )
        } catch (err: Exception) {
            return MigrationExecutionReport(
                dryRun = false,
                success = false,
                appliedVersion = plan.fromVersion,
                backupFilePath = backupFilePath,
                legacyRowsMigrated = 0,
                plan = plan,
                integrityOk = false,
                details = "Rollback executado: ${err.message}",
            )
        } finally {
            db.endTransaction()
        }
    }

    private fun isMappableLegacyTable(tableName: String, columns: List<String>): Boolean {
        val lower = columns.map { it.lowercase() }.toSet()
        val hasName = lower.any { it in setOf("name", "nome", "title", "titulo") }
        val hasUrl = lower.any { it in setOf("url", "link", "stream_url", "raw_url") }
        val hasGroup = lower.any { it in setOf("group", "grupo", "group_title", "category", "categoria") }
        return hasName && hasUrl && (hasGroup || tableName.contains("channel", ignoreCase = true) || tableName.contains("iptv", ignoreCase = true))
    }

    private fun migrateLegacyTableToCuration(db: SupportSQLiteDatabase, tableName: String): Int {
        val cols = readTableColumns(db, tableName)
        val colLowerMap = cols.associateBy { it.lowercase() }
        val nameCol = colLowerMap["name"] ?: colLowerMap["nome"] ?: colLowerMap["title"] ?: colLowerMap["titulo"] ?: return 0
        val urlCol = colLowerMap["url"] ?: colLowerMap["link"] ?: colLowerMap["stream_url"] ?: colLowerMap["raw_url"] ?: return 0
        val groupCol = colLowerMap["group"] ?: colLowerMap["grupo"] ?: colLowerMap["group_title"] ?: colLowerMap["category"] ?: colLowerMap["categoria"]
        val logoCol = colLowerMap["logo"] ?: colLowerMap["logourl"] ?: colLowerMap["tvg_logo"]
        val tvgIdCol = colLowerMap["tvg_id"] ?: colLowerMap["tvgid"]

        val serverId = ensureLegacyServer(db, tableName)
        var count = 0
        val safeTbl = tableName.replace("`", "")

        db.query("SELECT * FROM `$safeTbl`").use { cursor ->
            val nameIdx = cursor.getColumnIndex(nameCol)
            val urlIdx = cursor.getColumnIndex(urlCol)
            val groupIdx = groupCol?.let { cursor.getColumnIndex(it) } ?: -1
            val logoIdx = logoCol?.let { cursor.getColumnIndex(it) } ?: -1
            val tvgIdx = tvgIdCol?.let { cursor.getColumnIndex(it) } ?: -1

            while (cursor.moveToNext()) {
                val rawName = if (nameIdx >= 0) cursor.getString(nameIdx).orEmpty().trim() else ""
                val rawUrl = if (urlIdx >= 0) cursor.getString(urlIdx).orEmpty().trim() else ""
                if (rawName.isBlank() || rawUrl.isBlank()) continue
                val groupTitle = if (groupIdx >= 0) cursor.getString(groupIdx).orEmpty().trim() else ""
                val logo = if (logoIdx >= 0) cursor.getString(logoIdx).orEmpty().trim() else ""
                val tvgId = if (tvgIdx >= 0) cursor.getString(tvgIdx).orEmpty().trim() else ""

                val kind =
                    if (groupTitle.contains("filme", true) || groupTitle.contains("movie", true) || rawUrl.endsWith(".mp4", true) || rawUrl.endsWith(".mkv", true)) {
                        ContentKind.MOVIE
                    } else if (Regex("S\\d{1,2}E\\d{1,2}", RegexOption.IGNORE_CASE).containsMatchIn(rawName)) {
                        ContentKind.EPISODE
                    } else {
                        ContentKind.CHANNEL
                    }

                val parsed =
                    IdentityResolver.parseIdentity(
                        rawTitle = rawName,
                        tvgId = tvgId,
                        rawUrl = rawUrl,
                        explicitKind = kind,
                    )
                val episodeSuffix =
                    if (parsed.season != null || parsed.episode != null) {
                        ":s${parsed.season ?: 0}e${parsed.episode ?: 0}"
                    } else {
                        ""
                    }
                val (canonicalKey, confidence, matchReason) =
                    when {
                        !parsed.imdbId.isNullOrBlank() ->
                            Triple("imdb:${parsed.imdbId}:${parsed.kind.wire}$episodeSuffix", 1.0, "IMDb (${parsed.imdbId})")
                        parsed.tmdbId != null ->
                            Triple("tmdb:${parsed.tmdbId}:${parsed.kind.wire}$episodeSuffix", 1.0, "TMDB (${parsed.tmdbId})")
                        else ->
                            Triple(IdentityResolver.buildFallbackCanonicalKey(parsed), 0.75, "Hash determinístico")
                    }

                val existingContentId =
                    queryScalarLongOrNull(
                        db,
                        "SELECT id FROM contents WHERE canonical_key = ? LIMIT 1",
                        arrayOf(canonicalKey),
                    )
                val contentId =
                    if (existingContentId != null) {
                        existingContentId
                    } else {
                        val cv =
                            ContentValues().apply {
                                put("canonical_key", canonicalKey)
                                put("kind", parsed.kind.name)
                                put("title", parsed.cleanTitle)
                                parsed.year?.let { put("year", it) }
                                parsed.season?.let { put("season", it) }
                                parsed.episode?.let { put("episode", it) }
                                parsed.imdbId?.let { put("imdb_id", it) }
                                parsed.tmdbId?.let { put("tmdb_id", it) }
                                put("poster", logo)
                                put("plot", "")
                                put("group_title", groupTitle)
                                put("normalized_title", parsed.normalizedTitle)
                                put("match_confidence", confidence)
                                put("match_reason", "$matchReason (migração $tableName)")
                                put("updated_at", System.currentTimeMillis())
                            }
                        db.insert("contents", SQLiteDatabase.CONFLICT_IGNORE, cv).let { id ->
                            if (id > 0L) id else queryScalarLongOrNull(db, "SELECT id FROM contents WHERE canonical_key = ? LIMIT 1", arrayOf(canonicalKey)) ?: 0L
                        }
                    }

                if (contentId > 0L) {
                    val sv =
                        ContentValues().apply {
                            put("content_id", contentId)
                            put("server_id", serverId)
                            put("raw_url", rawUrl)
                            put("resolved_url", "")
                            put("container", "")
                            put("audio_lang", "")
                            put("subs_lang", "")
                            put("status", "UNCHECKED")
                            put("score", 0.0)
                            put("decision", "AUTO")
                            put("note", "Migrado de $tableName")
                            put("score_reason", "")
                            put("consecutive_failures", 0)
                            put("group_title", groupTitle)
                            put("raw_title", rawName)
                            put("tvg_id", tvgId)
                            put("tvg_logo", logo)
                        }
                    db.insert("streams", SQLiteDatabase.CONFLICT_IGNORE, sv)
                    count++
                }
            }
        }
        return count
    }

    private fun ensureLegacyServer(db: SupportSQLiteDatabase, sourceTable: String): Long {
        val label = "Legado ($sourceTable)"
        val existing = queryScalarLongOrNull(db, "SELECT id FROM servers WHERE label = ? LIMIT 1", arrayOf(label))
        if (existing != null) return existing
        val cv =
            ContentValues().apply {
                put("label", label)
                put("kind", ServerKind.M3U.name)
                put("base_url", "legacy://$sourceTable")
                put("username", "")
                put("password", "")
                put("mac", "")
                put("headers_json", "")
                put("enabled", 1)
                put("priority", 30)
                put("max_connections", 10)
                put("global_score", 0.0)
                put("success_rate", 1.0)
                put("ok_count", 0)
                put("total_checked", 0)
                put("last_check_summary", "Migrado de $sourceTable")
                put("created_at", System.currentTimeMillis())
                put("origin", ServerOrigin.LEGACY.name)
                put("preset_tags", "")
                put("needs_debrid", 0)
                put("preset_note", "")
                put("preset_obsolete", 0)
                put("user_adopted", 1)
                put("base_url_template", "")
            }
        return db.insert("servers", SQLiteDatabase.CONFLICT_ABORT, cv)
    }

    private fun verifyPostMigrationIntegrity(
        db: SupportSQLiteDatabase,
        preLegacyRows: Int,
        migratedLegacyRows: Int,
    ): Boolean {
        val integrity =
            db.query("PRAGMA integrity_check").use { c ->
                if (c.moveToFirst()) c.getString(0) else ""
            }
        if (!integrity.equals("ok", ignoreCase = true)) return false

        val orphanStreams =
            queryScalarInt(
                db,
                "SELECT COUNT(*) FROM streams WHERE content_id NOT IN (SELECT id FROM contents) OR server_id NOT IN (SELECT id FROM servers)",
            )
        if (orphanStreams > 0) return false

        val dupKeys =
            queryScalarInt(
                db,
                "SELECT COUNT(*) FROM (SELECT canonical_key FROM contents GROUP BY canonical_key HAVING COUNT(*) > 1)",
            )
        if (dupKeys > 0) return false

        val dupUrls =
            queryScalarInt(
                db,
                "SELECT COUNT(*) FROM (SELECT server_id, raw_url FROM streams GROUP BY server_id, raw_url HAVING COUNT(*) > 1)",
            )
        if (dupUrls > 0) return false

        if (preLegacyRows > 0 && migratedLegacyRows == 0 && queryScalarInt(db, "SELECT COUNT(*) FROM streams") == 0) {
            return false
        }
        return true
    }

    private fun queryScalarInt(db: SupportSQLiteDatabase, sql: String): Int =
        db.query(sql).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private fun queryScalarLongOrNull(db: SupportSQLiteDatabase, sql: String, args: Array<Any>): Long? =
        db.query(sql, args).use { c -> if (c.moveToFirst()) c.getLong(0) else null }

    private fun sha256(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
