package com.itsvks.haumea.language.inlay

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Inline hint rendered directly inside a line of code (such as inferred types
 * or parameter names).
 *
 * @property line 0-based line index where the hint is anchored.
 * @property column 0-based UTF-16 column index within [line] where the hint is inserted.
 * @property label Text displayed for the hint.
 * @property kind Semantic category of the hint. Defaults to [InlayHintKind.Other].
 * @property paddingLeft Whether to insert horizontal spacing before the hint.
 *   Defaults to `false`.
 * @property paddingRight Whether to insert horizontal spacing after the hint.
 *   Defaults to `false`.
 * @property color Optional text color override. Uses the editor's default when `null`.
 * @property backgroundColor Optional background pill color override. Uses the editor's
 *   default when `null`.
 * @property tooltip Optional tooltip text shown when inspecting or hovering the hint.
 */
@Immutable
data class InlayHint(
    val line: Int,
    val column: Int,
    val label: String,
    val kind: InlayHintKind = InlayHintKind.Other,
    val paddingLeft: Boolean = false,
    val paddingRight: Boolean = false,
    val color: Color? = null,
    val backgroundColor: Color? = null,
    val tooltip: String? = null,
)
