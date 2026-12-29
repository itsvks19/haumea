package com.itsvks.haumea.language.completion

import androidx.compose.runtime.Immutable
import com.itsvks.haumea.text.TextRange

/**
 * Inline completion ("ghost text") preview anchored at a document position.
 * Supports both single-line suffixes and multi-line suggestions.
 *
 * @property text Full suggested text, possibly containing `'\n'` for multi-line previews.
 * @property line 0-based anchor line index where the preview begins.
 * @property column 0-based UTF-16 anchor column index within [line].
 * @property replaceRange Optional range replaced when accepting the suggestion.
 * @property data Optional provider-specific payload associated with this suggestion.
 */
@Immutable
data class InlineCompletion(
    val text: String,
    val line: Int,
    val column: Int,
    val replaceRange: TextRange? = null,
    val data: Any? = null,
) {
    /**
     * Text of the first line of [text] (up to, but excluding, the first `'\n'`).
     */
    val firstLineText: String
        get() {
            val nl = text.indexOf('\n')
            return if (nl >= 0) text.substring(0, nl) else text
        }

    /**
     * Remaining lines after the first `'\n'`, or an empty list for single-line suggestions.
     */
    val extraLines: List<String>
        get() {
            val nl = text.indexOf('\n')
            return if (nl < 0) emptyList() else text.substring(nl + 1).split('\n')
        }

    /**
     * Returns the next word or token chunk for partial acceptance, including any
     * leading spaces/tabs or a leading newline. Returns an empty string when [text] is empty.
     */
    fun nextWordChunk(): String {
        if (text.isEmpty()) return ""
        if (text[0] == '\n') return "\n"
        var i = 0
        while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
        if (i < text.length && text[i] != '\n') {
            val isWord = text[i].isLetterOrDigit() || text[i] == '_'
            while (i < text.length && text[i] != '\n') {
                val ch = text[i]
                if (ch == ' ' || ch == '\t') break
                val chIsWord = ch.isLetterOrDigit() || ch == '_'
                if (chIsWord != isWord) break
                i++
            }
        }
        return if (i == 0) text.substring(0, 1) else text.substring(0, i)
    }
}
