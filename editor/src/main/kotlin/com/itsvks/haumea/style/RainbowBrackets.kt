package com.itsvks.haumea.style

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import com.itsvks.haumea.syntax.StyleId

internal object RainbowBrackets {

    fun isSkippedStyle(styleId: Int): Boolean =
        styleId == StyleId.String.ordinal ||
                styleId == StyleId.Comment.ordinal ||
                styleId == StyleId.Escape.ordinal

    fun isOpenBracket(c: Char): Boolean = c == '(' || c == '[' || c == '{'

    fun isCloseBracket(c: Char): Boolean = c == ')' || c == ']' || c == '}'

    fun advanceDepth(startDepth: Int, text: String, monoSpans: IntArray?): Int {
        if (text.isEmpty()) return startDepth.coerceAtLeast(0)

        var depth = startDepth.coerceAtLeast(0)
        val len = text.length

        if (monoSpans != null && monoSpans.isNotEmpty()) {
            var spanIdx = 0
            val sLen = monoSpans.size

            for (i in 0 until len) {
                while (spanIdx + 2 < sLen && monoSpans[spanIdx + 1] <= i) {
                    spanIdx += 3
                }

                val skipped = spanIdx + 2 < sLen &&
                        monoSpans[spanIdx] <= i &&
                        i < monoSpans[spanIdx + 1] &&
                        isSkippedStyle(monoSpans[spanIdx + 2])

                if (skipped) continue

                val c = text[i]
                if (isOpenBracket(c)) {
                    depth++
                } else if (isCloseBracket(c) && depth > 0) {
                    depth--
                }
            }
            return depth
        }

        var quote = '\u0000'
        var i = 0
        while (i < len) {
            val c = text[i]

            if (quote != '\u0000') {
                if (c == '\\' && i + 1 < len) {
                    i += 2
                    continue
                }
                if (c == quote) quote = '\u0000'
                i++
                continue
            }

            if (c == '/' && i + 1 < len && text[i + 1] == '/') break

            if (c == '"' || c == '\'') {
                quote = c
                i++
                continue
            }

            if (isOpenBracket(c)) {
                depth++
            } else if (isCloseBracket(c) && depth > 0) {
                depth--
            }
            i++
        }
        return depth
    }

    fun applyToBuilder(
        builder: AnnotatedString.Builder,
        text: String,
        startDepth: Int,
        spanStyles: Array<SpanStyle>,
        flatSpans: IntArray,
        firstSpanIdx: Int,
        lineIndex: Int,
    ): Int {
        if (text.isEmpty() || spanStyles.isEmpty()) return startDepth.coerceAtLeast(0)

        var depth = startDepth.coerceAtLeast(0)
        val paletteSize = spanStyles.size
        val len = text.length
        val sLen = flatSpans.size
        var scan = firstSpanIdx
        val hasLineSpans = scan + 3 < sLen && flatSpans[scan] == lineIndex

        if (hasLineSpans) {
            for (i in 0 until len) {
                while (scan + 3 < sLen && flatSpans[scan] == lineIndex && flatSpans[scan + 2] <= i) {
                    scan += 4
                }

                val skipped = scan + 3 < sLen &&
                        flatSpans[scan] == lineIndex &&
                        flatSpans[scan + 1] <= i &&
                        i < flatSpans[scan + 2] &&
                        isSkippedStyle(flatSpans[scan + 3])

                if (skipped) continue

                val c = text[i]
                if (isOpenBracket(c)) {
                    builder.addStyle(spanStyles[depth % paletteSize], i, i + 1)
                    depth++
                } else if (isCloseBracket(c)) {
                    if (depth > 0) depth--
                    builder.addStyle(spanStyles[depth % paletteSize], i, i + 1)
                }
            }
            return depth
        }

        var quote = '\u0000'
        var i = 0
        while (i < len) {
            val c = text[i]

            if (quote != '\u0000') {
                if (c == '\\' && i + 1 < len) {
                    i += 2
                    continue
                }

                if (c == quote) quote = '\u0000'
                i++
                continue
            }

            if (c == '/' && i + 1 < len && text[i + 1] == '/') break

            if (c == '"' || c == '\'') {
                quote = c
                i++
                continue
            }

            if (isOpenBracket(c)) {
                builder.addStyle(spanStyles[depth % paletteSize], i, i + 1)
                depth++
            } else if (isCloseBracket(c)) {
                if (depth > 0) depth--
                builder.addStyle(spanStyles[depth % paletteSize], i, i + 1)
            }
            i++
        }
        return depth
    }
}
