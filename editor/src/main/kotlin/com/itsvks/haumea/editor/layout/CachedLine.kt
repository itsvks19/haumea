package com.itsvks.haumea.editor.layout

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextLayoutResult
import com.itsvks.haumea.language.link.DocumentLink
import com.itsvks.haumea.style.LineInlayMap

internal class CachedLine(
    val text: String,
    val layout: TextLayoutResult? = null,
    val monoSpans: IntArray? = null,
    val inlayMap: LineInlayMap? = null,
    val links: List<DocumentLink> = emptyList(),
    val visualLines: Int = layout?.lineCount?.coerceAtLeast(1) ?: 1,
    val indentSpaces: Int = computeIndentSpaces(text),
    val isBlank: Boolean = computeIsBlank(text),
    val isFastMono: Boolean = computeIsFastMono(text),
    var renderNode: Any? = null,
    var drawCount: Int = 0,
    var wsReady: Boolean = false,
    var wsDots: FloatArray? = null,
    var wsTabs: FloatArray? = null,
) {
    val isDirectMono: Boolean get() = layout == null

    fun documentToDisplay(documentColumn: Int, biasRight: Boolean = false): Int =
        inlayMap?.documentToDisplay(documentColumn, biasRight) ?: documentColumn

    fun displayToDocument(displayColumn: Int): Int =
        inlayMap?.displayToDocument(displayColumn) ?: displayColumn

    fun visualLineOf(displayColumn: Int): Int =
        layout?.getLineForOffset(displayColumn) ?: 0

    fun horizontalPosition(displayColumn: Int, charWidth: Float): Float =
        layout?.getHorizontalPosition(displayColumn, true) ?: (displayColumn * charWidth)

    fun lineRight(visibleLine: Int, charWidth: Float): Float =
        layout?.getLineRight(visibleLine) ?: (text.length * charWidth)

    fun cursorLeft(displayColumn: Int, charWidth: Float): Float =
        layout?.getCursorRect(displayColumn)?.left ?: (displayColumn * charWidth)

    fun heightPx(lineHeight: Float): Float =
        layout?.size?.height?.toFloat() ?: lineHeight

    fun offsetAt(localX: Float, localY: Float, charWidth: Float): Int {
        val l = layout
        if (l != null) {
            return l.getOffsetForPosition(Offset(localX, localY))
        }
        if (charWidth <= 0f) return 0
        return ((localX / charWidth) + 0.5f).toInt().coerceIn(0, text.length)
    }

    companion object {
        const val DEFAULT_INDENT_WIDTH = 4

        fun computeIndentSpaces(text: String, tabWidth: Int = DEFAULT_INDENT_WIDTH): Int {
            val safeTab = tabWidth.coerceAtLeast(1)
            var count = 0

            for (i in text.indices) {
                when (text[i]) {
                    ' ' -> count++
                    '\t' -> count += safeTab
                    else -> break
                }
            }
            return count
        }

        fun computeIsBlank(text: String): Boolean {
            for (i in text.indices) {
                val c = text[i]
                if (c != ' ' && c != '\t') return false
            }
            return true
        }

        fun computeIsFastMono(text: String): Boolean {
            for (i in text.indices) {
                val c = text[i].code
                if (c !in 32..126) return false
            }
            return true
        }

        /**
         * Returns the effective indent depth in columns for drawing indent guides on [line].
         *
         * Blank lines inherit `min(prevNonBlankIndent, nextNonBlankIndent)` within [maxScanLines]
         * so guides continue cleanly across empty lines inside indented blocks.
         */
        fun computeIndentGuideDepth(
            line: Int,
            isBlank: Boolean,
            indentSpaces: Int,
            lineCount: Int,
            isBlankAt: (Int) -> Boolean,
            indentOf: (Int) -> Int,
            maxScanLines: Int = 64,
        ): Int {
            if (!isBlank) return indentSpaces
            var prevIndent = 0
            val minScan = (line - maxScanLines).coerceAtLeast(0)

            for (up in line - 1 downTo minScan) {
                if (!isBlankAt(up)) {
                    prevIndent = indentOf(up)
                    break
                }
            }

            if (prevIndent <= 0) return 0

            var nextIndent = 0
            val maxScan = (line + maxScanLines).coerceAtMost(lineCount - 1)

            for (down in line + 1..maxScan) {
                if (!isBlankAt(down)) {
                    nextIndent = indentOf(down)
                    break
                }
            }

            return if (nextIndent <= 0) 0 else minOf(prevIndent, nextIndent)
        }
    }
}
