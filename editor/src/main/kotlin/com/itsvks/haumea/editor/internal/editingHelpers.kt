package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.language.fold.FoldKind

internal fun closingPairFor(ch: Char): Char? = when (ch) {
    '(' -> ')'
    '{' -> '}'
    '[' -> ']'
    '"' -> '"'
    '\'' -> '\''
    '`' -> '`'
    else -> null
}

internal fun isClosingBracket(ch: Char): Boolean = ch == ')' || ch == '}' || ch == ']'

internal fun isQuote(ch: Char): Boolean = ch == '"' || ch == '\'' || ch == '`'

internal fun shouldAutoClose(open: Char, prevChar: Char?, nextChar: Char?): Boolean {
    if (closingPairFor(open) == null) return false
    if (isQuote(open)) {
        if (nextChar != null && (nextChar.isLetterOrDigit() || nextChar == '_')) return false
        if (open == '\'' && prevChar != null && (prevChar.isLetterOrDigit() || prevChar == '_')) return false
        return true
    }
    return nextChar == null || nextChar.isWhitespace() || nextChar in ")]},;:"
}

/**
 * Computes the inserted text and relative cursor offset when pressing Enter.
 *
 * Splits matching bracket pairs onto an indented middle line, adds one indent level after an
 * opener (`{`, `(`, `[`, `:`), or keeps the current line's indentation otherwise.
 */
internal fun computeSmartEnter(
    lineText: String,
    col: Int,
    indentUnit: String,
    smartIndent: Boolean,
): Pair<String, Int> {
    val safeCol = col.coerceIn(0, lineText.length)
    val before = lineText.substring(0, safeCol)
    val baseIndent = before.takeWhile { it == ' ' || it == '\t' }

    if (!smartIndent) {
        val ins = "\n$baseIndent"
        return ins to ins.length
    }

    val prevChar = if (safeCol > 0) lineText[safeCol - 1] else null
    val nextChar = if (safeCol < lineText.length) lineText[safeCol] else null

    if (prevChar != null && nextChar != null && closingPairFor(prevChar) == nextChar && !isQuote(prevChar)) {
        val mid = "\n$baseIndent$indentUnit"
        val tail = "\n$baseIndent"
        return (mid + tail) to mid.length
    }

    val trimmed = before.trimEnd()
    val last = trimmed.lastOrNull()

    return if (last == '{' || last == '(' || last == '[' || last == ':') {
        val ins = "\n$baseIndent$indentUnit"
        ins to ins.length
    } else {
        val ins = "\n$baseIndent"
        ins to ins.length
    }
}

/**
 * Returns how many leading whitespace chars to drop before inserting a closing bracket.
 */
internal fun computeClosingDedentLen(beforeOnLine: String, indentSize: Int): Int {
    if (beforeOnLine.isEmpty() || beforeOnLine.any { it != ' ' && it != '\t' }) return 0
    if (beforeOnLine.endsWith('\t')) return 1

    val step = indentSize.coerceAtLeast(1)
    val rem = beforeOnLine.length % step
    return if (rem == 0) step else rem
}

internal fun computeTabIndent(col: Int, indentSize: Int, useTabs: Boolean): String {
    if (useTabs) return "\t"
    val step = indentSize.coerceAtLeast(1)
    return " ".repeat(step - (col.coerceAtLeast(0) % step))
}

internal fun computeUnindentCount(lineText: String, indentSize: Int): Int {
    if (lineText.isEmpty()) return 0
    if (lineText[0] == '\t') return 1

    val limit = indentSize.coerceAtLeast(1)
    var n = 0

    while (n < lineText.length && n < limit && lineText[n] == ' ') {
        n++
    }

    return n
}

/**
 * Picks a placeholder label for a folded range that matches its delimiter style.
 */
internal fun resolveFoldPlaceholder(
    startLineText: String,
    endLineText: String,
    kind: FoldKind,
    spanLines: Int,
): String = when (kind) {
    FoldKind.Comment -> {
        val trimmed = startLineText.trimStart()
        when {
            trimmed.startsWith("///") -> "/// ..."
            trimmed.startsWith("//!") -> "//! ..."
            trimmed.startsWith("//") -> "// ..."
            else -> "/* ... */"
        }
    }

    FoldKind.Imports -> "... ($spanLines lines)"

    FoldKind.Region -> {
        val opener = startLineText.trimEnd().lastOrNull()
        val closer = endLineText.trimStart().firstOrNull()
        when {
            opener == '{' || closer == '}' -> "{...}"
            opener == '(' || closer == ')' -> "(...)"
            opener == '[' || closer == ']' -> "[...]"
            opener == '<' && closer == '>' -> "<...>"
            else -> "..."
        }
    }
}

internal fun defaultLineCommentPrefix(languageId: String): String? = when (languageId.trim().lowercase()) {
    "kotlin", "rust", "java", "javascript", "js", "typescript", "ts", "jsx", "tsx",
    "c", "cpp", "cc", "cxx", "h", "hpp", "cs", "csharp", "go", "swift", "dart",
    "zig", "php", "scala", "groovy", "jsonc", "json5" -> "//"

    "python", "py", "toml", "yaml", "yml", "sh", "bash", "zsh", "ruby", "rb",
    "perl", "r", "cmake", "dockerfile", "makefile", "ini", "nix" -> "#"

    "sql", "lua", "haskell", "hs" -> "--"
    else -> null
}

internal class CommentToggleResult(
    val text: String,
    val lineDeltas: IntArray,
    val commented: Boolean,
)

internal fun toggleLineCommentBlock(lines: List<String>, prefix: String): CommentToggleResult {
    require(prefix.isNotEmpty()) { "Comment prefix cannot be empty" }

    val nonBlank = lines.filter { it.isNotBlank() }

    val shouldUncomment = nonBlank.isNotEmpty() && nonBlank.all { line ->
        line.trimStart().startsWith(prefix)
    }

    val deltas = IntArray(lines.size)
    val out = StringBuilder()

    if (shouldUncomment) {
        for (i in lines.indices) {
            if (i > 0) out.append('\n')

            val line = lines[i]

            if (line.isBlank()) {
                out.append(line)
                continue
            }

            val indentEnd = leadingWhitespaceLen(line)
            val afterPrefix = indentEnd + prefix.length
            val removeLen = prefix.length + if (afterPrefix < line.length && line[afterPrefix] == ' ') 1 else 0

            out.append(line, 0, indentEnd)
            out.append(line, indentEnd + removeLen, line.length)

            deltas[i] = -removeLen
        }
        return CommentToggleResult(out.toString(), deltas, commented = false)
    }

    val commentAll = nonBlank.isEmpty()
    val minIndent = if (commentAll) 0 else nonBlank.minOf(::leadingWhitespaceLen)
    val insertion = "$prefix "

    for (i in lines.indices) {
        if (i > 0) out.append('\n')

        val line = lines[i]

        if (!commentAll && line.isBlank()) {
            out.append(line)
            continue
        }

        val insertAt = minIndent.coerceAtMost(line.length)

        out.append(line, 0, insertAt)
        out.append(insertion)
        out.append(line, insertAt, line.length)

        deltas[i] = insertion.length
    }
    return CommentToggleResult(out.toString(), deltas, commented = true)
}

private fun leadingWhitespaceLen(line: String): Int {
    var i = 0
    while (i < line.length && (line[i] == ' ' || line[i] == '\t')) i++
    return i
}
