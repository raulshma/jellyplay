package com.raulshma.jellyplay.desktop

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowsMaximize
import com.composables.icons.tabler.outline.GripHorizontal
import com.composables.icons.tabler.outline.PlayerPause
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.PlayerSkipForward
import com.composables.icons.tabler.outline.RewindBackward10
import com.composables.icons.tabler.outline.RewindForward10
import com.composables.icons.tabler.outline.X
import com.raulshma.jellyplay.core.data.playback.PipAction
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.feature.player.video.DesktopPipController
import com.raulshma.jellyplay.feature.player.video.DesktopPipVideoPane
import com.raulshma.jellyplay.feature.player.video.rememberDesktopPipStrings
import java.awt.GraphicsEnvironment
import java.awt.MouseInfo
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * Always-on-top, frameless, aspect-locked floating mini-PiP window for Desktop.
 *
 * Mounts as a sibling Compose [Window] inside [ApplicationScope] whenever
 * [DesktopPipController.isInPipMode] is true and a [DesktopPipSurfaceBinding]
 * is attached. Supports smooth drag-to-move with magnetic corner snap on
 * release, bottom-right aspect-locked resizing, double-click return to main
 * window, and hover transport controls routed through [PipAction].
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun ApplicationScope.DesktopPipWindow(
    controller: DesktopPipController,
    pipWindowRef: AtomicReference<java.awt.Window?>,
) {
    val isInPipMode by controller.isInPipMode.collectAsState()
    val binding by controller.activeSurface.collectAsState()
    if (!isInPipMode || binding == null) return

    val isPlaying by controller.isPlaying.collectAsState()
    val hasNext by controller.hasNext.collectAsState()
    val aspectRatio by controller.aspectRatio.collectAsState()

    val screenBounds = remember { readDesktopWorkAreaBounds() }
    var targetWidthDp by remember { mutableIntStateOf(DesktopPipSnapMath.DEFAULT_WIDTH_DP) }
    val lockedSize = remember(targetWidthDp, aspectRatio) {
        DesktopPipSnapMath.computeAspectLockedSize(targetWidthDp, aspectRatio)
    }
    val initialOrigin = remember(screenBounds) {
        DesktopPipSnapMath.defaultCornerOrigin(lockedSize, screenBounds)
    }
    val windowState = rememberWindowState(
        width = lockedSize.width.dp,
        height = lockedSize.height.dp,
        position = WindowPosition(initialOrigin.x.dp, initialOrigin.y.dp),
    )

    // Keep window dimensions aspect-locked whenever the video aspect ratio or resize width changes.
    LaunchedEffect(lockedSize) {
        windowState.size = DpSize(lockedSize.width.dp, lockedSize.height.dp)
        val currentPos = windowState.position
        if (currentPos is WindowPosition.Absolute) {
            val clamped = DesktopPipSnapMath.clampToScreen(
                origin = PipWindowOrigin(currentPos.x.value.roundToInt(), currentPos.y.value.roundToInt()),
                size = lockedSize,
                screen = readDesktopWorkAreaBounds(),
            )
            windowState.position = WindowPosition(clamped.x.dp, clamped.y.dp)
        }
    }

    var isHovered by remember { mutableStateOf(false) }

    Window(
        onCloseRequest = { controller.dismissPip() },
        state = windowState,
        title = "JellyPlay PiP",
        undecorated = true,
        resizable = false,
        alwaysOnTop = true,
        onPreviewKeyEvent = { event ->
            if (event.type != KeyEventType.KeyDown) {
                false
            } else {
                when (event.key) {
                    Key.Spacebar -> {
                        controller.dispatchAction(if (isPlaying) PipAction.PAUSE else PipAction.PLAY)
                        true
                    }
                    Key.Escape -> {
                        controller.exitPip(restoreMainWindow = true)
                        true
                    }
                    Key.DirectionLeft -> {
                        controller.dispatchAction(PipAction.SKIP_BACKWARD)
                        true
                    }
                    Key.DirectionRight -> {
                        controller.dispatchAction(PipAction.SKIP_FORWARD)
                        true
                    }
                    else -> false
                }
            }
        },
    ) {
        DisposableEffect(window) {
            pipWindowRef.set(window)
            onDispose {
                pipWindowRef.compareAndSet(window, null)
            }
        }

        Surface(
            shape = ShapeCache.smooth12,
            color = Color.Black,
            border = LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, Color.White.copy(alpha = 0.18f))),
            modifier = Modifier
                .fillMaxSize()
                .clip(ShapeCache.smooth12)
                .onPointerEvent(PointerEventType.Enter) { isHovered = true }
                .onPointerEvent(PointerEventType.Exit) { isHovered = false },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { controller.exitPip(restoreMainWindow = true) },
                        )
                    }
                    .pointerInput(lockedSize) {
                        var startMouseX = 0
                        var startMouseY = 0
                        var startWinX = 0
                        var startWinY = 0
                        detectDragGestures(
                            onDragStart = {
                                val pointer = MouseInfo.getPointerInfo()?.location
                                if (pointer != null) {
                                    startMouseX = pointer.x
                                    startMouseY = pointer.y
                                    startWinX = window.x
                                    startWinY = window.y
                                }
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val pointer = MouseInfo.getPointerInfo()?.location ?: return@detectDragGestures
                                val nextX = startWinX + (pointer.x - startMouseX)
                                val nextY = startWinY + (pointer.y - startMouseY)
                                val clamped = DesktopPipSnapMath.clampToScreen(
                                    origin = PipWindowOrigin(nextX, nextY),
                                    size = lockedSize,
                                    screen = readDesktopWorkAreaBounds(),
                                )
                                windowState.position = WindowPosition(clamped.x.dp, clamped.y.dp)
                            },
                            onDragEnd = {
                                val snapped = DesktopPipSnapMath.snapToNearestCorner(
                                    origin = PipWindowOrigin(window.x, window.y),
                                    size = lockedSize,
                                    screen = readDesktopWorkAreaBounds(),
                                )
                                windowState.position = WindowPosition(snapped.x.dp, snapped.y.dp)
                            },
                        )
                    },
            ) {
                DesktopPipVideoPane(
                    surface = binding!!.surface,
                    playingFlow = binding!!.playingFlow,
                    playbackStateFlow = binding!!.playbackStateFlow,
                    modifier = Modifier.fillMaxSize(),
                )

                AnimatedVisibility(
                    visible = isHovered,
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                    exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val pipStrings = rememberDesktopPipStrings()
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Top bar: return to main window + close PiP
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent),
                                    ),
                                )
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            PipOverlayIconButton(
                                icon = Tabler.Outline.ArrowsMaximize,
                                contentDescription = pipStrings.returnToWindow,
                                onClick = { controller.exitPip(restoreMainWindow = true) },
                            )
                            PipOverlayIconButton(
                                icon = Tabler.Outline.X,
                                contentDescription = pipStrings.closePip,
                                onClick = { controller.dismissPip() },
                            )
                        }

                        // Bottom bar: transport controls + aspect-locked resize grip
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                                    ),
                                )
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        ) {
                            Row(
                                modifier = Modifier.align(Alignment.Center),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PipOverlayIconButton(
                                    icon = Tabler.Outline.RewindBackward10,
                                    contentDescription = pipStrings.skipBack,
                                    onClick = { controller.dispatchAction(PipAction.SKIP_BACKWARD) },
                                )
                                PipOverlayIconButton(
                                    icon = if (isPlaying) Tabler.Outline.PlayerPause else Tabler.Outline.PlayerPlay,
                                    contentDescription = if (isPlaying) pipStrings.pause else pipStrings.play,
                                    onClick = {
                                        controller.dispatchAction(
                                            if (isPlaying) PipAction.PAUSE else PipAction.PLAY,
                                        )
                                    },
                                )
                                PipOverlayIconButton(
                                    icon = Tabler.Outline.RewindForward10,
                                    contentDescription = pipStrings.skipForward,
                                    onClick = { controller.dispatchAction(PipAction.SKIP_FORWARD) },
                                )
                                if (hasNext) {
                                    PipOverlayIconButton(
                                        icon = Tabler.Outline.PlayerSkipForward,
                                        contentDescription = pipStrings.nextEpisode,
                                        onClick = { controller.dispatchAction(PipAction.NEXT) },
                                    )
                                }
                            }

                            // Bottom-right aspect-locked resize grip
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(22.dp)
                                    .pointerInput(aspectRatio) {
                                        var startMouseX = 0
                                        var startWidth = targetWidthDp
                                        detectDragGestures(
                                            onDragStart = {
                                                startMouseX = MouseInfo.getPointerInfo()?.location?.x ?: 0
                                                startWidth = targetWidthDp
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val currentX = MouseInfo.getPointerInfo()?.location?.x ?: return@detectDragGestures
                                                targetWidthDp = (startWidth + (currentX - startMouseX))
                                                    .coerceIn(
                                                        DesktopPipSnapMath.MIN_WIDTH_DP,
                                                        DesktopPipSnapMath.MAX_WIDTH_DP,
                                                    )
                                            },
                                        )
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Tabler.Outline.GripHorizontal,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.65f),
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PipOverlayIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(32.dp)
            .clip(CircleShape),
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color.Black.copy(alpha = 0.35f),
            contentColor = Color.White,
        ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(18.dp),
        )
    }
}

private fun readDesktopWorkAreaBounds(): PipScreenBounds = runCatching {
    val rect = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
    PipScreenBounds(x = rect.x, y = rect.y, width = rect.width, height = rect.height)
}.getOrElse {
    PipScreenBounds(x = 0, y = 0, width = 1920, height = 1080)
}
