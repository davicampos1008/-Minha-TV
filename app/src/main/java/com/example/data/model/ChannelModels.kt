package com.example.data.model

enum class ChannelStatus(val label: String) {
    UNCHECKED("Não testado"),
    ONLINE("Online"),
    OFFLINE("Offline"),
    UNVERIFIABLE("Não verificável"),
}

enum class CurationStatus(val label: String) {
    PENDING("Pendente"),
    ADDED("Adicionado"),
    NOT_WORKING("Não funciona"),
}

enum class SecurityLevel(val label: String) {
    SAFE("Seguro"),
    WARNING("Atenção"),
    DANGEROUS("Bloqueado"),
}

data class SecurityReport(
    val level: SecurityLevel,
    val score: Int,
    val reasons: List<String>,
    val summary: String,
)

data class ParsedChannel(
    val name: String,
    val url: String,
    val logoUrl: String,
    val groupTitle: String,
    val tvgId: String,
    val userAgent: String,
    val referrer: String,
    val rawExtinf: String,
    val securityReport: SecurityReport,
)

data class M3uParseResult(
    val channels: List<ParsedChannel>,
    val warnings: List<String> = emptyList(),
    val errorMessage: String? = null,
) {
    val isValid: Boolean get() = errorMessage == null && channels.isNotEmpty()
}

data class ExportChannel(
    val name: String,
    val url: String,
    val logoUrl: String,
    val groupTitle: String,
    val tvgId: String,
    val userAgent: String,
    val referrer: String,
)
