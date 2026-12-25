package com.example.data.providers

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.example.data.local.LocalImportEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Zero-permission SAF local audio importer supporting FLAC, WAV, ALAC, PCM, AAC, MP3.
 * Uses MediaMetadataRetriever to extract genuine sample rate, bitrate, format, and duration.
 */
object LocalAudioProvider {
    suspend fun extractMetadata(context: Context, uri: Uri): LocalImportEntity? = withContext(Dispatchers.IO) {
        try {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
                // Non-persistable URI fallback still plays in session
            }

            val retriever = MediaMetadataRetriever()
            retriever.setDataSource(context, uri)

            val displayName = resolveDisplayName(context, uri)
            val rawTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }
                ?: displayName.substringBeforeLast('.')
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() } ?: "Local Artist"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() } ?: "Local Storage"
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            val bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull() ?: 0
            val sampleRateHz = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull() ?: 44100
            } else {
                44100
            }
            val mime = context.contentResolver.getType(uri).orEmpty()
            val format = detectFormat(displayName, mime)

            retriever.release()

            LocalImportEntity(
                trackId = "local_${UUID.nameUUIDFromBytes(uri.toString().toByteArray())}",
                title = rawTitle.ifBlank { "Untitled Audio" },
                artist = artist,
                album = album,
                uriString = uri.toString(),
                durationMs = durationMs,
                format = format,
                sampleRateHz = sampleRateHz,
                bitrateKbps = bitrateBps / 1000,
                importedAtMs = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        return try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: "audio_file"
        } catch (_: Exception) {
            "audio_file"
        }
    }

    private fun detectFormat(name: String, mime: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".flac") || mime.contains("flac") -> "FLAC"
            lower.endsWith(".wav") || mime.contains("wav") -> "WAV"
            lower.endsWith(".alac") || mime.contains("alac") -> "ALAC"
            lower.endsWith(".m4a") || mime.contains("mp4") -> "AAC"
            lower.endsWith(".ogg") || mime.contains("ogg") -> "OGG"
            lower.endsWith(".opus") -> "OPUS"
            lower.endsWith(".mp3") || mime.contains("mpeg") -> "MP3"
            else -> "AUDIO"
        }
    }
}
