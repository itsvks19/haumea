package com.itsvks.haumea.text.search

import androidx.compose.runtime.Immutable

@Immutable
data class SearchState(
    val query: String = "",
    val options: SearchOptions = SearchOptions(),
    val matches: List<SearchMatch> = emptyList(),
    val activeIndex: Int = -1,
    val error: String? = null,
    val isSearching: Boolean = false,
    /**
     * UTF-16 offset range from `first` (inclusive) to `last` (exclusive) when
     * [SearchOptions.inSelection] is active.
     */
    val selectionScope: IntRange? = null,
) {
    val activeMatch: SearchMatch? get() = matches.getOrNull(activeIndex)
    val matchCount: Int get() = matches.size
    val isActive: Boolean get() = query.isNotEmpty()
    val isScopedToSelection: Boolean get() = options.inSelection && selectionScope != null
}
