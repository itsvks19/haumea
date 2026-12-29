package com.itsvks.haumea.language

import androidx.compose.runtime.Immutable

/**
 * Inline actionable label displayed above or alongside a line of source code
 * (e.g. reference counts, `"Run"`, or `"Debug"` actions).
 *
 * @property line 0-based line index the lens is anchored to.
 * @property title Display text shown for the lens.
 * @property command Optional command identifier associated with invoking this lens.
 * @property data Optional provider-specific payload passed back when the lens is invoked.
 */
@Immutable
data class CodeLens(
    val line: Int,
    val title: String,
    val command: String? = null,
    val data: Any? = null,
)
