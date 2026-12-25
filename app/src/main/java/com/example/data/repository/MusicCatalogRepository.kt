package com.example.data.repository

import com.example.data.providers.YouTubeMusicMetadataProvider
import com.example.data.providers.YtmHomeDiscovery
import com.example.domain.ArtistSummary
import com.example.domain.MusicSourceProvider
import com.example.domain.Track
import kotlinx.coroutines.coroutineScope

/**
 * Unified catalog aggregator backed directly by YouTube Music (global default, no region lock).
 * Returns real songs (including Indonesian bands like Alkateri, Hindia, .Feast) and real artist
 * profiles with artwork — never random unrelated tracks or 30-second previews.
 */
class MusicCatalogRepository(
    val providers: List<MusicSourceProvider> = listOf(
        YouTubeMusicMetadataProvider()
    )
) {
    private val ytm = providers.filterIsInstance<YouTubeMusicMetadataProvider>().firstOrNull()
        ?: YouTubeMusicMetadataProvider()

    suspend fun loadHomeDiscovery(): YtmHomeDiscovery = coroutineScope {
        ytm.loadHomeDiscovery()
    }

    suspend fun loadHomeTrending(): List<Track> = coroutineScope {
        ytm.getTrending(20)
    }

    suspend fun loadNewReleases(): List<Track> = coroutineScope {
        ytm.search("new music releases", 12)
    }

    suspend fun search(query: String, @Suppress("UNUSED_PARAMETER") sourceFilter: String = "all"): List<Track> =
        coroutineScope {
            if (query.isBlank()) return@coroutineScope emptyList()
            ytm.search(query, 24)
        }

    suspend fun getArtistTracks(artistName: String): List<Track> = coroutineScope {
        ytm.getArtistTracks("", artistName)
    }

    fun extractTrendingArtists(tracks: List<Track>): List<ArtistSummary> {
        return tracks
            .groupBy { it.artist }
            .entries
            .take(12)
            .mapIndexed { idx, (name, items) ->
                ArtistSummary(
                    id = "artist_${idx}_${name.hashCode()}",
                    name = name,
                    avatarUrl = items.firstOrNull { it.artworkUrl.isNotBlank() }?.artworkUrl.orEmpty(),
                    trackCount = items.size,
                    sourceProvider = items.firstOrNull()?.sourceProvider ?: ytm.providerId
                )
            }
    }
}
