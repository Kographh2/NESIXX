package com.example.domain

/**
 * Modular Music Source Provider interface.
 * New licensed streaming sources or local audio repositories can be plugged in without
 * changing player or UI code. Spotify and YouTube Music playlist imports are intentionally excluded.
 */
interface MusicSourceProvider {
    val providerId: String
    val displayName: String
    val supportsOfflineDownload: Boolean

    suspend fun getTrending(limit: Int = 20): List<Track>
    suspend fun search(query: String, limit: Int = 25): List<Track>
    suspend fun getArtistTracks(artistId: String, artistName: String): List<Track> = emptyList()
}
