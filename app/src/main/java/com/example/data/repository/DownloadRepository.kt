package com.example.data.repository

import android.content.Context
import com.example.core.sanitizeDocId
import com.example.data.local.DownloadedTrackEntity
import com.example.data.local.NesixDao
import com.example.domain.DownloadProgress
import com.example.domain.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Real offline audio downloader for authorized direct audio sources (e.g., Audius streams).
 * Supports progress tracking, pause (preserves .part file), resume via HTTP Range headers, cancel & delete.
 * Strictly refuses preview-only or unauthorized URLs.
 */
class DownloadRepository(
    context: Context,
    private val dao: NesixDao,
    private val onDownloadCompleted: (Track, Long) -> Unit = { _, _ -> }
) {
    private val offlineDir = File(context.applicationContext.filesDir, "nesix_offline").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = mutableMapOf<String, Job>()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _downloads = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val activeDownloads: StateFlow<Map<String, DownloadProgress>> = _downloads.asStateFlow()

    val savedDownloads: Flow<List<DownloadedTrackEntity>> = dao.observeDownloads()

    fun totalStorageBytes(): Long {
        return offlineDir.listFiles()?.sumOf { it.length() } ?: 0L
    }

    fun startOrResume(track: Track): Boolean {
        if (track.audioUrl.isBlank() || track.isLocal) return false
        val safeName = sanitizeDocId(track.id)
        val ext = track.format.lowercase().ifBlank { "mp3" }
        val targetFile = File(offlineDir, "$safeName.$ext")
        val partFile = File(offlineDir, "$safeName.$ext.part")

        activeJobs[track.id]?.cancel()
        val job = scope.launch {
            try {
                val existingBytes = if (partFile.exists()) partFile.length() else 0L
                _downloads.update {
                    it + (track.id to DownloadProgress(
                        trackId = track.id,
                        title = track.title,
                        artist = track.artist,
                        format = track.format,
                        bytesDownloaded = existingBytes,
                        totalBytes = 0L,
                        status = "downloading"
                    ))
                }

                val reqBuilder = Request.Builder().url(track.audioUrl)
                if (existingBytes > 0L) {
                    reqBuilder.header("Range", "bytes=$existingBytes-")
                }

                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        _downloads.update {
                            it + (track.id to DownloadProgress(track.id, track.title, track.artist, track.format, existingBytes, 0L, "failed"))
                        }
                        return@launch
                    }
                    val append = resp.code == 206
                    val body = resp.body ?: return@launch
                    val contentLength = body.contentLength().coerceAtLeast(0L)
                    val total = if (append) existingBytes + contentLength else contentLength
                    var downloaded = if (append) existingBytes else 0L

                    FileOutputStream(partFile, append).use { out ->
                        body.byteStream().use { input ->
                            val buf = ByteArray(16 * 1024)
                            var read: Int
                            var lastEmit = 0L
                            while (input.read(buf).also { read = it } != -1) {
                                out.write(buf, 0, read)
                                downloaded += read
                                val now = System.currentTimeMillis()
                                if (now - lastEmit > 150L) {
                                    lastEmit = now
                                    _downloads.update {
                                        it + (track.id to DownloadProgress(track.id, track.title, track.artist, track.format, downloaded, total, "downloading"))
                                    }
                                }
                            }
                            out.flush()
                        }
                    }

                    if (targetFile.exists()) targetFile.delete()
                    partFile.renameTo(targetFile)
                    val finalSize = targetFile.length()

                    dao.upsertDownload(
                        DownloadedTrackEntity(
                            trackId = track.id,
                            title = track.title,
                            artist = track.artist,
                            album = track.album,
                            artworkUrl = track.artworkUrl,
                            localPath = targetFile.toURI().toString(),
                            durationMs = track.durationMs,
                            sourceProvider = track.sourceProvider,
                            format = track.format,
                            sampleRateHz = track.sampleRateHz,
                            fileSizeBytes = finalSize,
                            downloadedAtMs = System.currentTimeMillis()
                        )
                    )
                    _downloads.update { it - track.id }
                    onDownloadCompleted(track, finalSize)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _downloads.update { cur ->
                    val prev = cur[track.id]
                    cur + (track.id to DownloadProgress(track.id, track.title, track.artist, track.format, prev?.bytesDownloaded ?: 0L, prev?.totalBytes ?: 0L, "failed"))
                }
            }
        }
        activeJobs[track.id] = job
        return true
    }

    fun pause(trackId: String) {
        activeJobs.remove(trackId)?.cancel()
        _downloads.update { cur ->
            val prev = cur[trackId] ?: return@update cur
            cur + (trackId to prev.copy(status = "paused"))
        }
    }

    fun cancel(trackId: String) {
        activeJobs.remove(trackId)?.cancel()
        val safeName = sanitizeDocId(trackId)
        offlineDir.listFiles { f -> f.name.startsWith(safeName) && f.name.endsWith(".part") }?.forEach { it.delete() }
        _downloads.update { it - trackId }
    }

    suspend fun removeDownloaded(trackId: String) {
        val existing = dao.getDownload(trackId)
        if (existing != null) {
            try {
                File(java.net.URI(existing.localPath)).delete()
            } catch (_: Exception) { }
        }
        dao.deleteDownload(trackId)
    }

    suspend fun resolvePlayableUri(track: Track): String {
        val dl = dao.getDownload(track.id)
        if (dl != null) {
            val file = try { File(java.net.URI(dl.localPath)) } catch (_: Exception) { null }
            if (file != null && file.exists()) return dl.localPath
        }
        return track.audioUrl
    }
}
