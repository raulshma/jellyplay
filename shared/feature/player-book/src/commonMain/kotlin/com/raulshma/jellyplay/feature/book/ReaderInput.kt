package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import com.raulshma.jellyplay.core.datastore.reader.ReadingDirection
import com.raulshma.jellyplay.core.datastore.reader.TapZonePreset
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.feature.book.epub.EpubTapZone
import com.raulshma.jellyplay.feature.book.epub.tapZoneFor

/**
 * What any content input should do after the guards fold. The shared
 * vocabulary of every input path — the native paged tap zones, the
 * JS-reported taps and swipes, the keyboard arrows and the volume keys — so
 * all of them map through [readerNavDecision]'s one direction-aware rule
 * ([IGNORE] exists only for the guarded paths: a sheet holding the screen or
 * a live text selection).
 */
internal enum class ReaderNavDecision { FORWARD, BACKWARD, TOGGLE_CONTROLS, IGNORE }

/**
 * Physical-left input (left arrow / leading tap zone) pages forward under
 * RTL, backward under LTR — the one named direction predicate both the arrow
 * keys ([handleKeyEvent]) and the content-input decision ([readerNavDecision])
 * fold through.
 */
internal fun ReadingDirection.isForwardFromLeft(): Boolean = this == ReadingDirection.RTL

/**
 * THE content-input decision — the one direction-aware "which third → which
 * action" rule. The guards fold in front (sheet-open taps are noise: a modal
 * holds the screen; a live selection must not page), then the leading third
 * pages backward / the trailing third forward under LTR and the reverse
 * under RTL (mirroring the arrow keys via [isForwardFromLeft]), and the
 * center toggles the chrome. Every input path funnels through this one
 * function: the native paged tap zones ([readerTapZones] resolves their
 * gesture geometry with the same [tapZoneFor] the bridge decode uses), the
 * JS-reported taps, and the swipes (synthesized zones — swipe left ≡ tap on
 * the right). Pure — pinned by ReaderInputTest.
 */
internal fun readerNavDecision(
    zone: EpubTapZone,
    direction: ReadingDirection,
    sheetOpen: Boolean = false,
    selectionActive: Boolean = false,
): ReaderNavDecision {
    if (sheetOpen || selectionActive) return ReaderNavDecision.IGNORE
    return when (zone) {
        EpubTapZone.LEFT -> if (direction.isForwardFromLeft()) ReaderNavDecision.FORWARD else ReaderNavDecision.BACKWARD
        EpubTapZone.RIGHT -> if (direction.isForwardFromLeft()) ReaderNavDecision.BACKWARD else ReaderNavDecision.FORWARD
        EpubTapZone.CENTER -> ReaderNavDecision.TOGGLE_CONTROLS
    }
}

/**
 * Volume-key paging mapping (physical, like PageUp/PageDown): VolumeDown
 * pages FORWARD, VolumeUp BACKWARD — FORWARD/BACKWARD are the reader's
 * direction-relative turns, so RTL books still page in their reading order.
 * Any other key maps to null (not a volume-paging key). Pure — pinned by
 * ReaderInputTest; wired only when the volumeKeyPaging preference is on
 * (Android hardware; a harmless no-op where no volume keys exist).
 */
internal fun volumeKeyPagingAction(key: Key, inverted: Boolean = false): ReaderNavDecision? = when (key) {
    Key.VolumeDown -> if (inverted) ReaderNavDecision.BACKWARD else ReaderNavDecision.FORWARD
    Key.VolumeUp -> if (inverted) ReaderNavDecision.FORWARD else ReaderNavDecision.BACKWARD
    else -> null
}

/**
 * The scroll style a programmatic page turn (keyboard / tap zone / slider /
 * outline jump) uses: animated when the animatedPageTurns preference is on,
 * snapped when off. User SWIPES always animate (the pager owns those). Pure —
 * pinned by ReaderInputTest.
 */
internal enum class PageTurnScroll { ANIMATED, SNAP }

internal fun pageTurnScroll(animatedPageTurns: Boolean): PageTurnScroll =
    if (animatedPageTurns) PageTurnScroll.ANIMATED else PageTurnScroll.SNAP

internal fun readerKeyAction(
    key: Key,
    shiftPressed: Boolean,
    direction: ReadingDirection,
    volumeKeyPaging: Boolean,
    isTv: Boolean = false,
    invertVolume: Boolean = false,
    vertical: Boolean = false,
): ReaderNavDecision? {
    if (volumeKeyPaging) {
        volumeKeyPagingAction(key, invertVolume)?.let { return it }
    }
    return when (key) {
        // Arrows follow the reading direction; PageUp/PageDown stay physical.
        Key.DirectionLeft -> if (direction.isForwardFromLeft()) ReaderNavDecision.FORWARD else ReaderNavDecision.BACKWARD
        Key.DirectionRight -> if (direction.isForwardFromLeft()) ReaderNavDecision.BACKWARD else ReaderNavDecision.FORWARD
        Key.DirectionUp -> if (vertical) ReaderNavDecision.BACKWARD else null
        Key.DirectionDown -> if (vertical) ReaderNavDecision.FORWARD else null
        Key.PageUp, Key.MediaRewind -> ReaderNavDecision.BACKWARD
        Key.PageDown, Key.MediaFastForward -> ReaderNavDecision.FORWARD
        // Space pages forward in reading order; Shift+Space steps back.
        Key.Spacebar -> if (shiftPressed) ReaderNavDecision.BACKWARD else ReaderNavDecision.FORWARD
        // Non-TV keyboards page forward with Enter like Space; on TV Enter belongs to
        // chrome toggle (left unconsumed here so bubble chromeToggleKey sees it).
        Key.Enter -> if (isTv) null else ReaderNavDecision.FORWARD
        else -> null
    }
}

internal fun handleKeyEvent(
    event: KeyEvent,
    direction: ReadingDirection,
    onForward: () -> Unit,
    onBackward: () -> Unit,
    onBack: () -> Unit,
    volumeKeyPaging: Boolean = false,
    isTv: Boolean = false,
    invertVolume: Boolean = false,
    vertical: Boolean = false,
): Boolean {
    if (event.type != KeyEventType.KeyDown) return false
    if (event.key == Key.Escape) {
        onBack()
        return true
    }
    val action = readerKeyAction(event.key, event.isShiftPressed, direction, volumeKeyPaging, isTv, invertVolume, vertical) ?: return false
    action.dispatch(onForward, onBackward, {})
    return true
}

/**
 * TV remotes have no tap zone: D-pad center / Enter / Menu is the only way
 * back into the (auto-hiding) settings chrome. This lives in the BUBBLE
 * phase, unlike the paging keys: a focused chrome control (the settings
 * gear) must see center/Enter first — a preview handler would swallow the
 * click and just toggle the chrome away beneath it.
 *
 * [isTv] defaults to true for direct modifier callers: non-TV `Key.Enter` is
 * already consumed by preview [handleKeyEvent] as a forward page turn, and
 * passing `isTv = false` also keeps it out of this bubble handler.
 */
internal fun Modifier.chromeToggleKey(onToggleControls: () -> Unit, isTv: Boolean = true): Modifier =
    onKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown &&
            (event.key == Key.DirectionCenter || event.key == Key.Menu || (isTv && event.key == Key.Enter))
        ) {
            onToggleControls()
            true
        } else {
            false
        }
    }

/** Debounce window for stylus scroll-wheel ticks (monotonic `eventTime` domain). */
internal const val STYLUS_SCROLL_DEBOUNCE_MS: Long = 300L

/**
 * Physical stylus scroll-wheel mapping (like PageUp/PageDown, independent of RTL and
 * [StylusButton] invert): positive `AXIS_VSCROLL` (scroll down) or fallback positive
 * `AXIS_HSCROLL` pages FORWARD, negative pages BACKWARD; zero → null. Pure.
 */
internal fun stylusScrollNavDecision(axisVScroll: Float, axisHScroll: Float = 0f): ReaderNavDecision? {
    val axis = if (axisVScroll != 0f) axisVScroll else axisHScroll
    return when {
        axis > 0f -> ReaderNavDecision.FORWARD
        axis < 0f -> ReaderNavDecision.BACKWARD
        else -> null
    }
}

/**
 * Monotonic debounce gate for stylus scroll ticks: returns the timestamp to store as
 * the last consumed tick, or null while still inside [debounceMs] of the last consumed
 * tick (`lastConsumedEventTimeMs < 0` means none consumed yet). Pure.
 */
internal fun stylusScrollDebouncedEventTime(
    eventTimeMs: Long,
    lastConsumedEventTimeMs: Long,
    debounceMs: Long = STYLUS_SCROLL_DEBOUNCE_MS,
): Long? = when {
    lastConsumedEventTimeMs < 0L -> eventTimeMs
    eventTimeMs - lastConsumedEventTimeMs >= debounceMs -> eventTimeMs
    else -> null
}

/**
 * Pure tap-zone resolution: routes non-null [preset] geometries through
 * [TapZonePolicy.resolveTapZoneAction] and null [preset] through the legacy
 * thirds ([tapZoneFor] + [readerNavDecision], preserving the broken-geometry
 * chrome-toggle fallback), applying [invertTapZones] to both.
 */
internal fun readerTapAction(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    preset: TapZonePreset?,
    direction: ReadingDirection,
    invertTapZones: Boolean = false,
    mirrorX: Boolean = false,
    mirrorY: Boolean = false,
): ReaderNavDecision {
    if (preset != null) {
        return TapZonePolicy.resolveTapZoneAction(
            x = x,
            y = y,
            width = width,
            height = height,
            preset = preset,
            direction = direction,
            invertTapZones = invertTapZones,
            mirrorX = mirrorX,
            mirrorY = mirrorY,
        )
    }
    val base = readerNavDecision(tapZoneFor(x.toDouble(), width.toDouble()), direction)
    if (!invertTapZones) return base
    return when (base) {
        ReaderNavDecision.FORWARD -> ReaderNavDecision.BACKWARD
        ReaderNavDecision.BACKWARD -> ReaderNavDecision.FORWARD
        else -> base
    }
}

/**
 * Direction-aware tap zones: the gesture's thirds resolve through
 * [tapZoneFor] (the same geometry rule the JS bridge decode uses) and the
 * action through [readerNavDecision] — the one funnel every input path
 * rides. [direction] keys the detector so a flip re-arms it with the new
 * mapping. An [onDoubleTap] (paged reader zoom toggle) makes single taps
 * wait the double-tap timeout — that is the cost of both gestures living on
 * the same surface; the paged reader is the only caller that passes one.
 */
@Composable
internal fun Modifier.readerTapZones(
    direction: ReadingDirection,
    onForward: () -> Unit,
    onBackward: () -> Unit,
    onToggleControls: () -> Unit,
    onDoubleTap: (() -> Unit)? = null,
    preset: TapZonePreset? = null,
    invertTapZones: Boolean = false,
    mirrorX: Boolean = false,
    mirrorY: Boolean = false,
    onLongPress: ((Offset) -> Unit)? = null,
): Modifier {
    val forward by rememberUpdatedState(onForward)
    val backward by rememberUpdatedState(onBackward)
    val toggle by rememberUpdatedState(onToggleControls)
    val zoom by rememberUpdatedState(onDoubleTap)
    val longPress by rememberUpdatedState(onLongPress)
    return pointerInput(direction, preset, invertTapZones, mirrorX, mirrorY, onDoubleTap != null, onLongPress != null) {
        detectTapGestures(
            onTap = { offset ->
                readerTapAction(
                    offset.x, offset.y, size.width.toFloat(), size.height.toFloat(),
                    preset, direction, invertTapZones, mirrorX, mirrorY,
                ).dispatch(forward, backward, toggle)
            },
            onDoubleTap = if (onDoubleTap == null) null else { _ -> zoom?.invoke() },
            onLongPress = if (onLongPress == null) null else { point -> longPress?.invoke(point) },
        )
    }
}

private fun ReaderNavDecision.dispatch(
    onForward: () -> Unit,
    onBackward: () -> Unit,
    onToggleControls: () -> Unit,
) {
    when (this) {
        ReaderNavDecision.FORWARD -> onForward()
        ReaderNavDecision.BACKWARD -> onBackward()
        ReaderNavDecision.TOGGLE_CONTROLS -> onToggleControls()
        ReaderNavDecision.IGNORE -> Unit // unreachable natively — no sheet/selection guards folded
    }
}

/**
 * The paged reader's input surface: keyboard/DPAD events (arrows follow the
 * reading direction, PageUp/PageDown stay physical, VolumeUp/Down page when
 * [volumeKeyPaging] is on) plus the direction-aware NATIVE tap zones and the
 * optional double-tap zoom toggle. Only the pager may use this — a
 * `pointerInput` overlay swallows every touch, which is exactly what the
 * reflowable WebView must NOT do (text selection needs the raw web events).
 */
@Composable
internal fun Modifier.readerInput(
    direction: ReadingDirection,
    onForward: () -> Unit,
    onBackward: () -> Unit,
    onBack: () -> Unit,
    onToggleControls: () -> Unit,
    volumeKeyPaging: Boolean = false,
    onDoubleTap: (() -> Unit)? = null,
    preset: TapZonePreset? = null,
    invertTapZones: Boolean = false,
    comic: EffectiveComicProfile? = null,
    onChapterKey: ((Boolean) -> Unit)? = null,
    onManualKey: () -> Unit = {},
    onLongPress: ((Offset) -> Unit)? = null,
    isTv: Boolean = LocalTvMode.current,
): Modifier = onPreviewKeyEvent { event ->
        if (comic != null && event.type == KeyEventType.KeyDown) {
            when (event.key) {
                Key.N, Key.P -> if (onChapterKey != null) {
                    onManualKey()
                    onChapterKey(event.key == Key.N)
                    return@onPreviewKeyEvent true
                }
                Key.DirectionLeft, Key.DirectionRight -> if (event.isCtrlPressed) {
                    onManualKey()
                    if (event.key == Key.DirectionRight) onForward() else onBackward()
                    return@onPreviewKeyEvent true
                }
            }
        }
        handleKeyEvent(
            event = event,
            direction = direction,
            onForward = { onManualKey(); onForward() },
            onBackward = { onManualKey(); onBackward() },
            onBack = onBack,
            volumeKeyPaging = volumeKeyPaging,
            isTv = isTv,
            invertVolume = comic?.options?.invertVolume == true,
            vertical = !isTv && comic != null && (comic.isWebtoon || comic.mode == com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode.PAGED_VERTICAL),
        )
    }
    .chromeToggleKey({ onManualKey(); onToggleControls() }, isTv = isTv)
    .focusable()
    .readerTapZones(
        direction = direction,
        onForward = onForward,
        onBackward = onBackward,
        onToggleControls = onToggleControls,
        onDoubleTap = onDoubleTap,
        onLongPress = onLongPress,
        mirrorX = comic?.mirrorX == true,
        mirrorY = comic?.mirrorY == true,
        preset = preset,
        invertTapZones = invertTapZones,
    )
    .stylusPagingInput(
        invertTapZones = invertTapZones,
        onForward = onForward,
        onBackward = onBackward,
    )

/**
 * The reflowable reader's input surface: keyboard ONLY. `focusable` +
 * `onPreviewKeyEvent` never consume pointer events, so web touches (text
 * selection, link taps) reach the WebView untouched — touch navigation rides
 * the JS-reported tap events instead (reader.js computes the thirds inside
 * the content iframe and skips taps that are really selection gestures).
 * TV/desktop keyboards keep the exact paged-reader behavior; volume keys page
 * when [volumeKeyPaging] is on.
 */
@Composable
internal fun Modifier.readerKeys(
    direction: ReadingDirection,
    onForward: () -> Unit,
    onBackward: () -> Unit,
    onBack: () -> Unit,
    onToggleControls: () -> Unit,
    volumeKeyPaging: Boolean = false,
    isTv: Boolean = LocalTvMode.current,
): Modifier = focusable()
    .onPreviewKeyEvent { event ->
        handleKeyEvent(
            event = event,
            direction = direction,
            onForward = onForward,
            onBackward = onBackward,
            onBack = onBack,
            volumeKeyPaging = volumeKeyPaging,
            isTv = isTv,
        )
    }
    .chromeToggleKey(onToggleControls, isTv = isTv)
