package com.itsvks.haumea.syntax

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.SpanStyle

/**
 * Semantic token highlight override for a single-line column span.
 *
 * @property line 0-based line index containing the token.
 * @property startColumn Inclusive 0-based UTF-16 start column on [line].
 * @property endColumn Exclusive 0-based UTF-16 end column on [line].
 * @property styleId Style category applied when [customStyle] is `null`. Defaults to [StyleId.Plain].
 * @property customStyle Optional explicit [SpanStyle] that overrides [styleId] when non-null.
 */
@Immutable
data class SemanticToken(
    val line: Int,
    val startColumn: Int,
    val endColumn: Int,
    val styleId: StyleId = StyleId.Plain,
    val customStyle: SpanStyle? = null,
)
