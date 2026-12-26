package com.example.data.model

enum class ServerKind(val wire: String, val label: String) {
    M3U("m3u", "M3U"),
    XTREAM("xtream", "Xtream"),
    STALKER("stalker", "Stalker"),
    ADDON("addon", "Addon"),
    JSON("json", "JSON");

    companion object {
        fun fromWire(raw: String): ServerKind =
            entries.firstOrNull { it.wire.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: M3U
    }
}

enum class ServerOrigin(val wire: String, val label: String) {
    USER("user", "Usuário"),
    PRESET("preset", "Recomendado"),
    DEBRID_ADDON("debrid_addon", "Addon Debrid"),
    LEGACY("legacy", "Legado");

    companion object {
        fun fromWire(raw: String): ServerOrigin =
            entries.firstOrNull { it.wire.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: USER
    }
}

enum class DebridProvider(
    val wire: String,
    val label: String,
    val profileUrl: String,
) {
    REAL_DEBRID("realdebrid", "Real-Debrid", "https://api.real-debrid.com/rest/1.0/user"),
    ALL_DEBRID("alldebrid", "AllDebrid", "https://api.alldebrid.com/v4/user?agent=MinhaTV"),
    PREMIUMIZE("premiumize", "Premiumize", "https://www.premiumize.me/api/account/info"),
    DEBRID_LINK("debridlink", "Debrid-Link", "https://debrid-link.com/api/v2/account/infos"),
    EASY_DEBRID("easydebrid", "EasyDebrid", "https://easydebrid.com/api/v1/user/details"),
    OFFCLOUD("offcloud", "Offcloud", "https://offcloud.com/api/account/stats"),
    PUT_IO("putio", "Put.io", "https://api.put.io/v2/account/info");

    companion object {
        fun fromWire(raw: String): DebridProvider =
            entries.firstOrNull { it.wire.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: REAL_DEBRID
    }
}

data class DebridValidationResult(
    val isChecking: Boolean = false,
    val isValid: Boolean = false,
    val isExpired: Boolean = false,
    val isExpiringSoon: Boolean = false,
    val username: String = "",
    val planName: String = "",
    val expiresAtMs: Long? = null,
    val expiresAtFormatted: String = "",
    val daysRemaining: Int? = null,
    val message: String = "",
)

data class PresetSourceSpec(
    val id: String,
    val label: String,
    val kind: ServerKind,
    val baseUrl: String,
    val tags: List<String>,
    val needsDebrid: Boolean,
    val enabledByDefault: Boolean,
    val note: String,
)

data class PresetSyncSummary(
    val version: Int,
    val checksum: String,
    val insertedCount: Int,
    val updatedCount: Int,
    val obsoleteCount: Int,
    val changed: Boolean,
)

data class MigrationPlan(
    val fromVersion: Int,
    val toVersion: Int,
    val tablesToCreate: List<String> = emptyList(),
    val columnsToAdd: List<String> = emptyList(),
    val backupTablesToCreate: List<String> = emptyList(),
    val legacyTablesToMigrate: List<String> = emptyList(),
    val estimatedRowsBefore: Map<String, Int> = emptyMap(),
    val notes: List<String> = emptyList(),
) {
    val hasWork: Boolean
        get() = tablesToCreate.isNotEmpty() || columnsToAdd.isNotEmpty() ||
            backupTablesToCreate.isNotEmpty() || legacyTablesToMigrate.isNotEmpty()

    fun formatReport(): String =
        buildString {
            appendLine("Plano de Migração (v$fromVersion -> v$toVersion):")
            appendLine("- Criar tabelas (${tablesToCreate.size}): ${tablesToCreate.ifEmpty { listOf("nenhuma") }.joinToString()}")
            appendLine("- Adicionar colunas (${columnsToAdd.size}): ${columnsToAdd.ifEmpty { listOf("nenhuma") }.joinToString()}")
            appendLine("- Tabelas _backup_* (${backupTablesToCreate.size}): ${backupTablesToCreate.ifEmpty { listOf("nenhuma") }.joinToString()}")
            appendLine("- Tabelas legadas para mapear (${legacyTablesToMigrate.size}): ${legacyTablesToMigrate.ifEmpty { listOf("nenhuma") }.joinToString()}")
            if (notes.isNotEmpty()) {
                notes.forEach { appendLine("• $it") }
            }
        }
}

data class MigrationExecutionReport(
    val dryRun: Boolean,
    val success: Boolean,
    val appliedVersion: Int,
    val backupFilePath: String,
    val legacyRowsMigrated: Int,
    val plan: MigrationPlan,
    val integrityOk: Boolean,
    val details: String,
)

enum class ContentKind(val wire: String, val label: String) {
    MOVIE("movie", "Filme"),
    SERIES("series", "Série"),
    EPISODE("episode", "Episódio"),
    CHANNEL("channel", "Canal");

    companion object {
        fun fromWire(raw: String): ContentKind =
            entries.firstOrNull { it.wire.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: MOVIE
    }
}

enum class StreamStatus(val wire: String, val label: String) {
    UNCHECKED("unchecked", "Não testado"),
    OK("ok", "OK"),
    SLOW("slow", "Lento"),
    DEAD("dead", "Morto");

    companion object {
        fun fromWire(raw: String): StreamStatus =
            entries.firstOrNull { it.wire.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: UNCHECKED
    }
}

enum class StreamDecision(val wire: String, val label: String) {
    AUTO("auto", "Auto"),
    KEEP("keep", "Manter"),
    KILL("kill", "Cortar");

    companion object {
        fun fromWire(raw: String): StreamDecision =
            entries.firstOrNull { it.wire.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: AUTO
    }
}

enum class CurationJobType(val label: String) {
    INGEST("Ingestão"),
    PROBE("Verificação"),
    EXPORT("Exportação"),
}

enum class CurationJobStatus(val label: String) {
    QUEUED("Na fila"),
    RUNNING("Executando"),
    PAUSED("Pausado"),
    COMPLETED("Concluído"),
    CANCELLED("Cancelado"),
    FAILED("Falhou"),
}

enum class AudioPreference(val label: String) {
    ANY("Qualquer áudio"),
    ORIGINAL("Preferir original"),
    DUBBED("Preferir dublado"),
}

data class DecryptedServerCredentials(
    val username: String = "",
    val password: String = "",
    val mac: String = "",
    val headers: Map<String, String> = emptyMap(),
)

data class ServerTestResult(
    val success: Boolean,
    val summary: String,
    val detail: String = "",
    val accountStatus: String = "",
    val expiresAtText: String = "",
    val maxConnections: Int? = null,
    val activeConnections: Int? = null,
    val catalogCount: Int? = null,
)

data class TriageFilterState(
    val serverId: Long? = null,
    val status: StreamStatus? = null,
    val decision: StreamDecision? = null,
    val groupTitle: String? = null,
    val minHeight: Int? = null,
    val searchQuery: String = "",
    val maxLatencyCutMs: Long = 2500L,
)

data class DecisionUndoEntry(
    val streamId: Long,
    val previousDecision: StreamDecision,
    val newDecision: StreamDecision,
    val label: String,
)
