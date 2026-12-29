package com.itsvks.haumea.language.diagnostic

import kotlinx.serialization.Serializable

/**
 * Severity level of a [Diagnostic].
 */
@Serializable
enum class DiagnosticSeverity {
    /**
     * Critical error such as a syntax or type failure.
     */
    Error,

    /**
     * Non-fatal issue that may indicate a bug or code smell.
     */
    Warning,

    /**
     * Informational note without indicating an error.
     */
    Information,

    /**
     * Subtle suggestion or style hint.
     */
    Hint,
}
