package com.itsvks.haumea.text

import kotlinx.serialization.Serializable


/**
 * Line terminator style detected or enforced by the editor.
 */
@Serializable
enum class LineEnding(val separator: String) {
    LF("\n"),
    CRLF("\r\n"),
}

internal fun detectLineEnding(text: String): LineEnding {
    var crlf = 0
    var lf = 0

    var i = 0
    val n = text.length
    while (i < n) {
        val ch = text[i]
        if (ch == '\r' && i + 1 < n && text[i + 1] == '\n') {
            crlf++
            i += 2
            continue
        } else if (ch == '\n') {
            lf++
        }
        i++
    }
    return if (crlf > lf) LineEnding.CRLF else LineEnding.LF
}

/**
 * Converts all line breaks (`\r\n`, `\n`, `\r`) in [text] to [separator].
 */
internal fun LineEnding.normalize(text: String): String {
    val n = text.length
    var hasChange = false
    var i = 0

    while (i < n) {
        val ch = text[i]
        if (ch == '\r') {
            val isCrlf = i + 1 < n && text[i + 1] == '\n'
            if (!(this == LineEnding.CRLF && isCrlf)) {
                hasChange = true
                break
            }
            i += 2
            continue
        } else if (ch == '\n' && this == LineEnding.CRLF) {
            hasChange = true
            break
        }
        i++
    }

    if (!hasChange) return text

    val sb = StringBuilder(if (this == LineEnding.CRLF) n + (n / 16).coerceAtLeast(16) else n)
    i = 0
    while (i < n) {
        when (val ch = text[i]) {
            '\r' if i + 1 < n && text[i + 1] == '\n' -> {
                sb.append(separator)
                i += 2
            }

            '\r', '\n' -> {
                sb.append(separator)
                i++
            }

            else -> {
                sb.append(ch)
                i++
            }
        }
    }
    return sb.toString()
}

/**
 * Converts an LF smart-enter `(insertText, cursorDelta)` pair to [ending][LineEnding].
 */
internal fun LineEnding.applyToEnter(insertText: String, cursorDelta: Int): Pair<String, Int> {
    if (this == LineEnding.LF || '\n' !in insertText) return insertText to cursorDelta

    val prefix = insertText.substring(0, cursorDelta.coerceIn(0, insertText.length))
    val suffix = insertText.substring(cursorDelta.coerceIn(0, insertText.length))

    val newPrefix = prefix.replace("\n", "\r\n")
    val newSuffix = suffix.replace("\n", "\r\n")

    return (newPrefix + newSuffix) to newPrefix.length
}

