package com.itsvks.haumea.language.diagnostic

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.TextRange

/**
 * A diagnostic message (error, warning, info, or hint) reported for a source range.
 *
 * @property range Source range the diagnostic applies to.
 * @property severity Severity level controlling indicator styling and prioritization.
 * @property message Human-readable diagnostic message.
 * @property code Optional rule or diagnostic identifier (e.g. `"UNRESOLVED_REFERENCE"`).
 * @property source Optional name of the tool or provider that produced this diagnostic
 *   (e.g. `"kotlinc"`, `"rust-analyzer"`).
 */
@Immutable
data class Diagnostic(
    val range: TextRange,
    val severity: DiagnosticSeverity,
    val message: String,
    val code: String? = null,
    val source: String? = null,
)
