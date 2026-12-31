package com.example.data.cloud

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.security.MessageDigest

/**
 * Produces a deterministic Firestore document ID matching `^[a-zA-Z0-9_\-]+$` (<= 128 chars).
 */
fun sanitizeFirestoreDocId(raw: String): String {
    val cleaned =
        raw.trim()
            .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_')
    if (cleaned.isNotEmpty() && cleaned.length <= 100) {
        return cleaned
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    val hex = digest.joinToString("") { "%02x".format(it) }.take(32)
    val prefix = cleaned.take(40).ifBlank { "doc" }
    return "${prefix}_$hex"
}

@Keep
@IgnoreExtraProperties
data class CloudUserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val activePlaylistKey: String? = null,
    val preferredAudioLang: String? = null,
    val preferredQuality: String? = null,
    val onlyFunctionalDefault: Boolean? = null,
    val autoPlayNext: Boolean? = null,
    val parentalControlEnabled: Boolean? = null,
    val parentalPinHash: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> =
        mapOf(
            "userId" to userId,
            "displayName" to displayName.take(100).ifBlank { "Usuário" },
            "email" to email.take(180).ifBlank { "user@minhatv.app" },
            "photoUrl" to photoUrl?.take(600),
            "activePlaylistKey" to activePlaylistKey?.take(128),
            "preferredAudioLang" to preferredAudioLang,
            "preferredQuality" to preferredQuality,
            "onlyFunctionalDefault" to onlyFunctionalDefault,
            "autoPlayNext" to autoPlayNext,
            "parentalControlEnabled" to parentalControlEnabled,
            "parentalPinHash" to parentalPinHash?.take(128),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }.mapValues { it.value!! }

    fun toPreferenceUpdateMap(): Map<String, Any> =
        mapOf(
            "displayName" to displayName.take(100).takeIf { it.isNotBlank() },
            "email" to email.take(180).takeIf { it.isNotBlank() },
            "photoUrl" to photoUrl?.take(600),
            "activePlaylistKey" to activePlaylistKey?.take(128),
            "preferredAudioLang" to preferredAudioLang,
            "preferredQuality" to preferredQuality,
            "onlyFunctionalDefault" to onlyFunctionalDefault,
            "autoPlayNext" to autoPlayNext,
            "parentalControlEnabled" to parentalControlEnabled,
            "parentalPinHash" to parentalPinHash?.take(128),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }.mapValues { it.value!! }
}

@Keep
@IgnoreExtraProperties
data class CloudFavorite(
    @DocumentId val id: String = "",
    val itemKey: String = "",
    val title: String = "",
    val mediaCategory: String = "LIVE",
    val posterUrl: String? = null,
    val groupTitle: String? = null,
    val streamUrl: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> =
        mapOf(
            "itemKey" to itemKey.take(180),
            "title" to title.take(240).ifBlank { "Sem título" },
            "mediaCategory" to normalizeMediaCategory(mediaCategory),
            "posterUrl" to posterUrl?.take(1000),
            "groupTitle" to groupTitle?.take(160),
            "streamUrl" to streamUrl?.take(1500),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }.mapValues { it.value!! }
}

@Keep
@IgnoreExtraProperties
data class CloudWatchHistory(
    @DocumentId val id: String = "",
    val itemKey: String = "",
    val title: String = "",
    val mediaCategory: String = "MOVIE",
    val posterUrl: String? = null,
    val streamUrl: String? = null,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> =
        mapOf(
            "itemKey" to itemKey.take(180),
            "title" to title.take(240).ifBlank { "Sem título" },
            "mediaCategory" to normalizeMediaCategory(mediaCategory),
            "posterUrl" to posterUrl?.take(1000),
            "streamUrl" to streamUrl?.take(1500),
            "positionMs" to positionMs.coerceIn(0L, 86_400_000L),
            "durationMs" to durationMs.coerceIn(0L, 86_400_000L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }.mapValues { it.value!! }

    fun toUpdateMap(): Map<String, Any> =
        mapOf(
            "itemKey" to itemKey.take(180),
            "title" to title.take(240).ifBlank { "Sem título" },
            "mediaCategory" to normalizeMediaCategory(mediaCategory),
            "posterUrl" to posterUrl?.take(1000),
            "streamUrl" to streamUrl?.take(1500),
            "positionMs" to positionMs.coerceIn(0L, 86_400_000L),
            "durationMs" to durationMs.coerceIn(0L, 86_400_000L),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }.mapValues { it.value!! }
}

@Keep
@IgnoreExtraProperties
data class CloudProfile(
    @DocumentId val id: String = "",
    val name: String = "",
    val avatarKey: String = "cinema_red",
    val accentColorHex: String = "#E50914",
    val kidsMode: Boolean = false,
    val preferredPlaylistName: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> =
        mapOf(
            "name" to name.take(60).ifBlank { "Perfil" },
            "avatarKey" to avatarKey.take(40).ifBlank { "cinema_red" },
            "accentColorHex" to accentColorHex.take(16).ifBlank { "#E50914" },
            "kidsMode" to kidsMode,
            "preferredPlaylistName" to preferredPlaylistName?.take(120),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }.mapValues { it.value!! }

    fun toUpdateMap(): Map<String, Any> =
        mapOf(
            "name" to name.take(60).ifBlank { "Perfil" },
            "avatarKey" to avatarKey.take(40).ifBlank { "cinema_red" },
            "accentColorHex" to accentColorHex.take(16).ifBlank { "#E50914" },
            "kidsMode" to kidsMode,
            "preferredPlaylistName" to preferredPlaylistName?.take(120),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }.mapValues { it.value!! }
}

@Keep
@IgnoreExtraProperties
data class CloudPlaylist(
    @DocumentId val id: String = "",
    val name: String = "",
    val epgUrl: String? = null,
    val divisionsCsv: String? = null,
    val itemCount: Int = 0,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun toCreateMap(): Map<String, Any> =
        mapOf(
            "name" to name.take(120).ifBlank { "Minha Playlist" },
            "epgUrl" to epgUrl?.take(1000),
            "divisionsCsv" to divisionsCsv?.take(2000),
            "itemCount" to itemCount.coerceIn(0, 500_000),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }.mapValues { it.value!! }

    fun toUpdateMap(): Map<String, Any> =
        mapOf(
            "name" to name.take(120).ifBlank { "Minha Playlist" },
            "epgUrl" to epgUrl?.take(1000),
            "divisionsCsv" to divisionsCsv?.take(2000),
            "itemCount" to itemCount.coerceIn(0, 500_000),
            "updatedAt" to FieldValue.serverTimestamp(),
        ).filterValues { it != null }.mapValues { it.value!! }
}

private fun normalizeMediaCategory(raw: String): String =
    when (raw.uppercase()) {
        "LIVE", "MOVIE", "SERIES" -> raw.uppercase()
        else -> "MOVIE"
    }
