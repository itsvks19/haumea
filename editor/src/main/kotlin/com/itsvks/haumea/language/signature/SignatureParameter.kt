package com.itsvks.haumea.language.signature

import androidx.compose.runtime.Immutable

/**
 * Describes a single parameter within a [SignatureInfo].
 *
 * @property label Parameter text as it appears in the signature (e.g. `"startIndex: Int"`).
 * @property documentation Optional documentation text describing this parameter.
 * @property labelRange Optional UTF-16 character offsets within [SignatureInfo.label], from
 *   start (inclusive) to end (exclusive), used for exact parameter highlighting.
 */
@Immutable
data class SignatureParameter(
    val label: String,
    val documentation: String? = null,
    val labelRange: IntRange? = null,
)
