package com.example.demo

import kotlin.math.max

data class BufferStats(
    val lines: Int,
    val chars: Int,
    val dirty: Boolean,
)

class TabController(private val name: String) {
    private val history = ArrayDeque<String>()

    fun record(snapshot: String) {
        history.addLast(snapshot)
        if (history.size > 64) {
            history.removeFirst()
        }
    }

    fun stats(text: String, dirty: Boolean): BufferStats {
        val lineCount = max(1, text.count { it == '\n' } + 1)
        return BufferStats(
            lines = lineCount,
            chars = text.length,
            dirty = dirty,
        )
    }

    fun summary(text: String, dirty: Boolean): String {
        val s = stats(text, dirty)
        val flag = if (s.dirty) "*" else ""
        return "$name$flag: ${s.lines} lines, ${s.chars} chars"
    }
}
