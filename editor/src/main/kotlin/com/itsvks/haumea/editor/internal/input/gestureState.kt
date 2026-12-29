package com.itsvks.haumea.editor.internal.input

import androidx.compose.ui.geometry.Offset

internal class WindowOrigin {
    var position = Offset.Zero
}

internal class PinchState {
    var anchorRow = 0f
    var anchorColumn = 0f
    var pivotX = 0f
    var pivotY = 0f
}

internal class DiffPendingZoomAnchor {
    var active = false
    var row = 0f
    var column = 0f
    var pivotX = 0f
    var pivotY = 0f
    var rightPane = false
}

internal class PendingZoomAnchor {
    var active = false
    var row = 0f
    var column = 0f
    var pivotX = 0f
    var pivotY = 0f
}

internal class GestureFlags {
    var longPressHandled = false
    var draggingHandle = false
    var draggingScrollbar = false
    var pinching = false
    var ctrlHeld = false
    var altHeld = false
}
