package com.itsvks.haumea.text.snippet

internal data class ParsedSnippet(
    val text: String,
    val stops: List<ParsedSnippetStop>,
) {

    /**
     * Unique tab-stop indices ordered `1, 2, ..., 0`
     */
    fun orderedIndices(): IntArray {
        if (stops.isEmpty()) return IntArray(0)

        val nonZero = stops.map { it.index }.filter { it > 0 }.distinct().sorted()
        val hasZero = stops.any { it.index == 0 }

        val result = IntArray(nonZero.size + if (hasZero) 1 else 0)
        for (i in nonZero.indices) {
            result[i] = nonZero[i]
        }

        if (hasZero) {
            result[result.lastIndex] = 0
        }

        return result
    }
}
