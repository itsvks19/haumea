package com.itsvks.haumea.language

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.TextRange

@Immutable
data class LinkedEditingRanges(
    val ranges: List<TextRange>,
    val wordPattern: String? = null,
)

internal class ActiveLinkedRange(
    var start: Int,
    var end: Int,
)
