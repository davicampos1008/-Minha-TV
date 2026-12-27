package com.example.curation

import android.content.Context
import android.net.Uri
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class OpenSubtitleCandidate(
    val fileId: Long,
    val fileName: String,
    val language: String,
    val release: String,
    val downloadCount: Int,
    val directUrl: String? = null,
    val sourceProvider: String = "OpenSubtitles",
)

/**
 * Multi-provider subtitle search & downloader that works out-of-the-box WITHOUT an API key:
 * 1. If the user configured a personal OpenSubtitles REST API v1 key, tries it first.
 * 2. Automatically uses the free public OpenSubtitles v3 (Stremio) endpoint + Cinemeta IMDb lookup
 *    so users never hit "HTTP 403 You cannot consume this service".
 * 3. Supports loading any direct .srt / .vtt / .ass subtitle URL into local cache for Media3 ExoPlayer.
 */
class OpenSubtitlesClient(
    private val context: Context,
    baseHttpClient: OkHttpClient,
) {
    private val client =
        baseHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

    suspend fun searchSubtitles(
        query: String,
        imdbId: String? = null,
        apiKey: String = "",
        languages: String = "pt-br,pt,en",
    ): Result<List<OpenSubtitleCandidate>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanedQuery = cleanSearchQuery(query)
                val normalizedLangs = parsePreferredLanguages(languages)

                // 1. Try OpenSubtitles REST API v1 ONLY if the user provided a personal API key
                if (apiKey.isNotBlank()) {
                    val v1Result =
                        runCatching {
                            searchOpenSubtitlesV1(
                                query = cleanedQuery,
                                imdbId = imdbId,
                                apiKey = apiKey.trim(),
                                languages = languages,
                            )
                        }.getOrNull()
                    if (!v1Result.isNullOrEmpty()) {
                        return@runCatching v1Result
                    }
                }

                // 2. Free public OpenSubtitles v3 (no API key required!) via IMDb ID or Cinemeta lookup
                val resolvedTargets =
                    if (!imdbId.isNullOrBlank()) {
                        val normalizedId = if (imdbId.startsWith("tt")) imdbId else "tt$imdbId"
                        listOf("movie" to normalizedId, "series" to normalizedId)
                    } else if (cleanedQuery.isNotBlank()) {
                        lookupImdbTargetsViaCinemeta(cleanedQuery)
                    } else {
                        emptyList()
                    }

                val collected = mutableListOf<OpenSubtitleCandidate>()
                val seenUrls = HashSet<String>()
                for ((mediaType, resolvedImdbId) in resolvedTargets.take(3)) {
                    val subs =
                        runCatching {
                            fetchStremioOpenSubtitlesV3(
                                mediaType = mediaType,
                                imdbId = resolvedImdbId,
                                titleHint = cleanedQuery.ifBlank { resolvedImdbId },
                                preferredLangs = normalizedLangs,
                            )
                        }.getOrDefault(emptyList())
                    subs.forEach { cand ->
                        val key = cand.directUrl ?: cand.fileId.toString()
                        if (seenUrls.add(key)) {
                            collected += cand
                        }
                    }
                    if (collected.size >= 15) break
                }

                collected.sortedWith(
                    compareBy<OpenSubtitleCandidate> { langPriority(it.language, normalizedLangs) }
                        .thenByDescending { it.downloadCount },
                )
            }
        }

    suspend fun downloadSubtitleToCache(
        candidate: OpenSubtitleCandidate,
        apiKey: String = "",
    ): Result<Uri> {
        val direct = candidate.directUrl
        if (!direct.isNullOrBlank()) {
            return downloadDirectSubtitleUrl(direct, candidate.fileName)
        }
        return downloadSubtitleToCache(
            fileId = candidate.fileId,
            fileName = candidate.fileName,
            apiKey = apiKey,
        )
    }

    suspend fun downloadDirectSubtitleUrl(
        subtitleUrl: String,
        label: String = "legenda.srt",
    ): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val trimmed = subtitleUrl.trim()
                if (!trimmed.startsWith("http://", ignoreCase = true) &&
                    !trimmed.startsWith("https://", ignoreCase = true)
                ) {
                    error("Informe um link http:// ou https:// válido de legenda (.srt, .vtt ou .ass).")
                }
                val subDir = File(context.cacheDir, "subtitles").apply { mkdirs() }
                val ext =
                    when {
                        trimmed.lowercase().contains(".vtt") -> ".vtt"
                        trimmed.lowercase().contains(".ass") -> ".ass"
                        trimmed.lowercase().contains(".ssa") -> ".ssa"
                        else -> ".srt"
                    }
                val baseName =
                    label
                        .replace(Regex("[^A-Za-z0-9._-]"), "_")
                        .take(48)
                        .ifBlank { "legenda_${System.currentTimeMillis()}" }
                val finalName = if (baseName.endsWith(ext, ignoreCase = true)) baseName else "$baseName$ext"
                val destFile = File(subDir, finalName)

                val req =
                    Request.Builder()
                        .url(trimmed)
                        .header("User-Agent", "MinhaTV/1.0 (Android)")
                        .get()
                        .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Não foi possível baixar a legenda (HTTP ${resp.code}).")
                    }
                    val bytes = resp.body?.bytes() ?: error("Arquivo de legenda vazio.")
                    if (bytes.isEmpty()) error("Arquivo de legenda vazio.")
                    destFile.writeBytes(bytes)
                }
                Uri.fromFile(destFile)
            }
        }

    suspend fun downloadSubtitleToCache(
        fileId: Long,
        fileName: String,
        apiKey: String = "",
    ): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (apiKey.isBlank()) {
                    error("Esta legenda exige uma chave pessoal do OpenSubtitles ou escolha um resultado gratuito (OpenSubtitles v3).")
                }
                val payload = JSONObject().put("file_id", fileId).toString()
                val reqBuilder =
                    Request.Builder()
                        .url("https://api.opensubtitles.com/api/v1/download")
                        .header("User-Agent", "MinhaTV v1.0")
                        .header("Accept", "application/json")
                        .header("Content-Type", "application/json")
                        .header("Api-Key", apiKey.trim())
                        .post(payload.toRequestBody("application/json".toMediaType()))

                val link =
                    client.newCall(reqBuilder.build()).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) {
                            error("OpenSubtitles recusou a chave (HTTP ${resp.code}). Verifique sua chave ou use a busca gratuita.")
                        }
                        JSONObject(raw).optString("link").takeIf { it.startsWith("https://") }
                            ?: error("Link de legenda indisponível.")
                    }

                downloadDirectSubtitleUrl(link, fileName).getOrThrow()
            }
        }

    private fun searchOpenSubtitlesV1(
        query: String,
        imdbId: String?,
        apiKey: String,
        languages: String,
    ): List<OpenSubtitleCandidate> {
        val url =
            buildString {
                append("https://api.opensubtitles.com/api/v1/subtitles?languages=")
                append(URLEncoder.encode(languages, "UTF-8"))
                if (!imdbId.isNullOrBlank()) {
                    append("&imdb_id=").append(imdbId.removePrefix("tt"))
                }
                if (query.isNotBlank()) {
                    append("&query=").append(URLEncoder.encode(query.trim(), "UTF-8"))
                }
            }
        val req =
            Request.Builder()
                .url(url)
                .header("User-Agent", "MinhaTV v1.0")
                .header("Accept", "application/json")
                .header("Api-Key", apiKey)
                .get()
                .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            val data = JSONObject(body).optJSONArray("data") ?: return emptyList()
            val out = ArrayList<OpenSubtitleCandidate>(data.length())
            for (i in 0 until data.length()) {
                val attrs = data.optJSONObject(i)?.optJSONObject("attributes") ?: continue
                val files = attrs.optJSONArray("files") ?: continue
                val firstFile = files.optJSONObject(0) ?: continue
                val fileId = firstFile.optLong("file_id", 0L)
                if (fileId <= 0L) continue
                out +=
                    OpenSubtitleCandidate(
                        fileId = fileId,
                        fileName = firstFile.optString("file_name", "legenda.srt"),
                        language = attrs.optString("language", "pt"),
                        release = attrs.optString("release", ""),
                        downloadCount = attrs.optInt("download_count", 0),
                        sourceProvider = "OpenSubtitles API",
                    )
            }
            out
        }
    }

    private fun lookupImdbTargetsViaCinemeta(query: String): List<Pair<String, String>> {
        val encoded = URLEncoder.encode(query, "UTF-8").replace("+", "%20")
        val results = mutableListOf<Pair<String, String>>()
        listOf("movie", "series").forEach { type ->
            val url = "https://v3-cinemeta.strem.io/catalog/$type/top/search=$encoded.json"
            runCatching {
                val req =
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", "MinhaTV/1.0 (Android)")
                        .get()
                        .build()
                client.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use
                    val body = resp.body?.string().orEmpty()
                    val metas = JSONObject(body).optJSONArray("metas") ?: return@use
                    for (i in 0 until minOf(metas.length(), 2)) {
                        val id = metas.optJSONObject(i)?.optString("imdb_id").orEmpty()
                            .ifBlank { metas.optJSONObject(i)?.optString("id").orEmpty() }
                        if (id.startsWith("tt")) {
                            results += type to id
                        }
                    }
                }
            }
        }
        return results.distinct()
    }

    private fun fetchStremioOpenSubtitlesV3(
        mediaType: String,
        imdbId: String,
        titleHint: String,
        preferredLangs: Set<String>,
    ): List<OpenSubtitleCandidate> {
        val url = "https://opensubtitles-v3.strem.io/subtitles/$mediaType/$imdbId.json"
        val req =
            Request.Builder()
                .url(url)
                .header("User-Agent", "MinhaTV/1.0 (Android)")
                .header("Accept", "application/json")
                .get()
                .build()
        return client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return emptyList()
            val body = resp.body?.string().orEmpty()
            parseStremioSubtitlesJson(
                jsonText = body,
                titleHint = titleHint,
                preferredLangs = preferredLangs,
            )
        }
    }

    companion object {
        fun cleanSearchQuery(raw: String): String {
            return raw
                .replace(Regex("""\[[^\]]*]"""), " ")
                .replace(Regex("""\([^)]*\)"""), " ")
                .replace(
                    Regex(
                        """\b(FHD|UHD|4K|HD|SD|1080p|720p|480p|H\.?264|H\.?265|HEVC|x264|x265|DUB|DUBLADO|LEG|LEGENDADO|DUAL|PT[\-_]?BR|BR|PT|LIVE|AO VIVO|TV)\b""",
                        RegexOption.IGNORE_CASE,
                    ),
                    " ",
                )
                .replace(Regex("""[|•\-_:]+"""), " ")
                .replace(Regex("""\s+"""), " ")
                .trim()
        }

        fun normalizeSubtitleLanguageCode(rawLang: String): String {
            return when (rawLang.trim().lowercase()) {
                "pob", "pb", "pt-br", "pt_br", "ptbr", "brazilian", "portuguese (br)" -> "pt-br"
                "por", "pt", "portuguese" -> "pt"
                "eng", "en", "english" -> "en"
                "spa", "es", "spanish" -> "es"
                else -> rawLang.trim().lowercase().ifBlank { "other" }
            }
        }

        fun parsePreferredLanguages(csv: String): Set<String> {
            val clean = csv.trim().lowercase()
            if (clean.isBlank() || clean == "all" || clean == "todos") return emptySet()
            return clean
                .split(',', ';', ' ')
                .mapNotNull { token -> token.trim().takeIf { it.isNotBlank() }?.let(::normalizeSubtitleLanguageCode) }
                .toSet()
        }

        fun parseStremioSubtitlesJson(
            jsonText: String,
            titleHint: String,
            preferredLangs: Set<String> = setOf("pt-br", "pt", "en"),
        ): List<OpenSubtitleCandidate> {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
            val arr: JSONArray = root.optJSONArray("subtitles") ?: return emptyList()
            val out = mutableListOf<OpenSubtitleCandidate>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val subUrl = obj.optString("url", "").trim()
                if (!subUrl.startsWith("http://") && !subUrl.startsWith("https://")) continue
                val lang = normalizeSubtitleLanguageCode(obj.optString("lang", ""))
                if (preferredLangs.isNotEmpty() && lang !in preferredLangs) continue
                val subId = obj.optString("id", "").ifBlank { "${i + 1}" }
                val langLabel =
                    when (lang) {
                        "pt-br" -> "PT-BR"
                        "pt" -> "PT"
                        "en" -> "EN"
                        "es" -> "ES"
                        else -> lang.uppercase()
                    }
                val fileName = "${titleHint.ifBlank { "Legenda" }} ($langLabel) #${i + 1}.srt"
                out +=
                    OpenSubtitleCandidate(
                        fileId = subId.hashCode().toLong(),
                        fileName = fileName,
                        language = lang,
                        release = "OpenSubtitles v3 • Grátis ($langLabel)",
                        downloadCount = (arr.length() - i),
                        directUrl = subUrl,
                        sourceProvider = "OpenSubtitles v3 (Grátis)",
                    )
            }
            return out.sortedBy { langPriority(it.language, preferredLangs) }.take(25)
        }

        private fun langPriority(lang: String, preferred: Set<String>): Int {
            val norm = normalizeSubtitleLanguageCode(lang)
            return when {
                norm == "pt-br" -> 0
                norm == "pt" -> 1
                preferred.contains(norm) -> 2
                norm == "en" -> 3
                norm == "es" -> 4
                else -> 5
            }
        }
    }
}
