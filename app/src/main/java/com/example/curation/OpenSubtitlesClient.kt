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
import org.json.JSONObject

data class OpenSubtitleCandidate(
    val fileId: Long,
    val fileName: String,
    val language: String,
    val release: String,
    val downloadCount: Int,
)

/**
 * Searches and downloads subtitles from OpenSubtitles REST API v1 into app cache
 * so ExoPlayer/Media3 can attach them via SubtitleConfiguration.
 */
class OpenSubtitlesClient(
    private val context: Context,
    baseHttpClient: OkHttpClient,
) {
    private val client =
        baseHttpClient.newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

    suspend fun searchSubtitles(
        query: String,
        imdbId: String? = null,
        apiKey: String = "",
        languages: String = "pt-br,pt,en",
    ): Result<List<OpenSubtitleCandidate>> =
        withContext(Dispatchers.IO) {
            runCatching {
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
                val builder =
                    Request.Builder()
                        .url(url)
                        .header("User-Agent", "MinhaTV v1.0")
                        .header("Accept", "application/json")
                if (apiKey.isNotBlank()) {
                    builder.header("Api-Key", apiKey.trim())
                }
                client.newCall(builder.get().build()).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("OpenSubtitles HTTP ${resp.code}: ${body.take(140)}")
                    }
                    val data = JSONObject(body).optJSONArray("data") ?: return@runCatching emptyList()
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
                            )
                    }
                    out
                }
            }
        }

    suspend fun downloadSubtitleToCache(
        fileId: Long,
        fileName: String,
        apiKey: String = "",
    ): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject().put("file_id", fileId).toString()
                val reqBuilder =
                    Request.Builder()
                        .url("https://api.opensubtitles.com/api/v1/download")
                        .header("User-Agent", "MinhaTV v1.0")
                        .header("Accept", "application/json")
                        .header("Content-Type", "application/json")
                        .post(payload.toRequestBody("application/json".toMediaType()))
                if (apiKey.isNotBlank()) {
                    reqBuilder.header("Api-Key", apiKey.trim())
                }
                val link =
                    client.newCall(reqBuilder.build()).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) error("Erro OpenSubtitles download (HTTP ${resp.code})")
                        JSONObject(raw).optString("link").takeIf { it.startsWith("https://") }
                            ?: error("Link de legenda indisponível.")
                    }

                val subDir = File(context.cacheDir, "subtitles").apply { mkdirs() }
                val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "sub_$fileId.srt" }
                val destFile = File(subDir, safeName)
                client.newCall(Request.Builder().url(link).get().build()).execute().use { dlResp ->
                    if (!dlResp.isSuccessful) error("Falha ao baixar legenda (HTTP ${dlResp.code})")
                    dlResp.body?.byteStream()?.use { input ->
                        destFile.outputStream().use { out -> input.copyTo(out) }
                    }
                }
                Uri.fromFile(destFile)
            }
        }
}
