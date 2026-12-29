package com.itsvks.haumea.editor.merge

internal fun unpackMergeResult(flat: IntArray): MergeResult {
    if (flat.isEmpty()) return MergeResult.Empty

    val count = flat[0].coerceAtLeast(0)
    if (flat.size < 1 + count * 7) return MergeResult.Empty

    val hunks = ArrayList<MergeHunk>(count)
    val conflicts = ArrayList<MergeHunk>()
    var autoOurs = 0
    var autoTheirs = 0
    var autoBoth = 0

    for (index in 0 until count) {
        val base = 1 + index * 7
        val kind = when (flat[base]) {
            1 -> MergeHunkKind.OursOnly
            2 -> MergeHunkKind.TheirsOnly
            3 -> MergeHunkKind.BothSame
            4 -> MergeHunkKind.Conflict
            else -> MergeHunkKind.Equal
        }
        val hunk = MergeHunk(
            kind = kind,
            baseStart = flat[base + 1],
            baseEnd = flat[base + 2],
            oursStart = flat[base + 3],
            oursEnd = flat[base + 4],
            theirsStart = flat[base + 5],
            theirsEnd = flat[base + 6],
        )
        hunks.add(hunk)

        when (kind) {
            MergeHunkKind.OursOnly -> autoOurs++
            MergeHunkKind.TheirsOnly -> autoTheirs++
            MergeHunkKind.BothSame -> autoBoth++
            MergeHunkKind.Conflict -> conflicts.add(hunk)
            MergeHunkKind.Equal -> Unit
        }
    }

    return MergeResult(
        hunks = hunks,
        conflicts = conflicts,
        autoMergedOurs = autoOurs,
        autoMergedTheirs = autoTheirs,
        autoMergedBoth = autoBoth,
    )
}

internal data class AssembledMerge(
    val text: String,
    val hunkStartLines: IntArray,
    val hunkEndLines: IntArray,
    val conflictStartLines: IntArray,
    val conflictEndLines: IntArray,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as AssembledMerge

        if (text != other.text) return false
        if (!hunkStartLines.contentEquals(other.hunkStartLines)) return false
        if (!hunkEndLines.contentEquals(other.hunkEndLines)) return false
        if (!conflictStartLines.contentEquals(other.conflictStartLines)) return false
        if (!conflictEndLines.contentEquals(other.conflictEndLines)) return false

        return true
    }

    override fun hashCode(): Int {
        var result = text.hashCode()
        result = 31 * result + hunkStartLines.contentHashCode()
        result = 31 * result + hunkEndLines.contentHashCode()
        result = 31 * result + conflictStartLines.contentHashCode()
        result = 31 * result + conflictEndLines.contentHashCode()
        return result
    }
}

internal fun assembleMergedText(
    baseLines: List<String>,
    oursLines: List<String>,
    theirsLines: List<String>,
    result: MergeResult,
    resolutions: Map<Int, ConflictResolution>,
    includeMarkers: Boolean = true,
    diff3Style: Boolean = true,
    oursLabel: String = "HEAD",
    theirsLabel: String = "incoming",
    baseLabel: String = "base",
): AssembledMerge {
    val outputLines = ArrayList<String>(maxOf(oursLines.size, theirsLines.size) + 16)
    val hunkStarts = IntArray(result.hunks.size)
    val hunkEnds = IntArray(result.hunks.size)
    val conflictStarts = IntArray(result.conflicts.size)
    val conflictEnds = IntArray(result.conflicts.size)
    var nextConflictIndex = 0

    fun appendSlice(source: List<String>, start: Int, end: Int) {
        val safeStart = start.coerceIn(0, source.size)
        val safeEnd = end.coerceIn(safeStart, source.size)
        for (lineIndex in safeStart until safeEnd) outputLines.add(source[lineIndex])
    }

    for ([index, hunk] in result.hunks.withIndex()) {
        hunkStarts[index] = outputLines.size

        when (hunk.kind) {
            MergeHunkKind.Equal,
            MergeHunkKind.OursOnly,
            MergeHunkKind.BothSame,
                -> appendSlice(oursLines, hunk.oursStart, hunk.oursEnd)

            MergeHunkKind.TheirsOnly -> appendSlice(theirsLines, hunk.theirsStart, hunk.theirsEnd)

            MergeHunkKind.Conflict -> {
                val conflictIndex = nextConflictIndex++
                conflictStarts[conflictIndex] = outputLines.size
                val resolution = resolutions[conflictIndex] ?: ConflictResolution.Unresolved

                when (resolution) {
                    ConflictResolution.AcceptOurs -> appendSlice(oursLines, hunk.oursStart, hunk.oursEnd)
                    ConflictResolution.AcceptTheirs -> appendSlice(theirsLines, hunk.theirsStart, hunk.theirsEnd)
                    ConflictResolution.AcceptBothOursFirst -> {
                        appendSlice(oursLines, hunk.oursStart, hunk.oursEnd)
                        appendSlice(theirsLines, hunk.theirsStart, hunk.theirsEnd)
                    }

                    ConflictResolution.AcceptBothTheirsFirst -> {
                        appendSlice(theirsLines, hunk.theirsStart, hunk.theirsEnd)
                        appendSlice(oursLines, hunk.oursStart, hunk.oursEnd)
                    }

                    ConflictResolution.AcceptBase -> appendSlice(baseLines, hunk.baseStart, hunk.baseEnd)
                    ConflictResolution.Custom,
                    ConflictResolution.Unresolved,
                        -> {
                        if (includeMarkers) {
                            outputLines.add("<<<<<<< $oursLabel")
                            appendSlice(oursLines, hunk.oursStart, hunk.oursEnd)
                            if (diff3Style) {
                                outputLines.add("||||||| $baseLabel")
                                appendSlice(baseLines, hunk.baseStart, hunk.baseEnd)
                            }
                            outputLines.add("=======")
                            appendSlice(theirsLines, hunk.theirsStart, hunk.theirsEnd)
                            outputLines.add(">>>>>>> $theirsLabel")
                        } else {
                            appendSlice(oursLines, hunk.oursStart, hunk.oursEnd)
                        }
                    }
                }
                conflictEnds[conflictIndex] = outputLines.size
            }
        }
        hunkEnds[index] = outputLines.size
    }

    val text = if (outputLines.isEmpty()) "" else outputLines.joinToString("\n", postfix = "\n")
    return AssembledMerge(
        text = text,
        hunkStartLines = hunkStarts,
        hunkEndLines = hunkEnds,
        conflictStartLines = conflictStarts,
        conflictEndLines = conflictEnds,
    )
}
