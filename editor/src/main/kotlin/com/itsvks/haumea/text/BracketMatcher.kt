package com.itsvks.haumea.text

import kotlin.math.max
import kotlin.math.min

internal object BracketMatcher {
    private const val MAX_SCAN = 20_000

    /**
     * Finds the matching bracket pair near [cursor] (checking the character right before and right
     * after the cursor). Returns `Pair(openOffset, closeOffset)` or `null`.
     */
    fun findPair(buffer: Buffer, length: Int, cursor: Int): Pair<Int, Int>? {
        if (length <= 0) return null

        val candidates = intArrayOf(cursor - 1, cursor)

        for (off in candidates) {
            if (off !in 0 until length) continue
            val ch = buffer.substring(off, off + 1).firstOrNull() ?: continue

            val match = when (ch) {
                '(' -> findForward(buffer, length, off, '(', ')')
                '{' -> findForward(buffer, length, off, '{', '}')
                '[' -> findForward(buffer, length, off, '[', ']')
                ')' -> findBackward(buffer, off, '(', ')')
                '}' -> findBackward(buffer, off, '{', '}')
                ']' -> findBackward(buffer, off, '[', ']')
                else -> -1
            }

            if (match >= 0) {
                return min(off, match) to max(off, match)
            }
        }
        return null
    }

    private fun findForward(buffer: Buffer, length: Int, start: Int, open: Char, close: Char): Int {
        val end = min(length, start + MAX_SCAN)
        val chunk = buffer.substring(start, end)
        var depth = 0

        for (i in chunk.indices) {
            val c = chunk[i]
            if (c == open) {
                depth++
            } else if (c == close) {
                depth--
                if (depth == 0) return start + i
            }
        }
        return -1
    }

    private fun findBackward(buffer: Buffer, start: Int, open: Char, close: Char): Int {
        val begin = max(0, start - MAX_SCAN + 1)
        val chunk = buffer.substring(begin, start + 1)
        var depth = 0

        for (i in chunk.length - 1 downTo 0) {
            val c = chunk[i]
            if (c == close) {
                depth++
            } else if (c == open) {
                depth--
                if (depth == 0) return begin + i
            }
        }
        return -1
    }
}
