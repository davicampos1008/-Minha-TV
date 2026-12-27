package com.example.data.repository

import android.content.Context
import com.example.data.local.ProfileDao
import com.example.data.local.ProfileMyListEntity
import com.example.data.local.ProfileWatchHistoryEntity
import com.example.data.local.UserProfileEntity
import java.security.MessageDigest
import kotlinx.coroutines.flow.Flow

data class ProfileAvatarOption(
    val key: String,
    val label: String,
    val accentHex: String,
)

class ProfileRepository(
    context: Context,
    private val dao: ProfileDao,
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    val profiles: Flow<List<UserProfileEntity>> = dao.observeProfiles()

    fun observeMyList(profileId: Long): Flow<List<ProfileMyListEntity>> = dao.observeMyList(profileId)

    fun observeWatchHistory(profileId: Long): Flow<List<ProfileWatchHistoryEntity>> = dao.observeWatchHistory(profileId)

    suspend fun ensureDefaultProfiles(): List<UserProfileEntity> {
        val existing = dao.getProfilesSync()
        if (existing.isNotEmpty()) return existing
        val now = System.currentTimeMillis()
        dao.insertProfile(
            UserProfileEntity(
                name = "Principal",
                avatarKey = "cinema_red",
                accentColorHex = "#E50914",
                isKids = false,
                isAdmin = true,
                pinHash = "",
                createdAt = now,
                lastActiveAt = now,
            )
        )
        dao.insertProfile(
            UserProfileEntity(
                name = "Kids",
                avatarKey = "kids_cosmic",
                accentColorHex = "#0EA5E9",
                isKids = true,
                isAdmin = false,
                pinHash = "",
                createdAt = now + 1L,
                lastActiveAt = now,
            )
        )
        return dao.getProfilesSync()
    }

    fun getLastActiveProfileId(): Long? = prefs.getLong(KEY_LAST_PROFILE_ID, -1L).takeIf { it > 0L }

    fun setActiveProfileSessionSync(profileId: Long, nowMs: Long = System.currentTimeMillis()) {
        prefs.edit()
            .putLong(KEY_LAST_PROFILE_ID, profileId)
            .putLong(KEY_LAST_AUTH_AT_MS, nowMs)
            .remove(KEY_LAST_BACKGROUND_AT_MS)
            .apply()
    }

    suspend fun setActiveProfile(profileId: Long, nowMs: Long = System.currentTimeMillis()) {
        setActiveProfileSessionSync(profileId, nowMs)
        dao.touchLastActive(profileId)
    }

    fun recordAppBackgrounded(nowMs: Long = System.currentTimeMillis()) {
        if (getLastActiveProfileId() != null) {
            prefs.edit().putLong(KEY_LAST_BACKGROUND_AT_MS, nowMs).apply()
        }
    }

    /**
     * Returns true when the app should show the profile picker:
     * - First launch (no saved login session yet)
     * - Or the user stayed away from the app for >= [timeoutMs] (default 30 min)
     * Brief exits and re-entries keep the saved account logged in automatically.
     */
    fun shouldRequireProfilePicker(
        nowMs: Long = System.currentTimeMillis(),
        timeoutMs: Long = DEFAULT_SESSION_TIMEOUT_MS,
    ): Boolean {
        val lastProfileId = getLastActiveProfileId() ?: return true
        if (lastProfileId <= 0L) return true
        val lastAuthAt = prefs.getLong(KEY_LAST_AUTH_AT_MS, 0L)
        if (lastAuthAt <= 0L) return true
        val lastBgAt = prefs.getLong(KEY_LAST_BACKGROUND_AT_MS, 0L)
        if (lastBgAt > 0L) {
            val awayMs = (nowMs - lastBgAt).coerceAtLeast(0L)
            return awayMs >= timeoutMs
        }
        val elapsedSinceAuth = (nowMs - lastAuthAt).coerceAtLeast(0L)
        return elapsedSinceAuth >= MAX_COLD_SESSION_AGE_MS
    }

    /**
     * Called when the app returns to foreground. Returns true if the session timed out
     * and the user should pick one of their saved accounts again; otherwise refreshes
     * the session timestamp and keeps the user signed in.
     */
    fun onAppForegrounded(
        nowMs: Long = System.currentTimeMillis(),
        timeoutMs: Long = DEFAULT_SESSION_TIMEOUT_MS,
    ): Boolean {
        val expired = shouldRequireProfilePicker(nowMs = nowMs, timeoutMs = timeoutMs)
        if (!expired) {
            prefs.edit()
                .putLong(KEY_LAST_AUTH_AT_MS, nowMs)
                .remove(KEY_LAST_BACKGROUND_AT_MS)
                .apply()
        }
        return expired
    }

    suspend fun createProfile(
        name: String,
        avatarKey: String,
        accentColorHex: String,
        isKids: Boolean,
        isAdmin: Boolean,
        rawPin: String,
        preferredPlaylistId: Long?,
    ): Result<UserProfileEntity> {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Informe um nome para o perfil."))
        if (rawPin.isNotBlank() && (rawPin.length != 4 || !rawPin.all { it.isDigit() })) {
            return Result.failure(IllegalArgumentException("O PIN deve ter exatamente 4 dígitos numéricos."))
        }
        val entity =
            UserProfileEntity(
                name = cleanName,
                avatarKey = avatarKey,
                accentColorHex = accentColorHex,
                isKids = isKids,
                isAdmin = if (isKids) false else isAdmin,
                pinHash = if (rawPin.isBlank()) "" else hashPin(rawPin),
                preferredPlaylistId = preferredPlaylistId,
            )
        val id = dao.insertProfile(entity)
        return Result.success(entity.copy(id = id))
    }

    suspend fun updateProfile(
        existing: UserProfileEntity,
        name: String,
        avatarKey: String,
        accentColorHex: String,
        isKids: Boolean,
        isAdmin: Boolean,
        newRawPin: String?, // null = keep existing pin; "" = remove pin; 4 digits = set new pin
        preferredPlaylistId: Long?,
    ): Result<UserProfileEntity> {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return Result.failure(IllegalArgumentException("Informe um nome para o perfil."))
        val nextPinHash =
            when {
                newRawPin == null -> existing.pinHash
                newRawPin.isBlank() -> ""
                newRawPin.length == 4 && newRawPin.all { it.isDigit() } -> hashPin(newRawPin)
                else -> return Result.failure(IllegalArgumentException("O PIN deve ter exatamente 4 dígitos numéricos."))
            }
        val effectiveAdmin = if (isKids) false else isAdmin
        if (existing.isAdmin && !effectiveAdmin) {
            val allAdmins = dao.getProfilesSync().count { it.isAdmin }
            if (allAdmins <= 1) {
                return Result.failure(IllegalStateException("É obrigatório manter pelo menos 1 perfil com acesso ADM."))
            }
        }
        val updated =
            existing.copy(
                name = cleanName,
                avatarKey = avatarKey,
                accentColorHex = accentColorHex,
                isKids = isKids,
                isAdmin = effectiveAdmin,
                pinHash = nextPinHash,
                preferredPlaylistId = preferredPlaylistId,
            )
        dao.updateProfile(updated)
        return Result.success(updated)
    }

    suspend fun deleteProfile(profileId: Long): Result<Unit> {
        val all = dao.getProfilesSync()
        if (all.size <= 1) {
            return Result.failure(IllegalStateException("Não é possível remover o único perfil existente."))
        }
        val target = all.firstOrNull { it.id == profileId }
            ?: return Result.failure(IllegalArgumentException("Perfil não encontrado."))
        if (target.isAdmin && all.count { it.isAdmin } <= 1) {
            return Result.failure(IllegalStateException("Mantenha pelo menos 1 perfil ADM antes de excluir este."))
        }
        dao.deleteProfile(profileId)
        return Result.success(Unit)
    }

    suspend fun updatePreferredPlaylist(profileId: Long, playlistId: Long?) {
        dao.setPreferredPlaylist(profileId, playlistId)
    }

    fun verifyPin(profile: UserProfileEntity, rawPin: String): Boolean {
        if (!profile.hasPin) return true
        return profile.pinHash == hashPin(rawPin.trim())
    }

    suspend fun verifyAnyAdminPin(rawPin: String): Boolean {
        val admins = dao.getProfilesSync().filter { it.isAdmin }
        if (admins.none { it.hasPin }) return true
        val hashed = hashPin(rawPin.trim())
        return admins.any { it.pinHash == hashed }
    }

    suspend fun hasLockedAdminProfile(): Boolean = dao.getProfilesSync().any { it.isAdmin && it.hasPin }

    suspend fun toggleMyList(
        profileId: Long,
        itemKey: String,
        mediaCategory: String,
        title: String,
        posterUrl: String,
        groupTitle: String,
        streamUrl: String,
        channelId: Long?,
        vodId: Long?,
        contentId: Long?,
    ): Boolean {
        val existing = dao.findMyListItem(profileId, itemKey)
        return if (existing != null) {
            dao.removeMyListItem(profileId, itemKey)
            false
        } else {
            dao.upsertMyListItem(
                ProfileMyListEntity(
                    profileId = profileId,
                    itemKey = itemKey,
                    mediaCategory = mediaCategory,
                    title = title,
                    posterUrl = posterUrl,
                    groupTitle = groupTitle,
                    streamUrl = streamUrl,
                    channelId = channelId,
                    vodId = vodId,
                    contentId = contentId,
                    addedAt = System.currentTimeMillis(),
                )
            )
            true
        }
    }

    suspend fun recordWatchProgress(
        profileId: Long,
        itemKey: String,
        mediaCategory: String,
        title: String,
        subtitle: String,
        posterUrl: String,
        groupTitle: String,
        streamUrl: String,
        channelId: Long?,
        vodId: Long?,
        contentId: Long?,
        positionMs: Long,
        durationMs: Long,
    ) {
        val existing = dao.findWatchHistoryItem(profileId, itemKey)
        dao.upsertWatchHistory(
            ProfileWatchHistoryEntity(
                id = existing?.id ?: 0L,
                profileId = profileId,
                itemKey = itemKey,
                mediaCategory = mediaCategory,
                title = title,
                subtitle = subtitle,
                posterUrl = posterUrl,
                groupTitle = groupTitle,
                streamUrl = streamUrl,
                channelId = channelId,
                vodId = vodId,
                contentId = contentId,
                positionMs = positionMs.coerceAtLeast(0L),
                durationMs = durationMs.coerceAtLeast(0L),
                watchedAt = System.currentTimeMillis(),
            )
        )
    }

    suspend fun removeFromContinueWatching(profileId: Long, itemKey: String) {
        dao.removeWatchHistoryItem(profileId, itemKey)
    }

    suspend fun clearWatchHistory(profileId: Long) {
        dao.clearWatchHistory(profileId)
    }

    companion object {
        private const val PREFS_NAME = "minhatv_profiles_prefs"
        private const val KEY_LAST_PROFILE_ID = "last_active_profile_id"
        private const val KEY_LAST_AUTH_AT_MS = "last_profile_auth_at_ms"
        private const val KEY_LAST_BACKGROUND_AT_MS = "last_app_background_at_ms"
        private const val PIN_SALT = "minhatv-local-profile-pin-v1:"
        const val DEFAULT_SESSION_TIMEOUT_MS: Long = 30L * 60L * 1000L // 30 minutes away
        private const val MAX_COLD_SESSION_AGE_MS: Long = 12L * 60L * 60L * 1000L // 12 hours without background mark

        val AVATAR_OPTIONS: List<ProfileAvatarOption> =
            listOf(
                ProfileAvatarOption("cinema_red", "Cinema Red", "#E50914"),
                ProfileAvatarOption("kids_cosmic", "Kids Espaço", "#0EA5E9"),
                ProfileAvatarOption("neon_cyan", "Cyber Cyan", "#00E5FF"),
                ProfileAvatarOption("gold_vip", "Ouro VIP", "#F59E0B"),
                ProfileAvatarOption("emerald_pro", "Esmeralda", "#10B981"),
                ProfileAvatarOption("violet_night", "Violeta", "#8B5CF6"),
                ProfileAvatarOption("rose_pop", "Rosa Pop", "#EC4899"),
                ProfileAvatarOption("obsidian_adm", "ADM Dark", "#64748B"),
            )

        fun hashPin(pin: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest((PIN_SALT + pin).toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
