package com.itsvks.haumea.text.snippet

internal fun parseSnippet(template: String, baseIndent: String = ""): ParsedSnippet {
    val out = StringBuilder(template.length)
    val stops = ArrayList<ParsedSnippetStop>()
    var i = 0

    fun appendChar(ch: Char) {
        out.append(ch)
        if (ch == '\n' && baseIndent.isNotEmpty()) {
            out.append(baseIndent)
        }
    }

    fun parsePlaceholder(pos: Int): Int {
        // template[pos] == '$'
        if (pos + 1 >= template.length) {
            appendChar('$')
            return pos + 1
        }

        val next = template[pos + 1]
        if (next.isDigit()) {
            var j = pos + 1
            while (j < template.length && template[j].isDigit()) j++
            val idx = template.substring(pos + 1, j).toIntOrNull() ?: 0
            val off = out.length
            stops.add(ParsedSnippetStop(idx, off, off))
            return j
        }

        if (next == '{') {
            var j = pos + 2
            val numStart = j
            while (j < template.length && template[j].isDigit()) j++
            if (j > numStart && j < template.length) {
                val idx = template.substring(numStart, j).toIntOrNull() ?: 0
                if (template[j] == '}') {
                    val off = out.length
                    stops.add(ParsedSnippetStop(idx, off, off))
                    return j + 1
                }
                if (template[j] == ':') {
                    j++ // skip ':'
                    val startOff = out.length
                    var depth = 1
                    while (j < template.length && depth > 0) {
                        val c = template[j]
                        if (c == '\\' && j + 1 < template.length) {
                            val esc = template[j + 1]
                            if (esc == '}' || esc == '$' || esc == '\\') {
                                appendChar(esc)
                                j += 2
                                continue
                            }
                        }
                        when (c) {
                            '{' -> {
                                depth++
                                appendChar(c)
                                j++
                            }

                            '}' -> {
                                depth--
                                if (depth > 0) appendChar(c)
                                j++
                            }

                            '$' -> j = parsePlaceholder(j)
                            else -> {
                                appendChar(c)
                                j++
                            }
                        }
                    }
                    val endOff = out.length
                    stops.add(ParsedSnippetStop(idx, startOff, endOff))
                    return j
                }
            }
        }
        appendChar('$')
        return pos + 1
    }

    while (i < template.length) {
        val c = template[i]
        if (c == '\\' && i + 1 < template.length) {
            val esc = template[i + 1]
            if (esc == '$' || esc == '\\' || esc == '}') {
                appendChar(esc)
                i += 2
                continue
            }
        }
        if (c == '$') {
            i = parsePlaceholder(i)
        } else {
            appendChar(c)
            i++
        }
    }

    if (stops.isNotEmpty() && stops.none { it.index == 0 }) {
        stops.add(ParsedSnippetStop(0, out.length, out.length))
    }
    return ParsedSnippet(out.toString(), stops)
}
