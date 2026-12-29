package com.itsvks.haumea.language.completion

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight

/**
 * Filters and ranks [items] against [prefix]:
 * 0 = case-insensitive prefix match, 1 = substring match, 2 = fuzzy subsequence match.
 * Preserves original order within each rank tier.
 */
internal fun filterCompletionsByPrefix(
    items: List<CompletionItem>,
    prefix: String,
): List<CompletionItem> {
    if (prefix.isEmpty() || items.isEmpty()) return items

    val q = prefix.lowercase()
    val prefixMatches = ArrayList<CompletionItem>()
    val substrMatches = ArrayList<CompletionItem>()
    val fuzzyMatches = ArrayList<CompletionItem>()

    for (item in items) {
        val label = item.label.lowercase()
        when {
            label.startsWith(q) -> prefixMatches.add(item)
            label.contains(q) -> substrMatches.add(item)
            isSubsequence(q, label) -> fuzzyMatches.add(item)
        }
    }

    if (prefixMatches.isEmpty() && substrMatches.isEmpty() && fuzzyMatches.isEmpty()) {
        return emptyList()
    }

    return ArrayList<CompletionItem>(prefixMatches.size + substrMatches.size + fuzzyMatches.size).apply {
        addAll(prefixMatches)
        addAll(substrMatches)
        addAll(fuzzyMatches)
    }
}

private fun isSubsequence(needle: String, haystack: String): Boolean {
    var ni = 0
    for (hi in haystack.indices) {
        if (haystack[hi] == needle[ni]) {
            ni++
            if (ni == needle.length) return true
        }
    }
    return ni == needle.length
}

internal fun buildHighlightedCompletionLabel(
    label: String,
    prefix: String,
    highlightColor: Color,
): AnnotatedString {
    if (prefix.isEmpty()) return AnnotatedString(label)

    val q = prefix.lowercase()
    val low = label.lowercase()

    val builder = AnnotatedString.Builder(label)
    val style = SpanStyle(color = highlightColor, fontWeight = FontWeight.SemiBold)

    val subIdx = low.indexOf(q)
    if (subIdx >= 0) {
        builder.addStyle(style, subIdx, (subIdx + q.length).coerceAtMost(label.length))
        return builder.toAnnotatedString()
    }

    var qi = 0
    for ([li, element] in low.withIndex()) {
        if (qi < q.length && element == q[qi]) {
            builder.addStyle(style, li, li + 1)
            qi++
        }
    }

    return builder.toAnnotatedString()
}
