package com.itsvks.haumea.language.signature

import androidx.compose.runtime.Immutable

/**
 * Describes a single callable overload inside [SignatureHelp].
 *
 * @property label Full formatted signature label (e.g. `"fun substring(startIndex: Int): String"`).
 * @property parameters Ordered parameter descriptors belonging to this overload.
 *   Defaults to an empty list.
 * @property documentation Optional documentation text describing this overload.
 */
@Immutable
data class SignatureInfo(
    val label: String,
    val parameters: List<SignatureParameter> = emptyList(),
    val documentation: String? = null,
)
