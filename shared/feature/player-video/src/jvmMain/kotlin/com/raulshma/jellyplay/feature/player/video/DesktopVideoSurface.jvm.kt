package com.raulshma.jellyplay.feature.player.video

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.PictureInPicture
import com.raulshma.jellyplay.feature.player.video.engine.MediaEngine
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_next_episode
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_pause
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_pip_active_title
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_pip_close
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_pip_return_to_window
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_pip_skip_back
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_pip_skip_forward
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_play
import com.sun.jna.Native
import java.awt.BorderLayout
import java.awt.Canvas
import java.awt.Color
import java.awt.event.HierarchyEvent
import javax.swing.JPanel
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.stringResource

/**
 * Desktop actual of the engine video-surface seam: a SwingPanel
 * hosting a heavyweight [Canvas] whose HWND mpv embeds into via `wid`.
 *
 *  dispatch: engines implementing [SoftwareFrameVideoSurface] (mpv
 * render-API software renderer) render through DesktopSoftwareVideoPane — a
 * plain Compose Canvas — when the machine's sw support smoke-passed; see that
 * pane for the pixel pipeline. The engine factory prefers that path EVERYWHERE
 * the probe passes (overlay/pointer fix), leaving the SwingPanel path below as
 * the Windows-only fallback for machines whose sw probe failed.
 *
 * Sizing: SwingPanel lays its child out to the composable's bounds and the
 * Canvas fills the wrapping JPanel (BorderLayout/CENTER), so window resizes
 * reach the embedded child window through AWT layout.
 *
 * Known desktop limitation of THIS fallback path (heavyweight z-order): the
 * native child window composites ABOVE all Compose content, so the overlay
 * controls render under the video while it plays and mouse clicks land on the
 * native window instead of the compose gesture layer (tap-to-toggle-controls
 * never fires). Keyboard paths (the non-TV shortcut layer, Esc back via the
 * shell) are unaffected; dialogs are separate OS windows. Machines on the
 * software-render pane are unaffected entirely — it sits inside the tree.
 *
 * [engine] is unused here by design: on desktop the wiring is inverted — the
 * surface publishes its HWND through [DesktopVideoSurfaceBridge] and the
 * engine factory (see apps/desktop) builds the per-session MpvDesktopEngine
 * with that handle. [onBoundsChanged] has no desktop consumer (no PiP), so
 * the PiP source-rect hint is never requested.
 *
 * Lifecycle (compose.desktop 1.11's SwingPanel has no onRelease hook): the
 * canvas + handle provider are remembered per composition, [register]/
 * [clear] bracket it in a [DisposableEffect], and a HierarchyListener clears
 * the provider too when AWT detaches the canvas without composition disposal
 * (window close). The bridge's identity guard makes both paths idempotent.
 *
 * Non-Windows JVMs register no handle — the desktop engine factory then
 * builds its engine without `wid` and the surface degrades to an empty
 * panel (audio-only path), mirroring the Android non-View-surface degrade.
 */
@Composable
internal actual fun EngineVideoSurface(
    engine: MediaEngine?,
    effectiveZoom: Float,
    onSurfaceCreated: (Any?) -> Unit,
    onSurfaceUpdate: () -> Unit,
    onBoundsChanged: (Int, Int, Int, Int) -> Unit,
) {
    //  dispatch: engines whose video output is CPU frame buffers (mpv
    // render-API software backend) host through the Compose Canvas pane instead — no child
    // window. Selected ONLY when the sw surface actually smoke-passed on this
    // machine's libmpv; every other engine keeps the exact SwingPanel/HWND
    // path below, byte-for-byte.
    val softwareSurface = engine as? SoftwareFrameVideoSurface
    if (engine != null &&
        softwareSurface != null &&
        DesktopVideoSurfaceBridge.isSoftwareVideoSurfaceSupported
    ) {
        val pipController = DesktopPipHostBridge.controller
        val isInPipMode by (pipController?.isInPipMode ?: remember { MutableStateFlow(false) })
            .collectAsState()

        DisposableEffect(softwareSurface, engine) {
            pipController?.registerSurface(
                DesktopPipSurfaceBinding(
                    surface = softwareSurface,
                    playingFlow = engine.isPlaying,
                    playbackStateFlow = engine.playbackState,
                ),
            )
            onDispose {
                pipController?.clearSurface(softwareSurface)
            }
        }

        Box(modifier = Modifier.fillMaxSize()) {
            DesktopSoftwareVideoPane(
                surface = softwareSurface,
                playingFlow = engine.isPlaying,
                // Drives the pane's paused-vs-idle tick policy: while ANYTHING is
                // loaded (non-IDLE, incl. ENDED keep-open) the pane keeps a 250 ms
                // watchdog so seek-while-paused repaints; when fully IDLE it stops
                // polling entirely.
                playbackStateFlow = engine.playbackState,
                effectiveZoom = effectiveZoom,
                onSurfaceCreated = onSurfaceCreated,
                onSurfaceUpdate = onSurfaceUpdate,
                pausedForPip = isInPipMode,
            )
            if (isInPipMode) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ComposeColor.Black.copy(alpha = 0.88f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Icon(
                            imageVector = Tabler.Outline.PictureInPicture,
                            contentDescription = null,
                            tint = ComposeColor.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = stringResource(Res.string.player_video_pip_active_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = ComposeColor.White,
                        )
                        FilledTonalButton(
                            onClick = { pipController?.exitPip(restoreMainWindow = false) },
                        ) {
                            Text(text = stringResource(Res.string.player_video_pip_return_to_window))
                        }
                    }
                }
            }
        }
        return
    }
    // SwingPanel/HWND host.: this composes BEFORE the engine exists
    // (engine == null) — mpv's `wid` is ctor-time, so the child window must be
    // realized while DesktopMpvPlayerEngineFactory waits for the handle; see
    // the commonMain seam KDoc for the full null-engine contract. The call
    // site is unconditional, so this remember slot holds the SAME Canvas
    // across the null → wid-engine transition: swapping the canvas after the
    // engine embedded into its HWND would destroy the embed target under a
    // playing session.
    val surface = remember {
        val canvas = Canvas()
        // The video area is expected black; the pre-engine mount below makes
        // this canvas visible BEFORE any engine exists, so keep the default
        // system control color from flashing through.
        canvas.background = Color.BLACK
        val handleProvider: () -> Long? = {
            // The Canvas must be displayable (added to the realized window)
            // before it has a native peer; until then there is no HWND.
            if (DesktopVideoSurfaceBridge.isWindowsVideoSurfaceSupported &&
                canvas.isDisplayable
            ) {
                try {
                    Native.getComponentPointer(canvas)
                        ?.let { ptr -> com.sun.jna.Pointer.nativeValue(ptr) }
                } catch (_: Throwable) {
                    null
                }
            } else {
                null
            }
        }
        canvas.addHierarchyListener { event ->
            if ((event.changeFlags and HierarchyEvent.DISPLAYABILITY_CHANGED.toLong()) != 0L &&
                !canvas.isDisplayable
            ) {
                DesktopVideoSurfaceBridge.clear(handleProvider)
            }
        }
        VideoSurface(canvas, handleProvider)
    }

    DisposableEffect(surface) {
        DesktopVideoSurfaceBridge.register(surface.handleProvider)
        onDispose {
            DesktopVideoSurfaceBridge.clear(surface.handleProvider)
            onSurfaceCreated(null)
        }
    }

    SwingPanel(
        background = androidx.compose.ui.graphics.Color.Black,
        factory = {
            onSurfaceCreated(surface.canvas)
            JPanel().apply {
                layout = BorderLayout()
                background = Color.BLACK
                add(surface.canvas, BorderLayout.CENTER)
            }
        },
        update = { _ ->
            onSurfaceUpdate()
        },
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = effectiveZoom
                scaleY = effectiveZoom
            },
    )
}

/** The composed surface pair: heavyweight canvas + its HWND read-back lambda. */
private class VideoSurface(
    val canvas: Canvas,
    val handleProvider: () -> Long?,
)

/** Localized labels resolved inside `:shared:feature:player-video` for the Desktop PiP window. */
data class DesktopPipStrings(
    val returnToWindow: String,
    val closePip: String,
    val skipBack: String,
    val skipForward: String,
    val play: String,
    val pause: String,
    val nextEpisode: String,
)

@Composable
fun rememberDesktopPipStrings(): DesktopPipStrings = DesktopPipStrings(
    returnToWindow = stringResource(Res.string.player_video_pip_return_to_window),
    closePip = stringResource(Res.string.player_video_pip_close),
    skipBack = stringResource(Res.string.player_video_pip_skip_back),
    skipForward = stringResource(Res.string.player_video_pip_skip_forward),
    play = stringResource(Res.string.player_video_play),
    pause = stringResource(Res.string.player_video_pause),
    nextEpisode = stringResource(Res.string.player_video_next_episode),
)
