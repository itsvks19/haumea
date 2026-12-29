package com.itsvks.haumea.language.hover

import androidx.compose.runtime.Immutable

/**
 * Documentation text paired with the [MarkupKind] describing how it should be rendered.
 *
 * @property kind Format of [value] (e.g. [MarkupKind.PlainText] or [MarkupKind.Markdown]).
 *   Defaults to [MarkupKind.PlainText].
 * @property value Raw documentation string in the format specified by [kind].
 */
@Immutable
data class MarkupContent(
    val kind: MarkupKind = MarkupKind.PlainText,
    val value: String,
)
