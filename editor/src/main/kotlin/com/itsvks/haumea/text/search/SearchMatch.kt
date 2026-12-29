package com.itsvks.haumea.text.search

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.TextRange

@Immutable
data class SearchMatch(
    val range: TextRange,
    val startOffset: Int,
    val endOffset: Int,
)
