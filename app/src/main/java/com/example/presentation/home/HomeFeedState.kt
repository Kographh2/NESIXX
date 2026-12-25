package com.example.presentation.home

import com.example.domain.model.ChartsFeed
import com.example.domain.model.HomeFeed

data class HomeFeedState(
    val isLoading: Boolean = false,
    val feed: HomeFeed? = null,
    val charts: ChartsFeed? = null,
    val fromCache: Boolean = false,
    val backendConfigured: Boolean = false,
    val errorMessage: String? = null
) {
    val hasAnyContent: Boolean
        get() {
            val f = feed ?: return false
            return f.recent.isNotEmpty() || f.anyar.isNotEmpty() || f.gembira.isNotEmpty() ||
                f.charts.isNotEmpty() || f.galau.isNotEmpty() || f.baru.isNotEmpty() ||
                f.tiktok.isNotEmpty() || f.artists.isNotEmpty()
        }
}
