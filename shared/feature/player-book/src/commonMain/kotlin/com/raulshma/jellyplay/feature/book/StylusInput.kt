package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.Modifier

internal enum class StylusButton { PRIMARY, SECONDARY }

/**
 * Stylus button mapping (ADR-0027 D14): primary click pages forward in reading
 * order, barrel (secondary) click steps back — like volume keys, both are
 * direction-relative turns, and [invertTapZones] swaps them when enabled.
 * Pure — pinned in ReaderInputTest.
 */
internal fun stylusButtonNavDecision(
    button: StylusButton,
    invertTapZones: Boolean = false,
): ReaderNavDecision {
    val base = when (button) {
        StylusButton.PRIMARY -> ReaderNavDecision.FORWARD
        StylusButton.SECONDARY -> ReaderNavDecision.BACKWARD
    }
    if (!invertTapZones) return base
    return when (base) {
        ReaderNavDecision.FORWARD -> ReaderNavDecision.BACKWARD
        ReaderNavDecision.BACKWARD -> ReaderNavDecision.FORWARD
        else -> base
    }
}

internal expect fun Modifier.stylusPagingInput(
    invertTapZones: Boolean,
    onForward: () -> Unit,
    onBackward: () -> Unit,
): Modifier
