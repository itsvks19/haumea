package com.itsvks.haumea.demo

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.event.SelectionChanged
import com.itsvks.haumea.language.LinkedEditingRanges
import com.itsvks.haumea.text.TextRange


private const val TAG_WORD_PATTERN = "[a-zA-Z0-9._:-]+"

private val VOID_HTML_TAGS = setOf(
    "area", "base", "br", "col", "embed", "hr", "img",
    "input", "link", "meta", "param", "source", "track", "wbr",
)

private data class ParsedTag(
    val name: String,
    val nameStart: Int,
    val nameEnd: Int,
    val isClosing: Boolean,
    val isSelfClosing: Boolean,
)

private fun isTagNameChar(ch: Char): Boolean =
    ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == ':' || ch == '.'

private fun parseHtmlTags(text: String): List<ParsedTag> {
    val tags = ArrayList<ParsedTag>()
    val n = text.length
    var i = 0
    while (i < n) {
        if (text[i] != '<') {
            i++
            continue
        }

        if (text.startsWith("<!--", i)) {
            val end = text.indexOf("-->", i + 4)
            i = if (end >= 0) end + 3 else n
            continue
        }

        if (i + 1 < n && (text[i + 1] == '!' || text[i + 1] == '?')) {
            val end = text.indexOf('>', i + 2)
            i = if (end >= 0) end + 1 else n
            continue
        }
        var p = i + 1
        var isClosing = false
        if (p < n && text[p] == '/') {
            isClosing = true
            p++
        }
        if (p >= n || !text[p].isLetter()) {
            i++
            continue
        }
        val nameStart = p
        while (p < n && isTagNameChar(text[p])) p++
        val nameEnd = p
        val name = text.substring(nameStart, nameEnd)

        var quote = '\u0000'
        var lastNonSpace = p - 1
        while (p < n) {
            val ch = text[p]
            if (quote != '\u0000') {
                if (ch == quote) quote = '\u0000'
            } else when (ch) {
                '"', '\'' -> quote = ch
                '>' -> break
                else -> if (!ch.isWhitespace()) lastNonSpace = p
            }
            p++
        }
        if (p >= n) break
        val selfClosing = !isClosing &&
                ((lastNonSpace >= nameEnd && text[lastNonSpace] == '/') || name.lowercase() in VOID_HTML_TAGS)

        tags.add(ParsedTag(name, nameStart, nameEnd, isClosing, selfClosing))
        i = p + 1
    }
    return tags
}

private fun offsetToLineCol(text: String, offset: Int): Pair<Int, Int> {
    var line = 0
    var lineStart = 0
    val clamped = offset.coerceIn(0, text.length)
    var i = 0
    while (i < clamped) {
        if (text[i] == '\n') {
            line++
            lineStart = i + 1
        }
        i++
    }
    return line to (clamped - lineStart)
}

fun findMatchingTagRanges(text: String, cursorOffset: Int): LinkedEditingRanges? {
    val tags = parseHtmlTags(text)
    val idx = tags.indexOfFirst { cursorOffset in it.nameStart..it.nameEnd }
    if (idx < 0) return null
    val current = tags[idx]
    if (current.isSelfClosing) return null

    var matchIdx = -1
    var depth = 0
    if (!current.isClosing) {
        for (j in idx + 1 until tags.size) {
            (val name, val isClosing, val isSelfClosing) = tags[j]

            if (isSelfClosing || !name.equals(current.name, ignoreCase = true)) continue

            if (!isClosing) {
                depth++
            } else if (depth == 0) {
                matchIdx = j
                break
            } else {
                depth--
            }
        }
    } else {
        for (j in idx - 1 downTo 0) {
            (val name, val isClosing, val isSelfClosing) = tags[j]

            if (isSelfClosing || !name.equals(current.name, ignoreCase = true)) continue

            if (isClosing) {
                depth++
            } else if (depth == 0) {
                matchIdx = j
                break
            } else {
                depth--
            }
        }
    }
    if (matchIdx < 0) return null

    val partner = tags[matchIdx]
    val first = if (current.nameStart < partner.nameStart) current else partner

    (val nameStart, val nameEnd) = if (first === current) partner else current

    val [fsl, fsc] = offsetToLineCol(text, first.nameStart)
    val [fel, fec] = offsetToLineCol(text, first.nameEnd)
    val [ssl, ssc] = offsetToLineCol(text, nameStart)
    val [sel, sec] = offsetToLineCol(text, nameEnd)

    return LinkedEditingRanges(
        ranges = listOf(
            TextRange(fsl, fsc, fel, fec),
            TextRange(ssl, ssc, sel, sec),
        ),
        wordPattern = TAG_WORD_PATTERN,
    )
}

fun EditorState.attachHtmlLinkedEditing() {

    fun refreshIfInactive() {
        if (readOnly || isLinkedEditingActive || hasMultipleCursors) return

        val ranges = findMatchingTagRanges(text, cursor) ?: return
        setLinkedEditingRanges(ranges)
    }

    addEventListener { event ->
        if (event is SelectionChanged) {
            refreshIfInactive()
        }
    }

    val initialIdx = text.indexOf("<section").takeIf { it >= 0 }?.plus(2) ?: 0
    moveCursorTo(initialIdx, extend = false)
    refreshIfInactive()
}
