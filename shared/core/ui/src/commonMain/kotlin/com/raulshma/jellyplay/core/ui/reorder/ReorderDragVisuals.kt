package com.raulshma.jellyplay.core.ui.reorder

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.animation.pressScaleTarget
import com.raulshma.jellyplay.core.ui.feedback.rememberConfirmHaptic
import com.raulshma.jellyplay.core.ui.feedback.rememberLongPressHaptic
import com.raulshma.jellyplay.core.ui.feedback.rememberSelectionTickHaptic

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.GripVertical

/** Alpha the non-dragged siblings dim to while a row is lifted. */
private const val REORDER_SIBLING_DIM_ALPHA: Float = 0.65f

/** Shadow reach of the lifted row (its shape casts it; see [reorderDragVisual]). */
private val REORDER_DRAG_ELEVATION = 6.dp

/**
 * The lifted-row treatment for drag-to-reorder (ADR-0025 decisions 7/9/12):
 * the dragged row follows the pointer 1:1 via [dragTranslationY] (read in
 * draw phase — pointer moves never recompose), rises a declared scale and
 * shadow while [ReorderableOrderedListState.dragLift] is up, draws above its
 * neighbours, and every sibling dims to [REORDER_SIBLING_DIM_ALPHA] behind
 * it so the active row reads instantly. All values come from the one holder
 * scalar pair (one animation per list, never per row); the lift scale
 * flattens under the suppression fold, while translation tracking never does
 * (direct manipulation, decisions 12/17).
 *
 * Apply BEFORE any `.clip(...)` in the chain so the shadow (drawn from
 * [shadowShape]'s outline) is not clipped by the row's own rounding; pass
 * null for shadowless transparent rows (the queue sheet), where scale +
 * sibling dim carry the lift alone.
 *
 * @param isActive this row is the holder's [ReorderableOrderedListState.draggingItem]
 *   (still true through the drop-settle, so the settle stays glued).
 * @param anyActive a drag is on screen at all (`draggingItem != null`).
 * @param dragTranslationY reads the holder's `dragTranslation.value`.
 * @param dragLift reads the holder's `dragLift.value`.
 */
@Composable
fun Modifier.reorderDragVisual(
    isActive: Boolean,
    anyActive: Boolean,
    dragTranslationY: () -> Float,
    dragLift: () -> Float,
    shadowShape: Shape? = null,
): Modifier {
    val suppressed = isMotionSuppressed()
    val liftScale = if (suppressed) 1f else AnimationTokens.ReorderDragLiftScale
    val elevationPx = with(LocalDensity.current) { REORDER_DRAG_ELEVATION.toPx() }
    return zIndex(if (isActive) 1f else 0f)
        .graphicsLayer {
            val lift = dragLift()
            if (lift > 0f) {
                val scale = 1f + (liftScale - 1f) * lift
                scaleX = scale
                scaleY = scale
                if (!isActive && anyActive) {
                    alpha = 1f - (1f - REORDER_SIBLING_DIM_ALPHA) * lift
                }
                if (shadowShape != null) {
                    shape = shadowShape
                    shadowElevation = elevationPx * lift
                }
            }
            translationY = if (isActive) dragTranslationY() else 0f
        }
}

/**
 * The one long-press drag handle for every reorderable list (settings rows,
 * audio queue, playlist entries): a 40dp touch target whose grip answers
 * the gesture at every beat — a primary-container wash + primary tint +
 * scale rise while dragging, a long-press haptic at pickup, a selection
 * tick on every threshold swap, and a confirm haptic when a moved row
 * drops. The callbacks ride `rememberUpdatedState` (the gesture is keyed
 * once, so a captured closure would address a stale row after a reorder —
 * the playlist's hand-rolled version of this guard, now generic).
 *
 * @param onDrag returns whether the order changed (the holder's
 *   `onDrag` verbatim) — the swap tick keys off it.
 */
@Composable
fun ReorderDragHandle(
    contentDescription: String,
    isDragging: Boolean,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Boolean,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDrag by rememberUpdatedState(onDrag)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)
    val pickupHaptic = rememberLongPressHaptic()
    val swapHaptic = rememberSelectionTickHaptic()
    val dropHaptic = rememberConfirmHaptic()
    val latestPickupHaptic by rememberUpdatedState(pickupHaptic)
    val latestSwapHaptic by rememberUpdatedState(swapHaptic)
    val latestDropHaptic by rememberUpdatedState(dropHaptic)

    val containerColor by animateColorAsState(
        targetValue = if (isDragging) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "reorderHandleContainer",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isDragging) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        },
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "reorderHandleTint",
    )
    val iconScale by animateFloatAsState(
        targetValue = pressScaleTarget(isDragging, AnimationTokens.ReorderDragHandleScale),
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "reorderHandleScale",
    )

    Box(
        modifier = modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(containerColor)
            .pointerInput(Unit) {
                var moved = false
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        moved = false
                        latestPickupHaptic()
                        latestOnDragStart()
                    },
                    onDragEnd = {
                        latestOnDragEnd()
                        if (moved) latestDropHaptic()
                    },
                    onDragCancel = {
                        latestOnDragEnd()
                    },
                ) { change, dragAmount ->
                    change.consume()
                    if (latestOnDrag(dragAmount.y)) {
                        moved = true
                        latestSwapHaptic()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Tabler.Outline.GripVertical,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                },
        )
    }
}
