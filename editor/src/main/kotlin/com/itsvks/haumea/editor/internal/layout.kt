package com.itsvks.haumea.editor.internal

import android.util.SparseArray
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import androidx.core.util.isNotEmpty
import androidx.core.util.size
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.editor.layout.CachedLine
import com.itsvks.haumea.editor.layout.PreparedLine
import com.itsvks.haumea.editor.settings.InlineDiagnosticsPosition
import com.itsvks.haumea.language.LanguageRegistry
import com.itsvks.haumea.language.link.UrlDetector
import com.itsvks.haumea.style.LineInlayMap
import com.itsvks.haumea.style.RainbowBrackets
import com.itsvks.haumea.style.buildLineInlayMap
import com.itsvks.haumea.syntax.shiftCollapsedStarts
import com.itsvks.haumea.syntax.shiftLspFolds
import com.itsvks.haumea.syntax.shiftSparse
import com.itsvks.haumea.text.BracketMatcher

internal fun EditorState.screenPositionForImpl(line: Int, documentColumn: Int): Offset? {
    if (lineHeightPx <= 0f || line !in 0 until lineCount || isLineHidden(line)) return null

    val rowStart = visualIndex.prefixSum(line)
    val cl = cache.get(line)
    val sx = if (settings.wordWrap) 0f else scrollX
    val localX: Float
    val subRow: Int

    if (cl != null) {
        val dispCol = cl.documentToDisplay(documentColumn.coerceIn(0, cl.text.length))
        localX = cl.cursorLeft(dispCol, charWidthPx)
        subRow = if (settings.wordWrap && cl.visualLines > 1) cl.visualLineOf(dispCol) else 0
    } else {
        localX = 0f
        subRow = 0
    }
    val lensRow = topExtraLineCount(line)
    return Offset(
        x = textStartXPx + localX - sx,
        y = (rowStart + lensRow + subRow) * lineHeightPx - scrollY,
    )
}

internal fun EditorState.screenPositionForDocumentOffsetImpl(offset: Int): Offset? {
    if (lineHeightPx <= 0f) return null

    val safe = offset.coerceIn(0, length)
    val line = buffer.lineOf(safe)
    val docCol = (safe - buffer.lineStart(line)).coerceAtLeast(0)
    return screenPositionFor(line, docCol)
}

internal fun EditorState.shiftLineAnnotations(editLine: Int, oldLastLine: Int, delta: Int) {
    if (delta == 0) return

    shiftSparse(inlayHintsByLine, editLine, oldLastLine, delta)
    shiftSparse(gutterMarkersByLine, editLine, oldLastLine, delta)
    shiftSparse(documentLinksByLine, editLine, oldLastLine, delta)
    shiftSparse(documentColorsByLine, editLine, oldLastLine, delta)
    shiftSparse(semanticTokensByLine, editLine, oldLastLine, delta)
    shiftSparse(codeLensByLine, editLine, oldLastLine, delta)
    shiftSparse(lineAnnotationsByLine, editLine, oldLastLine, delta)
    shiftSparse(lineBackgroundsByLine, editLine, oldLastLine, delta)
    shiftRangeSparse(diagnosticsByLine, editLine, oldLastLine, delta)
    shiftRangeSparse(documentHighlightsByLine, editLine, oldLastLine, delta)

    if (useLspFolds) {
        shiftLspFolds(foldMap, collapsedStarts, editLine, oldLastLine, delta)
        rebuildRegionFoldIndex()
        rebuildHiddenRanges()
    } else if (collapsedStarts.isNotEmpty()) {
        shiftCollapsedStarts(collapsedStarts, editLine, oldLastLine, delta)
    }
}

private fun <T> EditorState.shiftSparse(arr: SparseArray<T>, editLine: Int, oldLastLine: Int, delta: Int) =
    shiftSparse(arr, editLine, oldLastLine, delta, lineCount)

private fun <T> EditorState.shiftRangeSparse(
    arr: SparseArray<ArrayList<T>>,
    editLine: Int,
    oldLastLine: Int,
    delta: Int
) =
    shiftSparse(arr, editLine, oldLastLine, delta, lineCount)

internal fun EditorState.prefetchImpl(
    from: Int,
    to: Int,
    measurer: TextMeasurer,
    style: TextStyle,
    anchorLine: Int,
) {
    val a = from.coerceAtLeast(0)
    val b = to.coerceAtMost(lineCount - 1)
    if (a > b) return

    var lo = -1
    var hi = -1
    for (i in a..b) {
        if (isLineHidden(i)) continue
        if (cache.get(i) == null) {
            if (lo < 0) lo = i
            hi = i
        }
    }

    if (lo >= 0) {
        // only fetch text + Tree-sitter highlights for lines missing from preparedCache
        var prepLo = -1
        var prepHi = -1
        for (i in lo..hi) {
            if (isLineHidden(i) || cache.get(i) != null) continue
            if (preparedCache.get(i) == null) {
                if (prepLo < 0) prepLo = i
                prepHi = i
            }
        }
        val texts: List<String>
        val spans: IntArray
        val effectiveStyler = styler ?: if (!buffer.hasGrammar) LanguageRegistry.stylerFor(language) else null
        val table = styleTable
        if (prepLo >= 0) {
            texts = buffer.lines(prepLo, prepHi + 1)
            spans = if (effectiveStyler == null && buffer.hasGrammar && table.isNotEmpty()) {
                buffer.highlightLines(prepLo, prepHi + 1)
            } else {
                EditorState.EMPTY_INT_ARRAY
            }
        } else {
            texts = emptyList()
            spans = EditorState.EMPTY_INT_ARRAY
        }
        var spanIdx = 0
        val spanLen = spans.size
        val wrap = settings.wordWrap && wrapWidthPx > 0
        val constraints = if (wrap) Constraints(maxWidth = wrapWidthPx) else Constraints()
        val tabWidth = settings.indentSize.coerceAtLeast(1)
        val rainbowStyles = if (settings.rainbowBrackets) rainbowBracketStyles else EditorState.EMPTY_SPAN_STYLES
        val rainbowActive = rainbowStyles.isNotEmpty()
        var deltaRowsAbove = 0

        for (i in lo..hi) {
            if (isLineHidden(i) || cache.get(i) != null) continue

            var prepared = preparedCache.get(i)
            if (prepared == null) {
                val textIdx = i - prepLo
                if (textIdx !in texts.indices) continue

                while (spanIdx + 3 < spanLen && spans[spanIdx] < i) {
                    spanIdx += 4
                }

                val lineFirstSpanIdx = spanIdx
                val t = texts[textIdx]
                val tLen = t.length

                val hasSyntax = spanIdx + 3 < spanLen && spans[spanIdx] == i
                val semTokens = semanticTokensByLine.get(i)
                val customLinks = documentLinksByLine.get(i)
                val autoLinks = if (settings.autoDetectUrls) UrlDetector.detect(i, t) else emptyList()

                val mergedLinks = when {
                    customLinks == null -> autoLinks
                    autoLinks.isEmpty() -> customLinks
                    else -> customLinks + autoLinks.filter { auto ->
                        customLinks.none { c -> c.range.startColumn == auto.range.startColumn && c.range.endColumn == auto.range.endColumn }
                    }
                }

                val inlays = inlayHintsByLine.get(i)
                val docColors = documentColorsByLine.get(i)
                val ghostForLine = if (i == cachedGhostLine) inlineCompletion else null
                val ghostFirst = ghostForLine?.firstLineText?.takeIf { it.isNotEmpty() }

                val canDirectMono = isUniformMonoFont &&
                        !wrap &&
                        settings.fontFeatureSettings.isNullOrEmpty() &&
                        effectiveStyler == null &&
                        semTokens == null &&
                        mergedLinks.isEmpty() &&
                        extensions.isEmpty() &&
                        inlays.isNullOrEmpty() &&
                        docColors.isNullOrEmpty() &&
                        ghostFirst == null &&
                        CachedLine.computeIsFastMono(t)

                if (canDirectMono) {
                    val monoSpans = if (hasSyntax) {
                        var sCount = 0
                        var scan = spanIdx
                        while (scan + 3 < spanLen && spans[scan] == i) {
                            val sc = spans[scan + 1].coerceIn(0, tLen)
                            val ec = spans[scan + 2].coerceIn(sc, tLen)
                            val sid = spans[scan + 3]
                            if (sc < ec && sid in table.indices && table[sid] != null) sCount++
                            scan += 4
                        }
                        if (sCount > 0) {
                            val arr = IntArray(sCount * 3)
                            var p = 0
                            while (spanIdx + 3 < spanLen && spans[spanIdx] == i) {
                                val sc = spans[spanIdx + 1].coerceIn(0, tLen)
                                val ec = spans[spanIdx + 2].coerceIn(sc, tLen)
                                val sid = spans[spanIdx + 3]
                                if (sc < ec && sid in table.indices && table[sid] != null) {
                                    arr[p++] = sc
                                    arr[p++] = ec
                                    arr[p++] = sid
                                }
                                spanIdx += 4
                            }
                            arr
                        } else {
                            spanIdx = scan
                            null
                        }
                    } else null

                    val delta = visualIndex.set(i, 1 + extraVisualLinesFor(i))
                    if (delta != 0 && anchorLine >= 0 && i < anchorLine) {
                        deltaRowsAbove += delta
                    }

                    cache.put(
                        i,
                        CachedLine(
                            text = t,
                            layout = null,
                            monoSpans = monoSpans,
                            inlayMap = null,
                            links = emptyList(),
                            visualLines = 1,
                            indentSpaces = CachedLine.computeIndentSpaces(t, tabWidth),
                            isBlank = CachedLine.computeIsBlank(t),
                            isFastMono = true,
                        ),
                    )
                    val w = tLen * charWidthPx
                    if (w > maxLineWidth) maxLineWidth = w
                    continue
                }

                val baseAnnotated: AnnotatedString = when {
                    effectiveStyler != null -> effectiveStyler.style(i, t)

                    hasSyntax || semTokens != null || mergedLinks.isNotEmpty() || extensions.isNotEmpty() || rainbowActive -> {
                        val builder = AnnotatedString.Builder(t)
                        if (hasSyntax) {
                            while (spanIdx + 3 < spanLen && spans[spanIdx] == i) {
                                val sCol = spans[spanIdx + 1].coerceIn(0, tLen)
                                val eCol = spans[spanIdx + 2].coerceIn(sCol, tLen)
                                val styleId = spans[spanIdx + 3]
                                if (sCol < eCol && styleId in table.indices) {
                                    table[styleId]?.let { builder.addStyle(it, sCol, eCol) }
                                }
                                spanIdx += 4
                            }
                        }

                        if (semTokens != null) {
                            for ((val startColumn, val endColumn, val styleId, val customStyle) in semTokens) {
                                val sCol = startColumn.coerceIn(0, tLen)
                                val eCol = endColumn.coerceIn(sCol, tLen)

                                if (sCol < eCol) {
                                    val spanStyle = customStyle ?: if (styleId.ordinal in table.indices) {
                                        table[styleId.ordinal]
                                    } else null

                                    if (spanStyle != null) builder.addStyle(spanStyle, sCol, eCol)
                                }
                            }
                        }

                        if (rainbowActive) {
                            val startDepth = bracketDepthBefore(i)
                            RainbowBrackets.applyToBuilder(
                                builder = builder,
                                text = t,
                                startDepth = startDepth,
                                spanStyles = rainbowStyles,
                                flatSpans = spans,
                                firstSpanIdx = lineFirstSpanIdx,
                                lineIndex = i,
                            )
                        }

                        if (mergedLinks.isNotEmpty()) {
                            for (lnk in mergedLinks) {
                                val seg = lnk.range.segmentOnLine(i, tLen) ?: continue
                                if (seg.first < seg.last) {
                                    builder.addStyle(linkStyle, seg.first, seg.last)
                                }
                            }
                        }

                        if (extensions.isNotEmpty()) {
                            extensionDecorationsBuffer.clear()
                            for (extIdx in extensions.indices) {
                                extensions[extIdx].decorateLine(i, t, extensionDecorationsBuffer)
                            }
                            for (dIdx in extensionDecorationsBuffer.indices) {
                                (val startColumn, val endColumn, val spanStyle = style) = extensionDecorationsBuffer[dIdx]

                                val sCol = startColumn.coerceIn(0, tLen)
                                val eCol = endColumn.coerceIn(sCol, tLen)
                                if (sCol < eCol) builder.addStyle(spanStyle, sCol, eCol)
                            }
                        }
                        builder.toAnnotatedString()
                    }

                    else -> AnnotatedString(t)
                }

                val finalAnnotated: AnnotatedString
                val inlayMap: LineInlayMap?
                if (!inlays.isNullOrEmpty() || !docColors.isNullOrEmpty() || ghostFirst != null) {
                    (val first, val second) = buildLineInlayMap(
                        base = baseAnnotated,
                        inlays = inlays ?: emptyList(),
                        defaultStyle = inlayDefaultStyle,
                        typeStyle = inlayTypeStyle,
                        parameterStyle = inlayParameterStyle,
                        colorSwatches = docColors ?: emptyList(),
                        ghostCol = ghostForLine?.column ?: -1,
                        ghostText = ghostFirst,
                        ghostStyle = ghostTextStyle,
                    )
                    finalAnnotated = first
                    inlayMap = second
                } else {
                    finalAnnotated = baseAnnotated
                    inlayMap = null
                }

                prepared = PreparedLine(
                    text = t,
                    annotated = finalAnnotated,
                    inlayMap = inlayMap,
                    links = mergedLinks,
                    indentSpaces = CachedLine.computeIndentSpaces(t, tabWidth),
                )
                preparedCache.put(i, prepared)
            }

            val measureStyle = if (
                wrap &&
                settings.softWrapIndent &&
                prepared.indentSpaces > 0 &&
                charWidthPx > 0f &&
                wrapWidthPx > 0 &&
                spPerPx > 0f
            ) {
                val indentPx = (prepared.indentSpaces * charWidthPx).coerceAtMost(wrapWidthPx * 0.35f)

                if (indentPx > 0f) {
                    style.copy(textIndent = TextIndent(firstLine = 0.sp, restLine = (indentPx * spPerPx).sp))
                } else style
            } else style

            val layout = measurer.measure(
                text = prepared.annotated,
                style = measureStyle,
                overflow = TextOverflow.Clip,
                softWrap = wrap,
                maxLines = if (wrap) Int.MAX_VALUE else 1,
                constraints = constraints,
                skipCache = true, // we are the cache
            )
            val vLines = if (wrap) layout.lineCount.coerceAtLeast(1) else 1
            val delta = visualIndex.set(i, vLines + extraVisualLinesFor(i))

            if (delta != 0 && anchorLine >= 0 && i < anchorLine) {
                deltaRowsAbove += delta
            }

            cache.put(
                i,
                CachedLine(
                    text = prepared.text,
                    layout = layout,
                    inlayMap = prepared.inlayMap,
                    links = prepared.links,
                    visualLines = vLines,
                    indentSpaces = prepared.indentSpaces,
                ),
            )

            if (!wrap && layout.size.width > maxLineWidth) {
                maxLineWidth = layout.size.width.toFloat()
            }
        }

        if (deltaRowsAbove != 0 && lineHeightPx > 0f) {
            setScrollYD((scrollYD + deltaRowsAbove.toDouble() * lineHeightPx.toDouble()).coerceAtLeast(0.0))
        }
    }

    if (cache.size > 800) evictOutside(a - 300, b + 300)
}

internal fun EditorState.evictOutside(lo: Int, hi: Int) {
    for (k in cache.size - 1 downTo 0) {
        val key = cache.keyAt(k)
        if (key !in lo..hi) cache.removeAt(k)
    }

    for (k in preparedCache.size - 1 downTo 0) {
        val key = preparedCache.keyAt(k)
        if (key !in lo..hi) preparedCache.removeAt(k)
    }
}

internal fun EditorState.invalidateFrom(line: Int) {
    for (k in cache.size - 1 downTo 0) if (cache.keyAt(k) >= line) cache.removeAt(k)
    for (k in preparedCache.size - 1 downTo 0) if (preparedCache.keyAt(k) >= line) preparedCache.removeAt(k)
}

internal fun EditorState.invalidateRange(lo: Int, hi: Int) {
    for (k in cache.size - 1 downTo 0) {
        val key = cache.keyAt(k)
        if (key in lo..hi) cache.removeAt(k)
    }

    for (k in preparedCache.size - 1 downTo 0) {
        val key = preparedCache.keyAt(k)
        if (key in lo..hi) preparedCache.removeAt(k)
    }
}

internal fun EditorState.relayoutForMetricsImpl() {
    var nextMaxW = 0f
    val keepDirectMono = isUniformMonoFont && !settings.wordWrap && settings.fontFeatureSettings.isNullOrEmpty()
    for (k in cache.size - 1 downTo 0) {
        val cl = cache.valueAt(k)
        if (keepDirectMono && cl.isDirectMono) {
            cl.wsReady = false
            cl.wsDots = null
            cl.wsTabs = null
            val w = cl.text.length * charWidthPx
            if (w > nextMaxW) nextMaxW = w
        } else {
            cache.removeAt(k)
        }
    }

    // drop prepared entries with inlay pills so inlay font size re-bakes cleanly
    for (k in preparedCache.size - 1 downTo 0) {
        if (preparedCache.valueAt(k).inlayMap != null) preparedCache.removeAt(k)
    }

    maxLineWidth = nextMaxW
    maxDecorationWidth = 0f
    if (!settings.wordWrap) {
        resetWrapVisualHeights()
    }
    version++
}

internal fun EditorState.invalidateLayoutsImpl() {
    cache.clear()
    preparedCache.clear()
    maxLineWidth = 0f
    maxDecorationWidth = 0f
    if (!settings.wordWrap) {
        resetWrapVisualHeights()
    }
    version++
}

internal fun EditorState.refreshSelectionInfoImpl() {
    if (infoTextVersion == textVersion && infoCursor == cursor && infoAnchor == anchor) return

    val prevCurLine = cursorLine
    infoTextVersion = textVersion
    infoCursor = cursor
    infoAnchor = anchor

    loLine = buffer.lineOf(selStart)
    loStart = buffer.lineStart(loLine)
    if (selEnd == selStart) {
        hiLine = loLine
        hiStart = loStart
    } else {
        hiLine = buffer.lineOf(selEnd)
        hiStart = buffer.lineStart(hiLine)
    }

    if (cursor >= anchor) {
        cursorLine = hiLine
        cursorLineOffset = hiStart
    } else {
        cursorLine = loLine
        cursorLineOffset = loStart
    }

    val diagOpts = settings.inlineDiagnostics
    if (
        diagOpts.enabled &&
        diagOpts.onlyCurrentLine &&
        diagOpts.position == InlineDiagnosticsPosition.BelowLine &&
        diagnosticsByLine.isNotEmpty() &&
        prevCurLine != cursorLine
    ) {
        if (prevCurLine in 0 until lineCount && !isLineHidden(prevCurLine)) {
            val base = if (settings.wordWrap) cache.get(prevCurLine)?.visualLines ?: 1 else 1
            visualIndex.set(prevCurLine, base + extraVisualLinesFor(prevCurLine))
        }

        if (cursorLine in 0 until lineCount && !isLineHidden(cursorLine)) {
            val base = if (settings.wordWrap) cache.get(cursorLine)?.visualLines ?: 1 else 1
            visualIndex.set(cursorLine, base + extraVisualLinesFor(cursorLine))
        }
        clampScroll()
    }

    if (settings.matchBrackets && selStart == selEnd && length <= 500_000) {
        val pair = BracketMatcher.findPair(buffer, length, cursor)
        if (pair != null) {
            matchBracketOpenLine = buffer.lineOf(pair.first)
            matchBracketOpenColumn = pair.first - buffer.lineStart(matchBracketOpenLine)
            matchBracketCloseLine = buffer.lineOf(pair.second)
            matchBracketCloseColumn = pair.second - buffer.lineStart(matchBracketCloseLine)
        } else {
            matchBracketOpenLine = -1
            matchBracketCloseLine = -1
        }
    } else {
        matchBracketOpenLine = -1
        matchBracketCloseLine = -1
    }
}
