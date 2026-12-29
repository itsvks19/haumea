package com.itsvks.haumea.text

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Atomic document edit replacing [range] with [newText].
 */
@Immutable
@Serializable
data class TextEdit(
    val range: TextRange,
    val newText: String
)
