package com.itsvks.haumea.style

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import com.itsvks.haumea.syntax.StyleId
import com.itsvks.haumea.syntax.SyntaxColors

/**
 * Converts [SyntaxColors] into a lookup table indexed by [StyleId.ordinal].
 */
internal fun SyntaxColors.toStyleTable(): Array<SpanStyle?> = Array(StyleId.entries.size) { index ->
    when (StyleId.entries[index]) {
        StyleId.Plain -> null
        StyleId.Keyword -> SpanStyle(color = keyword)
        StyleId.String -> SpanStyle(color = string)
        StyleId.Comment -> SpanStyle(color = comment, fontStyle = FontStyle.Italic)
        StyleId.Number -> SpanStyle(color = number)
        StyleId.Constant -> SpanStyle(color = constant)
        StyleId.Type -> SpanStyle(color = type)
        StyleId.Function -> SpanStyle(color = function)
        StyleId.Property -> SpanStyle(color = property)
        StyleId.Variable -> SpanStyle(color = variable)
        StyleId.Operator -> SpanStyle(color = operator)
        StyleId.Punctuation -> SpanStyle(color = punctuation)
        StyleId.Attribute -> SpanStyle(color = attribute)
        StyleId.Escape -> SpanStyle(color = escape)
        StyleId.Namespace -> SpanStyle(color = namespace)
    }
}
