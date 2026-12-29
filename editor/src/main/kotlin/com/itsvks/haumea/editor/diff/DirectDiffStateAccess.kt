package com.itsvks.haumea.editor.diff

/**
 * Marks direct access to an editor managed by [DiffState].
 *
 * Modifying the underlying editor directly can desynchronize diff results, undo history, and
 * highlights. Prefer the APIs on [DiffState] whenever possible.
 */
@RequiresOptIn(
    message = "Direct access to a DiffState-managed EditorState. Mutating it directly can desynchronize diff results, undo history, and highlights.",
    level = RequiresOptIn.Level.WARNING,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
annotation class DirectDiffStateAccess
