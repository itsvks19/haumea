package com.itsvks.haumea.language.signature

import androidx.compose.runtime.Immutable

/**
 * Signature help state for a callable invocation at the cursor position.
 *
 * @property signatures Candidate overload signatures available at the call site.
 * @property activeSignature 0-based index of the active entry in [signatures]. Defaults to `0`.
 * @property activeParameter 0-based index of the active parameter in the active signature.
 *   Defaults to `0`.
 */
@Immutable
data class SignatureHelp(
    val signatures: List<SignatureInfo>,
    val activeSignature: Int = 0,
    val activeParameter: Int = 0,
)
