package com.raulshma.jellyplay.feature.book

import android.view.MotionEvent
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInteropFilter

internal actual fun Modifier.stylusPagingInput(
    invertTapZones: Boolean,
    onForward: () -> Unit,
    onBackward: () -> Unit,
): Modifier = pointerInteropFilter { event ->
    if (event.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) {
        false
    } else {
        when (event.actionMasked) {
            MotionEvent.ACTION_BUTTON_PRESS -> {
                val button = when (event.actionButton) {
                    MotionEvent.BUTTON_PRIMARY -> StylusButton.PRIMARY
                    MotionEvent.BUTTON_SECONDARY, MotionEvent.BUTTON_BACK -> StylusButton.SECONDARY
                    else -> null
                }
                val decision = button?.let { stylusButtonNavDecision(it, invertTapZones) }
                when (decision) {
                    ReaderNavDecision.FORWARD -> onForward()
                    ReaderNavDecision.BACKWARD -> onBackward()
                    else -> Unit
                }
                decision != null
            }
            // Devices like S Pen surface barrel clicks only via buttonState on
            // touch down — consume the down so no tap gesture also fires.
            MotionEvent.ACTION_DOWN -> {
                val barrelHeld = event.buttonState and (MotionEvent.BUTTON_SECONDARY or MotionEvent.BUTTON_BACK) != 0
                if (barrelHeld) {
                    when (stylusButtonNavDecision(StylusButton.SECONDARY, invertTapZones)) {
                        ReaderNavDecision.FORWARD -> onForward()
                        else -> onBackward()
                    }
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }
}
