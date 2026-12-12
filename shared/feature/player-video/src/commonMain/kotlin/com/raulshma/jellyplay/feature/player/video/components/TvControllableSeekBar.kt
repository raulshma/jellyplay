package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import com.raulshma.jellyplay.core.designsystem.theme.ExpressiveMonoStyle
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeVariant
import com.raulshma.jellyplay.core.designsystem.theme.ThemeVariant
import com.raulshma.jellyplay.core.ui.tv.input.onDpadKey
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.model.ChapterInfo
import com.raulshma.jellyplay.core.model.MediaSegment
import com.raulshma.jellyplay.core.model.PlayerSeekBarStyle
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_scrub_slow
import com.raulshma.jellyplay.feature.player.video.PlatformBitmap
import com.raulshma.jellyplay.feature.player.video.SeekBarBufferBands
import com.raulshma.jellyplay.feature.player.video.formatDuration
import com.raulshma.jellyplay.feature.player.video.state.rememberTvSeekController
import com.raulshma.jellyplay.feature.player.video.state.ticksToFraction
import com.raulshma.jellyplay.feature.player.video.state.tvSeekStepFraction
import com.raulshma.jellyplay.core.ui.player.playerSeekbarDpSpec
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import org.jetbrains.compose.resources.stringResource

/** Vertical pull (from the touch-down point) that enters the precision stage. */
private const val PRECISION_DRAG_THRESHOLD_DP = 40

/** Per-pixel scrub-rate multiplier while the precision stage is active. */
private const val PRECISION_SCRUB_RATE = 0.15f

// ── Section split: the scrubber + trickplay preview ───────────────────────
// The TV-controllable seek bar (band shading, segment/chapter/A-B markers,
// D-pad + drag seek wiring, the trickplay thumbnail preview and the time
// labels). Moved verbatim from PlayerControls.kt as a composition-only
// section split (the VideoPlayerScreenOverlays.kt precedent): the
// declaration is unchanged except `private` → `internal` where the root file
// calls the symbol. See the section-host map on PlayerControls.kt.

@Composable
internal fun TvControllableSeekBar(
    // High-frequency streams collected at this leaf so only the seek bar
    // recomposes at 4 Hz, not the whole PlayerControls body. Mirrors the
    // VideoStatsOverlay pattern. The previous design collected these in
    // PlayerControls' root, which invalidated a ~670-line, 110-parameter
    // composable on every position tick and was a primary driver of the
    // MPV playback ANR (Davey! / skipped frames / input-dispatch timeout).
    currentPositionFlow: StateFlow<Long>,
    duration: Long,
    chapters: List<ChapterInfo>,
    segments: List<MediaSegment> = emptyList(),
    // each range shades its own band (multi-range buffered model);
    // collected at this leaf like currentPositionFlow so only the seek bar
    // recomposes when the engine republishes ranges. Empty = no shading.
    bufferedRangesFlow: StateFlow<List<LongRange>> = MutableStateFlow(emptyList()),
    trickplayBitmap: PlatformBitmap? = null,
    playbackSpeed: Float = 1.0f,
    showTimeRemaining: Boolean = false,
    // Plain values (not streams): A/B points change only on user action, never
    // per position tick, so passing them here keeps the leaf-collection rule
    // intact while letting the canvas visualize the window. Point presence
    // drives drawing — A alone shows its tick, both points show the region.
    // `setEnabled(false)` wipes points, so a disabled window never renders.
    abRepeatStartMs: Long? = null,
    abRepeatEndMs: Long? = null,
    // -- The seek-bar presentation cluster (prefs mirrors; all defaulted so
    //    previews/tests render the stock bar). --
    /** The bar's thickness: TALL is ~1.75x the DEFAULT track/thumb geometry. */
    style: PlayerSeekBarStyle = PlayerSeekBarStyle.DEFAULT,
    /** The multi-range buffered bands; off hides the buffered layers. */
    showBufferedRange: Boolean = true,
    /** The chapter markers; off hides them. */
    showChapterMarkers: Boolean = true,
    /** Video bookmark pins: exact pins primary, fallback pins amber. */
    bookmarkPins: List<com.raulshma.jellyplay.core.model.VideoBookmarkPin> = emptyList(),
    /** The elapsed/total labels under the bar; off renders the minimal bar. */
    showTimestamps: Boolean = true,
    /**
     * The buffered-percentage readout in the time row — derived from the
     * engine's REAL buffered ranges (furthest buffered position ÷ duration);
     * rendered only while that is knowable (ranges published and duration
     * known), never faked.
     */
    showBufferPercent: Boolean = false,
    /** The scrub preview's target timestamp (drag label + the TV trickplay preview). */
    seekPreviewTime: Boolean = true,
    onSeekStart: () -> Unit,
    onSeekEnd: () -> Unit,
    onSeekPositionChange: (Long) -> Unit = {},
    tvFocusRequester: FocusRequester = remember { FocusRequester() },
    tvUpFocusRequester: FocusRequester? = null,
    tvDownFocusRequester: FocusRequester? = null,
) {
    val currentPosition by currentPositionFlow.collectAsStateWithLifecycle()
    // the band math (range→fraction coercion + degenerate pruning) is
    // the pure [SeekBarBufferBands] ladder — the Canvas below only loops over
    // the result.
    val bufferedRanges by bufferedRangesFlow.collectAsStateWithLifecycle()
    val bufferedBands = remember(bufferedRanges, duration) {
        SeekBarBufferBands.bands(bufferedRanges, duration)
    }
    val isTv = LocalTvMode.current
    val interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val density = LocalDensity.current

    // The seek state machine (focus seeding, D-pad accumulate-and-clamp,
    // drag-vs-tv-vs-live priority, the seek-callback choreography) lives in
    // TvSeekController; this composable keeps only drawing and event wiring.
    val seekController = rememberTvSeekController(
        onSeekStart = onSeekStart,
        onSeekPreview = onSeekPositionChange,
        onSeekEnd = onSeekEnd,
    )
    // DurationChanged: duration is a plain recomposition input — assigning it
    // in the body keeps every handler's duration exactly as fresh as the
    // former inline lambdas that captured the parameter per recomposition.
    seekController.durationMs = duration
    val isDragging by seekController.isDragging.collectAsStateWithLifecycle()
    val dragFraction by seekController.dragFraction.collectAsStateWithLifecycle()
    val isSeekBarFocused by seekController.isFocused.collectAsStateWithLifecycle()
    val tvSeekPosition by seekController.tvSeekPosition.collectAsStateWithLifecycle()

    val progress = seekController.progress(currentPosition)

    // Expressive paints the scrubber on primaryContainer over the
    // surfaceContainerHighest track, with Fira Code mono timestamps
    // (the design's mono-sm token).
    val expressiveSeek = LocalThemeVariant.current == ThemeVariant.EXPRESSIVE
    val activeColor = if (expressiveSeek) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.primary
    val trackColor = if (expressiveSeek) {
        MaterialTheme.colorScheme.surfaceContainerHighest
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    }
    val timestampStyle = if (expressiveSeek) {
        ExpressiveMonoStyle
    } else {
        MaterialTheme.typography.labelSmall.copy(
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
        )
    }
    val isActive = isPressed || isDragging || (isTv && isSeekBarFocused)
    // The style knob scales the stock geometry — TALL ≈ 1.75x the track
    // thickness (and the thumb with it, so the head stays proportional).
    val styleScale = if (style == PlayerSeekBarStyle.TALL) 1.75f else 1f
    val trackHeight by animateDpAsState(
        targetValue = (if (isActive) 5.dp else 3.dp) * styleScale,
        animationSpec = playerSeekbarDpSpec(),
        label = "trackH",
    )
    val thumbRadiusDp by animateDpAsState(
        targetValue = (if (isActive) 7.dp else 5.dp) * styleScale,
        animationSpec = playerSeekbarDpSpec(),
        label = "thumbR",
    )

    val chapterMarkerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)

    // A/B repeat window: translucent region on the track + primary edge ticks.
    val abRepeatRegionColor = activeColor.copy(alpha = 0.28f)
    val abRepeatMarkerColor = activeColor

    // Precompute the per-segment draw color once per segment list. The seek bar
    // Canvas redraws on every position/buffered tick (~4 Hz) and previously
    // allocated a fresh Color(segment.type.colorLong) per segment per frame;
    // the segment colors only change when the segment list itself changes.
    val segmentColors = remember(segments) {
        segments.associate { it to Color(it.type.colorLong) }
    }

    val tvFocusState = rememberTvFocusState(focusedScale = 1f)

    // Precision-scrub stage: set by the touch drag loop when the finger pulls
    // vertically away from the bar (YouTube-style). Display-only — the commit
    // is the single onDragEnd seek either way.
    var isPrecisionDrag by remember { mutableStateOf(false) }

    // The 30s-TV / 10s-touch seek-step divergence — the policy lives on
    // TvSeekController.tvSeekStepFraction (jvmTest-pinned); the controller's
    // D-pad handlers are clamped by this fraction per tick.
    val seekStep = tvSeekStepFraction(isTv, duration)

    // Position-derived labels memoized by second to cut formatDuration allocations
    // during the 4 Hz position tick (most recomposes only move the playhead).
    val currentPositionText = remember(currentPosition / 1000) { formatDuration(currentPosition) }
    val durationText = remember(duration / 1000) { formatDuration(duration) }
    val remainingText = remember(duration, currentPosition / 1000, showTimeRemaining) {
        if (duration > 0 && showTimeRemaining) {
            val remainingMs = (duration - currentPosition).coerceAtLeast(0)
            "-" + formatDuration(remainingMs)
        } else null
    }

    // The buffered-percentage readout: the FURTHEST buffered position over the
    // duration, off the engine's real buffered ranges (the same source the
    // bands above draw — mpv demuxer cache / ExoPlayer / LibVLC range
    // publications). Null when unknowable (no ranges published, or no
    // duration): the pref never renders a guessed number.
    val bufferedPercent = remember(bufferedRanges, duration) {
        if (duration <= 0 || bufferedRanges.isEmpty()) {
            null
        } else {
            val furthestBufferedMs = bufferedRanges.maxOf { it.last }
            ((furthestBufferedMs.toFloat() / duration) * 100f).toInt().coerceIn(0, 100)
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (isTv && isSeekBarFocused && trickplayBitmap != null) {
            val displayMs = (tvSeekPosition * duration).toLong()
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                TrickplayOverlay(
                    bitmap = trickplayBitmap,
                    positionMs = displayMs,
                    durationMs = duration,
                    showTimestamp = seekPreviewTime,
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                // a11y: the Canvas-drawn seekbar previously carried no
                // semantics, so TalkBack ignored the primary scrub control
                // entirely. Expose it as a Role.Slider with a ProgressBarRangeInfo
                // (announces "% of duration") and a SetProgress action so
                // accessibility services can both read and move the position.
                .semantics {
                    // No explicit Role.Slider/Role.ProgressBar (neither value is
                    // present in this Compose BOM). The setProgress action and
                    // progressBarRangeInfo together make TalkBack announce the
                    // control as an adjustable progress element.
                    progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(
                        progress.coerceIn(0f, 1f),
                        0f..1f,
                    )
                    if (duration > 0) {
                        setProgress { target ->
                            val clamped = target.coerceIn(0f, 1f)
                            onSeekStart()
                            onSeekPositionChange((clamped * duration).toLong())
                            onSeekEnd()
                            true
                        }
                    }
                }
                .then(
                    if (isTv) {
                        Modifier
                            .focusRequester(tvFocusRequester)
                            .then(tvFocusState.focusModifier)
                            .tvFocusIndicator(tvFocusState, ShapeCache.smooth4)
                            .then(
                                if (tvUpFocusRequester != null || tvDownFocusRequester != null) {
                                    Modifier.focusProperties {
                                        tvUpFocusRequester?.let { up = it }
                                        tvDownFocusRequester?.let { down = it }
                                    }
                                } else Modifier
                            )
                            .onFocusChanged { focusState ->
                                if (focusState.isFocused) {
                                    // Seed only on the gain transition — a
                                    // repeated focused callback must not
                                    // clobber an in-flight seek.
                                    if (!seekController.isFocused.value) {
                                        seekController.onFocusGained(currentPosition)
                                    }
                                } else {
                                    // Commits any unflushed D-pad seek.
                                    seekController.onFocusLost()
                                }
                            }
                            .focusable()
                            .onDpadKey(
                                onRight = { seekController.onDpadTick(direction = +1, step = seekStep) },
                                onLeft = { seekController.onDpadTick(direction = -1, step = seekStep) },
                                onSelect = {
                                    seekController.flush()
                                    true
                                },
                            )
                    } else {
                        Modifier.pointerInput(duration) {
                            if (duration <= 0) return@pointerInput
                            // Precision-scrub: pulling the finger vertically
                            // away from the bar (YouTube-style) drops the scrub
                            // rate to ~15%, so fine positions are reachable on a
                            // full-width bar without overshooting. The
                            // accumulated fraction re-anchors to the raw touch
                            // fraction when the finger returns to the bar.
                            val precisionThresholdPx = PRECISION_DRAG_THRESHOLD_DP.dp.toPx()
                            awaitPointerEventScope {
                                while (true) {
                                    val downEvent = awaitFirstDown()
                                    downEvent.consume()
                                    var fraction = (downEvent.position.x / size.width).coerceIn(0f, 1f)
                                    seekController.onDragStart(fraction)

                                    var lastRawFraction = fraction
                                    var preciseFraction = fraction
                                    var precisionActive = false
                                    do {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == downEvent.id }
                                        if (change != null) {
                                            val rawFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                                            val verticalOffset = kotlin.math.abs(change.position.y - downEvent.position.y)
                                            precisionActive = verticalOffset > precisionThresholdPx
                                            fraction = if (precisionActive) {
                                                preciseFraction = (preciseFraction + (rawFraction - lastRawFraction) * PRECISION_SCRUB_RATE)
                                                    .coerceIn(0f, 1f)
                                                preciseFraction
                                            } else {
                                                preciseFraction = rawFraction
                                                rawFraction
                                            }
                                            lastRawFraction = rawFraction
                                            isPrecisionDrag = precisionActive
                                            seekController.onDragTo(fraction)
                                            change.consume()
                                        }
                                    } while (change?.pressed == true)

                                    isPrecisionDrag = false
                                    seekController.onDragEnd()
                                }
                            }
                        }
                    }
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
            ) {
                val trackY = (size.height / 2f) - (trackHeight.toPx() / 2f)
                val trackWidth = size.width

                drawRoundRect(
                    color = trackColor,
                    topLeft = androidx.compose.ui.geometry.Offset(0f, trackY),
                    size = androidx.compose.ui.geometry.Size(trackWidth, trackHeight.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeight.toPx() / 2f),
                )

                if (duration > 0) {
                    segments.forEach { segment ->
                        if (!segment.hasSegment) return@forEach
                        val startFrac = ticksToFraction(segment.startTicks, duration)
                        val endFrac = ticksToFraction(segment.endTicks, duration)
                        if (startFrac !in 0f..1f || endFrac <= startFrac) return@forEach
                        val segHeight = 6.dp.toPx()
                        val segY = (size.height / 2f) - (segHeight / 2f)
                        drawRoundRect(
                            color = (segmentColors[segment] ?: Color.Black).copy(alpha = 0.4f),
                            topLeft = androidx.compose.ui.geometry.Offset(startFrac * trackWidth, segY),
                            size = androidx.compose.ui.geometry.Size((endFrac - startFrac) * trackWidth, segHeight),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(segHeight / 2f),
                        )
                    }
                }

                // EACH buffered range shades its own band — the
                // generalization of the former single 0..bufferedFraction
                // draw. Bands come from the pure SeekBarBufferBands ladder;
                // gaps between ranges stay unshaded (a forward seek drops the
                // old window while the back-buffer survives behind the
                // playhead).
                if (showBufferedRange && bufferedBands.isNotEmpty()) {
                    // Softened (V-36): at 0.25 the buffered tail past the
                    // playhead read as a stray bright dash on the track.
                    val bufferColor = activeColor.copy(alpha = 0.16f)
                    bufferedBands.forEach { band ->
                        drawRoundRect(
                            color = bufferColor,
                            topLeft = androidx.compose.ui.geometry.Offset(band.startFraction * trackWidth, trackY),
                            size = androidx.compose.ui.geometry.Size(
                                (band.endFraction - band.startFraction) * trackWidth,
                                trackHeight.toPx(),
                            ),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeight.toPx() / 2f),
                        )
                    }
                }

                drawRoundRect(
                    color = activeColor,
                    topLeft = androidx.compose.ui.geometry.Offset(0f, trackY),
                    size = androidx.compose.ui.geometry.Size(trackWidth * progress, trackHeight.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeight.toPx() / 2f),
                )

                // A/B repeat window: the A tick appears as soon as A is
                // captured; completing the window (A < B) adds the shaded
                // region and the B tick. Toggling A/B repeat off wipes the
                // points, so the markers vanish with it.
                val abStart = abRepeatStartMs
                val abEnd = abRepeatEndMs
                if (duration > 0) {
                    val abMarkerHeight = 10.dp.toPx()
                    val abMarkerWidth = 2.dp.toPx()
                    if (abStart != null && abEnd != null && abStart < abEnd) {
                        val abStartFrac = ticksToFraction(abStart * 10_000L, duration)
                        val abEndFrac = ticksToFraction(abEnd * 10_000L, duration)
                        if (abEndFrac > abStartFrac) {
                            drawRoundRect(
                                color = abRepeatRegionColor,
                                topLeft = androidx.compose.ui.geometry.Offset(abStartFrac * trackWidth, trackY),
                                size = androidx.compose.ui.geometry.Size(
                                    (abEndFrac - abStartFrac) * trackWidth,
                                    trackHeight.toPx(),
                                ),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(trackHeight.toPx() / 2f),
                            )
                            listOf(abStartFrac, abEndFrac).forEach { frac ->
                                drawRoundRect(
                                    color = abRepeatMarkerColor,
                                    topLeft = androidx.compose.ui.geometry.Offset(
                                        frac * trackWidth - abMarkerWidth / 2f,
                                        trackY + trackHeight.toPx() / 2f - abMarkerHeight / 2f,
                                    ),
                                    size = androidx.compose.ui.geometry.Size(abMarkerWidth, abMarkerHeight),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()),
                                )
                            }
                        }
                    } else if (abStart != null) {
                        val abStartFrac = ticksToFraction(abStart * 10_000L, duration)
                        drawRoundRect(
                            color = abRepeatMarkerColor,
                            topLeft = androidx.compose.ui.geometry.Offset(
                                abStartFrac * trackWidth - abMarkerWidth / 2f,
                                trackY + trackHeight.toPx() / 2f - abMarkerHeight / 2f,
                            ),
                            size = androidx.compose.ui.geometry.Size(abMarkerWidth, abMarkerHeight),
                            cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()),
                        )
                    }
                }

                if (showChapterMarkers && chapters.isNotEmpty() && duration > 0) {
                    chapters.forEach { chapter ->
                        val chapterFraction = ticksToFraction(chapter.startPositionTicks, duration)
                        if (chapterFraction in 0.01f..0.99f) {
                            val markerX = chapterFraction * trackWidth
                            val markerHeight = 7.dp.toPx()
                            val markerWidth = 2.dp.toPx()
                            drawRoundRect(
                                color = chapterMarkerColor,
                                topLeft = androidx.compose.ui.geometry.Offset(
                                    markerX - markerWidth / 2f,
                                    trackY + trackHeight.toPx() / 2f - markerHeight / 2f,
                                ),
                                size = androidx.compose.ui.geometry.Size(markerWidth, markerHeight),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx()),
                            )
                        }
                    }
                }

                // Video bookmark pins: taller than chapter ticks;
                // exact matches primary, provider fallbacks amber.
                if (bookmarkPins.isNotEmpty() && duration > 0) {
                    val exactColor = activeColor
                    val fallbackColor = androidx.compose.ui.graphics.Color(0xFFFFB300)
                    bookmarkPins.forEach { pin ->
                        val pinFraction = ticksToFraction(pin.timestampTicks, duration)
                        if (pinFraction in 0f..1f) {
                            val markerX = pinFraction * trackWidth
                            val markerHeight = 12.dp.toPx()
                            val markerWidth = 3.dp.toPx()
                            drawRoundRect(
                                color = if (pin.exact) exactColor else fallbackColor,
                                topLeft = androidx.compose.ui.geometry.Offset(
                                    markerX - markerWidth / 2f,
                                    trackY + trackHeight.toPx() / 2f - markerHeight / 2f,
                                ),
                                size = androidx.compose.ui.geometry.Size(markerWidth, markerHeight),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5.dp.toPx()),
                            )
                        }
                    }
                }

                val thumbRadius = thumbRadiusDp.toPx()
                val thumbCenterX = progress * trackWidth
                val thumbCenterY = size.height / 2f

                if (isActive) {
                    drawCircle(
                        color = activeColor.copy(alpha = 0.2f),
                        radius = thumbRadius * 2.2f,
                        center = androidx.compose.ui.geometry.Offset(thumbCenterX, thumbCenterY),
                    )
                }

                drawCircle(
                    color = activeColor,
                    radius = thumbRadius,
                    center = androidx.compose.ui.geometry.Offset(thumbCenterX, thumbCenterY),
                )
            }
        }

        if (isDragging || (isTv && isSeekBarFocused)) {
            val displayMs = if (isDragging) (dragFraction * duration).toLong() else (tvSeekPosition * duration).toLong()

            Row(
                modifier = Modifier
                    .align(Alignment.Start)
                    .padding(start = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The scrub preview's target timestamp — the seekPreviewTime
                // pref gates it; the precision-scrub hint stays either way.
                if (seekPreviewTime) {
                    Text(
                        formatDuration(displayMs),
                        style = timestampStyle,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                if (isPrecisionDrag) {
                    Text(
                        "  ·  " + stringResource(Res.string.player_video_scrub_slow),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else if (showTimestamps) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    currentPositionText,
                    style = timestampStyle,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
                // The buffered-percentage readout sits BETWEEN the pair —
                // rendered only while knowable (the derivation above returns
                // null otherwise), never faked.
                val bufferPercentText = if (showBufferPercent) bufferedPercent?.let { "$it%" } else null
                if (bufferPercentText != null) {
                    Text(
                        bufferPercentText,
                        style = timestampStyle,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                    )
                }
                val endLabel = if (duration > 0) {
                    remainingText ?: durationText
                } else {
                    "--:--"
                }
                Text(
                    endLabel,
                    style = timestampStyle,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
            }
        }
    }
}
