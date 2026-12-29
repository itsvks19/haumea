package com.itsvks.haumea.language

import androidx.compose.runtime.Immutable

/**
 * Quick fix or refactoring action offered by a language provider for a diagnostic
 * or cursor position.
 *
 * @property title Short, human-readable label displayed for this action.
 * @property kind Optional action kind (e.g. `"quickfix"`, `"refactor"`).
 * @property isPreferred Whether this action should be highlighted as the preferred choice.
 * @property data Optional provider-specific payload passed back when the action is invoked.
 */
@Immutable
data class CodeAction(
    val title: String,
    val kind: String? = null,
    val isPreferred: Boolean = false,
    val data: Any? = null,
)
