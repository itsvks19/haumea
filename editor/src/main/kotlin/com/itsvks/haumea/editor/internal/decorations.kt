package com.itsvks.haumea.editor.internal

import androidx.core.util.isEmpty
import androidx.core.util.size
import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.language.CodeLens
import com.itsvks.haumea.language.DocumentColor
import com.itsvks.haumea.language.highlight.DocumentHighlight
import com.itsvks.haumea.language.inlay.InlayHint
import com.itsvks.haumea.language.link.DocumentLink
import com.itsvks.haumea.style.LineAnnotation
import com.itsvks.haumea.style.gutter.GutterIcon
import com.itsvks.haumea.style.gutter.GutterMarker
import com.itsvks.haumea.syntax.SemanticToken
import kotlin.math.max

internal fun EditorState.setInlayHintsImpl(hints: List<InlayHint>) {
    inlayHintsByLine.clear()

    for (h in hints) {
        val line = h.line.coerceIn(0, max(0, lineCount - 1))
        val existing = inlayHintsByLine.get(line)
        if (existing == null) {
            inlayHintsByLine.put(line, arrayListOf(h.copy(line = line)))
        } else {
            existing.add(h.copy(line = line))
        }
    }

    for (k in 0 until inlayHintsByLine.size) {
        inlayHintsByLine.valueAt(k).sortBy { it.column }
    }

    invalidateLayouts()
}

internal fun EditorState.clearInlayHintsImpl() {
    if (inlayHintsByLine.isEmpty()) return
    inlayHintsByLine.clear()
    invalidateLayouts()
}

internal fun EditorState.setGutterMarkersImpl(markers: List<GutterMarker>) {
    gutterMarkersByLine.clear()

    for (m in markers) {
        val line = m.line.coerceIn(0, max(0, lineCount - 1))
        val existing = gutterMarkersByLine.get(line)
        if (existing == null) {
            gutterMarkersByLine.put(line, arrayListOf(m.copy(line = line)))
        } else {
            existing.add(m.copy(line = line))
        }
    }
    refreshGutterFlags()
    version++
}

internal fun EditorState.toggleGutterMarkerImpl(marker: GutterMarker) {
    val line = marker.line.coerceIn(0, max(0, lineCount - 1))
    val list = gutterMarkersByLine.get(line)
    if (list == null) {
        gutterMarkersByLine.put(line, arrayListOf(marker.copy(line = line)))
    } else {
        val removed = list.removeAll { (val icon, val tag) ->
            tag == marker.tag && icon::class == marker.icon::class
        }
        if (!removed) list.add(marker.copy(line = line))
        if (list.isEmpty()) gutterMarkersByLine.remove(line)
    }
    refreshGutterFlags()
    version++
}

internal fun EditorState.removeGutterMarkersImpl(line: Int, tag: String?) {
    if (tag == null) {
        gutterMarkersByLine.remove(line)
    } else {
        val list = gutterMarkersByLine.get(line) ?: return
        list.removeAll { it.tag == tag }
        if (list.isEmpty()) gutterMarkersByLine.remove(line)
    }
    refreshGutterFlags()
    version++
}

internal fun EditorState.clearGutterMarkersImpl() {
    if (gutterMarkersByLine.isEmpty()) return
    gutterMarkersByLine.clear()
    hasGutterIcons = false
    hasDiffMarkers = false
    version++
}

internal fun EditorState.refreshGutterFlags() {
    var icons = false
    var diffs = false
    for (k in 0 until gutterMarkersByLine.size) {
        val list = gutterMarkersByLine.valueAt(k)
        for (m in list) {
            when (m.icon) {
                is GutterIcon.Added, is GutterIcon.Modified, is GutterIcon.Deleted -> diffs = true
                // breakpoints replace the line number text, so they need no extra icon column
                is GutterIcon.Breakpoint -> Unit
                else -> icons = true
            }
            if (icons && diffs) break
        }
        if (icons && diffs) break
    }
    hasGutterIcons = icons
    hasDiffMarkers = diffs || vcsHunks.isNotEmpty()
}

internal fun EditorState.setDocumentLinksImpl(links: List<DocumentLink>) {
    documentLinksByLine.clear()
    for (l in links) {
        val line = l.range.startLine.coerceIn(0, max(0, lineCount - 1))
        val existing = documentLinksByLine.get(line)
        if (existing == null) {
            documentLinksByLine.put(line, arrayListOf(l))
        } else {
            existing.add(l)
        }
    }
    invalidateLayouts()
}

internal fun EditorState.clearDocumentLinksImpl() {
    if (documentLinksByLine.isEmpty()) return
    documentLinksByLine.clear()
    invalidateLayouts()
}

internal fun EditorState.setDocumentColorsImpl(colors: List<DocumentColor>) {
    documentColorsByLine.clear()
    val maxLine = max(0, lineCount - 1)
    for (c in colors) {
        val line = c.range.startLine.coerceIn(0, maxLine)
        val existing = documentColorsByLine.get(line)
        if (existing == null) {
            documentColorsByLine.put(line, arrayListOf(c))
        } else {
            existing.add(c)
        }
    }
    invalidateLayouts()
}

internal fun EditorState.clearDocumentColorsImpl() {
    if (documentColorsByLine.isEmpty()) return
    documentColorsByLine.clear()
    invalidateLayouts()
}

internal fun EditorState.setDocumentHighlightsImpl(highlights: List<DocumentHighlight>) {
    documentHighlightsByLine.clear()
    for (h in highlights) {
        val start = h.range.startLine.coerceIn(0, max(0, lineCount - 1))
        val end = h.range.endLine.coerceIn(start, max(0, lineCount - 1))
        for (line in start..end) {
            val existing = documentHighlightsByLine.get(line)
            if (existing == null) {
                documentHighlightsByLine.put(line, arrayListOf(h))
            } else {
                existing.add(h)
            }
        }
    }
    version++
}

internal fun EditorState.clearDocumentHighlightsImpl() {
    if (documentHighlightsByLine.isEmpty()) return
    documentHighlightsByLine.clear()
    version++
}

internal fun EditorState.setSemanticTokensImpl(tokens: List<SemanticToken>) {
    semanticTokensByLine.clear()
    for (t in tokens) {
        val line = t.line.coerceIn(0, max(0, lineCount - 1))
        val existing = semanticTokensByLine.get(line)
        if (existing == null) {
            semanticTokensByLine.put(line, arrayListOf(t.copy(line = line)))
        } else {
            existing.add(t.copy(line = line))
        }
    }
    invalidateLayouts()
}

internal fun EditorState.clearSemanticTokensImpl() {
    if (semanticTokensByLine.isEmpty()) return
    semanticTokensByLine.clear()
    invalidateLayouts()
}

internal fun EditorState.setCodeLensesImpl(lenses: List<CodeLens>) {
    // track affected lines so visualIndex updates only touched entries
    val affected = HashSet<Int>()
    for (k in 0 until codeLensByLine.size) affected.add(codeLensByLine.keyAt(k))
    codeLensByLine.clear()
    for (lens in lenses) {
        val line = lens.line.coerceIn(0, max(0, lineCount - 1))
        affected.add(line)
        val existing = codeLensByLine.get(line)
        if (existing == null) {
            codeLensByLine.put(line, arrayListOf(lens.copy(line = line)))
        } else {
            existing.add(lens.copy(line = line))
        }
    }
    for (ln in affected) {
        if (ln in 0 until lineCount && !isLineHidden(ln)) {
            val base = if (settings.wordWrap) cache.get(ln)?.visualLines ?: 1 else 1
            visualIndex.set(ln, base + extraVisualLinesFor(ln))
        }
    }
    clampScroll()
    version++
}

internal fun EditorState.clearCodeLensesImpl() {
    val count = codeLensByLine.size
    if (count == 0) return
    val oldLines = IntArray(count) { codeLensByLine.keyAt(it) }
    codeLensByLine.clear()
    for (ln in oldLines) {
        if (ln in 0 until lineCount && !isLineHidden(ln)) {
            val base = if (settings.wordWrap) cache.get(ln)?.visualLines ?: 1 else 1
            visualIndex.set(ln, base + ghostExtraLineCount(ln))
        }
    }
    clampScroll()
    version++
}

internal fun EditorState.setLineAnnotationsImpl(annotations: List<LineAnnotation>) {
    lineAnnotationsByLine.clear()
    for (a in annotations) {
        val line = a.line.coerceIn(0, max(0, lineCount - 1))
        lineAnnotationsByLine.put(line, a.copy(line = line))
    }
    version++
}

internal fun EditorState.clearLineAnnotationsImpl() {
    if (lineAnnotationsByLine.isEmpty()) return
    lineAnnotationsByLine.clear()
    version++
}

internal fun EditorState.setLineBackgroundsImpl(
    backgrounds: Map<Int, androidx.compose.ui.graphics.Color>,
) {
    lineBackgroundsByLine.clear()
    val maxLine = max(0, lineCount - 1)
    for ([line, color] in backgrounds) {
        if (line in 0..maxLine) {
            lineBackgroundsByLine.put(line, color)
        }
    }
    version++
}

internal fun EditorState.clearLineBackgroundsImpl() {
    if (lineBackgroundsByLine.isEmpty()) return
    lineBackgroundsByLine.clear()
    version++
}
