package com.example.domain

import com.example.data.model.ExportChannel
import com.example.data.model.M3uParseResult
import com.example.data.model.ParsedChannel
import org.json.JSONObject

object M3uParser {

    private val attrRegex = Regex("""([A-Za-z0-9_-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s,]+))""")

    fun parse(rawContent: String): M3uParseResult {
        val cleaned = rawContent.removePrefix("\uFEFF").trim()
        if (cleaned.isBlank()) {
            return M3uParseResult(
                channels = emptyList(),
                errorMessage = "O conteúdo da playlist está vazio.",
            )
        }

        val lowerHead = cleaned.take(512).lowercase()
        if (lowerHead.contains("<!doctype html") || lowerHead.contains("<html")) {
            return M3uParseResult(
                channels = emptyList(),
                errorMessage = "O arquivo ou link retornou uma página HTML em vez de uma playlist M3U válida.",
            )
        }

        val lines = cleaned.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val hasExtM3u = lines.firstOrNull()?.startsWith("#EXTM3U", ignoreCase = true) == true
        val hasAnyStreamOrExtinf =
            lines.any {
                it.startsWith("#EXTINF", ignoreCase = true) ||
                    it.contains("://")
            }

        if (!hasExtM3u && !hasAnyStreamOrExtinf) {
            return M3uParseResult(
                channels = emptyList(),
                errorMessage = "Formato inválido: cabeçalho #EXTM3U ou links de transmissão não encontrados.",
            )
        }

        val channels = ArrayList<ParsedChannel>()
        val warnings = mutableListOf<String>()
        if (!hasExtM3u) {
            warnings += "Cabeçalho #EXTM3U ausente; canais lidos em modo de compatibilidade."
        }

        var pendingName = ""
        var pendingLogo = ""
        var pendingGroup = ""
        var pendingTvgId = ""
        var pendingUserAgent = ""
        var pendingReferrer = ""
        var pendingExtinfLine = ""
        val pendingHeaderLines = mutableListOf<String>()

        fun resetPending() {
            pendingName = ""
            pendingLogo = ""
            pendingGroup = ""
            pendingTvgId = ""
            pendingUserAgent = ""
            pendingReferrer = ""
            pendingExtinfLine = ""
            pendingHeaderLines.clear()
        }

        for (line in lines) {
            when {
                line.startsWith("#EXTM3U", ignoreCase = true) -> Unit

                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    // If previous EXTINF had no URL, reset it before starting new entry
                    if (pendingExtinfLine.isNotEmpty()) {
                        resetPending()
                    }
                    pendingExtinfLine = line
                    val commaIdx = findTitleCommaIndex(line)
                    val metaPart = if (commaIdx >= 0) line.substring(0, commaIdx) else line
                    val titlePart = if (commaIdx >= 0) line.substring(commaIdx + 1).trim() else ""

                    val attrs = extractAttributes(metaPart)
                    pendingTvgId = attrs["tvg-id"].orEmpty()
                    pendingLogo = attrs["tvg-logo"].orEmpty().ifBlank { attrs["logo"].orEmpty() }
                    pendingGroup = attrs["group-title"].orEmpty()
                    pendingUserAgent = attrs["http-user-agent"].orEmpty().ifBlank { attrs["user-agent"].orEmpty() }
                    pendingReferrer = attrs["http-referrer"].orEmpty().ifBlank { attrs["http-referer"].orEmpty() }
                    pendingName = titlePart.ifBlank { attrs["tvg-name"].orEmpty() }
                }

                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    val grp = line.substringAfter(':', "").trim()
                    if (pendingGroup.isBlank() && grp.isNotBlank()) {
                        pendingGroup = grp
                    }
                }

                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    pendingHeaderLines += line
                    val opt = line.substringAfter(':', "").trim()
                    val key = opt.substringBefore('=').trim().lowercase()
                    val value = opt.substringAfter('=', "").trim()
                    when (key) {
                        "http-user-agent" -> if (value.isNotBlank()) pendingUserAgent = value
                        "http-referrer", "http-referer" -> if (value.isNotBlank()) pendingReferrer = value
                    }
                }

                line.startsWith("#EXTHTTP:", ignoreCase = true) -> {
                    pendingHeaderLines += line
                    val jsonRaw = line.substringAfter(':', "").trim()
                    runCatching {
                        val obj = JSONObject(jsonRaw)
                        val ua = obj.optString("User-Agent").ifBlank { obj.optString("user-agent") }
                        val ref = obj.optString("Referer").ifBlank { obj.optString("Referrer") }
                        if (ua.isNotBlank()) pendingUserAgent = ua
                        if (ref.isNotBlank()) pendingReferrer = ref
                    }
                }

                line.startsWith("#") -> {
                    // Ignore other comments/directives
                }

                else -> {
                    // Stream URL line (supports optional |User-Agent=...&Referer=...)
                    val (cleanUrl, pipeUa, pipeRef) = splitPipeHeaders(line)
                    if (cleanUrl.contains("://")) {
                        val finalUa = pipeUa.ifBlank { pendingUserAgent }
                        val finalRef = pipeRef.ifBlank { pendingReferrer }
                        val finalGroup = pendingGroup.ifBlank { "Sem grupo" }
                        val finalName = pendingName.ifBlank { inferNameFromUrl(cleanUrl) }
                        val rawExtinfBlock =
                            buildString {
                                if (pendingExtinfLine.isNotBlank()) {
                                    appendLine(pendingExtinfLine)
                                } else {
                                    appendLine(
                                        formatExtinfLine(
                                            name = finalName,
                                            logoUrl = pendingLogo,
                                            groupTitle = finalGroup,
                                            tvgId = pendingTvgId,
                                        )
                                    )
                                }
                                pendingHeaderLines.forEach { appendLine(it) }
                                append(line)
                            }
                        channels +=
                            ParsedChannel(
                                name = finalName,
                                url = cleanUrl,
                                logoUrl = pendingLogo,
                                groupTitle = finalGroup,
                                tvgId = pendingTvgId,
                                userAgent = finalUa,
                                referrer = finalRef,
                                rawExtinf = rawExtinfBlock,
                                securityReport = LinkSecurityAnalyzer.analyzeUrl(cleanUrl),
                            )
                    } else {
                        warnings += "Linha ignorada (URL inválida): ${line.take(60)}"
                    }
                    resetPending()
                }
            }
        }

        if (channels.isEmpty()) {
            return M3uParseResult(
                channels = emptyList(),
                warnings = warnings,
                errorMessage = "Nenhum link de canal válido foi encontrado na playlist.",
            )
        }

        return M3uParseResult(
            channels = channels,
            warnings = warnings,
            errorMessage = null,
        )
    }

    private fun extractAttributes(metaPart: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        attrRegex.findAll(metaPart).forEach { match ->
            val key = match.groupValues[1].lowercase()
            val value =
                match.groupValues[2].ifEmpty {
                    match.groupValues[3].ifEmpty { match.groupValues[4] }
                }
            map[key] = value.trim()
        }
        return map
    }

    private fun findTitleCommaIndex(line: String): Int {
        var inDoubleQuotes = false
        var inSingleQuotes = false
        for (i in line.indices) {
            when (val ch = line[i]) {
                '"' -> if (!inSingleQuotes) inDoubleQuotes = !inDoubleQuotes
                '\'' -> if (!inDoubleQuotes) inSingleQuotes = !inSingleQuotes
                ',' -> if (!inDoubleQuotes && !inSingleQuotes) return i
            }
        }
        return -1
    }

    private fun splitPipeHeaders(rawUrlLine: String): Triple<String, String, String> {
        val pipeIdx = rawUrlLine.indexOf('|')
        if (pipeIdx < 0) return Triple(rawUrlLine.trim(), "", "")
        val url = rawUrlLine.substring(0, pipeIdx).trim()
        val query = rawUrlLine.substring(pipeIdx + 1)
        var ua = ""
        var ref = ""
        query.split('&').forEach { pair ->
            val k = pair.substringBefore('=').trim().lowercase()
            val v = pair.substringAfter('=', "").trim()
            when (k) {
                "user-agent", "http-user-agent" -> ua = v
                "referer", "referrer", "http-referer", "http-referrer" -> ref = v
            }
        }
        return Triple(url, ua, ref)
    }

    private fun inferNameFromUrl(url: String): String {
        val segment = url.substringBefore('?').substringAfterLast('/').trim()
        return segment.ifBlank { "Canal sem nome" }
    }

    fun formatExtinfLine(
        name: String,
        logoUrl: String,
        groupTitle: String,
        tvgId: String,
    ): String {
        val attrs = buildList {
            if (tvgId.isNotBlank()) add("""tvg-id="${escapeAttr(tvgId)}"""")
            if (logoUrl.isNotBlank()) add("""tvg-logo="${escapeAttr(logoUrl)}"""")
            if (groupTitle.isNotBlank()) add("""group-title="${escapeAttr(groupTitle)}"""")
        }
        val attrsJoined = if (attrs.isEmpty()) "" else " " + attrs.joinToString(" ")
        return "#EXTINF:-1$attrsJoined,$name"
    }

    fun formatExtinfBlock(channel: ExportChannel): String =
        buildString {
            appendLine(
                formatExtinfLine(
                    name = channel.name,
                    logoUrl = channel.logoUrl,
                    groupTitle = channel.groupTitle,
                    tvgId = channel.tvgId,
                )
            )
            if (channel.userAgent.isNotBlank()) {
                appendLine("#EXTVLCOPT:http-user-agent=${channel.userAgent}")
            }
            if (channel.referrer.isNotBlank()) {
                appendLine("#EXTVLCOPT:http-referrer=${channel.referrer}")
            }
            append(channel.url)
        }

    fun serializePlaylist(
        channels: List<ExportChannel>,
        epgUrl: String = "",
    ): String =
        buildString {
            val cleanEpg = epgUrl.trim()
            if (cleanEpg.isNotBlank()) {
                appendLine("""#EXTM3U url-tvg="${escapeAttr(cleanEpg)}"""")
            } else {
                appendLine("#EXTM3U")
            }
            channels.forEach { ch ->
                appendLine(formatExtinfBlock(ch))
            }
        }

    private fun escapeAttr(value: String): String =
        value.replace("\"", "'").replace("\n", " ").replace("\r", " ")
}
