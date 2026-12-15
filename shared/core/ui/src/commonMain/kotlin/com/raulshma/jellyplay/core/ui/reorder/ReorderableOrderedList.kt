package com.raulshma.jellyplay.core.ui.reorder

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * One choreography owner for drag-to-reorder lists (settings Appearance →
 * Home Screen Layout, Appearance → Newsletter sections, Navigation
 * Customization Group, audio player queue sheet). [ReorderState] already owns
 * the threshold-swap arithmetic, but each call site still hand-copied the
 * ~40 lines AROUND it: a mirror `mutableStateListOf` seeded from the stored
 * order, a store-emission resync guarded by `!isDragging`, a write-on-diff
 * persist, and the drag callbacks that glue it all together — and the third
 * copy had already drifted (remember-keys reseeding the whole state instead
 * of the guarded resync). This holder owns the choreography once; the call
 * sites shrink to content (row slot + `onPersist = viewModel::setX`).
 *
 * Resync semantic (the majority pattern, pinned by
 * `ReorderableOrderedListTest`): a stored-order emission applies to the
 * mirror and the working order only while NO drag is in flight — an emission
 * that arrives mid-gesture never touches the mirror. What becomes of it
 * depends on how the gesture ends. One that moved something has a final
 * order of its own: that order wins, is persisted on drag end
 * (write-on-diff against the last seeded order) with the emission dropped,
 * and the persist's own fresh emission then resyncs the idle holder. One
 * that ends where it began has none, so it persists nothing and the holder
 * simply follows the store again: the emission it waved through is what the
 * mirror shows. The holder state survives recompositions (`remember`); the
 * first composition seeds synchronously so the list never renders empty.
 *
 * Compose-observable half: [items] is the mirror the rows render from;
 * [ReorderState] stays unchanged as the order/policy source of truth.
 *
 * Visual-drag half (the indication layer, owned here once so every list
 * feels identical): [draggingItem] is snapshot state naming the row being
 * dragged (set at pickup, cleared only once the drop-settle completes —
 * rows read it to know they are, or were just, the lifted row);
 * [dragOffsetY] mirrors [ReorderState.residualOffsetY] per move;
 * [dragTranslation] is the row's finger-tracked Y (1:1 while touching per
 * ADR-0025 decision 12 — direct manipulation is never suppressed), settling
 * to 0 on the scheme's spatial spec at drop; [dragLift] is the shared
 * pickup scalar (0→1 on grab, 1→0 on drop) driving row scale/shadow and
 * sibling dimming. The animations are bound by [rememberReorderableOrderedList]
 * via [bindDragAnimation] (one collector pair per list, never per row);
 * unbound (unit tests) the visual state simply never animates and
 * [onDragEnd] clears it synchronously. Rows consume the visuals through
 * `Modifier.reorderDragVisual` + `ReorderDragHandle` (ReorderDragVisuals.kt),
 * read in draw phase — a drag never recomposes the list per pointer move.
 */
class ReorderableOrderedListState<T : Any>(
    private val onPersist: (List<T>) -> Unit,
) {

    private val reorder = ReorderState<T>()

    /**
     * The last order the holder was seeded/resynced with — the persist diff
     * base (a successful persist advances it to the written order, so a lost
     * store echo can never trigger a duplicate write).
     */
    private var seededOrder: List<T> = emptyList()

    /** The mirror when the gesture began — what "ended where it started" is judged against. */
    private var gestureStartOrder: List<T> = emptyList()

    /** The latest emission waved through by the gesture in flight; null once the gesture is over. */
    private var wavedThroughEmission: List<T>? = null

    /** The observable mirror list the rows render from. */
    val items: SnapshotStateList<T> = mutableStateListOf()

    /** Whether a drag gesture is in flight (started, not yet ended). */
    val isDragging: Boolean get() = reorder.isDragging

    /**
     * The visually dragged row (snapshot state): set at pickup, held through
     * the drop-settle, cleared when the settle lands (immediately when
     * unbound, e.g. in unit tests). Rows compare their item against it to
     * render the lift; `null` means no drag is on screen at all.
     */
    var draggingItem: T? by mutableStateOf(null)
        private set

    /**
     * The raw residual offset target (px) — [ReorderState.residualOffsetY]
     * mirrored per move. [dragTranslation] chases it 1:1 while touching
     * (through the end-clamp) and settles it to zero on drop.
     */
    var dragOffsetY: Float by mutableFloatStateOf(0f)
        private set

    /** Finger-tracked visual Y of the dragged row (px); read in draw phase. */
    val dragTranslation: Animatable<Float, *> = Animatable(0f)

    /** Shared pickup scalar: 1 while a row is lifted, 0 otherwise. */
    val dragLift: Animatable<Float, *> = Animatable(0f)

    /** Bumped at every drop so the bound collectors start the settle. */
    private var dragSettleSignal: Int by mutableIntStateOf(0)

    private var dragAnimationJob: Job? = null
    private var settleJob: Job? = null
    private var dragAnimationBound = false

    /**
     * Binds the visual drag animations to [scope] (called once per list by
     * [rememberReorderableOrderedList]; re-binding cancels the previous
     * collectors). While touching, [dragTranslation] snaps to the clamped
     * residual on every move — 1:1 with the pointer, no lag, and never
     * suppressed (ADR-0025 decisions 12/17). On drop it settles to 0 on
     * [settleSpec] and [dragLift] returns to 0 on [liftSpec]; both specs come
     * from the motion scheme, so reduced-motion/INSTANT postures snap them
     * through the one fold. The settle runs in its own job so a fast re-grab
     * snaps instantly instead of queueing behind it.
     */
    internal fun bindDragAnimation(
        scope: CoroutineScope,
        settleSpec: FiniteAnimationSpec<Float>,
        liftSpec: FiniteAnimationSpec<Float>,
    ) {
        dragAnimationJob?.cancel()
        dragAnimationBound = true
        dragAnimationJob = scope.launch {
            coroutineScope {
                launch {
                    snapshotFlow { dragOffsetY to dragSettleSignal }.collect { (raw, _) ->
                        val item = draggingItem
                        if (reorder.isDragging) {
                            settleJob?.cancel()
                            val index = item?.let { reorder.order.indexOf(it) } ?: -1
                            val height = item?.let { reorder.heightOf(it) }?.toFloat() ?: 0f
                            dragTranslation.snapTo(
                                clampedReorderDragTranslation(
                                    rawOffsetY = raw,
                                    currentIndex = index,
                                    lastIndex = reorder.order.lastIndex,
                                    draggedHeightPx = height,
                                ),
                            )
                        } else if (item != null) {
                            settleJob?.cancel()
                            settleJob = launch {
                                dragTranslation.animateTo(0f, settleSpec)
                                if (draggingItem == item) draggingItem = null
                            }
                        }
                    }
                }
                launch {
                    snapshotFlow { draggingItem to dragSettleSignal }.collect { _ ->
                        dragLift.animateTo(if (reorder.isDragging) 1f else 0f, liftSpec)
                    }
                }
            }
        }
    }

    /** Clears (unbound) or settles (bound via the collectors) the visual drag. */
    private fun finishDragVisual() {
        if (dragAnimationBound) {
            dragSettleSignal++
        } else {
            draggingItem = null
            dragOffsetY = 0f
        }
    }

    /**
     * Applies a stored-order emission per the pinned semantic: the diff
     * base always advances to [order], but the mirror + working order are
     * updated only when no drag is in flight. Mid-gesture the emission is
     * kept for [onDragEnd], which shows it if the gesture ends up with no
     * final order of its own.
     */
    fun resync(order: List<T>) {
        seededOrder = order
        if (reorder.isDragging) {
            wavedThroughEmission = order
            return
        }
        items.clear()
        items.addAll(order)
        reorder.submitOrder(order)
    }

    /** Records a row's laid-out pixel height (from `onSizeChanged`). */
    fun recordHeight(item: T, heightPx: Int) {
        reorder.recordHeight(item, heightPx)
    }

    /** Starts a gesture on [item]. */
    fun onDragStart(item: T) {
        reorder.beginDrag(item)
        gestureStartOrder = items.toList()
        draggingItem = item
        dragOffsetY = 0f
    }

    /**
     * Feeds one drag delta for [item]; when the crossing arithmetic reports an
     * order change, the mirror resyncs from the working order. Returns whether
     * the order changed.
     */
    fun onDrag(item: T, deltaY: Float): Boolean {
        val changed = reorder.drag(item, deltaY)
        if (draggingItem == item) dragOffsetY = reorder.residualOffsetY
        if (changed) {
            items.clear()
            items.addAll(reorder.order)
        }
        return changed
    }

    /** Ends the gesture and persists — the only write point, and only on diff. */
    fun onDragEnd() {
        reorder.endDrag()
        val wavedThrough = wavedThroughEmission
        wavedThroughEmission = null
        if (wavedThrough != null && items.toList() == gestureStartOrder) {
            // The gesture ended where it began: no final order of its own, so
            // nothing to persist. The holder is idle again, which makes the
            // store's latest emission what the mirror shows — persisting here
            // instead would write the pre-emission order back over it.
            resync(wavedThrough)
            finishDragVisual()
            return
        }
        persist()
        finishDragVisual()
    }

    /** Write-on-diff: the dragged final order in one write, never per-swap. */
    fun persist() {
        val current = items.toList()
        if (current != seededOrder) {
            seededOrder = current
            onPersist(current)
        }
    }
}

/**
 * Remembers a [ReorderableOrderedListState] for [storedOrder], seeding it once
 * synchronously and resyncing on every later emission ([knownOrder] included
 * in the key, so the Navigation Customization Group's known-items merge —
 * `resolveOrder` — re-seeds when the available nav items change).
 */
@Composable
fun <T : Any> rememberReorderableOrderedList(
    storedOrder: List<T>,
    onPersist: (List<T>) -> Unit,
    knownOrder: List<T>? = null,
): ReorderableOrderedListState<T> {
    val state = remember { ReorderableOrderedListState<T>(onPersist) }

    // The visual-drag animations (finger-tracked translation + pickup lift):
    // ONE collector pair per list, bound here; specs resolve through the
    // motion scheme so suppression collapses them via the one fold.
    val dragScope = rememberCoroutineScope()
    val dragSettleSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val dragLiftSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    LaunchedEffect(state, dragSettleSpec, dragLiftSpec) {
        state.bindDragAnimation(dragScope, dragSettleSpec, dragLiftSpec)
    }

    // First composition: seed synchronously (the `remember { }` half of the
    // hand copies) so the list never renders a frame without its rows.
    remember(state, knownOrder) { state.resync(seedOrder(storedOrder, knownOrder)) }

    // Later store emissions: the guarded resync (majority LaunchedEffect copy).
    LaunchedEffect(storedOrder, knownOrder) {
        state.resync(seedOrder(storedOrder, knownOrder))
    }
    return state
}

/** Rubber-band resistance past the list ends (visual only, never the policy). */
private const val END_DRAG_RESISTANCE: Float = 0.35f

/**
 * Clamps a raw residual offset for VISUAL translation only (the order
 * policy stays untouched): mid-list the offset passes through 1:1; past
 * either end — where no swap can ever discharge it — it rubber-bands at
 * [END_DRAG_RESISTANCE] and caps at one row height, so the dragged row
 * strains toward the finger instead of following it off the list. Pure;
 * pinned by tests.
 */
internal fun clampedReorderDragTranslation(
    rawOffsetY: Float,
    currentIndex: Int,
    lastIndex: Int,
    draggedHeightPx: Float,
): Float {
    if (draggedHeightPx <= 0f || currentIndex < 0) return rawOffsetY
    return when {
        currentIndex >= lastIndex && rawOffsetY > 0f ->
            (rawOffsetY * END_DRAG_RESISTANCE).coerceAtMost(draggedHeightPx)
        currentIndex <= 0 && rawOffsetY < 0f ->
            (rawOffsetY * END_DRAG_RESISTANCE).coerceAtLeast(-draggedHeightPx)
        else -> rawOffsetY
    }
}

/** Stored order verbatim, or merged against the known items when provided. */
private fun <T : Any> seedOrder(storedOrder: List<T>, knownOrder: List<T>?): List<T> =
    if (knownOrder == null) storedOrder else resolveOrder(storedOrder, knownOrder)

/**
 * Resolves a stored order against the [knownOrder]: known items in their
 * stored position, then any known items missing from the stored order in
 * their default [knownOrder] position. Unknown stored entries are dropped.
 * (Promoted verbatim from `feature/settings`, where the Navigation
 * Customization Group owned it.)
 */
fun <T> resolveOrder(storedOrder: List<T>, knownOrder: List<T>): List<T> {
    val ordered = storedOrder.filter { it in knownOrder }
    val missing = knownOrder.filter { it !in ordered }
    return ordered + missing
}
