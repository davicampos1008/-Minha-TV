package com.example.domain

import java.text.Normalizer
import kotlin.math.min
import kotlin.math.roundToInt
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class HlsVariantInfo(
    val url: String,
    val bandwidth: Long,
    val resolution: String,
    val pixelCount: Long,
)

data class StreamInspection(
    val isConfirmedStream: Boolean,
    val isHtmlPage: Boolean,
    val streamKindLabel: String,
    val resolution: String = "",
    val bandwidth: Long? = null,
    val bestUrl: String = "",
    val pixelCount: Long = 0L,
)

object M3uDoctorAnalyzer {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NOISE_TAGS_REGEX =
        Regex("\\b(fhd|uhd|hd|sd|4k|1080p?|720p?|h265|hevc|backup|alt|op\\d*)\\b", RegexOption.IGNORE_CASE)
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]+")
    private val BANDWIDTH_REGEX = Regex("""BANDWIDTH=(\d+)""")
    private val RESOLUTION_REGEX = Regex("""RESOLUTION=(\d+)x(\d+)""", RegexOption.IGNORE_CASE)

    private val OK_CONTENT_TYPES =
        listOf("mpegurl", "mp2t", "octet-stream", "video/", "dash+xml")

    /**
     * Normalizes a channel name for smart deduplication across quality/backup variants
     * (e.g. "Globo SP HD" and "Globo SP FHD" -> "globo sp").
     */
    fun normalizeChannelKey(name: String): String {
        if (name.isBlank()) return ""
        val decomposed = Normalizer.normalize(name, Normalizer.Form.NFKD)
        val ascii = DIACRITICS_REGEX.replace(decomposed, "").lowercase()
        val strippedTags = NOISE_TAGS_REGEX.replace(ascii, " ")
        return NON_ALNUM_REGEX.replace(strippedTags, " ").trim().replace(Regex("\\s+"), " ")
    }

    /**
     * Inspects up to the first 4KB of an HTTP stream response to verify whether it is a real
     * HLS playlist, MPEG-TS packet stream, or video stream, and extracts master HLS variants.
     */
    fun inspectStreamContent(
        bytes: ByteArray,
        readCount: Int,
        contentType: String,
        finalUrl: String,
    ): StreamInspection {
        val len = readCount.coerceIn(0, bytes.size)
        val previewText =
            if (len > 0) String(bytes, 0, len, Charsets.UTF_8) else ""
        val lowerCt = contentType.lowercase()
        val trimmedText = previewText.trimStart()

        val hasExtM3u = trimmedText.startsWith("#EXTM3U", ignoreCase = true) || previewText.contains("#EXT-X-", ignoreCase = true)
        val isHtmlPage =
            (lowerCt.contains("text/html") ||
                trimmedText.startsWith("<!doctype html", ignoreCase = true) ||
                trimmedText.startsWith("<html", ignoreCase = true)) && !hasExtM3u

        if (isHtmlPage) {
            return StreamInspection(
                isConfirmedStream = false,
                isHtmlPage = true,
                streamKindLabel = "HTML",
            )
        }

        // MPEG-TS sync byte (0x47) check at offset 0 (and offset 188 if available)
        val isMpegTs =
            len >= 4 &&
                (bytes[0].toInt() and 0xFF) == 0x47 &&
                (len < 189 || (bytes[188].toInt() and 0xFF) == 0x47)

        val hasVideoMime = OK_CONTENT_TYPES.any { lowerCt.contains(it) }

        if (hasExtM3u && previewText.contains("#EXT-X-STREAM-INF", ignoreCase = true)) {
            val bestVariant = extractBestHlsVariant(previewText, finalUrl)
            if (bestVariant != null) {
                return StreamInspection(
                    isConfirmedStream = true,
                    isHtmlPage = false,
                    streamKindLabel = "HLS Master",
                    resolution = bestVariant.resolution,
                    bandwidth = bestVariant.bandwidth.takeIf { it > 0L },
                    bestUrl = bestVariant.url,
                    pixelCount = bestVariant.pixelCount,
                )
            }
        }

        val confirmed = hasExtM3u || isMpegTs || hasVideoMime
        val label =
            when {
                hasExtM3u -> "HLS M3U8"
                isMpegTs -> "MPEG-TS"
                hasVideoMime -> contentType.substringBefore(';').ifBlank { "Stream" }
                else -> contentType.substringBefore(';').ifBlank { "Desconhecido" }
            }

        return StreamInspection(
            isConfirmedStream = confirmed,
            isHtmlPage = false,
            streamKindLabel = label,
        )
    }

    fun extractBestHlsVariant(m3u8Text: String, baseUrl: String): HlsVariantInfo? {
        val lines = m3u8Text.lineSequence().map { it.trim() }.toList()
        val parsedBase = baseUrl.toHttpUrlOrNull()
        val variants = mutableListOf<HlsVariantInfo>()

        for (i in lines.indices) {
            val line = lines[i]
            if (!line.startsWith("#EXT-X-STREAM-INF", ignoreCase = true)) continue

            val bandwidth =
                BANDWIDTH_REGEX.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            val resMatch = RESOLUTION_REGEX.find(line)
            val width = resMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
            val height = resMatch?.groupValues?.getOrNull(2)?.toLongOrNull() ?: 0L
            val resolution = if (width > 0L && height > 0L) "${width}x${height}" else ""
            val pixels = width * height

            // Next non-comment non-empty line is the variant URI
            var nextUrl = ""
            for (j in (i + 1) until lines.size) {
                val cand = lines[j]
                if (cand.isNotEmpty() && !cand.startsWith("#")) {
                    nextUrl = parsedBase?.resolve(cand)?.toString() ?: cand
                    break
                }
            }

            if (nextUrl.isNotBlank()) {
                variants +=
                    HlsVariantInfo(
                        url = nextUrl,
                        bandwidth = bandwidth,
                        resolution = resolution,
                        pixelCount = pixels,
                    )
            }
        }

        return variants.maxWithOrNull(compareBy<HlsVariantInfo>({ it.bandwidth }, { it.pixelCount }))
    }

    fun computeQualityScore(
        latencyMs: Long?,
        resolution: String = "",
        bandwidth: Long? = null,
    ): Double {
        val parts = resolution.lowercase().split('x')
        val explicitPixels =
            if (parts.size == 2) {
                (parts[0].toLongOrNull() ?: 0L) * (parts[1].toLongOrNull() ?: 0L)
            } else {
                0L
            }
        val effectivePixels =
            if (explicitPixels > 0L) {
                explicitPixels
            } else if (bandwidth != null && bandwidth > 0L) {
                when {
                    bandwidth >= 6_000_000L -> 1920L * 1080L
                    bandwidth >= 2_500_000L -> 1280L * 720L
                    bandwidth >= 1_000_000L -> 854L * 480L
                    else -> 640L * 360L
                }
            } else {
                0L
            }
        val resPoints = min(40.0, effectivePixels.toDouble() / 50_000.0)
        val lat = (latencyMs ?: 2000L).coerceAtLeast(1L)
        val latPoints = min(10.0, 2000.0 / lat.toDouble())
        val raw = 50.0 + resPoints + latPoints
        return (raw * 10.0).roundToInt() / 10.0
    }

    fun formatResolutionBadge(resolution: String): String {
        val height = resolution.lowercase().substringAfter('x', "").toIntOrNull() ?: return ""
        return when {
            height >= 2160 -> "4K"
            height >= 1440 -> "1440p"
            height >= 1080 -> "1080p"
            height >= 720 -> "720p"
            height >= 480 -> "480p"
            height > 0 -> "${height}p"
            else -> ""
        }
    }
}
