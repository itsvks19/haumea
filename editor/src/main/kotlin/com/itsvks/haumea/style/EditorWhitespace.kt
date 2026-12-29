package com.itsvks.haumea.style

internal object EditorWhitespace {
    /**
     * Returns the index where trailing spaces/tabs begin on [line] (ignoring any trailing `\r`),
     * or `line.length` when the line has no trailing whitespace.
     */
    fun trailingStart(line: String): Int {
        var end = line.length
        while (end > 0 && line[end - 1] == '\r') end--
        var i = end
        while (i > 0 && (line[i - 1] == ' ' || line[i - 1] == '\t')) i--
        return i
    }

    /**
     * Returns `true` if a whitespace character at [column] on a line starting at [lineStartOffset] should render.
     */
    fun shouldRenderAt(
        mode: RenderWhitespace,
        column: Int,
        trailingStartCol: Int,
        lineStartOffset: Int,
        selStart: Int,
        selEnd: Int,
    ): Boolean = when (mode) {
        RenderWhitespace.None -> false
        RenderWhitespace.All -> true
        RenderWhitespace.Trailing -> column >= trailingStartCol
        RenderWhitespace.Selection -> {
            if (selStart >= selEnd) false
            else {
                val off = lineStartOffset + column
                off in selStart until selEnd
            }
        }
    }
}
