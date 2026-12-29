package com.itsvks.haumea.editor.diff

import kotlin.math.max

internal class VisualRow(
    var kind: DiffRowKind = DiffRowKind.Equal,
    var oldLine: Int = -1,
    var newLine: Int = -1,
    var oldKind: DiffRowKind = kind,
    var newKind: DiffRowKind = kind,
    var isHunkHeader: Boolean = false,
    var hunkIndex: Int = -1,
    var collapsedRangeIndex: Int = -1,
    var collapsedCount: Int = 0,
)

private enum class DiffRunType {
    Equal,
    Collapsed,
    HunkHeader,
    Delete,
    Insert,
    ReplacePair,
}

private class DiffRowRun(
    val type: DiffRunType,
    val rowCount: Int,
    val oldStart: Int = -1,
    val oldCount: Int = 0,
    val newStart: Int = -1,
    val newCount: Int = 0,
    val hunkIndex: Int = -1,
    val collapsedRangeIndex: Int = -1,
    val collapsedCount: Int = 0,
)

internal class RowIndex private constructor(
    private val runs: Array<DiffRowRun>,
    private val runStarts: IntArray,
    private val isSplit: Boolean,
    val size: Int,
    val hunkHeaderRows: IntArray,
) {
    val lastIndex: Int get() = size - 1
    fun isEmpty(): Boolean = size == 0
    fun isNotEmpty(): Boolean = size > 0

    fun hunkHeaderRow(hunkIndex: Int): Int =
        if (hunkIndex in hunkHeaderRows.indices) hunkHeaderRows[hunkIndex] else -1

    fun readInto(index: Int, out: VisualRow): Boolean {
        if (index !in 0..<size || runs.isEmpty()) return false

        val runIndex = findRunIndex(index)
        val run = runs[runIndex]
        val offset = index - runStarts[runIndex]

        when (run.type) {
            DiffRunType.Equal -> {
                out.kind = DiffRowKind.Equal
                out.oldLine = run.oldStart + offset
                out.newLine = run.newStart + offset
                out.oldKind = DiffRowKind.Equal
                out.newKind = DiffRowKind.Equal
                out.isHunkHeader = false
                out.hunkIndex = -1
                out.collapsedRangeIndex = -1
                out.collapsedCount = 0
            }

            DiffRunType.Collapsed -> {
                out.kind = DiffRowKind.Collapsed
                out.oldLine = run.oldStart
                out.newLine = run.newStart
                out.oldKind = DiffRowKind.Collapsed
                out.newKind = DiffRowKind.Collapsed
                out.isHunkHeader = false
                out.hunkIndex = -1
                out.collapsedRangeIndex = run.collapsedRangeIndex
                out.collapsedCount = run.collapsedCount
            }

            DiffRunType.HunkHeader -> {
                out.kind = DiffRowKind.Equal
                out.oldLine = -1
                out.newLine = -1
                out.oldKind = DiffRowKind.Equal
                out.newKind = DiffRowKind.Equal
                out.isHunkHeader = true
                out.hunkIndex = run.hunkIndex
                out.collapsedRangeIndex = -1
                out.collapsedCount = 0
            }

            DiffRunType.Delete -> {
                out.kind = DiffRowKind.Delete
                out.oldLine = run.oldStart + offset
                out.newLine = -1
                out.oldKind = DiffRowKind.Delete
                out.newKind = if (isSplit) DiffRowKind.Empty else DiffRowKind.Delete
                out.isHunkHeader = false
                out.hunkIndex = run.hunkIndex
                out.collapsedRangeIndex = -1
                out.collapsedCount = 0
            }

            DiffRunType.Insert -> {
                out.kind = DiffRowKind.Insert
                out.oldLine = -1
                out.newLine = run.newStart + offset
                out.oldKind = if (isSplit) DiffRowKind.Empty else DiffRowKind.Insert
                out.newKind = DiffRowKind.Insert
                out.isHunkHeader = false
                out.hunkIndex = run.hunkIndex
                out.collapsedRangeIndex = -1
                out.collapsedCount = 0
            }

            DiffRunType.ReplacePair -> {
                val hasOld = offset < run.oldCount
                val hasNew = offset < run.newCount
                out.kind =
                    if (hasOld && hasNew) DiffRowKind.Equal else if (hasOld) DiffRowKind.Delete else DiffRowKind.Insert
                out.oldLine = if (hasOld) run.oldStart + offset else -1
                out.newLine = if (hasNew) run.newStart + offset else -1
                out.oldKind = if (hasOld) DiffRowKind.Delete else DiffRowKind.Empty
                out.newKind = if (hasNew) DiffRowKind.Insert else DiffRowKind.Empty
                out.isHunkHeader = false
                out.hunkIndex = run.hunkIndex
                out.collapsedRangeIndex = -1
                out.collapsedCount = 0
            }
        }
        return true
    }

    fun indexOfLine(side: DiffSide, line: Int, requiredKind: DiffRowKind? = null): Int {
        if (line < 0) return -1

        for (index in runs.indices) {
            val run = runs[index]
            val startRow = runStarts[index]

            when (run.type) {
                DiffRunType.Equal -> {
                    if (requiredKind != null && requiredKind != DiffRowKind.Equal) continue
                    val base = if (side == DiffSide.Original) run.oldStart else run.newStart

                    if (line in base until (base + run.rowCount)) {
                        return startRow + (line - base)
                    }
                }

                DiffRunType.Delete -> {
                    if (side != DiffSide.Original) continue
                    if (requiredKind != null && requiredKind != DiffRowKind.Delete) continue

                    if (line in run.oldStart until (run.oldStart + run.rowCount)) {
                        return startRow + (line - run.oldStart)
                    }
                }

                DiffRunType.Insert -> {
                    if (side != DiffSide.Modified) continue
                    if (requiredKind != null && requiredKind != DiffRowKind.Insert) continue

                    if (line in run.newStart until (run.newStart + run.rowCount)) {
                        return startRow + (line - run.newStart)
                    }
                }

                DiffRunType.ReplacePair -> {
                    if (side == DiffSide.Original) {
                        if (line in run.oldStart until (run.oldStart + run.oldCount)) {
                            val offset = line - run.oldStart

                            if (requiredKind == null || (if (offset < run.newCount) DiffRowKind.Equal else DiffRowKind.Delete) == requiredKind) {
                                return startRow + offset
                            }
                        }
                    } else {
                        if (line in run.newStart until (run.newStart + run.newCount)) {
                            val offset = line - run.newStart

                            if (requiredKind == null || (if (offset < run.oldCount) DiffRowKind.Equal else DiffRowKind.Insert) == requiredKind) {
                                return startRow + offset
                            }
                        }
                    }
                }

                DiffRunType.Collapsed, DiffRunType.HunkHeader -> Unit
            }
        }
        return -1
    }

    fun firstHunkIndexInRange(rangeStart: Int, rangeEnd: Int): Int {
        val start = rangeStart.coerceAtLeast(0)
        val end = rangeEnd.coerceAtMost(size - 1)
        if (start > end || runs.isEmpty()) return -1

        var runIndex = findRunIndex(start)
        while (runIndex < runs.size && runStarts[runIndex] <= end) {
            val hunkIndex = runs[runIndex].hunkIndex
            if (hunkIndex >= 0) return hunkIndex
            runIndex++
        }
        return -1
    }

    private fun findRunIndex(rowIndex: Int): Int {
        var lo = 0
        var hi = runs.lastIndex

        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            val runStart = runStarts[mid]
            if (runStart <= rowIndex) {
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return hi.coerceAtLeast(0)
    }

    companion object {
        val EmptyUnified = RowIndex(emptyArray(), IntArray(0), isSplit = false, size = 0, hunkHeaderRows = IntArray(0))
        val EmptySplit = RowIndex(emptyArray(), IntArray(0), isSplit = true, size = 0, hunkHeaderRows = IntArray(0))

        internal class BuildResult(
            val unified: RowIndex,
            val split: RowIndex,
            val unifiedTicks: IntArray,
            val splitTicks: IntArray,
        )

        fun build(
            result: DiffResult,
            contextLines: Int,
            collapseUnchanged: Boolean,
            expandedRanges: Set<Int>,
        ): BuildResult {
            if (result.ops.isEmpty()) {
                return BuildResult(EmptyUnified, EmptySplit, IntArray(0), IntArray(0))
            }

            val context = contextLines.coerceAtLeast(0)
            val estimatedRuns = result.ops.size * 3 + 4
            val unifiedRuns = ArrayList<DiffRowRun>(estimatedRuns)
            val splitRuns = ArrayList<DiffRowRun>(estimatedRuns)
            val unifiedStarts = ArrayList<Int>(estimatedRuns)
            val splitStarts = ArrayList<Int>(estimatedRuns)
            val unifiedHunkHeaders = IntArray(result.hunks.size) { -1 }
            val splitHunkHeaders = IntArray(result.hunks.size) { -1 }
            val unifiedTickBuffer = ArrayList<Int>(result.hunks.size * 6)
            val splitTickBuffer = ArrayList<Int>(result.hunks.size * 3)
            var unifiedTotal = 0
            var splitTotal = 0
            var hunkIndex = 0

            fun addUnified(run: DiffRowRun) {
                if (run.rowCount <= 0) return
                unifiedRuns.add(run)
                unifiedStarts.add(unifiedTotal)
                unifiedTotal += run.rowCount
            }

            fun addSplit(run: DiffRowRun) {
                if (run.rowCount <= 0) return
                splitRuns.add(run)
                splitStarts.add(splitTotal)
                splitTotal += run.rowCount
            }

            for ([index, op] in result.ops.withIndex()) {
                when (op.kind) {
                    DiffOpKind.Equal -> {
                        val lineCount = op.oldCount
                        if (lineCount <= 0) continue

                        val canCollapse = collapseUnchanged && !result.isIdentical && index !in expandedRanges
                        val lead = if (index == 0) 0 else context
                        val trail = if (index == result.ops.lastIndex) 0 else context

                        if (canCollapse && lineCount > lead + trail + 1) {
                            if (lead > 0) {
                                val leadRun = DiffRowRun(
                                    type = DiffRunType.Equal,
                                    rowCount = lead,
                                    oldStart = op.oldStart,
                                    newStart = op.newStart
                                )
                                addUnified(leadRun)
                                addSplit(leadRun)
                            }
                            val collapsedRun = DiffRowRun(
                                type = DiffRunType.Collapsed,
                                rowCount = 1,
                                oldStart = op.oldStart + lead,
                                newStart = op.newStart + lead,
                                collapsedRangeIndex = index,
                                collapsedCount = lineCount - lead - trail,
                            )
                            addUnified(collapsedRun)
                            addSplit(collapsedRun)

                            if (trail > 0) {
                                val trailRun = DiffRowRun(
                                    type = DiffRunType.Equal,
                                    rowCount = trail,
                                    oldStart = op.oldStart + lineCount - trail,
                                    newStart = op.newStart + lineCount - trail,
                                )
                                addUnified(trailRun)
                                addSplit(trailRun)
                            }
                        } else {
                            val equalRun = DiffRowRun(
                                type = DiffRunType.Equal,
                                rowCount = lineCount,
                                oldStart = op.oldStart,
                                newStart = op.newStart
                            )
                            addUnified(equalRun)
                            addSplit(equalRun)
                        }
                    }

                    DiffOpKind.Delete -> {
                        val currentHunk = hunkIndex++
                        if (currentHunk in unifiedHunkHeaders.indices) unifiedHunkHeaders[currentHunk] = unifiedTotal
                        if (currentHunk in splitHunkHeaders.indices) splitHunkHeaders[currentHunk] = splitTotal

                        val headerRun = DiffRowRun(DiffRunType.HunkHeader, rowCount = 1, hunkIndex = currentHunk)
                        addUnified(headerRun)
                        addSplit(headerRun)

                        val count = op.oldCount
                        if (count > 0) {
                            unifiedTickBuffer.add(unifiedTotal)
                            unifiedTickBuffer.add(unifiedTotal + count)
                            unifiedTickBuffer.add(2)
                            splitTickBuffer.add(splitTotal)
                            splitTickBuffer.add(splitTotal + count)
                            splitTickBuffer.add(2)

                            val deleteRun = DiffRowRun(
                                type = DiffRunType.Delete,
                                rowCount = count,
                                oldStart = op.oldStart,
                                oldCount = count,
                                hunkIndex = currentHunk
                            )
                            addUnified(deleteRun)
                            addSplit(deleteRun)
                        }
                    }

                    DiffOpKind.Insert -> {
                        val currentHunk = hunkIndex++
                        if (currentHunk in unifiedHunkHeaders.indices) unifiedHunkHeaders[currentHunk] = unifiedTotal
                        if (currentHunk in splitHunkHeaders.indices) splitHunkHeaders[currentHunk] = splitTotal

                        val headerRun = DiffRowRun(DiffRunType.HunkHeader, rowCount = 1, hunkIndex = currentHunk)
                        addUnified(headerRun)
                        addSplit(headerRun)

                        val count = op.newCount
                        if (count > 0) {
                            unifiedTickBuffer.add(unifiedTotal)
                            unifiedTickBuffer.add(unifiedTotal + count)
                            unifiedTickBuffer.add(1)
                            splitTickBuffer.add(splitTotal)
                            splitTickBuffer.add(splitTotal + count)
                            splitTickBuffer.add(1)

                            val insertRun = DiffRowRun(
                                type = DiffRunType.Insert,
                                rowCount = count,
                                newStart = op.newStart,
                                newCount = count,
                                hunkIndex = currentHunk
                            )
                            addUnified(insertRun)
                            addSplit(insertRun)
                        }
                    }

                    DiffOpKind.Replace -> {
                        val currentHunk = hunkIndex++
                        if (currentHunk in unifiedHunkHeaders.indices) unifiedHunkHeaders[currentHunk] = unifiedTotal
                        if (currentHunk in splitHunkHeaders.indices) splitHunkHeaders[currentHunk] = splitTotal

                        val headerRun = DiffRowRun(DiffRunType.HunkHeader, rowCount = 1, hunkIndex = currentHunk)
                        addUnified(headerRun)
                        addSplit(headerRun)

                        if (op.oldCount > 0) {
                            unifiedTickBuffer.add(unifiedTotal)
                            unifiedTickBuffer.add(unifiedTotal + op.oldCount)
                            unifiedTickBuffer.add(2)
                            addUnified(
                                DiffRowRun(
                                    type = DiffRunType.Delete,
                                    rowCount = op.oldCount,
                                    oldStart = op.oldStart,
                                    oldCount = op.oldCount,
                                    hunkIndex = currentHunk
                                )
                            )
                        }
                        if (op.newCount > 0) {
                            unifiedTickBuffer.add(unifiedTotal)
                            unifiedTickBuffer.add(unifiedTotal + op.newCount)
                            unifiedTickBuffer.add(1)

                            addUnified(
                                DiffRowRun(
                                    type = DiffRunType.Insert,
                                    rowCount = op.newCount,
                                    newStart = op.newStart,
                                    newCount = op.newCount,
                                    hunkIndex = currentHunk
                                )
                            )
                        }
                        val pairCount = max(op.oldCount, op.newCount)
                        if (pairCount > 0) {
                            splitTickBuffer.add(splitTotal)
                            splitTickBuffer.add(splitTotal + pairCount)
                            splitTickBuffer.add(if (op.newCount >= op.oldCount) 1 else 2)

                            addSplit(
                                DiffRowRun(
                                    type = DiffRunType.ReplacePair,
                                    rowCount = pairCount,
                                    oldStart = op.oldStart,
                                    oldCount = op.oldCount,
                                    newStart = op.newStart,
                                    newCount = op.newCount,
                                    hunkIndex = currentHunk,
                                ),
                            )
                        }
                    }
                }
            }

            return BuildResult(
                unified = RowIndex(
                    runs = unifiedRuns.toTypedArray(),
                    runStarts = unifiedStarts.toIntArray(),
                    isSplit = false,
                    size = unifiedTotal,
                    hunkHeaderRows = unifiedHunkHeaders
                ),
                split = RowIndex(
                    runs = splitRuns.toTypedArray(),
                    runStarts = splitStarts.toIntArray(),
                    isSplit = true,
                    size = splitTotal,
                    hunkHeaderRows = splitHunkHeaders
                ),
                unifiedTicks = unifiedTickBuffer.toIntArray(),
                splitTicks = splitTickBuffer.toIntArray(),
            )
        }
    }
}
