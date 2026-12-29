package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.text.CaseTransform
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

internal fun EditorState.indentSelectionImpl() {
    val s = selStart
    val e = selEnd
    val [startLine, endLine] = targetLineRange()
    if (!hasSelection || startLine == endLine) {
        val col = (s - buffer.lineStart(startLine)).coerceAtLeast(0)
        insert(computeTabIndent(col, settings.indentSize, settings.useTabs))
        return
    }

    val unit = indentUnit()
    val blockStart = buffer.lineStart(startLine)
    val blockEnd = if (endLine + 1 < lineCount) buffer.lineStart(endLine + 1) else length
    val block = buffer.substring(blockStart, blockEnd)
    val lines = block.split('\n')

    val out = StringBuilder(block.length + lines.size * unit.length)
    var firstDelta = 0
    var totalDelta = 0
    for (idx in lines.indices) {
        val ln = lines[idx]
        if (idx == lines.lastIndex && ln.isEmpty() && block.endsWith('\n')) break
        if (idx > 0) out.append('\n')
        if (ln.isNotEmpty() || idx == 0) {
            out.append(unit)
            if (idx == 0) firstDelta = unit.length
            totalDelta += unit.length
        }
        out.append(ln)
    }

    if (block.endsWith('\n')) out.append('\n')
    val wasForward = cursor >= anchor
    replace(blockStart, blockEnd, out.toString())

    val newS = s + firstDelta
    val newE = (e + totalDelta).coerceIn(newS, length)
    anchor = if (wasForward) newS else newE
    cursor = if (wasForward) newE else newS
    touchCaret()
    imeSync?.invoke()
}

internal fun EditorState.unindentSelectionImpl() {
    val s = selStart
    val e = selEnd
    val [startLine, endLine] = targetLineRange()
    val blockStart = buffer.lineStart(startLine)
    val blockEnd = if (endLine + 1 < lineCount) buffer.lineStart(endLine + 1) else length
    val block = buffer.substring(blockStart, blockEnd)
    val lines = block.split('\n')

    val out = StringBuilder(block.length)
    var firstRemoved = 0
    var totalRemoved = 0
    for (idx in lines.indices) {
        val ln = lines[idx]
        if (idx == lines.lastIndex && ln.isEmpty() && block.endsWith('\n')) break
        if (idx > 0) out.append('\n')
        val remove = computeUnindentCount(ln, settings.indentSize)
        if (idx == 0) firstRemoved = remove
        totalRemoved += remove
        out.append(ln, remove, ln.length)
    }

    if (block.endsWith('\n')) out.append('\n')
    if (totalRemoved == 0) return
    val wasForward = cursor >= anchor
    replace(blockStart, blockEnd, out.toString())

    val newS = (s - min(firstRemoved, (s - blockStart).coerceAtLeast(0))).coerceIn(blockStart, length)
    val newE = (e - totalRemoved).coerceIn(newS, length)
    anchor = if (wasForward) newS else newE
    cursor = if (wasForward) newE else newS
    touchCaret()
    imeSync?.invoke()
}

private fun EditorState.targetLineRange(): Pair<Int, Int> {
    val startLine = buffer.lineOf(selStart)
    var endLine = buffer.lineOf(selEnd)
    if (hasSelection && startLine != endLine && selEnd == buffer.lineStart(endLine)) {
        endLine--
    }
    return startLine to endLine
}

private fun EditorState.lineEndWithoutNewline(line: Int): Int {
    val l = line.coerceIn(0, max(0, lineCount - 1))
    val lineStart = buffer.lineStart(l)
    val rawEnd = if (l + 1 < lineCount) buffer.lineStart(l + 1) - 1 else length
    return rawEnd.coerceAtLeast(lineStart)
}

internal fun EditorState.duplicateLineImpl() {
    if (readOnly) return

    val s = selStart
    val e = selEnd
    val wasForward = cursor >= anchor
    val [startLine, endLine] = targetLineRange()
    val blockStart = buffer.lineStart(startLine)
    val blockEnd = lineEndWithoutNewline(endLine)
    val block = buffer.substring(blockStart, blockEnd)
    val insertion = "\n$block"
    history.lastEditAt = 0L
    replace(blockEnd, blockEnd, insertion)

    val shift = insertion.length
    val newS = (s + shift).coerceIn(0, length)
    val newE = (e + shift).coerceIn(newS, length)
    anchor = if (wasForward) newS else newE
    cursor = if (wasForward) newE else newS
    revealLine(buffer.lineOf(cursor))
    touchCaret()
    imeSync?.invoke()
}

internal fun EditorState.deleteLineImpl() {
    if (readOnly) return
    val [startLine, endLine] = targetLineRange()
    val col = (cursor - buffer.lineStart(startLine)).coerceAtLeast(0)

    val [delStart, delEnd] = when {
        startLine == 0 && endLine >= lineCount - 1 -> 0 to length
        endLine + 1 < lineCount -> buffer.lineStart(startLine) to buffer.lineStart(endLine + 1)
        else -> (buffer.lineStart(startLine) - 1).coerceAtLeast(0) to length
    }

    history.lastEditAt = 0L
    replace(delStart, delEnd, "", cursorAfter = delStart)

    val targetLine = min(startLine, max(0, lineCount - 1))
    val targetLineStart = buffer.lineStart(targetLine)
    val targetLineLen = (lineEndWithoutNewline(targetLine) - targetLineStart).coerceAtLeast(0)
    cursor = (targetLineStart + min(col, targetLineLen)).coerceIn(0, length)
    anchor = cursor
    revealLine(targetLine)
    touchCaret()
    imeSync?.invoke()
}

internal fun EditorState.moveLineUpImpl(): Boolean {
    if (readOnly) return false

    val s = selStart
    val e = selEnd
    val wasForward = cursor >= anchor
    val [startLine, endLine] = targetLineRange()
    if (startLine <= 0) return false
    val prevStart = buffer.lineStart(startLine - 1)
    val prevEnd = lineEndWithoutNewline(startLine - 1)
    val blockStart = buffer.lineStart(startLine)
    val blockEnd = lineEndWithoutNewline(endLine)
    val prevLine = buffer.substring(prevStart, prevEnd)
    val block = buffer.substring(blockStart, blockEnd)
    val shift = -(prevLine.length + 1)
    history.lastEditAt = 0L
    replace(prevStart, blockEnd, "$block\n$prevLine")
    val newS = (s + shift).coerceIn(0, length)
    val newE = (e + shift).coerceIn(newS, length)
    anchor = if (wasForward) newS else newE
    cursor = if (wasForward) newE else newS
    revealLine(buffer.lineOf(cursor))
    touchCaret()
    imeSync?.invoke()
    return true
}

internal fun EditorState.moveLineDownImpl(): Boolean {
    if (readOnly) return false
    val s = selStart
    val e = selEnd
    val wasForward = cursor >= anchor
    val [startLine, endLine] = targetLineRange()
    if (endLine >= lineCount - 1) return false
    val blockStart = buffer.lineStart(startLine)
    val blockEnd = lineEndWithoutNewline(endLine)
    val nextStart = buffer.lineStart(endLine + 1)
    val nextEnd = lineEndWithoutNewline(endLine + 1)
    val block = buffer.substring(blockStart, blockEnd)
    val nextLine = buffer.substring(nextStart, nextEnd)
    val shift = nextLine.length + 1
    history.lastEditAt = 0L
    replace(blockStart, nextEnd, "$nextLine\n$block")
    val newS = (s + shift).coerceIn(0, length)
    val newE = (e + shift).coerceIn(newS, length)
    anchor = if (wasForward) newS else newE
    cursor = if (wasForward) newE else newS
    revealLine(buffer.lineOf(cursor))
    touchCaret()
    imeSync?.invoke()
    return true
}

internal fun EditorState.toggleLineCommentImpl(prefix: String?): Boolean {
    if (readOnly) return false
    val resolvedPrefix = (prefix ?: lineCommentPrefix ?: defaultLineCommentPrefix(language.id))
        ?.takeIf { it.isNotEmpty() } ?: return false

    val s = selStart
    val e = selEnd
    val wasForward = cursor >= anchor
    val [startLine, endLine] = targetLineRange()
    val blockStart = buffer.lineStart(startLine)
    val blockEnd = lineEndWithoutNewline(endLine)
    val lines = buffer.lines(startLine, endLine + 1)
    val result = toggleLineCommentBlock(lines, resolvedPrefix)
    history.lastEditAt = 0L
    replace(blockStart, blockEnd, result.text)
    val totalDelta = result.lineDeltas.sum()
    val firstDelta = result.lineDeltas.firstOrNull() ?: 0
    val newS = (s + firstDelta).coerceIn(blockStart, length)
    val newE = (e + totalDelta).coerceIn(newS, length)
    anchor = if (wasForward) newS else newE
    cursor = if (wasForward) newE else newS
    touchCaret()
    imeSync?.invoke()
    return true
}

/**
 * Joins [lines] into a single line separated by [separator], trimming whitespace at the joined edges
 */
internal fun joinLinesText(lines: List<String>, separator: String = " "): String {
    if (lines.isEmpty()) return ""
    if (lines.size == 1) return lines[0]
    val out = StringBuilder()
    for (i in lines.indices) {
        val part = when (i) {
            0 -> lines[i].trimEnd()
            lines.lastIndex -> lines[i].trimStart()
            else -> lines[i].trim()
        }
        if (part.isEmpty()) continue
        if (out.isNotEmpty()) out.append(separator)
        out.append(part)
    }
    return out.toString()
}

/**
 * Sorts [lines] in ascending/descending order with optional case sensitivity and deduplication
 */
internal fun sortLinesText(
    lines: List<String>,
    ascending: Boolean = true,
    caseSensitive: Boolean = false,
    deduplicate: Boolean = false,
): String {
    if (lines.size <= 1) return lines.joinToString("\n")
    val comparator = Comparator<String> { a, b ->
        val cmp = if (caseSensitive) {
            a.compareTo(b)
        } else {
            a.lowercase(Locale.ROOT).compareTo(b.lowercase(Locale.ROOT))
        }
        if (ascending) cmp else -cmp
    }
    val sorted = lines.sortedWith(comparator)
    val finalLines = if (deduplicate) {
        val seen = HashSet<String>(sorted.size)
        sorted.filter { s ->
            val key = if (caseSensitive) s else s.lowercase(Locale.ROOT)
            seen.add(key)
        }
    } else {
        sorted
    }
    return finalLines.joinToString("\n")
}

/**
 * Transforms [text] according to [transform]
 */
internal fun transformCaseText(text: String, transform: CaseTransform): String = when (transform) {
    CaseTransform.Upper -> text.uppercase(Locale.ROOT)
    CaseTransform.Lower -> text.lowercase(Locale.ROOT)
    CaseTransform.Title -> {
        val out = StringBuilder(text.length)
        var capitalizeNext = true
        for (ch in text) {
            if (ch.isLetter()) {
                out.append(if (capitalizeNext) ch.uppercaseChar() else ch.lowercaseChar())
                capitalizeNext = false
            } else {
                out.append(ch)
                capitalizeNext = !ch.isDigit() && ch != '\''
            }
        }
        out.toString()
    }

    CaseTransform.Toggle -> {
        val out = StringBuilder(text.length)
        for (ch in text) {
            out.append(
                when {
                    ch.isUpperCase() -> ch.lowercaseChar()
                    ch.isLowerCase() -> ch.uppercaseChar()
                    else -> ch
                },
            )
        }
        out.toString()
    }
}

internal fun defaultBlockCommentDelimiters(languageId: String): Pair<String, String>? =
    when (languageId.lowercase(Locale.ROOT)) {
        "kotlin", "java", "javascript", "typescript", "rust", "c", "cpp", "go", "swift", "css", "scss", "jsonc" ->
            "/*" to "*/"

        "html", "xml", "markdown", "svg" ->
            "<!--" to "-->"

        else -> null
    }

/**
 * Wraps or unwraps [text] with [open] / [close] block comment delimiters while preserving any
 * outer leading/trailing whitespace. Returns `(updatedText, isNowCommented)`.
 */
internal fun toggleBlockCommentText(text: String, open: String, close: String): Pair<String, Boolean> {
    if (text.isEmpty()) return "$open$close" to true

    var lead = 0
    while (lead < text.length && text[lead].isWhitespace()) {
        lead++
    }
    var trail = text.length
    while (trail > lead && text[trail - 1].isWhitespace()) {
        trail--
    }

    if (lead >= trail) return "$text$open $close" to true

    val prefix = text.substring(0, lead)
    val core = text.substring(lead, trail)
    val suffix = text.substring(trail)

    return if (core.length >= open.length + close.length && core.startsWith(open) && core.endsWith(close)) {
        var inner = core.substring(open.length, core.length - close.length)
        if (inner.startsWith(' ')) inner = inner.substring(1)
        if (inner.endsWith(' ')) inner = inner.substring(0, inner.length - 1)
        "$prefix$inner$suffix" to false
    } else {
        "$prefix$open $core $close$suffix" to true
    }
}

internal fun EditorState.joinLinesImpl(): Boolean {
    if (readOnly) return false
    val [startLine, rawEndLine] = targetLineRange()
    val endLine = if (rawEndLine == startLine) {
        if (startLine >= lineCount - 1) return false
        startLine + 1
    } else {
        rawEndLine
    }
    val blockStart = buffer.lineStart(startLine)
    val blockEnd = lineEndWithoutNewline(endLine)
    val lines = buffer.lines(startLine, endLine + 1)
    val joined = joinLinesText(lines)
    val cursorCol = (lines.first().trimEnd().length).coerceAtMost(joined.length)
    history.lastEditAt = 0L
    replace(blockStart, blockEnd, joined, cursorAfter = (blockStart + cursorCol).coerceIn(0, length + joined.length))
    revealLine(startLine)
    touchCaret()
    imeSync?.invoke()
    return true
}

internal fun EditorState.sortLinesImpl(
    ascending: Boolean,
    caseSensitive: Boolean,
    deduplicate: Boolean,
): Boolean {
    if (readOnly) return false
    val [startLine, endLine] = targetLineRange()
    if (endLine <= startLine) return false
    val wasForward = cursor >= anchor
    val blockStart = buffer.lineStart(startLine)
    val blockEnd = lineEndWithoutNewline(endLine)
    val lines = buffer.lines(startLine, endLine + 1)
    val sorted = sortLinesText(lines, ascending = ascending, caseSensitive = caseSensitive, deduplicate = deduplicate)
    if (sorted == lines.joinToString("\n")) return false
    history.lastEditAt = 0L
    replace(blockStart, blockEnd, sorted)
    val newEnd = (blockStart + sorted.length).coerceIn(blockStart, length)
    anchor = if (wasForward) blockStart else newEnd
    cursor = if (wasForward) newEnd else blockStart
    touchCaret()
    imeSync?.invoke()
    return true
}

internal fun EditorState.transformSelectionCaseImpl(transform: CaseTransform): Boolean {
    if (readOnly) return false

    val wasForward = cursor >= anchor

    val [s, e] = if (hasSelection) {
        selStart to selEnd
    } else {
        (val startLine, val startColumn, val endColumn) = wordRangeAt(cursor) ?: return false
        val ls = buffer.lineStart(startLine)
        val ws = (ls + startColumn).coerceIn(0, length)
        val we = (ls + endColumn).coerceIn(ws, length)
        if (ws == we) return false
        ws to we
    }

    val original = buffer.substring(s, e)
    val transformed = transformCaseText(original, transform)
    if (transformed == original) return false

    history.lastEditAt = 0L
    replace(s, e, transformed)
    val newEnd = (s + transformed.length).coerceIn(s, length)
    anchor = if (wasForward) s else newEnd
    cursor = if (wasForward) newEnd else s
    touchCaret()
    imeSync?.invoke()
    return true
}

internal fun EditorState.toggleBlockCommentImpl(open: String?, close: String?): Boolean {
    if (readOnly) return false

    val [resolvedOpen, resolvedClose] = if (!open.isNullOrEmpty() && !close.isNullOrEmpty()) {
        open to close
    } else {
        defaultBlockCommentDelimiters(language.id) ?: return false
    }

    val wasForward = cursor >= anchor
    val [s, e] = if (hasSelection) {
        selStart to selEnd
    } else {
        val ln = buffer.lineOf(cursor)
        buffer.lineStart(ln) to lineEndWithoutNewline(ln)
    }

    val original = buffer.substring(s, e)
    val [updated] = toggleBlockCommentText(original, resolvedOpen, resolvedClose)
    history.lastEditAt = 0L
    replace(s, e, updated)
    val newEnd = (s + updated.length).coerceIn(s, length)
    anchor = if (wasForward) s else newEnd
    cursor = if (wasForward) newEnd else s
    touchCaret()
    imeSync?.invoke()
    return true
}
