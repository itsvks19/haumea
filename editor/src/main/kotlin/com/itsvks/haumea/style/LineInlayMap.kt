package com.itsvks.haumea.style

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.sp
import com.itsvks.haumea.language.DocumentColor
import com.itsvks.haumea.language.inlay.InlayHint
import com.itsvks.haumea.language.inlay.InlayHintKind

internal class DisplayGap(
    val documentColumn: Int,
    val displayStart: Int,
    val displayEnd: Int,
)

/**
 * Bidirectional mapping between document UTF-16 columns and display columns on a line
 * that has one or more spliced [InlayHint]s, [DocumentColor] swatches, or
 * [InlineCompletion][com.itsvks.haumea.language.completion.InlineCompletion] ghost text.
 */
internal class LineInlayMap(
    val spans: List<InlaySpan>,
    val colorSwatches: List<ColorSwatchSpan> = emptyList(),
    extraGaps: List<DisplayGap> = emptyList(),
) {

    private val gaps: List<DisplayGap> = if (colorSwatches.isEmpty() && extraGaps.isEmpty()) {
        spans.map { DisplayGap(it.documentColumn, it.displayStart, it.displayEnd) }
    } else if (spans.isEmpty() && extraGaps.isEmpty()) {
        colorSwatches.map { DisplayGap(it.documentColumn, it.displayStart, it.displayEnd) }
    } else {
        ArrayList<DisplayGap>(spans.size + colorSwatches.size + extraGaps.size).apply {
            for (i in spans.indices) {
                val s = spans[i]
                add(DisplayGap(s.documentColumn, s.displayStart, s.displayEnd))
            }
            for (i in colorSwatches.indices) {
                val c = colorSwatches[i]
                add(DisplayGap(c.documentColumn, c.displayStart, c.displayEnd))
            }
            addAll(extraGaps)
            sortBy { it.displayStart }
        }
    }

    /**
     * Converts a document column to a display column.
     * When [biasRight] is false (default for caret / start before hint), positions at an inlay
     * boundary map to the start of the inlay. When true, they map to the end of the inlay.
     */
    fun documentToDisplay(documentColumn: Int, biasRight: Boolean = false): Int {
        var extra = 0
        for (i in gaps.indices) {
            val s = gaps[i]
            if (s.documentColumn < documentColumn || (biasRight && s.documentColumn == documentColumn)) {
                extra += (s.displayEnd - s.displayStart)
            } else {
                break
            }
        }
        return documentColumn + extra
    }

    /**
     * Converts a display column back to the closest document column.
     */
    fun displayToDocument(displayColumn: Int): Int {
        var extra = 0
        for (i in gaps.indices) {
            val s = gaps[i]
            if (displayColumn <= s.displayStart) break
            if (displayColumn < s.displayEnd) {
                // snap inside a virtual hint or swatch placeholder to its document anchor column
                return s.documentColumn
            }
            extra += (s.displayEnd - s.displayStart)
        }
        return (displayColumn - extra).coerceAtLeast(0)
    }

    fun inlayAtDisplayOffset(displayCol: Int): InlayHint? {
        for (i in spans.indices) {
            val s = spans[i]
            if (displayCol in s.pillStart until s.pillEnd) return s.hint
        }
        return null
    }

    fun colorSwatchAtDisplayOffset(displayCol: Int): DocumentColor? {
        for (i in colorSwatches.indices) {
            val s = colorSwatches[i]
            if (displayCol in s.displayStart until s.displayEnd) return s.documentColor
        }
        return null
    }
}

/**
 * Two non-breaking spaces reserve a square swatch slot without allowing wrap splits.
 */
internal const val COLOR_SWATCH_PLACEHOLDER = "\u00A0\u00A0"

internal fun buildLineInlayMap(
    base: AnnotatedString,
    inlays: List<InlayHint>,
    defaultStyle: SpanStyle,
    typeStyle: SpanStyle,
    parameterStyle: SpanStyle,
    colorSwatches: List<DocumentColor> = emptyList(),
    ghostCol: Int = -1,
    ghostText: String? = null,
    ghostStyle: SpanStyle? = null,
): Pair<AnnotatedString, LineInlayMap> {
    val text = base.text
    val len = text.length

    val hasGhost = ghostCol >= 0 && !ghostText.isNullOrEmpty()
    val totalCount = inlays.size + colorSwatches.size + (if (hasGhost) 1 else 0)

    val spans = ArrayList<InlaySpan>(inlays.size)
    val swatchSpans = ArrayList<ColorSwatchSpan>(colorSwatches.size)
    val ghostGaps = if (hasGhost) ArrayList<DisplayGap>(1) else arrayListOf()

    val extraLen = inlays.sumOf { it.label.length + 2 } +
            colorSwatches.size * COLOR_SWATCH_PLACEHOLDER.length +
            (if (hasGhost) ghostText.length else 0)

    val builder = AnnotatedString.Builder(len + extraLen)

    // Order at same column: Parameter inlay (0) -> Color swatch (1) -> Ghost text (2) -> Type/Other inlay (3)
    class Entry(
        val column: Int,
        val order: Int,
        val hint: InlayHint?,
        val docColor: DocumentColor?,
        val isGhost: Boolean = false,
    )

    val entries = ArrayList<Entry>(totalCount)
    for (i in inlays.indices) {
        val h = inlays[i]
        val order = if (h.kind == InlayHintKind.Parameter) 0 else 3
        entries.add(Entry(h.column.coerceIn(0, len), order, h, null))
    }

    for (i in colorSwatches.indices) {
        val dc = colorSwatches[i]
        entries.add(Entry(dc.range.startColumn.coerceIn(0, len), 1, null, dc))
    }

    if (hasGhost) {
        entries.add(Entry(ghostCol.coerceIn(0, len), 2, null, null, isGhost = true))
    }

    if (entries.size > 1) {
        entries.sortWith(compareBy<Entry>({ it.column }, { it.order }))
    }

    var docPos = 0
    var displayPos = 0

    for (entry in entries) {
        val col = entry.column
        if (col > docPos) {
            builder.append(text, docPos, col)
            displayPos += col - docPos
            docPos = col
        }

        val hint = entry.hint
        if (hint != null) {
            val displayStart = displayPos
            if (hint.paddingLeft) {
                builder.append(' ')
                displayPos++
            }

            val pillStart = displayPos
            builder.append(hint.label)

            val pillEnd = displayStart + (if (hint.paddingLeft) 1 else 0) + hint.label.length
            displayPos = pillEnd

            val baseHintStyle = when (hint.kind) {
                InlayHintKind.Type -> typeStyle
                InlayHintKind.Parameter -> parameterStyle
                InlayHintKind.Other -> defaultStyle
            }

            val finalStyle = if (hint.color != null) baseHintStyle.copy(color = hint.color) else baseHintStyle
            builder.addStyle(finalStyle, pillStart, pillEnd)

            if (hint.paddingRight) {
                builder.append(' ')
                displayPos++
            }

            spans.add(
                InlaySpan(
                    documentColumn = col,
                    pillStart = pillStart,
                    pillEnd = pillEnd,
                    displayStart = displayStart,
                    displayEnd = displayPos,
                    hint = hint,
                ),
            )
        } else if (entry.isGhost && ghostText != null) {
            val displayStart = displayPos
            builder.append(ghostText)
            displayPos += ghostText.length

            if (ghostStyle != null) {
                builder.addStyle(ghostStyle, displayStart, displayPos)
            }
            ghostGaps.add(DisplayGap(col, displayStart, displayPos))
        } else {
            val docColor = entry.docColor ?: continue
            val dispStart = displayPos

            builder.append(COLOR_SWATCH_PLACEHOLDER)
            displayPos += COLOR_SWATCH_PLACEHOLDER.length

            swatchSpans.add(
                ColorSwatchSpan(
                    documentColumn = col,
                    displayStart = dispStart,
                    displayEnd = displayPos,
                    documentColor = docColor,
                ),
            )
        }
    }

    if (docPos < len) {
        builder.append(text, docPos, len)
    }

    val map = LineInlayMap(spans, swatchSpans, ghostGaps)

    // re-apply base syntax / semantic / link spans split cleanly around inlay insertions
    val origStyles = base.spanStyles
    for (k in origStyles.indices) {
        val range = origStyles[k]
        if (range.start >= range.end) continue

        var segStart = range.start
        for (i in spans.indices) {
            val ins = spans[i]
            if (ins.documentColumn <= segStart) continue
            if (ins.documentColumn >= range.end) break

            val dS = map.documentToDisplay(segStart, biasRight = true)
            val dE = map.documentToDisplay(ins.documentColumn, biasRight = false)
            if (dS < dE) builder.addStyle(range.item, dS, dE)
            segStart = ins.documentColumn
        }

        if (segStart < range.end) {
            val dS = map.documentToDisplay(segStart, biasRight = true)
            val dE = map.documentToDisplay(range.end, biasRight = false)
            if (dS < dE) builder.addStyle(range.item, dS, dE)
        }
    }

    return builder.toAnnotatedString() to map
}

internal fun defaultInlayStyle(color: Color, fontSizeSp: Float): SpanStyle = SpanStyle(
    color = color,
    fontSize = (fontSizeSp * 0.86f).sp,
    fontStyle = FontStyle.Normal,
)
