package com.itsvks.haumea.editor.merge

/**
 * Marks direct access to an editor managed by [MergeState].
 *
 * Modifying the underlying editor directly can desynchronize merge results, conflict resolutions,
 * and highlights. Prefer the APIs on [MergeState] whenever possible.
 */
@RequiresOptIn(
    message = "Direct access to a MergeState-managed EditorState. Mutating it directly can desynchronize merge results, conflict resolutions, and highlights.",
    level = RequiresOptIn.Level.WARNING,
)
@Retention(AnnotationRetention.BINARY)
@Target(AnnotationTarget.PROPERTY, AnnotationTarget.FUNCTION, AnnotationTarget.CLASS)
annotation class DirectMergeStateAccess
