package com.itsvks.haumea.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.View

internal fun View.requestHighRefreshRate() {
    if (Build.VERSION.SDK_INT >= 35) {
        requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
        return
    }

    val window = context.findActivity()?.window ?: return
    val display = display ?: return
    val current = display.mode
    val best = display.supportedModes
        .filter { it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight }
        .maxByOrNull { it.refreshRate } ?: return

    if (window.attributes.preferredDisplayModeId != best.modeId) {
        window.attributes = window.attributes.also {
            it.preferredDisplayModeId = best.modeId
        }
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
