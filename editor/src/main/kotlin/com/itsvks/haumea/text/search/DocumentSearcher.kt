package com.itsvks.haumea.text.search

import com.itsvks.haumea.text.TextRange

internal object DocumentSearcher {
    private const val DEFAULT_MAX_MATCHES = 5_000

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || c == '_'

    fun compileRegex(query: String, options: SearchOptions): Regex? {
        if (query.isEmpty()) return null
        val pattern = if (options.useRegex) query else Regex.escape(query)
        val regexOptions = if (options.matchCase) emptySet() else setOf(RegexOption.IGNORE_CASE)
        return Regex(pattern, regexOptions)
    }

    /**
     * Finds all matches of [query] inside [text].
     *
     * Returns `Pair(matches, errorMessage)`.
     */
    fun findAll(
        text: String,
        query: String,
        options: SearchOptions = SearchOptions(),
        maxMatches: Int = DEFAULT_MAX_MATCHES,
    ): Pair<List<SearchMatch>, String?> {
        if (query.isEmpty() || text.isEmpty()) return emptyList<SearchMatch>() to null

        val regex = try {
            compileRegex(query, options) ?: return emptyList<SearchMatch>() to null
        } catch (ex: Exception) {
            return emptyList<SearchMatch>() to (ex.message?.lineSequence()?.firstOrNull() ?: "Invalid regex")
        }

        val matches = ArrayList<SearchMatch>()
        var line = 0
        var lineStart = 0
        var scanPos = 0

        fun advanceTo(targetOffset: Int) {
            while (scanPos < targetOffset) {
                if (text[scanPos] == '\n') {
                    line++
                    lineStart = scanPos + 1
                }
                scanPos++
            }
        }

        var searchFrom = 0
        while (searchFrom <= text.length && matches.size < maxMatches) {
            val found = regex.find(text, searchFrom) ?: break

            val start = found.range.first
            val end = found.range.last + 1
            if (end <= start) {
                // guard against zero-width regex matches (e.g. "^", ".*")
                searchFrom = start + 1
                continue
            }

            val wholeWordOk = !options.wholeWord ||
                    ((start == 0 || !isWordChar(text[start - 1])) && (end >= text.length || !isWordChar(text[end])))

            if (wholeWordOk) {
                advanceTo(start)
                val sLine = line
                val sCol = start - lineStart

                advanceTo(end)
                val eLine = line
                val eCol = end - lineStart

                matches.add(
                    SearchMatch(
                        range = TextRange(sLine, sCol, eLine, eCol),
                        startOffset = start,
                        endOffset = end,
                    ),
                )
            }
            searchFrom = if (wholeWordOk) end else start + 1
        }
        return matches to null
    }

    /**
     * Resolves replacement text for a single [match], expanding regex capture groups when `useRegex` is true.
     */
    fun resolveReplacement(
        text: String,
        match: SearchMatch,
        query: String,
        replacement: String,
        options: SearchOptions,
    ): String {
        if (!options.useRegex) return replacement

        val regex = try {
            compileRegex(query, options) ?: return replacement
        } catch (_: Exception) {
            return replacement
        }

        val slice = text.substring(
            match.startOffset.coerceIn(0, text.length),
            match.endOffset.coerceIn(match.startOffset.coerceIn(0, text.length), text.length),
        )

        return try {
            regex.replace(slice, replacement)
        } catch (_: Exception) {
            replacement
        }
    }

    /**
     * Applies replacements for all [matches], returning `(newText, replacedCount)`.
     */
    fun replaceAll(
        text: String,
        matches: List<SearchMatch>,
        query: String,
        replacement: String,
        options: SearchOptions,
    ): Pair<String, Int> {
        if (matches.isEmpty()) return text to 0

        val out = StringBuilder(text.length)
        var pos = 0
        var count = 0

        for (m in matches) {
            if (m.startOffset < pos || m.endOffset > text.length) continue
            out.append(text, pos, m.startOffset)
            out.append(resolveReplacement(text, m, query, replacement, options))
            pos = m.endOffset
            count++
        }

        if (pos < text.length) out.append(text, pos, text.length)

        return out.toString() to count
    }
}
