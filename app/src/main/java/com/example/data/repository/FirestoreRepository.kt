package com.example.data.repository

import android.content.Context
import android.os.Build
import com.example.R
import com.example.core.OperationType
import com.example.core.handleFirestoreError
import com.example.core.sanitizeDocId
import com.example.domain.DownloadMetaDoc
import com.example.domain.FeedbackDoc
import com.example.domain.HistoryEntry
import com.example.domain.ListeningRoomDoc
import com.example.domain.PlaylistDoc
import com.example.domain.SavedTrack
import com.example.domain.Track
import com.example.domain.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.UUID

class FirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    // ---- User Profile ----

    suspend fun ensureUserProfile(user: FirebaseUser): Result<Unit> {
        val path = "users/${user.uid}"
        return try {
            val uid = user.uid
            val ref = db.collection("users").document(uid)
            val snap = ref.get().await()
            if (!snap.exists()) {
                val display = (user.displayName ?: "NESIX Listener").take(80).ifBlank { "NESIX Listener" }
                val baseUser = (user.email?.substringBefore('@') ?: "listener")
                    .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                    .take(36)
                    .ifBlank { "listener" }
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to display,
                    "username" to baseUser,
                    "email" to (user.email ?: "").take(120),
                    "photoUrl" to (user.photoUrl?.toString() ?: "").take(500),
                    "bio" to "",
                    "shareListeningStatus" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap -> snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { e -> logAndRethrow(e, OperationType.GET, path, userId) }
        )
    }

    suspend fun updateProfile(
        displayName: String,
        username: String,
        bio: String,
        shareListeningStatus: Boolean
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val path = "users/$uid"
        return try {
            db.collection("users").document(uid).update(
                mapOf(
                    "displayName" to displayName.trim().take(80).ifBlank { "NESIX Listener" },
                    "username" to username.trim().take(40).ifBlank { "listener" },
                    "bio" to bio.trim().take(240),
                    "shareListeningStatus" to shareListeningStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---- Liked Songs ----

    fun observeLikedSongs(userId: String): Flow<List<SavedTrack>> = flow {
        val path = "users/$userId/likedSongs"
        emitAll(
            db.collection("users").document(userId).collection("likedSongs")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SavedTrack::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { e -> logAndRethrow(e, OperationType.LIST, path, userId) }
        )
    }

    suspend fun toggleLike(track: Track, currentlyLiked: Boolean): Result<Boolean> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val docId = sanitizeDocId(track.id)
        val path = "users/$uid/likedSongs/$docId"
        return try {
            val ref = db.collection("users").document(uid).collection("likedSongs").document(docId)
            if (currentlyLiked) {
                ref.delete().await()
                Result.success(false)
            } else {
                val payload = mapOf(
                    "trackId" to docId,
                    "title" to track.title.take(200).ifBlank { "Untitled" },
                    "artist" to track.artist.take(200).ifBlank { "Unknown" },
                    "album" to track.album.take(200),
                    "artworkUrl" to track.artworkUrl.take(500),
                    "audioUrl" to track.audioUrl.take(1000),
                    "durationMs" to track.durationMs.coerceAtLeast(0L),
                    "sourceProvider" to track.sourceProvider.take(60).ifBlank { "audius" },
                    "format" to track.format.take(30),
                    "sampleRateHz" to track.sampleRateHz.coerceAtLeast(0).toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
                Result.success(true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    // ---- Independent NESIX Playlists ----

    fun observePlaylists(userId: String): Flow<List<PlaylistDoc>> = flow {
        val path = "users/$userId/playlists"
        emitAll(
            db.collection("users").document(userId).collection("playlists")
                .snapshots()
                .map { snap ->
                    snap.toObjects(PlaylistDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: it.createdAt?.seconds ?: 0L }
                }
                .catch { e -> logAndRethrow(e, OperationType.LIST, path, userId) }
        )
    }

    fun observePlaylistTracks(userId: String, playlistId: String): Flow<List<SavedTrack>> = flow {
        val safePl = sanitizeDocId(playlistId)
        val path = "users/$userId/playlists/$safePl/tracks"
        emitAll(
            db.collection("users").document(userId).collection("playlists")
                .document(safePl).collection("tracks")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SavedTrack::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.orderIndex }
                }
                .catch { e -> logAndRethrow(e, OperationType.LIST, path, userId) }
        )
    }

    suspend fun createPlaylist(
        name: String,
        description: String,
        visibility: String = "private",
        coverUrl: String = ""
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val plId = "pl_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "users/$uid/playlists/$plId"
        return try {
            val safeVis = if (visibility in listOf("private", "public", "collaborative")) visibility else "private"
            val payload = mapOf(
                "ownerId" to uid,
                "name" to name.trim().take(100).ifBlank { "Untitled Playlist" },
                "description" to description.trim().take(500),
                "coverUrl" to coverUrl.take(500),
                "visibility" to safeVis,
                "favorite" to false,
                "trackCount" to 0L,
                "totalDurationMs" to 0L,
                "shareCode" to "NSX-${plId.takeLast(6).uppercase()}",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("playlists").document(plId).set(payload).await()
            Result.success(plId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePlaylist(
        playlistId: String,
        name: String,
        description: String,
        visibility: String,
        favorite: Boolean,
        coverUrl: String? = null
    ): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val safePl = sanitizeDocId(playlistId)
        val path = "users/$uid/playlists/$safePl"
        return try {
            val map = mutableMapOf<String, Any>(
                "name" to name.trim().take(100).ifBlank { "Untitled Playlist" },
                "description" to description.trim().take(500),
                "visibility" to if (visibility in listOf("private", "public", "collaborative")) visibility else "private",
                "favorite" to favorite,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (coverUrl != null) map["coverUrl"] = coverUrl.take(500)
            db.collection("users").document(uid).collection("playlists").document(safePl).update(map).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePlaylist(playlistId: String): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val safePl = sanitizeDocId(playlistId)
        val path = "users/$uid/playlists/$safePl"
        return try {
            db.collection("users").document(uid).collection("playlists").document(safePl).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addTrackToPlaylist(playlistId: String, track: Track, currentCount: Long, currentDurationMs: Long): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val safePl = sanitizeDocId(playlistId)
        val safeTrack = sanitizeDocId(track.id)
        val path = "users/$uid/playlists/$safePl/tracks/$safeTrack"
        return try {
            val plRef = db.collection("users").document(uid).collection("playlists").document(safePl)
            val trackRef = plRef.collection("tracks").document(safeTrack)
            val payload = mapOf(
                "trackId" to safeTrack,
                "title" to track.title.take(200).ifBlank { "Untitled" },
                "artist" to track.artist.take(200).ifBlank { "Unknown" },
                "album" to track.album.take(200),
                "artworkUrl" to track.artworkUrl.take(500),
                "audioUrl" to track.audioUrl.take(1000),
                "durationMs" to track.durationMs.coerceAtLeast(0L),
                "sourceProvider" to track.sourceProvider.take(60).ifBlank { "audius" },
                "format" to track.format.take(30),
                "sampleRateHz" to track.sampleRateHz.coerceAtLeast(0).toLong(),
                "orderIndex" to currentCount.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            trackRef.set(payload).await()
            plRef.update(
                mapOf(
                    "trackCount" to (currentCount + 1L).coerceAtLeast(1L),
                    "totalDurationMs" to (currentDurationMs + track.durationMs.coerceAtLeast(0L)),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun removeTrackFromPlaylist(playlistId: String, trackId: String, newCount: Long, newDurationMs: Long): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val safePl = sanitizeDocId(playlistId)
        val safeTrack = sanitizeDocId(trackId)
        val path = "users/$uid/playlists/$safePl/tracks/$safeTrack"
        return try {
            val plRef = db.collection("users").document(uid).collection("playlists").document(safePl)
            plRef.collection("tracks").document(safeTrack).delete().await()
            plRef.update(
                mapOf(
                    "trackCount" to newCount.coerceAtLeast(0L),
                    "totalDurationMs" to newDurationMs.coerceAtLeast(0L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun swapPlaylistTrackOrder(playlistId: String, a: SavedTrack, b: SavedTrack): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val safePl = sanitizeDocId(playlistId)
        return try {
            val col = db.collection("users").document(uid).collection("playlists").document(safePl).collection("tracks")
            val batch = db.batch()
            batch.update(col.document(sanitizeDocId(a.trackId.ifBlank { a.id })), mapOf("orderIndex" to b.orderIndex, "updatedAt" to FieldValue.serverTimestamp()))
            batch.update(col.document(sanitizeDocId(b.trackId.ifBlank { b.id })), mapOf("orderIndex" to a.orderIndex, "updatedAt" to FieldValue.serverTimestamp()))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid/playlists/$safePl/tracks")
            Result.failure(e)
        }
    }

    // ---- Play History ----

    fun observeHistory(userId: String): Flow<List<HistoryEntry>> = flow {
        val path = "users/$userId/history"
        emitAll(
            db.collection("users").document(userId).collection("history")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .limit(30)
                .snapshots()
                .map { snap -> snap.toObjects(HistoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { e -> logAndRethrow(e, OperationType.LIST, path, userId) }
        )
    }

    suspend fun recordHistory(track: Track, playedPositionMs: Long = 0L): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val entryId = "h_${System.currentTimeMillis()}"
        val path = "users/$uid/history/$entryId"
        return try {
            val payload = mapOf(
                "trackId" to sanitizeDocId(track.id),
                "title" to track.title.take(200).ifBlank { "Untitled" },
                "artist" to track.artist.take(200).ifBlank { "Unknown" },
                "album" to track.album.take(200),
                "artworkUrl" to track.artworkUrl.take(500),
                "audioUrl" to track.audioUrl.take(1000),
                "durationMs" to track.durationMs.coerceAtLeast(0L),
                "sourceProvider" to track.sourceProvider.take(60).ifBlank { "audius" },
                "playedPositionMs" to playedPositionMs.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("history").document(entryId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // ---- Downloads Metadata ----

    suspend fun recordDownloadMeta(track: Track, fileSizeBytes: Long): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val docId = sanitizeDocId(track.id)
        val path = "users/$uid/downloadsMeta/$docId"
        return try {
            val payload = mapOf(
                "trackId" to docId,
                "title" to track.title.take(200).ifBlank { "Untitled" },
                "artist" to track.artist.take(200).ifBlank { "Unknown" },
                "format" to track.format.take(30),
                "fileSizeBytes" to fileSizeBytes.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid).collection("downloadsMeta").document(docId).set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // ---- Listen Together Rooms ----

    fun observeMyRooms(userId: String): Flow<List<ListeningRoomDoc>> = flow {
        val path = "listeningRooms"
        emitAll(
            db.collection("listeningRooms")
                .whereArrayContains("memberUids", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ListeningRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { e -> logAndRethrow(e, OperationType.LIST, path, userId) }
        )
    }

    fun observeRoom(roomCode: String, userId: String): Flow<ListeningRoomDoc?> = flow {
        val code = roomCode.uppercase().trim()
        val path = "listeningRooms/$code"
        emitAll(
            db.collection("listeningRooms").document(code)
                .snapshots()
                .map { snap -> snap.toObject(ListeningRoomDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
                .catch { e -> logAndRethrow(e, OperationType.GET, path, userId) }
        )
    }

    suspend fun createListeningRoom(name: String, privacy: String, currentTrack: Track?): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val code = "N" + (1..5).map { chars.random() }.joinToString("")
        val path = "listeningRooms/$code"
        return try {
            val payload = mutableMapOf<String, Any>(
                "hostId" to uid,
                "roomCode" to code,
                "name" to name.trim().take(80).ifBlank { "NESIX Room" },
                "privacy" to if (privacy == "invite") "invite" else "open",
                "status" to "active",
                "memberUids" to listOf(uid),
                "playbackPlaying" to false,
                "playbackPositionMs" to 0L,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (currentTrack != null) {
                payload["currentTrackId"] = sanitizeDocId(currentTrack.id)
                payload["currentTrackTitle"] = currentTrack.title.take(200)
                payload["currentTrackArtist"] = currentTrack.artist.take(200)
                payload["currentTrackAudioUrl"] = currentTrack.audioUrl.take(1000)
                payload["currentTrackArtworkUrl"] = currentTrack.artworkUrl.take(500)
                payload["currentTrackDurationMs"] = currentTrack.durationMs.coerceAtLeast(0L)
            }
            db.collection("listeningRooms").document(code).set(payload).await()
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun joinListeningRoom(roomCode: String): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val code = roomCode.uppercase().replace(Regex("[^A-Z0-9_\\-]"), "").take(12)
        if (code.length < 4) return Result.failure(IllegalArgumentException("Invalid room code"))
        val path = "listeningRooms/$code"
        return try {
            val ref = db.collection("listeningRooms").document(code)
            val snap = ref.get().await()
            if (!snap.exists()) return Result.failure(IllegalArgumentException("Room not found"))
            val members = (snap.get("memberUids") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
            if (uid !in members) {
                ref.update(
                    mapOf(
                        "memberUids" to (members + uid),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(code)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun syncRoomPlayback(roomCode: String, track: Track?, playing: Boolean, positionMs: Long): Result<Unit> {
        val code = roomCode.uppercase().trim()
        val path = "listeningRooms/$code"
        return try {
            val map = mutableMapOf<String, Any>(
                "playbackPlaying" to playing,
                "playbackPositionMs" to positionMs.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (track != null) {
                map["currentTrackId"] = sanitizeDocId(track.id)
                map["currentTrackTitle"] = track.title.take(200)
                map["currentTrackArtist"] = track.artist.take(200)
                map["currentTrackAudioUrl"] = track.audioUrl.take(1000)
                map["currentTrackArtworkUrl"] = track.artworkUrl.take(500)
                map["currentTrackDurationMs"] = track.durationMs.coerceAtLeast(0L)
            }
            db.collection("listeningRooms").document(code).update(map).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun sendRoomReaction(roomCode: String, reaction: String, senderName: String): Result<Unit> {
        val code = roomCode.uppercase().trim()
        val path = "listeningRooms/$code"
        return try {
            db.collection("listeningRooms").document(code).update(
                mapOf(
                    "lastReaction" to reaction.take(32),
                    "lastReactionBy" to senderName.take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun leaveOrCloseRoom(roomCode: String, isHost: Boolean): Result<Unit> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val code = roomCode.uppercase().trim()
        val path = "listeningRooms/$code"
        return try {
            val ref = db.collection("listeningRooms").document(code)
            if (isHost) {
                ref.update(
                    mapOf(
                        "status" to "closed",
                        "playbackPlaying" to false,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                val snap = ref.get().await()
                val members = (snap.get("memberUids") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                ref.update(
                    mapOf(
                        "memberUids" to members.filter { it != uid },
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---- Developer Feedback ----

    fun observeFeedback(userId: String): Flow<List<FeedbackDoc>> = flow {
        val path = "feedback"
        emitAll(
            db.collection("feedback")
                .whereEqualTo("userId", userId)
                .snapshots()
                .map { snap ->
                    snap.toObjects(FeedbackDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { e -> logAndRethrow(e, OperationType.LIST, path, userId) }
        )
    }

    suspend fun submitFeedback(
        category: String,
        subject: String,
        description: String,
        appVersion: String,
        includeDeviceModel: Boolean
    ): Result<String> {
        val uid = try { requireUserId() } catch (e: Exception) { return Result.failure(e) }
        val fbId = "fb_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val path = "feedback/$fbId"
        return try {
            val allowedCats = listOf("bug", "feature", "ui_ux", "audio", "lyrics", "account", "other")
            val safeCat = if (category in allowedCats) category else "other"
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "category" to safeCat,
                "subject" to subject.trim().take(120).ifBlank { "Feedback" },
                "description" to description.trim().take(2000),
                "appVersion" to appVersion.take(32),
                "androidVersion" to Build.VERSION.RELEASE.orEmpty().take(32),
                "status" to "submitted",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (includeDeviceModel) {
                payload["deviceModel"] = "${Build.MANUFACTURER} ${Build.MODEL}".take(80)
            }
            db.collection("feedback").document(fbId).set(payload).await()
            Result.success(fbId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    // ---- Delete Account Data ----

    suspend fun deleteUserProfileDoc(userId: String): Result<Unit> {
        return try {
            db.collection("users").document(userId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/$userId")
            Result.failure(e)
        }
    }

    private fun logAndRethrow(error: Throwable, op: OperationType, path: String, expectedUid: String): Nothing {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val root = fsError ?: (error as? Exception)
        if (root != null && auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(root, op, path)
        }
        throw error
    }
}
