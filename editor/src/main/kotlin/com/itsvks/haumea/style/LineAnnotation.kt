package com.itsvks.haumea.style

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Trailing inline annotation rendered after the end of a line (e.g. git blame,
 * coverage timing, or inline status notes).
 *
 * @property line 0-based line index the annotation is attached to.
 * @property text Annotation text displayed after the line content.
 * @property color Optional text color override. Uses the editor's default when `null`.
 * @property data Optional caller-defined payload associated with this annotation.
 */
@Immutable
data class LineAnnotation(
    val line: Int,
    val text: String,
    val color: Color? = null,
    val data: Any? = null,
)
