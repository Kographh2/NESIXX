package com.example.presentation.search

import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * Debounced search query stream so keystrokes never spam the backend API.
 */
class SearchDebouncer(private val debounceMs: Long = 400L) {
    private val rawQuery = MutableStateFlow("")

    fun submit(query: String) {
        rawQuery.value = query
    }

    @OptIn(FlowPreview::class)
    fun debouncedQueries(): Flow<String> = rawQuery
        .map { it.trim() }
        .debounce(debounceMs)
        .distinctUntilChanged()
}
