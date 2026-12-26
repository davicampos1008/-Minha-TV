package com.example.curation

import com.example.data.local.TriageStreamRow
import com.example.data.repository.CurationRepository
import org.json.JSONArray
import org.json.JSONObject

data class CuratedExportResult(
    val contentText: String,
    val itemCount: Int,
    val format: String,
)

/**
 * Generates curated outputs:
 * 1. Extended M3U (KEEP or AUTO+OK, never DEAD unless explicitly requested, deduplicated by canonical_key keeping highest score)
 * 2. Internal JSON (content + ordered stream list by score)
 * 3. Snapshot audit log recorded for every export
 */
class CurationExporter(
    private val repository: CurationRepository,
) {
    suspend fun exportExtendedM3u(
        includeDead: Boolean = false,
        title: String = "Curadoria Minha TV (M3U)",
        outputUri: String = "",
    ): CuratedExportResult {
        val rows = repository.getExportableStreams(includeDead)
        val bestByCanonical = deduplicateKeepHighestScore(rows)
        val grouped =
            bestByCanonical.sortedWith(
                compareBy<TriageStreamRow> { it.groupTitle.ifBlank { "Sem categoria" }.lowercase() }
                    .thenByDescending { it.score }
            )

        val text =
            buildString {
                appendLine("#EXTM3U")
                grouped.forEach { row ->
                    val grp = row.groupTitle.ifBlank { row.contentKind.label }.replace("\"", "'")
                    val logo = row.tvgLogo.ifBlank { row.poster }.replace("\"", "'")
                    val tvgId = row.tvgId.replace("\"", "'")
                    val displayName =
                        buildString {
                            append(row.contentTitle)
                            if (row.season != null && row.episode != null) {
                                append(" S${row.season.toString().padStart(2, '0')}E${row.episode.toString().padStart(2, '0')}")
                            }
                        }
                    val attrs =
                        buildList {
                            if (tvgId.isNotBlank()) add("""tvg-id="$tvgId"""")
                            if (logo.isNotBlank()) add("""tvg-logo="$logo"""")
                            if (grp.isNotBlank()) add("""group-title="$grp"""")
                        }.joinToString(" ")
                    val attrPrefix = if (attrs.isEmpty()) "" else " $attrs"
                    appendLine("#EXTINF:-1$attrPrefix,$displayName")
                    appendLine(com.example.security.SecureCredentialStore.redactSecrets(row.resolvedUrl.ifBlank { row.rawUrl }))
                }
            }

        repository.recordExportSnapshot(
            format = "M3U",
            title = title,
            itemCount = grouped.size,
            outputUri = outputUri,
            payloadSummary = "Deduplicado por canonical_key; includeDead=$includeDead",
        )
        return CuratedExportResult(text, grouped.size, "M3U")
    }

    suspend fun exportInternalJson(
        includeDead: Boolean = false,
        title: String = "Curadoria Minha TV (JSON)",
        outputUri: String = "",
    ): CuratedExportResult {
        val rows = repository.getExportableStreams(includeDead)
        val byContent = rows.groupBy { it.contentId }
        val rootArray = JSONArray()

        byContent.values.forEach { groupRows ->
            val head = groupRows.first()
            val contentObj = JSONObject()
            contentObj.put("content_id", head.contentId)
            contentObj.put("canonical_key", head.canonicalKey)
            contentObj.put("kind", head.contentKind.wire)
            contentObj.put("title", head.contentTitle)
            head.year?.let { contentObj.put("year", it) }
            head.season?.let { contentObj.put("season", it) }
            head.episode?.let { contentObj.put("episode", it) }
            contentObj.put("poster", head.poster)

            val streamsArr = JSONArray()
            groupRows.sortedByDescending { it.score }.forEach { s ->
                val so = JSONObject()
                so.put("stream_id", s.streamId)
                so.put("server_id", s.serverId)
                so.put("server_label", s.serverLabel)
                so.put("raw_url", com.example.security.SecureCredentialStore.redactSecrets(s.rawUrl))
                so.put("resolved_url", com.example.security.SecureCredentialStore.redactSecrets(s.resolvedUrl.ifBlank { s.rawUrl }))
                so.put("container", s.container)
                s.height?.let { so.put("height", it) }
                s.bitrateKbps?.let { so.put("bitrate_kbps", it) }
                s.latencyMs?.let { so.put("latency_ms", it) }
                so.put("status", s.status.wire)
                so.put("decision", s.decision.wire)
                so.put("score", s.score)
                so.put("score_reason", s.scoreReason)
                streamsArr.put(so)
            }
            contentObj.put("streams", streamsArr)
            rootArray.put(contentObj)
        }

        val jsonText = rootArray.toString(2)
        repository.recordExportSnapshot(
            format = "JSON",
            title = title,
            itemCount = byContent.size,
            outputUri = outputUri,
            payloadSummary = "${byContent.size} conteúdos, ${rows.size} streams ordenados por score",
        )
        return CuratedExportResult(jsonText, byContent.size, "JSON")
    }

    private fun deduplicateKeepHighestScore(rows: List<TriageStreamRow>): List<TriageStreamRow> {
        val bestMap = LinkedHashMap<String, TriageStreamRow>()
        for (row in rows) {
            val prev = bestMap[row.canonicalKey]
            if (prev == null || row.score > prev.score) {
                bestByKeyPut(bestMap, row.canonicalKey, row)
            }
        }
        return bestMap.values.toList()
    }

    private fun bestByKeyPut(map: MutableMap<String, TriageStreamRow>, key: String, row: TriageStreamRow) {
        map[key] = row
    }
}
