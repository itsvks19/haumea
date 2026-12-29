package com.itsvks.haumea.editor.merge

private const val OURS_MARKER = "<<<<<<<"
private const val BASE_MARKER = "|||||||"
private const val SEPARATOR_MARKER = "======="
private const val THEIRS_MARKER = ">>>>>>>"

private enum class ConflictSection {
    Outside,
    Ours,
    Base,
    Theirs,
}

private fun isConflictMarker(line: String, marker: String): Boolean =
    line == marker || (line.startsWith(marker) && line[marker.length].isWhitespace())

private fun extractMarkerLabel(line: String, marker: String): String? =
    line.removePrefix(marker).trim().takeIf { it.isNotEmpty() }

/**
 * Parses text containing Git conflict markers into separate base, ours, and theirs versions.
 *
 * Supports both standard 2-way markers and diff3 markers that include a common base section.
 * Uses the first non-empty label seen for each side, falling back to `"HEAD"`, `"base"`, and
 * `"incoming"`.
 *
 * Returns `null` if [conflictedText] has no complete conflict block.
 */
fun parseConflictMarkers(conflictedText: String): ParsedGitConflict? {
    val lines = conflictedText.split('\n').map { it.trimEnd('\r') }
    val baseLines = ArrayList<String>(lines.size)
    val oursLines = ArrayList<String>(lines.size)
    val theirsLines = ArrayList<String>(lines.size)

    var foundConflict = false
    var hasDiff3 = false
    var oursLabel: String? = null
    var baseLabel: String? = null
    var theirsLabel: String? = null
    var section = ConflictSection.Outside

    for (line in lines) {
        when {
            section == ConflictSection.Outside && isConflictMarker(line, OURS_MARKER) -> {
                foundConflict = true
                section = ConflictSection.Ours
                if (oursLabel == null) {
                    oursLabel = extractMarkerLabel(line, OURS_MARKER)
                }
            }

            section == ConflictSection.Ours && isConflictMarker(line, BASE_MARKER) -> {
                hasDiff3 = true
                section = ConflictSection.Base
                if (baseLabel == null) {
                    baseLabel = extractMarkerLabel(line, BASE_MARKER)
                }
            }

            (section == ConflictSection.Ours || section == ConflictSection.Base) && line.trimEnd() == SEPARATOR_MARKER -> {
                section = ConflictSection.Theirs
            }

            section == ConflictSection.Theirs && isConflictMarker(line, THEIRS_MARKER) -> {
                section = ConflictSection.Outside
                if (theirsLabel == null) {
                    theirsLabel = extractMarkerLabel(line, THEIRS_MARKER)
                }
            }

            else -> when (section) {
                ConflictSection.Outside -> {
                    baseLines.add(line)
                    oursLines.add(line)
                    theirsLines.add(line)
                }

                ConflictSection.Ours -> oursLines.add(line)
                ConflictSection.Base -> baseLines.add(line)
                ConflictSection.Theirs -> theirsLines.add(line)
            }
        }
    }

    if (!foundConflict || section != ConflictSection.Outside) return null

    return ParsedGitConflict(
        base = baseLines.joinToString("\n"),
        ours = oursLines.joinToString("\n"),
        theirs = theirsLines.joinToString("\n"),
        oursLabel = oursLabel ?: "HEAD",
        theirsLabel = theirsLabel ?: "incoming",
        baseLabel = baseLabel ?: "base",
        hasDiff3Base = hasDiff3,
    )
}

/**
 * Formats a single conflict section using standard Git conflict markers.
 *
 * When [diff3Style] is `true`, the common [baseText] section is included between the ours and
 * theirs blocks.
 */
internal fun formatConflictBlock(
    baseText: String,
    oursText: String,
    theirsText: String,
    oursLabel: String = "HEAD",
    theirsLabel: String = "incoming",
    baseLabel: String = "base",
    diff3Style: Boolean = true,
): String = buildString {
    append(OURS_MARKER).append(' ').append(oursLabel).append('\n')
    append(oursText)

    if (oursText.isNotEmpty() && !oursText.endsWith('\n')) append('\n')

    if (diff3Style) {
        append(BASE_MARKER).append(' ').append(baseLabel).append('\n')
        append(baseText)
        if (baseText.isNotEmpty() && !baseText.endsWith('\n')) append('\n')
    }

    append(SEPARATOR_MARKER).append('\n')
    append(theirsText)

    if (theirsText.isNotEmpty() && !theirsText.endsWith('\n')) append('\n')

    append(THEIRS_MARKER).append(' ').append(theirsLabel).append('\n')
}
