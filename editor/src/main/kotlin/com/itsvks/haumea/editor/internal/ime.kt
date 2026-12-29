package com.itsvks.haumea.editor.internal

import com.itsvks.haumea.editor.EditorState
import com.itsvks.haumea.text.Cursor
import kotlin.math.max
import kotlin.math.min

internal fun EditorState.imeCommitImpl(text: String, newCursorPos: Int, composing: Boolean) {
    if (!composing && composingStart < 0 && text.length == 1 && newCursorPos == 1) {
        typeText(text)
        return
    }

    if (extraCursors.isNotEmpty()) {
        val p = Cursor(anchor, cursor)
        val edits = ArrayList<CursorEdit>(extraCursors.size + 1)
        val caretOff = if (newCursorPos > 0) text.length + newCursorPos - 1 else newCursorPos
        edits.add(CursorEdit(p.start, p.end, text, caretOff, isPrimary = true))

        for (c in extraCursors) {
            edits.add(CursorEdit(c.start, c.end, text, caretOff, isPrimary = false))
        }

        applyBatchedCursorEdits(edits)
        return
    }

    val a = if (composingStart >= 0) composingStart else selStart
    val b = if (composingStart >= 0) composingEnd else selEnd
    replace(a, b, text, sync = false)

    val end = a + text.length
    val shift = if (isLinkedEditingActive) cursor - end else 0
    val c = (if (newCursorPos > 0) end + newCursorPos - 1 else a + newCursorPos) + shift
    cursor = c.coerceIn(0, length)
    anchor = cursor

    if (composing && text.isNotEmpty()) {
        composingStart = a + shift
        composingEnd = end + shift
    }
    imeSync?.invoke()
}

internal fun EditorState.imeDeleteSurroundingImpl(before: Int, after: Int) {
    if (extraCursors.isNotEmpty()) {
        val edits = ArrayList<CursorEdit>(extraCursors.size + 1)

        fun buildDel(c: Cursor, isPrimary: Boolean): CursorEdit? {
            val ds = max(0, c.start - before.coerceAtLeast(0))
            val de = min(length, c.end + after.coerceAtLeast(0))
            return if (ds < de) CursorEdit(ds, de, "", 0, isPrimary) else null
        }

        buildDel(Cursor(anchor, cursor), true)?.let(edits::add)

        for (c in extraCursors) {
            buildDel(c, false)?.let(edits::add)
        }

        applyBatchedCursorEdits(edits)
        return
    }

    val s = selStart
    val e = selEnd

    if (after > 0) replace(e, min(length, e + after), "", cursorAfter = s, sync = false)
    if (before > 0) replace(max(0, s - before), s, "", sync = false)

    imeSync?.invoke()
}
