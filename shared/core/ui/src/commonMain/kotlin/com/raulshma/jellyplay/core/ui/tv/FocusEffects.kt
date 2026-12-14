package com.raulshma.jellyplay.core.ui.tv

import androidx.compose.foundation.basicMarquee
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed

/**
 * Marquee delay helper — waits [delayMillis] after focus lands before enabling
 * `Modifier.basicMarquee()`. Quick D-pad scrolling doesn't trigger a mess of marquee animations;
 * lingering on an item does.
 *
 * Typical usage on a card title:
 * ```
 * Text(title, modifier = Modifier.enableMarqueeOnFocus(focused = tvFocusState.isFocused))
 * ```
 *
 * Implementation note: a `@Composable` modifier (not a `composed { }` extension) so the
 * `remember`/`LaunchedEffect` are hosted directly in the caller's composition without a
 * per-recomposition factory allocation. Hooks run unconditionally on every branch —
 * the marquee decision is plain values, never an early return before `remember`.
 *
 * Suppression (ADR-0025 decisions 13+17): the marquee is a decorative loop, so
 * under the reduced posture OR an INSTANT level it never enables (text stays
 * put/ellipsised, focus border intact). Gating must happen here — passing
 * `basicMarquee` a collapsing spec would not freeze its internal loop.
 */
@Composable
fun Modifier.enableMarqueeOnFocus(
    focused: Boolean,
    delayMillis: Long = 500L,
): Modifier {
    val suppressed = isMotionSuppressed()
    var marqueeEnabled by remember { mutableStateOf(false) }
    LaunchedEffect(focused, suppressed, delayMillis) {
        if (!focused || suppressed) {
            marqueeEnabled = false
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(delayMillis)
        marqueeEnabled = true
    }
    return if (marqueeEnabled && focused && !suppressed) {
        this.basicMarquee()
    } else {
        this
    }
}
