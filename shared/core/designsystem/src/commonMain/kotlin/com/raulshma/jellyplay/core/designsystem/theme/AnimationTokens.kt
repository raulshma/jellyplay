package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.unit.IntOffset

/**
 * Scalar motion/interaction constants (ADR-0025 decision 3): the one
 * designsystem home for press scales, hover scale, stagger steps, and
 * kindred values. Specs live in `Motion.kt`; scheme-reading helpers below
 * resolve through the active dial level automatically.
 */
object AnimationTokens {
    const val StaggerDelayPerItem = 40
    const val SectionStaggerDelay = 70

    const val CardPressScale = 0.95f
    const val ButtonPressScale = 0.85f
    const val MiniPlayerButtonPressScale = 0.85f
    /** Settings/list-row press idiom (the pressScale() default arm). */
    const val RowPressScale = 0.97f
    /** Compact rows/cards: the shallower press arm. */
    const val CompactRowPressScale = 0.98f
    /** Icon-only press feedback. */
    const val IconPressScale = 0.90f
    /** Small-control press feedback (admin action rows). */
    const val SmallControlPressScale = 0.93f
    /** Player pixel-button press feedback. */
    const val IconButtonPressScale = 0.88f
    /** Expand-on-press secondary morph (artist ring). */
    const val PressExpandScale = 1.05f
    /** Episode wide-card press (declared per-site value, decision 7). */
    const val EpisodeCardPressScale = 0.96f
    /** Selected nav-icon emphasis scale. */
    const val SelectedIconScale = 1.15f
    /** Barely-there press feedback for full-width tappable headers. */
    const val MicroPressScale = 0.99f
    const val ScaleEntranceInitial = 0.92f

    const val BottomSheetPredictiveBackMinScale = 0.85f

    /** Desktop hover rise for card-sized surfaces (see Modifier.hoverScale). */
    const val HoverScale = 1.02f

    /** Drag-to-reorder pickup: the lifted row a touch above rest size. */
    const val ReorderDragLiftScale = 1.03f
    /** Drag-to-reorder pickup on the grip handle itself while dragging. */
    const val ReorderDragHandleScale = 1.15f

    // TV focus scales by surface class (ADR-0025 decision 7 tier-2 tokens;
    // decision 15: focus feedback is non-layout scale/border/glow). Sites
    // declare the class token, never a literal.
    /** Dense list rows (track rows). */
    const val TvFocusScaleRow = 1.01f
    /** Small controls and toggles. */
    const val TvFocusScaleControl = 1.02f
    /** Cards and standard buttons. */
    const val TvFocusScaleCard = 1.04f
    /** Prominent buttons (play-all, new-playlist). */
    const val TvFocusScaleButton = 1.05f
    /** Player transport controls. */
    const val TvFocusScaleTransport = 1.08f
    /** Large hero affordances (favorite, seek steps). */
    const val TvFocusScaleHero = 1.1f
    /** Prominent overlays/buttons (next-episode, hidden-content rows). */
    const val TvFocusScaleProminent = 1.12f
    /** Emphasis affordances (accent swatches, play buttons, toolbar icons). */
    const val TvFocusScaleEmphasis = 1.15f
    /** Overlay close buttons. */
    const val TvFocusScaleClose = 1.2f
    /** Player overlay action buttons (skip, still-watching). */
    const val TvFocusScaleOverlayButton = 1.06f
    /** Compact picker rows and episode cards. */
    const val TvFocusScaleCompact = 1.03f
    /** Finest-grained shortcut cards. */
    const val TvFocusScaleFine = 1.025f
    /** Drawer-icon focus pop. */
    const val TvFocusScaleDrawerIcon = 1.25f

    /** SwipeActionBox: fling velocity (dp/s) past which the gesture settles immediately. */
    const val SwipeVelocityThresholdDp = 125

    /** SwipeActionBox: end padding of the revealed action icon. */
    const val SwipeActionIconEndPaddingDp = 20
}

/**
 * Placement spec for `LazyItemScope.animateItem` (ADR-0025 decision 9):
 * resolves through the active [MaterialTheme.motionScheme], so the dial
 * level shapes it and the reduced scheme snaps it — the library-default
 * placement animation consults neither. Hoist into a local val inside the
 * `items { }` lambda and pass by name.
 */
@Composable
@ReadOnlyComposable
fun lazyPlacementSpec(): FiniteAnimationSpec<IntOffset> =
    MaterialTheme.motionScheme.defaultSpatialSpec()
