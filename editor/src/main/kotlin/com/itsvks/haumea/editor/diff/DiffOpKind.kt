package com.itsvks.haumea.editor.diff

/**
 * Kind of change represented by a [DiffRange].
 */
enum class DiffOpKind {
    Equal,
    Delete,
    Insert,
    Replace,
}
