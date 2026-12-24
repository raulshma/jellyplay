package com.raulshma.jellyplay.feature.book

import android.view.MotionEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInteropFilter

internal actual fun Modifier.stylusPagingInput(
    invertTapZones: Boolean,
    onForward: () -> Unit,
    onBackward: () -> Unit,
): Modifier = composed {
    val lastScrollEventTimeMs = remember { longArrayOf(-1L) }
    val currentOnForward by rememberUpdatedState(onForward)
    val currentOnBackward by rememberUpdatedState(onBackward)

    Modifier.pointerInteropFilter { event ->
        if (event.getToolType(0) != MotionEvent.TOOL_TYPE_STYLUS) {
            false
        } else {
            when (event.actionMasked) {
                MotionEvent.ACTION_SCROLL -> {
                    val decision = stylusScrollNavDecision(
                        axisVScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL),
                        axisHScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL),
                    )
                    if (decision == null) {
                        false
                    } else {
                        val nextConsumedMs = stylusScrollDebouncedEventTime(
                            eventTimeMs = event.eventTime,
                            lastConsumedEventTimeMs = lastScrollEventTimeMs[0],
                        )
                        if (nextConsumedMs != null) {
                            lastScrollEventTimeMs[0] = nextConsumedMs
                            when (decision) {
                                ReaderNavDecision.FORWARD -> currentOnForward()
                                ReaderNavDecision.BACKWARD -> currentOnBackward()
                                else -> Unit
                            }
                        }
                        // Stylus wheel events belong to the reader even when debounced, so
                        // ticks never fall through to underlying scroll/tap handlers.
                        true
                    }
                }
                MotionEvent.ACTION_BUTTON_PRESS -> {
                    val button = when (event.actionButton) {
                        MotionEvent.BUTTON_PRIMARY -> StylusButton.PRIMARY
                        MotionEvent.BUTTON_SECONDARY, MotionEvent.BUTTON_BACK -> StylusButton.SECONDARY
                        else -> null
                    }
                    val decision = button?.let { stylusButtonNavDecision(it, invertTapZones) }
                    when (decision) {
                        ReaderNavDecision.FORWARD -> currentOnForward()
                        ReaderNavDecision.BACKWARD -> currentOnBackward()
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
                            ReaderNavDecision.FORWARD -> currentOnForward()
                            else -> currentOnBackward()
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
}
