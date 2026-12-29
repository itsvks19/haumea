package com.itsvks.haumea.editor.internal.overlay

import android.os.Build
import android.view.View
import android.widget.Magnifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp

@Composable
internal fun rememberMagnifier(
    view: View,
    density: Density,
    showMagnifier: Boolean,
): Magnifier? {
    val magnifier = remember(view, density, showMagnifier) {
        if (!showMagnifier) {
            null
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            with(density) {
                Magnifier.Builder(view)
                    .setSize(108.dp.roundToPx(), 48.dp.roundToPx())
                    .setInitialZoom(1.25f)
                    .setCornerRadius(12.dp.toPx())
                    .setElevation(4.dp.toPx())
                    .setDefaultSourceToMagnifierOffset(0, -68.dp.roundToPx())
                    .setClippingEnabled(true)
                    .build()
            }
        } else {
            @Suppress("DEPRECATION")
            Magnifier(view)
        }
    }
    DisposableEffect(magnifier) {
        onDispose { magnifier?.dismiss() }
    }
    return magnifier
}
