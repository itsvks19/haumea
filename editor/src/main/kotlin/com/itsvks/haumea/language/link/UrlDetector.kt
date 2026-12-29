package com.itsvks.haumea.language.link

import com.itsvks.haumea.text.TextRange

internal object UrlDetector {
    private val URL_REGEX = Regex(
        """\b(?:https?|ftp)://[^\s<>"'`(){}\[\]]+|\bmailto:[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""",
        RegexOption.IGNORE_CASE,
    )
    private const val TRAILING_PUNCT = ".,;:!?)"

    fun detect(line: Int, text: String): List<DocumentLink> {
        if (!text.contains("://") && !text.contains("mailto:", ignoreCase = true)) {
            return emptyList()
        }

        val out = ArrayList<DocumentLink>(2)

        for (m in URL_REGEX.findAll(text)) {
            val raw = m.value
            var end = raw.length

            while (end > 0 && raw[end - 1] in TRAILING_PUNCT) {
                end--
            }

            if (end <= 0) continue

            val url = raw.substring(0, end)
            out.add(
                DocumentLink(
                    range = TextRange(line, m.range.first, line, m.range.first + end),
                    target = url,
                    tooltip = url,
                ),
            )
        }
        return out
    }
}
