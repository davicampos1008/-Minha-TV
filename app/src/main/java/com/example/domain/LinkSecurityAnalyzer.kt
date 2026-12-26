package com.example.domain

import com.example.data.model.SecurityLevel
import com.example.data.model.SecurityReport
import java.net.URI
import java.util.Locale

object LinkSecurityAnalyzer {

    private val dangerousSchemes = setOf("javascript", "data", "file", "intent", "vbscript", "content")
    private val nonHttpStreamSchemes = setOf("rtmp", "rtmps", "rtsp", "udp", "rtp", "mms", "mmsh")
    private val dangerousExtensions =
        setOf(
            ".apk", ".aab", ".exe", ".msi", ".bat", ".cmd", ".sh", ".ps1",
            ".vbs", ".scr", ".jar", ".dex", ".so", ".dll", ".dmg", ".pkg",
            ".iso", ".zip", ".rar", ".7z", ".hta", ".pif",
        )
    private val dangerousContentTypes =
        setOf(
            "application/vnd.android.package-archive",
            "application/x-msdownload",
            "application/x-executable",
            "application/x-dosexec",
            "application/java-archive",
            "application/x-sh",
            "application/x-bat",
            "application/zip",
        )
    private val urlShorteners =
        setOf(
            "bit.ly", "tinyurl.com", "t.co", "is.gd", "cutt.ly",
            "rb.gy", "shorturl.at", "ow.ly", "goo.gl", "buff.ly",
        )
    private val ipv4Regex = Regex("""^\d{1,3}(\.\d{1,3}){3}$""")

    fun analyzeUrl(rawUrl: String): SecurityReport {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return SecurityReport(
                level = SecurityLevel.DANGEROUS,
                score = 0,
                reasons = listOf("Link vazio ou inválido."),
                summary = "Link inválido",
            )
        }

        val reasons = mutableListOf<String>()
        var score = 100
        var forceDangerous = false
        var forceWarning = false

        val cleanUrlForUri = trimmed.substringBefore('|').trim()
        val parsed = runCatching { URI(cleanUrlForUri) }.getOrNull()
        val scheme = parsed?.scheme?.lowercase(Locale.ROOT)
            ?: cleanUrlForUri.substringBefore(':', "").lowercase(Locale.ROOT)

        when {
            scheme in dangerousSchemes -> {
                forceDangerous = true
                score -= 90
                reasons += "Esquema perigoso ($scheme:) pode executar scripts ou abrir arquivos locais."
            }
            scheme == "http" -> {
                forceWarning = true
                score -= 18
                reasons += "Usa HTTP sem criptografia (em páginas HTTPS do navegador falha por conteúdo misto)."
            }
            scheme == "https" -> {
                reasons += "Conexão criptografada HTTPS."
            }
            scheme in nonHttpStreamSchemes -> {
                forceWarning = true
                score -= 15
                reasons += "Protocolo de streaming direto ($scheme://) não verificável no navegador."
            }
            scheme.isBlank() || (scheme != "http" && scheme != "https") -> {
                forceDangerous = true
                score -= 70
                reasons += "Protocolo desconhecido ou ausente."
            }
        }

        val authority = parsed?.rawAuthority.orEmpty()
        if (authority.contains('@')) {
            forceDangerous = true
            score -= 60
            reasons += "Contém credenciais embutidas (usuário@domínio), técnica comum em links falsos."
        }

        val host = parsed?.host?.lowercase(Locale.ROOT).orEmpty()
        if (host.isNotBlank()) {
            if (host.contains("xn--")) {
                forceWarning = true
                score -= 25
                reasons += "Domínio usa Punycode (xn--), possível imitação visual de site."
            }
            if (host in urlShorteners) {
                forceWarning = true
                score -= 25
                reasons += "Usa encurtador de URL ($host) que oculta o servidor final."
            }
            if (ipv4Regex.matches(host) || host.contains(':')) {
                forceWarning = true
                score -= 12
                reasons += "Aponta para endereço IP direto sem domínio verificado."
            }
        } else if (scheme == "http" || scheme == "https") {
            forceDangerous = true
            score -= 60
            reasons += "Host de destino ausente na URL."
        }

        val pathLower = (parsed?.path ?: cleanUrlForUri.substringBefore('?')).lowercase(Locale.ROOT)
        val matchedDangerExt = dangerousExtensions.firstOrNull { pathLower.endsWith(it) }
        if (matchedDangerExt != null) {
            forceDangerous = true
            score -= 85
            reasons += "Aponta para arquivo executável ou pacote ($matchedDangerExt), não é mídia nem playlist."
        }

        val clamped = score.coerceIn(0, 100)
        val level =
            when {
                forceDangerous || clamped < 45 -> SecurityLevel.DANGEROUS
                forceWarning || clamped < 85 -> SecurityLevel.WARNING
                else -> SecurityLevel.SAFE
            }

        val summary =
            when (level) {
                SecurityLevel.SAFE -> "Link HTTPS limpo"
                SecurityLevel.WARNING -> reasons.firstOrNull { !it.startsWith("Conexão") } ?: "Requer atenção"
                SecurityLevel.DANGEROUS -> reasons.firstOrNull() ?: "Risco detectado"
            }

        return SecurityReport(
            level = level,
            score = clamped,
            reasons = reasons,
            summary = summary,
        )
    }

    fun analyzeHttpResponse(
        originalUrl: String,
        finalUrl: String?,
        contentType: String?,
        bodyPreview: String?,
        expectPlaylist: Boolean = false,
    ): SecurityReport {
        val base = analyzeUrl(originalUrl)
        val reasons = base.reasons.toMutableList()
        var score = base.score
        var forceDangerous = base.level == SecurityLevel.DANGEROUS
        var forceWarning = base.level == SecurityLevel.WARNING

        if (!finalUrl.isNullOrBlank() && finalUrl != originalUrl) {
            val redirectReport = analyzeUrl(finalUrl)
            if (redirectReport.level == SecurityLevel.DANGEROUS) {
                forceDangerous = true
                score = minOf(score, redirectReport.score)
                reasons += "Redireciona para destino perigoso: ${redirectReport.summary}"
            } else {
                val origHost = runCatching { URI(originalUrl).host }.getOrNull()
                val destHost = runCatching { URI(finalUrl).host }.getOrNull()
                if (!origHost.isNullOrBlank() && !destHost.isNullOrBlank() && !origHost.equals(destHost, true)) {
                    forceWarning = true
                    score -= 10
                    reasons += "Redirecionou para outro domínio ($destHost)."
                }
            }
        }

        val normalizedType = contentType?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (normalizedType in dangerousContentTypes) {
            forceDangerous = true
            score -= 90
            reasons += "O servidor tentou entregar um arquivo executável/APK ($normalizedType)!"
        } else if (normalizedType == "text/html" || normalizedType == "application/xhtml+xml") {
            val previewTrimmed = bodyPreview?.trimStart().orEmpty()
            if (!previewTrimmed.startsWith("#EXTM3U", ignoreCase = true)) {
                forceWarning = true
                score -= 30
                reasons += if (expectPlaylist) {
                    "O servidor respondeu uma página HTML em vez de uma playlist M3U."
                } else {
                    "O link retornou uma página HTML (possível página de erro, bloqueio ou anúncio)."
                }
            }
        }

        if (!bodyPreview.isNullOrBlank()) {
            val lowerPreview = bodyPreview.lowercase(Locale.ROOT)
            if (lowerPreview.contains("<script") && !lowerPreview.contains("#extm3u")) {
                forceWarning = true
                score -= 25
                reasons += "Conteúdo contém código HTML/JavaScript em vez de fluxo de vídeo."
            }
        }

        val clamped = score.coerceIn(0, 100)
        val level =
            when {
                forceDangerous || clamped < 45 -> SecurityLevel.DANGEROUS
                forceWarning || clamped < 85 -> SecurityLevel.WARNING
                else -> SecurityLevel.SAFE
            }
        val summary =
            when (level) {
                SecurityLevel.SAFE -> "Verificado e seguro"
                SecurityLevel.WARNING -> reasons.lastOrNull() ?: "Atenção ao conteúdo"
                SecurityLevel.DANGEROUS -> reasons.lastOrNull() ?: "Bloqueado por segurança"
            }

        return SecurityReport(
            level = level,
            score = clamped,
            reasons = reasons.distinct(),
            summary = summary,
        )
    }
}
