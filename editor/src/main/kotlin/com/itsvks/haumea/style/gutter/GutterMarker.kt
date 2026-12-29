package com.itsvks.haumea.style.gutter

import androidx.compose.runtime.Immutable

@Immutable
data class GutterMarker(
    val line: Int,
    val icon: GutterIcon,
    val tag: String? = null,
    val tooltip: String? = null,
)
