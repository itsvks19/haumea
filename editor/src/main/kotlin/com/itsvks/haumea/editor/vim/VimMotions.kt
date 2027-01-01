package com.itsvks.haumea.editor.vim

import kotlin.math.max

internal object VimMotions {

    private const val CHAR_SPACE = 0
    private const val CHAR_WORD = 1
    private const val CHAR_PUNCT = 2

    private fun charClass(c: Char): Int = when {
        c.isWhitespace() -> CHAR_SPACE
        c.isLetterOrDigit() || c == '_' -> CHAR_WORD
        else -> CHAR_PUNCT
    }

    fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

    fun lineEndExclusive(host: VimHost, line: Int): Int {
        val safe = line.coerceIn(0, max(0, host.lineCount - 1))
        return host.lineStart(safe) + host.lineText(safe).length
    }

    fun lineEndWithNewline(host: VimHost, line: Int): Int {
        val safe = line.coerceIn(0, max(0, host.lineCount - 1))
        return if (safe + 1 < host.lineCount) host.lineStart(safe + 1) else host.length
    }

    fun firstNonBlankOffset(host: VimHost, line: Int): Int {
        val safe = line.coerceIn(0, max(0, host.lineCount - 1))
        val text = host.lineText(safe)
        var col = 0
        while (col < text.length && (text[col] == ' ' || text[col] == '\t')) col++
        return host.lineStart(safe) + if (text.isEmpty()) 0 else col.coerceAtMost(text.length - 1)
    }

    fun firstNonBlankColumn(text: String): Int {
        var col = 0
        while (col < text.length && (text[col] == ' ' || text[col] == '\t')) col++
        return col
    }

    fun clampNormalOffset(host: VimHost, offset: Int): Int {
        if (host.length == 0) return 0
        val clamped = offset.coerceIn(0, host.length)
        val line = host.lineOf(clamped)
        val start = host.lineStart(line)
        val lineLen = host.lineText(line).length
        val maxCol = if (lineLen > 0) lineLen - 1 else 0
        return start + (clamped - start).coerceIn(0, maxCol)
    }

    fun wordForward(host: VimHost, offset: Int, bigWord: Boolean): Int {
        val len = host.length
        if (len == 0) return 0
        var i = offset.coerceIn(0, len - 1)
        val text = host.substring(0, len)

        if (bigWord) {
            while (i < len && !text[i].isWhitespace()) i++
            while (i < len && text[i].isWhitespace()) i++
        } else {
            val startClass = charClass(text[i])
            if (startClass != CHAR_SPACE) {
                while (i < len && charClass(text[i]) == startClass) i++
            }
            while (i < len && charClass(text[i]) == CHAR_SPACE) {
                // Stop on blank lines like Vim (an empty line counts as a word stop)
                if (text[i] == '\n' && i + 1 < len && text[i + 1] == '\n') {
                    return i + 1
                }
                i++
            }
        }
        return i.coerceIn(0, len - 1)
    }

    /**
     * End-of-word offset for `w` when used by `cw`/`cW` (doesn't consume trailing whitespace).
     */
    fun wordForwardForChange(host: VimHost, offset: Int, bigWord: Boolean): Int {
        val len = host.length
        if (len == 0) return 0
        val start = offset.coerceIn(0, len - 1)
        val ch = host.substring(start, start + 1)[0]
        if (ch.isWhitespace()) return wordForward(host, start, bigWord)
        return wordEnd(host, start, bigWord) + 1
    }

    fun wordBackward(host: VimHost, offset: Int, bigWord: Boolean): Int {
        val len = host.length
        if (len == 0) return 0
        var i = offset.coerceIn(0, len)
        if (i == 0) return 0
        val text = host.substring(0, i)
        i = text.length - 1

        if (bigWord) {
            while (i > 0 && text[i].isWhitespace()) i--
            while (i > 0 && !text[i - 1].isWhitespace()) i--
        } else {
            while (i > 0 && charClass(text[i]) == CHAR_SPACE) {
                if (text[i] == '\n' && text[i - 1] == '\n') {
                    return i
                }
                i--
            }
            val cls = charClass(text[i])
            while (i > 0 && charClass(text[i - 1]) == cls) i--
        }
        return i.coerceAtLeast(0)
    }

    fun wordEnd(host: VimHost, offset: Int, bigWord: Boolean): Int {
        val len = host.length
        if (len == 0) return 0
        var i = offset.coerceIn(0, len - 1)
        val text = host.substring(0, len)
        if (i + 1 < len) i++

        if (bigWord) {
            while (i < len && text[i].isWhitespace()) i++
            while (i + 1 < len && !text[i + 1].isWhitespace()) i++
        } else {
            while (i < len && charClass(text[i]) == CHAR_SPACE) i++
            if (i < len) {
                val cls = charClass(text[i])
                while (i + 1 < len && charClass(text[i + 1]) == cls) i++
            }
        }
        return i.coerceIn(0, len - 1)
    }

    fun wordEndBackward(host: VimHost, offset: Int, bigWord: Boolean): Int {
        val len = host.length
        if (len == 0) return 0
        val start = offset.coerceIn(0, len - 1)
        if (start == 0) return 0
        val text = host.substring(0, start + 1)
        var i = start

        if (bigWord) {
            while (i > 0 && !text[i].isWhitespace()) i--
            while (i > 0 && text[i].isWhitespace()) i--
        } else {
            val startClass = charClass(text[i])
            if (startClass != CHAR_SPACE) {
                while (i > 0 && charClass(text[i]) == startClass) i--
            }
            while (i > 0 && charClass(text[i]) == CHAR_SPACE) i--
        }
        return i.coerceAtLeast(0)
    }

    fun findCharOnLine(
        host: VimHost,
        offset: Int,
        target: Char,
        forward: Boolean,
        till: Boolean,
        count: Int,
    ): Int? {
        val line = host.lineOf(offset.coerceIn(0, host.length))
        val start = host.lineStart(line)
        val text = host.lineText(line)
        if (text.isEmpty()) return null
        var col = (offset - start).coerceIn(0, text.length - 1)
        var found = -1

        repeat(count.coerceAtLeast(1)) {
            if (forward) {
                var idx = col + 1
                while (idx < text.length && text[idx] != target) idx++
                if (idx >= text.length) return null
                found = idx
                col = idx
            } else {
                var idx = col - 1
                while (idx >= 0 && text[idx] != target) idx--
                if (idx < 0) return null
                found = idx
                col = idx
            }
        }
        if (found < 0) return null
        val adjusted = when {
            till && forward -> (found - 1).coerceAtLeast(0)
            till && !forward -> (found + 1).coerceAtMost(text.length - 1)
            else -> found
        }
        return start + adjusted
    }

    fun paragraphMove(host: VimHost, offset: Int, forward: Boolean): Int {
        val lineCount = host.lineCount
        if (lineCount <= 1) return if (forward) host.length else 0
        var line = host.lineOf(offset.coerceIn(0, host.length))

        if (forward) {
            if (line >= lineCount - 1) return host.lineStart(lineCount - 1)
            line++
            while (line < lineCount && host.lineText(line).isBlank()) line++
            while (line < lineCount && host.lineText(line).isNotBlank()) line++
            return if (line < lineCount) host.lineStart(line) else max(0, host.length - 1)
        } else {
            if (line <= 0) return 0
            line--
            while (line > 0 && host.lineText(line).isBlank()) line--
            while (line > 0 && host.lineText(line).isNotBlank()) line--
            return if (line == 0 && host.lineText(0).isNotBlank()) 0 else host.lineStart(line)
        }
    }

    fun matchingBracket(host: VimHost, offset: Int): Int? {
        val len = host.length
        if (len == 0) return null
        val text = host.substring(0, len)
        val line = host.lineOf(offset.coerceIn(0, len))
        val lineEnd = lineEndExclusive(host, line)

        // Find the bracket at offset, or scan forward on the current line
        var idx = offset.coerceIn(0, len - 1)
        if (!isBracket(text[idx])) {
            var scan = idx + 1
            while (scan < lineEnd && !isBracket(text[scan])) scan++
            if (scan >= lineEnd) return null
            idx = scan
        }
        val ch = text[idx]
        val [partner, forward] = when (ch) {
            '(' -> ')' to true
            ')' -> '(' to false
            '[' -> ']' to true
            ']' -> '[' to false
            '{' -> '}' to true
            '}' -> '{' to false
            else -> return null
        }

        var depth = 0
        if (forward) {
            var i = idx
            while (i < len) {
                when (text[i]) {
                    ch -> depth++
                    partner -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
                i++
            }
        } else {
            var i = idx
            while (i >= 0) {
                when (text[i]) {
                    ch -> depth++
                    partner -> {
                        depth--
                        if (depth == 0) return i
                    }
                }
                i--
            }
        }
        return null
    }

    private fun isBracket(c: Char): Boolean = c in "()[]{}"

    fun wordUnderCursor(host: VimHost, offset: Int): String? {
        val len = host.length
        if (len == 0) return null
        val line = host.lineOf(offset.coerceIn(0, len))
        val start = host.lineStart(line)
        val text = host.lineText(line)
        if (text.isEmpty()) return null
        var col = (offset - start).coerceIn(0, text.length - 1)
        if (!isWordChar(text[col])) {
            // `*`/`#` scans forward on the line for the next word char
            while (col < text.length && !isWordChar(text[col])) col++
            if (col >= text.length) return null
        }
        var lo = col
        var hi = col + 1
        while (lo > 0 && isWordChar(text[lo - 1])) lo--
        while (hi < text.length && isWordChar(text[hi])) hi++
        return text.substring(lo, hi)
    }

    /**
     * Resolves a Vim text object (`iw`, `aw`, `i"`, `a(`, `ip`, etc.).
     * Returns a half-open `[start, end)` range and whether it is linewise.
     */
    fun resolveTextObject(
        host: VimHost,
        offset: Int,
        spec: Char,
        around: Boolean,
    ): Pair<IntRange, Boolean>? {
        val len = host.length
        if (len == 0) return null
        val safeOff = offset.coerceIn(0, len - 1)
        return when (spec) {
            'w' -> wordObject(host, safeOff, bigWord = false, around = around)?.let { it to false }
            'W' -> wordObject(host, safeOff, bigWord = true, around = around)?.let { it to false }
            '"', '\'', '`' -> quoteObject(host, safeOff, quote = spec, around = around)?.let { it to false }
            '(', ')', 'b' -> bracketObject(host, safeOff, '(', ')', around)?.let { it to false }
            '[', ']' -> bracketObject(host, safeOff, '[', ']', around)?.let { it to false }
            '{', '}', 'B' -> bracketObject(host, safeOff, '{', '}', around)?.let { it to false }
            '<' , '>' -> bracketObject(host, safeOff, '<', '>', around)?.let { it to false }
            'p' -> paragraphObject(host, safeOff, around)?.let { it to true }
            else -> null
        }
    }

    private fun wordObject(host: VimHost, offset: Int, bigWord: Boolean, around: Boolean): IntRange? {
        val line = host.lineOf(offset)
        val lineStart = host.lineStart(line)
        val text = host.lineText(line)
        if (text.isEmpty()) return null
        val col = (offset - lineStart).coerceIn(0, text.length - 1)

        fun matches(c: Char, targetClass: Int): Boolean =
            if (bigWord) {
                (targetClass == CHAR_SPACE) == c.isWhitespace()
            } else {
                charClass(c) == targetClass
            }

        val targetClass = if (bigWord) {
            if (text[col].isWhitespace()) CHAR_SPACE else CHAR_WORD
        } else {
            charClass(text[col])
        }

        var lo = col
        var hi = col + 1
        while (lo > 0 && matches(text[lo - 1], targetClass)) lo--
        while (hi < text.length && matches(text[hi], targetClass)) hi++

        if (around) {
            if (targetClass != CHAR_SPACE) {
                var after = hi
                while (after < text.length && text[after].isWhitespace()) after++
                if (after > hi) {
                    hi = after
                } else {
                    while (lo > 0 && text[lo - 1].isWhitespace()) lo--
                }
            } else {
                while (hi < text.length && !text[hi].isWhitespace()) hi++
            }
        }
        return (lineStart + lo) until (lineStart + hi)
    }

    private fun quoteObject(host: VimHost, offset: Int, quote: Char, around: Boolean): IntRange? {
        val line = host.lineOf(offset)
        val lineStart = host.lineStart(line)
        val text = host.lineText(line)
        val col = (offset - lineStart).coerceIn(0, max(0, text.length - 1))

        val quotes = ArrayList<Int>()
        var i = 0
        while (i < text.length) {
            if (text[i] == '\\' && i + 1 < text.length) {
                i += 2
                continue
            }
            if (text[i] == quote) quotes.add(i)
            i++
        }
        if (quotes.size < 2) return null

        // Pair quotes consecutively: (0,1), (2,3), ...
        var openIdx = -1
        var closeIdx = -1
        var p = 0
        while (p + 1 < quotes.size) {
            val a = quotes[p]
            val b = quotes[p + 1]
            if (col in a..b) {
                openIdx = a
                closeIdx = b
                break
            }
            if (a > col) {
                openIdx = a
                closeIdx = b
                break
            }
            p += 2
        }
        if (openIdx < 0 || closeIdx < 0) return null
        val start = if (around) lineStart + openIdx else lineStart + openIdx + 1
        val end = if (around) lineStart + closeIdx + 1 else lineStart + closeIdx
        return start until end
    }

    private fun bracketObject(
        host: VimHost,
        offset: Int,
        open: Char,
        close: Char,
        around: Boolean,
    ): IntRange? {
        val text = host.substring(0, host.length)
        if (text.isEmpty()) return null
        val safeOff = offset.coerceIn(0, text.lastIndex)

        var depth = 0
        var openIdx = -1
        var i = safeOff
        // If standing on the opening bracket, match from here forward
        if (text[i] == open) {
            openIdx = i
        } else {
            // If standing on the closing bracket, step inside to find its opener
            if (text[i] == close) i--
            while (i >= 0) {
                when (text[i]) {
                    close -> depth++
                    open -> {
                        if (depth == 0) {
                            openIdx = i
                            break
                        }
                        depth--
                    }
                }
                i--
            }
        }
        if (openIdx < 0) return null

        depth = 0
        var closeIdx = -1
        var j = openIdx
        while (j < text.length) {
            when (text[j]) {
                open -> depth++
                close -> {
                    depth--
                    if (depth == 0) {
                        closeIdx = j
                        break
                    }
                }
            }
            j++
        }
        if (closeIdx < 0) return null

        val start = if (around) openIdx else openIdx + 1
        val end = if (around) closeIdx + 1 else closeIdx
        return start until end
    }

    private fun paragraphObject(host: VimHost, offset: Int, around: Boolean): IntRange? {
        val lineCount = host.lineCount
        if (lineCount == 0) return null
        val curLine = host.lineOf(offset)
        val curBlank = host.lineText(curLine).isBlank()

        var startLine = curLine
        var endLine = curLine
        while (startLine > 0 && host.lineText(startLine - 1).isBlank() == curBlank) startLine--
        while (endLine + 1 < lineCount && host.lineText(endLine + 1).isBlank() == curBlank) endLine++

        if (around) {
            if (!curBlank) {
                var trailing = endLine
                while (trailing + 1 < lineCount && host.lineText(trailing + 1).isBlank()) trailing++
                if (trailing > endLine) {
                    endLine = trailing
                } else {
                    while (startLine > 0 && host.lineText(startLine - 1).isBlank()) startLine--
                }
            } else {
                while (endLine + 1 < lineCount && host.lineText(endLine + 1).isNotBlank()) endLine++
            }
        }

        return host.lineStart(startLine) until lineEndWithNewline(host, endLine)
    }
}
