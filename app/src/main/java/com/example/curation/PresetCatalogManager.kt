package com.example.curation

import android.content.Context
import com.example.data.local.CurationDao
import com.example.data.local.PresetCatalogStateEntity
import com.example.data.local.ServerEntity
import com.example.data.model.PresetSourceSpec
import com.example.data.model.PresetSyncSummary
import com.example.data.model.ServerKind
import com.example.data.model.ServerOrigin
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Syncs the bundled JSON asset (`recommended_sources.json`) into the local `servers` table.
 * Rules:
 * - Zero URLs hardcoded in Kotlin code.
 * - First run imports presets with `enabled = false`, `origin = PRESET`, `userAdopted = false`.
 * - User-created or user-adopted servers are NEVER overwritten on preset updates.
 * - Presets removed in newer versions are flagged `presetObsolete = true` (never deleted automatically).
 * - Removing a preset from user list only unlinks/removes the suggestion cleanly.
 */
class PresetCatalogManager(
    private val context: Context,
    private val dao: CurationDao,
) {
    fun loadBundledJsonText(assetName: String = ASSET_FILE): String =
        context.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { it.readText() }

    fun parsePresetCatalog(rawJson: String): Pair<Int?, List<PresetSourceSpec>> {
        val trimmed = rawJson.trim()
        var explicitVersion: Int? = null
        val arr =
            if (trimmed.startsWith("{")) {
                val root = JSONObject(trimmed)
                explicitVersion = root.optInt("version", 0).takeIf { it > 0 }
                root.optJSONArray("sources") ?: JSONArray()
            } else {
                JSONArray(trimmed)
            }
        val list = ArrayList<PresetSourceSpec>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id", "").trim()
            val label = obj.optString("label", "").trim()
            val baseUrl = obj.optString("base_url", "").trim()
            if (id.isBlank() || label.isBlank() || baseUrl.isBlank()) continue
            val tagsArr = obj.optJSONArray("tags") ?: JSONArray()
            val tags =
                buildList {
                    for (t in 0 until tagsArr.length()) {
                        val tag = tagsArr.optString(t, "").trim()
                        if (tag.isNotBlank()) add(tag)
                    }
                }
            list +=
                PresetSourceSpec(
                    id = id,
                    label = label,
                    kind = ServerKind.fromWire(obj.optString("kind", "addon")),
                    baseUrl = baseUrl,
                    tags = tags,
                    needsDebrid = obj.optBoolean("needs_debrid", false),
                    enabledByDefault = obj.optBoolean("enabled_by_default", false),
                    note = obj.optString("note", "").trim(),
                )
        }
        return explicitVersion to list
    }

    suspend fun syncFromAsset(rawJsonOverride: String? = null): PresetSyncSummary =
        withContext(Dispatchers.IO) {
            val raw = rawJsonOverride ?: loadBundledJsonText()
            val checksum = sha256(raw.trim())
            val state = dao.getPresetCatalogState()
            if (state != null && state.checksum == checksum) {
                return@withContext PresetSyncSummary(
                    version = state.version,
                    checksum = checksum,
                    insertedCount = 0,
                    updatedCount = 0,
                    obsoleteCount = 0,
                    changed = false,
                )
            }

            val (explicitVersion, specs) = parsePresetCatalog(raw)
            val nextVersion = explicitVersion ?: ((state?.version ?: 0) + 1)
            val existingPresets = dao.getAllPresetServersSync()
            val byPresetId = existingPresets.associateBy { it.presetId }
            val incomingIds = specs.map { it.id }.toSet()

            var inserted = 0
            var updated = 0
            var obsolete = 0

            for (spec in specs) {
                val existing = byPresetId[spec.id]
                val tagsCsv = spec.tags.joinToString(",")
                if (existing == null) {
                    dao.insertServer(
                        ServerEntity(
                            label = spec.label,
                            kind = spec.kind,
                            baseUrl = spec.baseUrl,
                            enabled = false, // Always disabled until user adopts
                            origin = ServerOrigin.PRESET,
                            presetId = spec.id,
                            presetTags = tagsCsv,
                            needsDebrid = spec.needsDebrid,
                            presetNote = spec.note,
                            presetObsolete = false,
                            userAdopted = false,
                            baseUrlTemplate = spec.baseUrl,
                            lastCheckSummary = "Sugestão v$nextVersion",
                        )
                    )
                    inserted++
                } else {
                    // Preserve user-adopted servers untouched; only un-adopted suggestions refresh metadata
                    if (!existing.userAdopted && existing.origin == ServerOrigin.PRESET) {
                        dao.updateServer(
                            existing.copy(
                                label = spec.label,
                                kind = spec.kind,
                                baseUrl = spec.baseUrl,
                                presetTags = tagsCsv,
                                needsDebrid = spec.needsDebrid,
                                presetNote = spec.note,
                                presetObsolete = false,
                                baseUrlTemplate = spec.baseUrl,
                            )
                        )
                        updated++
                    } else if (existing.presetObsolete) {
                        dao.markPresetObsolete(existing.id, false)
                    }
                }
            }

            existingPresets.forEach { existing ->
                val pid = existing.presetId
                if (pid != null && pid !in incomingIds && !existing.presetObsolete) {
                    dao.markPresetObsolete(existing.id, true)
                    obsolete++
                }
            }

            dao.upsertPresetCatalogState(
                PresetCatalogStateEntity(
                    id = 1,
                    version = nextVersion,
                    checksum = checksum,
                    importedAt = System.currentTimeMillis(),
                )
            )

            PresetSyncSummary(
                version = nextVersion,
                checksum = checksum,
                insertedCount = inserted,
                updatedCount = updated,
                obsoleteCount = obsolete,
                changed = true,
            )
        }

    suspend fun adoptPreset(serverId: Long) =
        withContext(Dispatchers.IO) {
            val srv = dao.getServerById(serverId) ?: return@withContext
            if (!srv.presetObsolete) {
                dao.adoptPresetServer(serverId)
            }
        }

    suspend fun adoptAllByTag(tag: String): Int =
        withContext(Dispatchers.IO) {
            val cleanTag = tag.trim().lowercase()
            val targets =
                dao.getAllPresetServersSync().filter { srv ->
                    !srv.presetObsolete &&
                        !srv.userAdopted &&
                        !srv.needsDebrid &&
                        (cleanTag.isBlank() || srv.presetTags.split(',').any { it.trim().equals(cleanTag, ignoreCase = true) })
                }
            targets.forEach { dao.adoptPresetServer(it.id) }
            targets.size
        }

    suspend fun removePresetLink(serverId: Long) =
        withContext(Dispatchers.IO) {
            dao.deleteServerById(serverId)
        }

    private fun sha256(text: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val ASSET_FILE = "recommended_sources.json"
    }
}
