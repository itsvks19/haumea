package com.itsvks.haumea.editor.merge

/**
 * Classification of a section in a 3-way merge.
 */
enum class MergeHunkKind {
    Equal,
    OursOnly,
    TheirsOnly,
    BothSame,
    Conflict,
}
