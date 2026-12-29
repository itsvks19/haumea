package com.itsvks.haumea.text

internal data class ResolvedEdit(
    val start: Int,
    val end: Int,
    val newText: String,
    val order: Int,
)

/**
 * Validates non-overlapping [edits] and sorts them in descending offset order for safe
 * sequential application. Insertions at the exact same offset preserve their reverse input
 * order so applying them sequentially produces the original order (`"a"` then `"b"` -> `"ab"`).
 *
 * @throws IllegalArgumentException when two edits overlap.
 */
internal fun resolveAndSortTextEdits(edits: List<ResolvedEdit>): List<ResolvedEdit> {
    if (edits.size <= 1) return edits

    val ascending = edits.sortedWith(compareBy({ it.start }, { it.end }, { it.order }))
    for (i in 1 until ascending.size) {
        (val prevStart = start, val prevEnd = end) = ascending[i - 1]
        (val currentStart = start, val currentEnd = end) = ascending[i]

        // two zero-length insertions at the same offset are valid, overlapping spans are not
        if (currentStart < prevEnd) {
            throw IllegalArgumentException("Overlapping text edits: [${prevStart}, ${prevEnd}) and [${currentStart}, ${currentEnd})")
        }
    }

    return ascending.asReversed()
}
