package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM user_profiles ORDER BY is_admin DESC, created_at ASC")
    fun observeProfiles(): Flow<List<UserProfileEntity>>

    @Query("SELECT * FROM user_profiles ORDER BY is_admin DESC, created_at ASC")
    suspend fun getProfilesSync(): List<UserProfileEntity>

    @Query("SELECT * FROM user_profiles WHERE id = :id LIMIT 1")
    suspend fun getProfileById(id: Long): UserProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProfile(profile: UserProfileEntity): Long

    @Update
    suspend fun updateProfile(profile: UserProfileEntity)

    @Query("UPDATE user_profiles SET last_active_at = :ts WHERE id = :id")
    suspend fun touchLastActive(id: Long, ts: Long = System.currentTimeMillis())

    @Query("UPDATE user_profiles SET preferred_playlist_id = :playlistId WHERE id = :id")
    suspend fun setPreferredPlaylist(id: Long, playlistId: Long?)

    @Query("DELETE FROM user_profiles WHERE id = :id")
    suspend fun deleteProfile(id: Long)

    // --- Per-profile My List ---
    @Query("SELECT * FROM profile_my_list WHERE profile_id = :profileId ORDER BY added_at DESC")
    fun observeMyList(profileId: Long): Flow<List<ProfileMyListEntity>>

    @Query("SELECT * FROM profile_my_list WHERE profile_id = :profileId AND item_key = :itemKey LIMIT 1")
    suspend fun findMyListItem(profileId: Long, itemKey: String): ProfileMyListEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMyListItem(item: ProfileMyListEntity): Long

    @Query("DELETE FROM profile_my_list WHERE profile_id = :profileId AND item_key = :itemKey")
    suspend fun removeMyListItem(profileId: Long, itemKey: String)

    // --- Per-profile Watch History (Continuar Assistindo) ---
    @Query("SELECT * FROM profile_watch_history WHERE profile_id = :profileId ORDER BY watched_at DESC LIMIT 40")
    fun observeWatchHistory(profileId: Long): Flow<List<ProfileWatchHistoryEntity>>

    @Query("SELECT * FROM profile_watch_history WHERE profile_id = :profileId AND item_key = :itemKey LIMIT 1")
    suspend fun findWatchHistoryItem(profileId: Long, itemKey: String): ProfileWatchHistoryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchHistory(item: ProfileWatchHistoryEntity): Long

    @Query("DELETE FROM profile_watch_history WHERE profile_id = :profileId AND item_key = :itemKey")
    suspend fun removeWatchHistoryItem(profileId: Long, itemKey: String)

    @Query("DELETE FROM profile_watch_history WHERE profile_id = :profileId")
    suspend fun clearWatchHistory(profileId: Long)
}
