package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.language.symbol.DocumentSymbol
import com.itsvks.haumea.language.symbol.DocumentSymbolKind
import kotlin.math.max

private val SYMBOL_KINDS = DocumentSymbolKind.entries

internal fun parseDocumentSymbols(tsv: String): List<DocumentSymbol> {
    if (tsv.isEmpty()) return emptyList()
    val out = ArrayList<DocumentSymbol>(16)
    var pos = 0
    val len = tsv.length
    while (pos < len) {
        var end = tsv.indexOf('\n', pos)
        if (end < 0) end = len
        if (end > pos) {
            parseSymbolRow(tsv, pos, end)?.let { out.add(it) }
        }
        pos = end + 1
    }
    return out
}

internal fun parseDocumentSymbols(rows: Array<String>): List<DocumentSymbol> {
    if (rows.isEmpty()) return emptyList()
    val out = ArrayList<DocumentSymbol>(rows.size)
    for (row in rows) {
        parseSymbolRow(row, 0, row.length)?.let { out.add(it) }
    }
    return out
}

private fun parseSymbolRow(src: String, start: Int, end: Int): DocumentSymbol? {
    val t1 = src.indexOf('\t', start).takeIf { it in start until end } ?: return null
    val t2 = src.indexOf('\t', t1 + 1).takeIf { it in (t1 + 1) until end } ?: return null
    val t3 = src.indexOf('\t', t2 + 1).takeIf { it in (t2 + 1) until end } ?: return null
    val t4 = src.indexOf('\t', t3 + 1).takeIf { it in (t3 + 1) until end } ?: return null
    val t5 = src.indexOf('\t', t4 + 1).takeIf { it in (t4 + 1) until end } ?: return null
    val t6 = src.indexOf('\t', t5 + 1).takeIf { it in (t5 + 1) until end } ?: return null
    val kindId = parseAsciiInt(src, start, t1) ?: return null

    val kind = SYMBOL_KINDS.getOrNull(kindId) ?: DocumentSymbolKind.Variable
    val depth = (parseAsciiInt(src, t1 + 1, t2) ?: 0).coerceAtLeast(0)
    val startLine = (parseAsciiInt(src, t2 + 1, t3) ?: 0).coerceAtLeast(0)
    val endLine = (parseAsciiInt(src, t3 + 1, t4) ?: startLine).coerceAtLeast(startLine)
    val selLine = (parseAsciiInt(src, t4 + 1, t5) ?: startLine).coerceAtLeast(0)
    val selCol = (parseAsciiInt(src, t5 + 1, t6) ?: 0).coerceAtLeast(0)
    val nameStart = t6 + 1
    if (nameStart >= end) return null

    return DocumentSymbol(
        name = src.substring(nameStart, end),
        kind = kind,
        depth = depth,
        startLine = startLine,
        endLine = endLine,
        selectionLine = selLine,
        selectionCol = selCol,
    )
}

private fun parseAsciiInt(s: String, start: Int, end: Int): Int? {
    if (start >= end) return null
    var i = start
    var neg = false
    if (s[i] == '-') {
        neg = true
        i++
    }
    if (i >= end) return null
    var acc = 0
    while (i < end) {
        val d = s[i] - '0'
        if (d !in 0..9) return null
        acc = acc * 10 + d
        i++
    }
    return if (neg) -acc else acc
}

internal fun EditorState.documentSymbolsImpl(): List<DocumentSymbol> {
    if (!buffer.hasGrammar) return emptyList()
    return parseDocumentSymbols(buffer.documentSymbols())
}

internal fun EditorState.symbolBreadcrumbsImpl(offset: Int): List<DocumentSymbol> {
    if (!buffer.hasGrammar) return emptyList()
    val safeOff = offset.coerceIn(0, length)
    return parseDocumentSymbols(buffer.symbolBreadcrumbs(safeOff))
}

internal fun EditorState.jumpToSymbolImpl(symbol: DocumentSymbol) {
    val maxLine = max(0, lineCount - 1)
    val line = symbol.selectionLine.coerceIn(0, maxLine)
    val col = symbol.selectionCol.coerceAtLeast(0)
    goToPosition(line = line, column = col, oneBased = false)
}
