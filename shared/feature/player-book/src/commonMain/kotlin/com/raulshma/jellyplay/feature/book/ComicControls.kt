package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.raulshma.jellyplay.core.datastore.reader.*
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.feature.book.generated.resources.*
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

internal fun EffectiveComicProfile.pageFilter(): ColorFilter? {
    var matrix = ReaderColorFilterPolicy.matrixValues(colorFilterPreset, colorFilterWarmth, colorFilterContrast)
    fun add(preset: ColorFilterPreset) {
        val next = checkNotNull(ReaderColorFilterPolicy.matrixValues(preset, 0, 100))
        matrix = matrix?.let { ReaderColorFilterPolicy.multiply4x5(next, it) } ?: next
    }
    if (options.grayscale && colorFilterPreset != ColorFilterPreset.GRAYSCALE) add(ColorFilterPreset.GRAYSCALE)
    if (options.invert && colorFilterPreset != ColorFilterPreset.INVERT) add(ColorFilterPreset.INVERT)
    return matrix?.let { ColorFilter.colorMatrix(ColorMatrix(it)) }
}

internal fun Modifier.comicTint(options: ComicOptions): Modifier {
    if (options.tintAlpha == 0) return this
    val tint = Color(options.tintRed, options.tintGreen, options.tintBlue, options.tintAlpha)
    val blend = when (options.tintBlend) {
        TintBlend.NORMAL -> BlendMode.SrcOver
        TintBlend.MULTIPLY -> BlendMode.Multiply
        TintBlend.SCREEN -> BlendMode.Screen
        TintBlend.OVERLAY -> BlendMode.Overlay
        TintBlend.DARKEN -> BlendMode.Darken
        TintBlend.LIGHTEN -> BlendMode.Lighten
        TintBlend.DIFFERENCE -> BlendMode.Difference
    }
    return drawWithContent {
        drawContent()
        drawRect(tint, blendMode = blend)
    }
}

@Composable
internal fun ComicActions(
    sheets: ReaderSheetStack,
    page: Int,
    sequence: ChapterSequence,
    advance: ((BookSource) -> Unit)?,
    chapterMarked: Boolean,
    toggleChapter: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.Center) {
        if (advance != null) sequence.previous?.let { previous ->
            TextButton(onClick = { advance(previous.source) }) {
                Text(stringResource(Res.string.book_reader_previous_chapter), color = Color.White)
            }
        }
        TextButton(onClick = { sheets.autoTurning = !sheets.autoTurning }) {
            Text(stringResource(if (sheets.autoTurning) Res.string.book_reader_auto_scroll_stop else Res.string.book_reader_auto_scroll_start), color = Color.White)
        }
        TextButton(onClick = { sheets.pageActions = page }) {
            Text(stringResource(Res.string.comic_page_actions), color = Color.White)
        }
        if (sequence.current?.source is BookSource.LocalChapter) {
            TextButton(onClick = toggleChapter) {
                val label = if (chapterMarked) Res.string.comic_unmark_chapter else Res.string.comic_mark_chapter
                Text(stringResource(label), color = Color.White)
            }
        }
        if (advance != null) sequence.next?.let { next ->
            TextButton(onClick = { advance(next.source) }) {
                Text(stringResource(Res.string.book_reader_next_chapter), color = Color.White)
            }
        }
    }
}

@Composable
internal fun ComicAutoTurn(
    sheets: ReaderSheetStack,
    seconds: Int,
    controls: Boolean,
    scroll: ((Float) -> Boolean)? = null,
    turn: () -> Boolean,
) {
    val currentTurn by rememberUpdatedState(turn)
    val currentScroll by rememberUpdatedState(scroll)
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    LaunchedEffect(sheets.autoTurning, seconds, sheets.open, lifecycle, controls) {
        if (!sheets.autoTurning) return@LaunchedEffect
        if (sheets.open || lifecycle != Lifecycle.State.RESUMED) {
            sheets.autoTurning = false
            return@LaunchedEffect
        }
        if (controls) return@LaunchedEffect
        if (scroll != null) {
            var last = withFrameNanos { it }
            while (sheets.autoTurning) {
                val now = withFrameNanos { it }
                val fraction = stripFrameFraction(now - last, seconds)
                last = now
                if (currentScroll?.invoke(fraction) != true) {
                    if (!currentTurn()) sheets.autoTurning = false
                    return@LaunchedEffect
                }
            }
            return@LaunchedEffect
        }
        while (sheets.autoTurning) {
            delay(seconds * 1000L)
            if (!currentTurn()) {
                sheets.autoTurning = false
                break
            }
        }
    }
}

// A long frame after a stall must never skip a panel.
internal fun stripFrameFraction(elapsedNanos: Long, seconds: Int): Float =
    elapsedNanos.coerceIn(0L, 100_000_000L) / (seconds.coerceAtLeast(1) * 1_000_000_000f)

@Composable
internal fun Modifier.comicTouch(
    sheets: ReaderSheetStack,
    hideDistance: Int,
    hide: () -> Unit,
): Modifier {
    val currentHide by rememberUpdatedState(hide)
    return comicGestures(sheets, hideDistance) { currentHide() }
}

private fun Modifier.comicGestures(
    sheets: ReaderSheetStack,
    hideDistance: Int,
    hide: () -> Unit,
): Modifier = pointerInput(sheets, hideDistance) {
    val threshold = hideDistance.dp.toPx()
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        val stop = sheets.autoTurning
        if (stop) {
            sheets.autoTurning = false
            down.consume()
        }
        var hidden = false
        do {
            val changes = awaitPointerEvent(PointerEventPass.Initial).changes
            if (stop) changes.forEach { it.consume() }
            if (!hidden && !stop && threshold > 0 && changes.any { (it.position - down.position).getDistance() >= threshold }) {
                hidden = true
                hide()
            }
        } while (changes.any { it.pressed })
    }
}

@Composable
internal fun BoxScope.ComicOverlays(
    profile: EffectiveComicProfile,
    controls: Boolean,
    page: Int,
    count: Int,
    position: Int,
    seek: (Int) -> Unit,
) {
    val options = profile.options
    var intro by remember(profile.mode) { mutableStateOf(true) }
    LaunchedEffect(profile.mode) { delay(1800); intro = false }
    if (intro && (options.showZones || !options.guideSeen)) {
        val next = MaterialTheme.colorScheme.primary.copy(alpha = 0.36f)
        val previous = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.36f)
        Canvas(Modifier.fillMaxSize()) {
            val cell = Size(size.width / 24, size.height / 24)
            for (y in 0 until 24) for (x in 0 until 24) {
                val action = readerTapAction(
                    x + 0.5f, y + 0.5f, 24f, 24f, profile.tapZonePreset, profile.direction,
                    profile.invertTapZones, profile.mirrorX, profile.mirrorY,
                )
                val color = when (action) {
                    ReaderNavDecision.FORWARD -> next
                    ReaderNavDecision.BACKWARD -> previous
                    else -> continue
                }
                drawRect(color, Offset(x * cell.width, y * cell.height), cell)
            }
        }
    }
    if (intro && options.showMode) {
        val label = when (profile.mode) {
            ComicReadingMode.PAGED_LTR -> Res.string.book_reader_mode_ltr
            ComicReadingMode.PAGED_RTL -> Res.string.book_reader_mode_rtl
            ComicReadingMode.PAGED_VERTICAL -> Res.string.comic_vertical
            ComicReadingMode.WEBTOON -> Res.string.book_reader_mode_webtoon
            ComicReadingMode.WEBTOON_GAPS -> Res.string.book_reader_mode_webtoon_gaps
        }
        Text(stringResource(label), Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.8f)).padding(12.dp), Color.White)
    }
    if (!controls && options.showNumber) {
        Text(
            stringResource(Res.string.book_reader_page_indicator, page + 1, count),
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(8.dp)
                .background(Color.Black.copy(alpha = 0.65f)).padding(horizontal = 8.dp, vertical = 4.dp),
            color = Color.White, style = MaterialTheme.typography.labelSmall,
        )
    }
    val jump by rememberUpdatedState(seek)
    if (controls && profile.rail != PageRail.OFF && count > 1) {
        val rail = if (profile.rail == PageRail.LEFT) Alignment.CenterStart else Alignment.CenterEnd
        var preview by remember(count) { mutableStateOf<Int?>(null) }
        Canvas(
            Modifier.align(rail).width(48.dp).fillMaxHeight(options.railHeight / 100f)
                .pointerInput(count) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        try {
                            do {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                preview = railPage(change.position.y, size.height, count)
                                change.consume()
                                if (!change.pressed) {
                                    jump(checkNotNull(preview))
                                    break
                                }
                            } while (true)
                        } finally { preview = null }
                    }
                },
        ) {
            drawLine(Color.Black, Offset(center.x, 0f), Offset(center.x, size.height), 6.dp.toPx())
            drawLine(Color.White, Offset(center.x, 0f), Offset(center.x, size.height), 2.dp.toPx())
            drawCircle(Color.White, 8.dp.toPx(), Offset(center.x, size.height * (preview ?: page) / (count - 1)))
        }
    }
    if (options.flash != PageFlash.OFF) {
        var previous by remember { mutableIntStateOf(position) }
        var turns by remember { mutableIntStateOf(0) }
        var flash by remember { mutableStateOf<Color?>(null) }
        LaunchedEffect(position, options.flash) {
            flash = null
            if (previous == position) return@LaunchedEffect
            previous = position
            turns++
            if (turns % options.flashInterval != 0) return@LaunchedEffect
            flash = if (options.flash == PageFlash.BLACK) Color.Black else Color.White
            if (options.flash == PageFlash.WHITE_BLACK) {
                delay(options.flashMillis / 2L)
                flash = Color.Black
                delay(options.flashMillis / 2L)
            } else delay(options.flashMillis.toLong())
            flash = null
        }
        flash?.let { Box(Modifier.fillMaxSize().background(it)) }
    }
}

internal fun railPage(y: Float, height: Int, count: Int): Int =
    ((y / height.coerceAtLeast(1)).coerceIn(0f, 1f) * (count - 1).coerceAtLeast(0)).roundToInt()
