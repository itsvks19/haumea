package com.itsvks.haumea.text.search

import androidx.compose.runtime.Immutable

@Immutable
data class SearchOptions(
    val matchCase: Boolean = false,
    val wholeWord: Boolean = false,
    val useRegex: Boolean = false,
    val inSelection: Boolean = false,
)
