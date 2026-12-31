package com.example.data.cloud

import android.content.Context
import android.util.Log
import com.example.R
import com.example.domain.AdultContentDetector
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Cloud sync repository backed by Firebase Auth (Google Sign-In) and the named
 * Cloud Firestore database configured in `R.string.firestore_database_id`.
 */
class CloudSyncRepository(
    context: Context,
) {
    private val appContext = context.applicationContext

    private val databaseId: String =
        runCatching { appContext.getString(R.string.firestore_database_id) }.getOrDefault("")

    private val db: FirebaseFirestore? by lazy {
        if (databaseId.isBlank() || FirebaseApp.getApps(appContext).isEmpty()) {
            null
        } else {
            runCatching { FirebaseFirestore.getInstance(databaseId) }.getOrNull()
        }
    }

    val isAvailable: Boolean
        get() = db != null

    fun currentUser(): FirebaseUser? =
        if (FirebaseApp.getApps(appContext).isEmpty()) null
        else runCatching { Firebase.auth.currentUser }.getOrNull()

    private fun requireUserId(): String =
        currentUser()?.uid ?: throw IllegalStateException("Usuário não autenticado")

    private fun requireDb(): FirebaseFirestore =
        db ?: throw IllegalStateException("Firestore não inicializado")

    fun observeAuthUser(): Flow<FirebaseUser?> {
        if (FirebaseApp.getApps(appContext).isEmpty()) return emptyFlow()
        return callbackFlow {
            val auth = Firebase.auth
            val listener =
                com.google.firebase.auth.FirebaseAuth.AuthStateListener { firebaseAuth ->
                    trySend(firebaseAuth.currentUser)
                }
            auth.addAuthStateListener(listener)
            trySend(auth.currentUser)
            awaitClose { auth.removeAuthStateListener(listener) }
        }
    }

    suspend fun verifyIsAdminAccount(user: FirebaseUser?): Boolean {
        if (user == null) return false
        if (isOwnerAdminEmail(user)) return true
        val firestore = db ?: return false
        val path = "admins/${user.uid}"
        return withContext(Dispatchers.IO) {
            runCatching {
                firestore.collection("admins").document(user.uid).get().await().exists()
            }.getOrDefault(false)
        }
    }

    suspend fun ensureUserAccountDoc(
        user: FirebaseUser,
        initialActivePlaylistKey: String? = null,
        initialParentalEnabled: Boolean = true,
        initialParentalPinHash: String? = null,
    ): Result<CloudUserAccount?> =
        withContext(Dispatchers.IO) {
            val firestore = db ?: return@withContext Result.success(null)
            val path = "users/${user.uid}"
            try {
                val docRef = firestore.collection("users").document(user.uid)
                val snap = docRef.get().await()
                if (!snap.exists()) {
                    val account =
                        CloudUserAccount(
                            userId = user.uid,
                            displayName = user.displayName?.ifBlank { null } ?: user.email?.substringBefore('@') ?: "Usuário",
                            email = user.email?.ifBlank { null } ?: "user@minhatv.app",
                            photoUrl = user.photoUrl?.toString(),
                            activePlaylistKey = initialActivePlaylistKey,
                            preferredAudioLang = "PT_AND_SUBTITLED",
                            preferredQuality = "AUTO",
                            onlyFunctionalDefault = true,
                            autoPlayNext = true,
                            parentalControlEnabled = initialParentalEnabled,
                            parentalPinHash = initialParentalPinHash,
                        )
                    docRef.set(account.toCreateMap()).await()
                    Result.success(account.copy(id = user.uid))
                } else {
                    Result.success(snap.toObject(CloudUserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "ensureUserAccountDoc failed at $path", e)
                runCatching { handleFirestoreError(e, OperationType.WRITE, path) }
                Result.failure(e)
            }
        }

    fun observeUserAccount(userId: String): Flow<CloudUserAccount?> {
        val firestore = db ?: return emptyFlow()
        val path = "users/$userId"
        return firestore.collection("users").document(userId)
            .snapshots()
            .map { snap ->
                if (!snap.exists()) null
                else snap.toObject(CloudUserAccount::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            }
            .flowOn(Dispatchers.IO)
            .catch { cause ->
                val root = (cause as? CancellationException)?.cause ?: cause
                if (cause is CancellationException && root !is FirebaseFirestoreException) throw cause
                runCatching { handleFirestoreError(root, OperationType.GET, path) }
                emit(null)
            }
    }

    suspend fun updateAccountPreferences(
        activePlaylistKey: String? = null,
        preferredAudioLang: String? = null,
        preferredQuality: String? = null,
        onlyFunctionalDefault: Boolean? = null,
        autoPlayNext: Boolean? = null,
        parentalControlEnabled: Boolean? = null,
        parentalPinHash: String? = null,
    ): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firestore = db ?: return@withContext Result.success(Unit)
            val user = currentUser() ?: return@withContext Result.success(Unit)
            val path = "users/${user.uid}"
            try {
                val docRef = firestore.collection("users").document(user.uid)
                val existing = docRef.get().await()
                if (!existing.exists()) {
                    ensureUserAccountDoc(
                        user = user,
                        initialActivePlaylistKey = activePlaylistKey,
                        initialParentalEnabled = parentalControlEnabled ?: true,
                        initialParentalPinHash = parentalPinHash,
                    )
                }
                val updates =
                    CloudUserAccount(
                        userId = user.uid,
                        displayName = user.displayName ?: "",
                        email = user.email ?: "",
                        photoUrl = user.photoUrl?.toString(),
                        activePlaylistKey = activePlaylistKey,
                        preferredAudioLang = preferredAudioLang,
                        preferredQuality = preferredQuality,
                        onlyFunctionalDefault = onlyFunctionalDefault,
                        autoPlayNext = autoPlayNext,
                        parentalControlEnabled = parentalControlEnabled,
                        parentalPinHash = parentalPinHash,
                    ).toPreferenceUpdateMap()
                if (updates.isNotEmpty()) {
                    docRef.update(updates).await()
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { handleFirestoreError(e, OperationType.UPDATE, path) }
                Result.failure(e)
            }
        }

    fun observeFavorites(userId: String): Flow<List<CloudFavorite>> {
        val firestore = db ?: return emptyFlow()
        val path = "users/$userId/favorites"
        return firestore.collection("users").document(userId)
            .collection("favorites")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(CloudFavorite::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
            }
            .flowOn(Dispatchers.IO)
            .catch { cause ->
                val root = (cause as? CancellationException)?.cause ?: cause
                if (cause is CancellationException && root !is FirebaseFirestoreException) throw cause
                runCatching { handleFirestoreError(root, OperationType.LIST, path) }
                emit(emptyList())
            }
    }

    suspend fun upsertFavorite(favorite: CloudFavorite): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firestore = db ?: return@withContext Result.success(Unit)
            val uid = currentUser()?.uid ?: return@withContext Result.success(Unit)
            val docId = sanitizeFirestoreDocId(favorite.itemKey)
            val path = "users/$uid/favorites/$docId"
            try {
                val docRef = firestore.collection("users").document(uid).collection("favorites").document(docId)
                val snap = docRef.get().await()
                if (snap.exists()) {
                    val map = favorite.toCreateMap().filterKeys { it != "createdAt" }
                    docRef.update(map).await()
                } else {
                    docRef.set(favorite.toCreateMap()).await()
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { handleFirestoreError(e, OperationType.WRITE, path) }
                Result.failure(e)
            }
        }

    suspend fun removeFavorite(itemKey: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firestore = db ?: return@withContext Result.success(Unit)
            val uid = currentUser()?.uid ?: return@withContext Result.success(Unit)
            val docId = sanitizeFirestoreDocId(itemKey)
            val path = "users/$uid/favorites/$docId"
            try {
                firestore.collection("users").document(uid).collection("favorites").document(docId).delete().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { handleFirestoreError(e, OperationType.DELETE, path) }
                Result.failure(e)
            }
        }

    fun observeWatchHistory(userId: String): Flow<List<CloudWatchHistory>> {
        val firestore = db ?: return emptyFlow()
        val path = "users/$userId/watchHistory"
        return firestore.collection("users").document(userId)
            .collection("watchHistory")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(40)
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(CloudWatchHistory::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }.filterNot { hist ->
                    AdultContentDetector.isAdultContent(
                        title = hist.title,
                        groupTitle = "",
                        streamUrl = hist.streamUrl.orEmpty(),
                    )
                }
            }
            .flowOn(Dispatchers.IO)
            .catch { cause ->
                val root = (cause as? CancellationException)?.cause ?: cause
                if (cause is CancellationException && root !is FirebaseFirestoreException) throw cause
                runCatching { handleFirestoreError(root, OperationType.LIST, path) }
                emit(emptyList())
            }
    }

    suspend fun upsertWatchHistory(entry: CloudWatchHistory): Result<Unit> =
        withContext(Dispatchers.IO) {
            // Hard rule: NEVER save +18 adult content into watch history / recently watched!
            if (AdultContentDetector.isAdultContent(title = entry.title, streamUrl = entry.streamUrl.orEmpty())) {
                return@withContext Result.success(Unit)
            }
            val firestore = db ?: return@withContext Result.success(Unit)
            val uid = currentUser()?.uid ?: return@withContext Result.success(Unit)
            val docId = sanitizeFirestoreDocId(entry.itemKey)
            val path = "users/$uid/watchHistory/$docId"
            try {
                val docRef = firestore.collection("users").document(uid).collection("watchHistory").document(docId)
                val snap = docRef.get().await()
                if (snap.exists()) {
                    docRef.update(entry.toUpdateMap()).await()
                } else {
                    docRef.set(entry.toCreateMap()).await()
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { handleFirestoreError(e, OperationType.WRITE, path) }
                Result.failure(e)
            }
        }

    suspend fun removeWatchHistory(itemKey: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firestore = db ?: return@withContext Result.success(Unit)
            val uid = currentUser()?.uid ?: return@withContext Result.success(Unit)
            val docId = sanitizeFirestoreDocId(itemKey)
            val path = "users/$uid/watchHistory/$docId"
            try {
                firestore.collection("users").document(uid).collection("watchHistory").document(docId).delete().await()
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { handleFirestoreError(e, OperationType.DELETE, path) }
                Result.failure(e)
            }
        }

    fun observeProfiles(userId: String): Flow<List<CloudProfile>> {
        val firestore = db ?: return emptyFlow()
        val path = "users/$userId/profiles"
        return firestore.collection("users").document(userId)
            .collection("profiles")
            .snapshots()
            .map { snapshot ->
                snapshot.documents.mapNotNull { doc ->
                    doc.toObject(CloudProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
            }
            .flowOn(Dispatchers.IO)
            .catch { cause ->
                val root = (cause as? CancellationException)?.cause ?: cause
                if (cause is CancellationException && root !is FirebaseFirestoreException) throw cause
                runCatching { handleFirestoreError(root, OperationType.LIST, path) }
                emit(emptyList())
            }
    }

    suspend fun upsertProfile(profile: CloudProfile, key: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firestore = db ?: return@withContext Result.success(Unit)
            val uid = currentUser()?.uid ?: return@withContext Result.success(Unit)
            val docId = sanitizeFirestoreDocId(key)
            val path = "users/$uid/profiles/$docId"
            try {
                val docRef = firestore.collection("users").document(uid).collection("profiles").document(docId)
                val snap = docRef.get().await()
                if (snap.exists()) {
                    docRef.update(profile.toUpdateMap()).await()
                } else {
                    docRef.set(profile.toCreateMap()).await()
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { handleFirestoreError(e, OperationType.WRITE, path) }
                Result.failure(e)
            }
        }

    suspend fun upsertPlaylistMetadata(playlist: CloudPlaylist, key: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val firestore = db ?: return@withContext Result.success(Unit)
            val uid = currentUser()?.uid ?: return@withContext Result.success(Unit)
            val docId = sanitizeFirestoreDocId(key)
            val path = "users/$uid/playlists/$docId"
            try {
                val docRef = firestore.collection("users").document(uid).collection("playlists").document(docId)
                val snap = docRef.get().await()
                if (snap.exists()) {
                    docRef.update(playlist.toUpdateMap()).await()
                } else {
                    docRef.set(playlist.toCreateMap()).await()
                }
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                runCatching { handleFirestoreError(e, OperationType.WRITE, path) }
                Result.failure(e)
            }
        }

    companion object {
        private const val TAG = "CloudSyncRepository"
        const val OWNER_ADMIN_EMAIL = "nygames92@gmail.com"

        fun isOwnerAdminEmail(user: FirebaseUser?): Boolean {
            if (user == null) return false
            val email = user.email?.trim().orEmpty()
            return email.equals(OWNER_ADMIN_EMAIL, ignoreCase = true) && user.isEmailVerified
        }

        fun isOwnerAdminEmailRaw(email: String?, verified: Boolean): Boolean =
            verified && email?.trim().equals(OWNER_ADMIN_EMAIL, ignoreCase = true)
    }
}
