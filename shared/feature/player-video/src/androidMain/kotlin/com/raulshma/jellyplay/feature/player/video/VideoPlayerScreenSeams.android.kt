package com.raulshma.jellyplay.feature.player.video

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.raulshma.jellyplay.core.data.cast.CastSessionEvent
import com.raulshma.jellyplay.core.data.playback.FrameRateMatcher
import com.raulshma.jellyplay.core.model.RefreshRateMode
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.ui.player.findActivity
import com.raulshma.jellyplay.feature.player.video.components.CastButton
import com.raulshma.jellyplay.feature.player.video.components.MpvSubtitleOverlay
import com.raulshma.jellyplay.feature.player.video.engine.AndroidSurfaceProvider
import com.raulshma.jellyplay.feature.player.video.engine.MediaEngine
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Android actuals for the commonMain [VideoPlayerScreen] platform seams
 * Every body here is the screen's pre-split inline code, moved
 * verbatim — the transforms are call-shape only (Activity/Context acquired
 * inside the actuals, android.net.Uri stringified at the boundary).
 */

// ── Host window ────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal actual fun playerSystemGestureTopInsetPx(): Float {
    val density = LocalDensity.current
    // Immersive mode can report no gesture inset. Preserve a minimum band
    // even then, and honor larger system/status-bar insets on other devices.
    return maxOf(
        with(density) { 32.dp.toPx() },
        WindowInsets.statusBarsIgnoringVisibility.getTop(density).toFloat(),
        WindowInsets.systemGestures.getTop(density).toFloat(),
    )
}

/** Wraps the host [Activity]; a null activity (no window yet) no-ops every op. */
private class AndroidPlayerWindowOps(private val activity: Activity?) : PlayerWindowOps {

    private inline fun ifAlive(block: (Activity) -> Unit) {
        val act = activity ?: return
        if (!act.isDestroyed && !act.isFinishing) block(act)
    }

    private fun hideSystemBarsInternal(act: Activity) {
        val window = act.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override val isInPipMode: Boolean
        get() = activity?.isInPictureInPictureMode == true

    override fun hideSystemBars() {
        activity?.let { hideSystemBarsInternal(it) }
    }

    override fun showSystemBars() {
        ifAlive { act ->
            val window = act.window
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun setKeepScreenOn(enabled: Boolean) {
        ifAlive {
            if (enabled) {
                it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                it.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    override fun readWindowBrightness(): Float =
        activity?.window?.attributes?.screenBrightness ?: -1f

    override fun writeWindowBrightness(level: Float) {
        activity?.let { act ->
            val layout = act.window.attributes
            layout.screenBrightness = level
            act.window.attributes = layout
        }
    }

    override fun restoreWindowBrightness(restored: Float) {
        ifAlive { act ->
            val layout = act.window.attributes
            layout.screenBrightness =
                if (restored >= 0f) restored
                else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            act.window.attributes = layout
        }
    }

    override fun applyWindowBrightness(level: Float) {
        ifAlive { act ->
            val layout = act.window.attributes
            layout.screenBrightness = level
            act.window.attributes = layout
        }
    }

    override fun readMusicStreamVolume(): Pair<Int, Int> {
        val am = activity?.getSystemService(android.content.Context.AUDIO_SERVICE)
            as? android.media.AudioManager ?: return 0 to 0
        return am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) to
            am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
    }

    override fun setMusicStreamVolume(volume: Int) {
        val am = activity?.getSystemService(android.content.Context.AUDIO_SERVICE)
            as? android.media.AudioManager ?: return
        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, volume, 0)
    }

    override fun performConfirmHaptic() {
        activity?.let { act ->
            val view = act.window.decorView
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            } else {
                @Suppress("DEPRECATION")
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
    }

    private fun lockConstant(mode: PlayerOrientationLock): Int = when (mode) {
        PlayerOrientationLock.SENSOR_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        PlayerOrientationLock.SENSOR_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        PlayerOrientationLock.SENSOR -> ActivityInfo.SCREEN_ORIENTATION_SENSOR
        PlayerOrientationLock.LOCKED_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        PlayerOrientationLock.LOCKED_PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        PlayerOrientationLock.TV_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        PlayerOrientationLock.USER -> ActivityInfo.SCREEN_ORIENTATION_USER
        PlayerOrientationLock.USER_LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_USER_LANDSCAPE
        PlayerOrientationLock.UNSPECIFIED -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    override fun recordOrientationIntent(intent: PlayerOrientationLock) {
        (activity as? PlayerOrientationHost)?.onPlayerOrientationIntentChanged(intent)
    }

    override fun lockOrientation(mode: PlayerOrientationLock) {
        // Record first — the semantic intent stays current even while docked
        // (the host ignores docked records when a pre-PiP stash exists); only
        // the window WRITE is suppressed below.
        recordOrientationIntent(mode)
        // Issue #11: never write a fixed orientation request while the
        // activity is docked in PiP — a fixed request held while the task
        // floats puts it in the fixed-rotation conflict the WM "resolves" by
        // CLOSING the activity (the pref-flip teardown). The docked intent
        // record is kept for the expand restore instead.
        if (activity?.isInPictureInPictureMode == true) return
        ifAlive { it.requestedOrientation = lockConstant(mode) }
    }

    override fun toggleOrientation(preferLockedLandscape: Boolean) {
        activity?.let { act ->
            // The direction reads the PHYSICAL configuration, not
            // requestedOrientation: after a failed PiP restore the request is
            // UNSPECIFIED ("not portrait" under the old read) while the
            // window is actually portrait — the "no option to switch back to
            // landscape" symptom of issue #186. The next semantic intent is
            // recorded BEFORE the write so a PiP entry in the same instant
            // still stashes the target orientation.
            val currentlyPortrait =
                act.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            val next = if (currentlyPortrait) {
                // Resolve the configured default landscape mode so the toggle
                // is symmetric: portrait ↔ the user's preferred landscape,
                // rather than drifting between LANDSCAPE and SENSOR_LANDSCAPE.
                if (preferLockedLandscape) PlayerOrientationLock.LOCKED_LANDSCAPE
                else PlayerOrientationLock.SENSOR_LANDSCAPE
            } else {
                PlayerOrientationLock.LOCKED_PORTRAIT
            }
            recordOrientationIntent(next)
            if (!act.isInPictureInPictureMode) {
                act.requestedOrientation = lockConstant(next)
            }
        }
    }

    override fun matchFrameRate(
        frameRate: Float?,
        targetWidth: Int?,
        targetHeight: Int?,
        mode: RefreshRateMode,
    ) {
        ifAlive {
            FrameRateMatcher.matchFrameRate(
                activity = it,
                frameRate = frameRate,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                mode = mode,
            )
        }
    }

    override fun restoreFrameRateMode() {
        ifAlive { FrameRateMatcher.restoreOriginalMode(it) }
    }

    override fun restoreOnPlayerExit(orientation: PlayerOrientationLock) {
        // Clear the semantic intent first — the player is leaving
        // composition, so no PiP dock/restore may resurrect a stale intent
        // into the next session. The window-request teardown below is
        // unchanged.
        recordOrientationIntent(PlayerOrientationLock.UNSPECIFIED)
        ifAlive {
            it.requestedOrientation = lockConstant(orientation)
            it.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            // Restore OS-default brightness when leaving the player; otherwise a
            // gesture-set level persists on the host window after the screen exits.
            val layout = it.window.attributes
            layout.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            it.window.attributes = layout
            val window = it.window
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        restoreFrameRateMode()
    }
}

@Composable
actual fun rememberPlayerWindowOps(): PlayerWindowOps {
    val activity = LocalContext.current.findActivity()
    return remember(activity) { AndroidPlayerWindowOps(activity) }
}

/**
 * STREAM_MUSIC volume nudge for the hardware-keyboard shortcuts — the
 * screen's pre-split `adjustStreamMusicVolume` verbatim.
 */
@Composable
internal actual fun rememberStreamVolumeAdjuster(): (up: Boolean) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { up: Boolean ->
            val am = context.getSystemService(android.content.Context.AUDIO_SERVICE)
                as? android.media.AudioManager
            if (am != null) {
                val direction = if (up) {
                    android.media.AudioManager.ADJUST_RAISE
                } else {
                    android.media.AudioManager.ADJUST_LOWER
                }
                am.adjustStreamVolume(
                    android.media.AudioManager.STREAM_MUSIC,
                    direction,
                    android.media.AudioManager.FLAG_SHOW_UI,
                )
            }
        }
    }
}

@Composable
internal actual fun rememberHasHardwareKeyboard(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        context.resources.configuration.keyboard != android.content.res.Configuration.KEYBOARD_NOKEYS &&
            context.resources.configuration.hardKeyboardHidden !=
            android.content.res.Configuration.HARDKEYBOARDHIDDEN_YES
    }
}

/**
 * Android keeps the at-HEAD focus timing: the keyboard layer's focus is
 * requested only on the controls-hidden edge (the screen's focus-request
 * effect), so this desktop-only grab stays a no-op here and phone/TV
 * behavior is byte-identical to HEAD.
 */
internal actual fun grabsKeyboardFocusWithControlsVisible(): Boolean = false

/**
 * The performance-profile surface (issue #186 §5.11) is Android-only in v1 —
 * the AUTO detector probes Android signals (the classifier's SoC/RAM/decoder
 * inputs); every Android host (phone + TV) offers the sheet section.
 */
internal actual fun performanceProfileAvailable(): Boolean = true

/**
 * Focus diagnostic: logcat under `JellyPlayFocus` while the harness gate is
 * armed (`jellyplay.harness.enabled=true` — the desktop actual's zero-cost
 * gate, same property, so one flag speaks on both platforms), silent on every
 * normal boot. The TV-key report supplied clean logcat; these lines make
 * the Compose-side focus story (grab attempts, layer focus transitions, sink
 * installs) part of the next field report.
 */
internal actual fun harnessFocusDiag(message: String) {
    if (System.getProperty("jellyplay.harness.enabled")?.equals("true", ignoreCase = true) == true) {
        android.util.Log.d("JellyPlayFocus", message)
    }
}

/**
 * Deterministic Android key delivery: delegate to [AndroidPlayerKeyBridge].
 * PlayerActivity.dispatchKeyEvent offers every key the normal dispatch chain
 * did not consume (the null-focus case) to the bridge — the Android half of
 * the fix.
 */
internal actual fun installPlayerKeySink(sink: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)?) {
    AndroidPlayerKeyBridge.install(sink)
}

internal actual fun uninstallPlayerKeySink(expected: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)?) {
    AndroidPlayerKeyBridge.uninstall(expected)
}

@Composable
internal actual fun rememberIsPortraitOrientation(): Boolean =
    LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT

// ── Document picker ────────────────────────────────────────────────────────

@Composable
internal actual fun rememberDocumentPicker(
    mimeTypes: Array<String>,
    onResult: (String?) -> Unit,
): () -> Unit {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: android.net.Uri? ->
        onResult(uri?.toString())
    }
    return remember(launcher) { { launcher.launch(mimeTypes) } }
}

internal actual fun pickedDocumentDisplayName(uriString: String): String? =
    // Decoded last segment — HEAD's `Uri.lastPathSegment` semantics, preserved
    // so percent-encoded SAF names never reach the subtitle track label.
    runCatching { android.net.Uri.parse(uriString).lastPathSegment }
        .getOrNull()
        ?.substringAfterLast('/')

@Composable
internal actual fun SyncDesktopPipAutoEnter(enabled: Boolean) {
    // Desktop floating mini-PiP only; Android uses Activity system PiP.
}

// ── Bitmaps ────────────────────────────────────────────────────────────────

actual typealias PlatformBitmap = android.graphics.Bitmap

actual fun PlatformBitmap.asPlatformImageBitmap(): ImageBitmap = asImageBitmap()

// ── Cast chrome ────────────────────────────────────────────────────────────

/**
 * The Android route-button projection over the legacy discovery/connect
 * manager (the seam adapter's delegate): the click arm requests the route
 * picker and the [PlatformCastButton] actual renders it from the request.
 * The legacy surface stays behind this class — the chrome consumes only the
 * commonMain CastRouteButton members.
 */
internal class AndroidCastRouteButton(
    val legacy: com.raulshma.jellyplay.core.data.cast.CastManager,
) : com.raulshma.jellyplay.feature.player.video.session.CastRouteButton {
    override val isAvailable: Boolean get() = true

    /** The picker request the button composable observes (the click arm's arm). */
    val pickerRequested = kotlinx.coroutines.flow.MutableStateFlow(false)

    override val onClick: () -> Unit = { pickerRequested.value = true }
}

internal actual fun VideoPlayerViewModel.platformCastRouteButton(): com.raulshma.jellyplay.feature.player.video.session.CastRouteButton? =
    // The legacy surface through the SESSION's seam adapter (the VM's ctor
    // param is private since the cast-chrome ownership closure — the session
    // is the in-module holder).
    (playbackSession.castManager as? AndroidCastManager)?.delegate?.let(::AndroidCastRouteButton)

@Composable
internal actual fun rememberCastDisconnect(viewModel: VideoPlayerViewModel): () -> Unit {
    val context = LocalContext.current
    return remember(context, viewModel) {
        { viewModel.androidCast.disconnect(context) }
    }
}

internal actual fun CoroutineScope.launchPlatformCastSessionEvents(viewModel: VideoPlayerViewModel) {
    launch {
        viewModel.androidCast.castSessionEvents.collect { event ->
            // The transport commands live on the common PlayerCastController
            // surface the androidCast seam narrows to — no session reach here.
            when (event) {
                is CastSessionEvent.Connected -> viewModel.androidCast.castToDevice()
                is CastSessionEvent.Disconnected -> viewModel.androidCast.onCastDisconnected()
            }
        }
    }
}

@Composable
internal actual fun PlatformCastButton(routeButton: com.raulshma.jellyplay.feature.player.video.session.CastRouteButton) {
    if (routeButton is AndroidCastRouteButton) {
        CastButton(routeButton = routeButton)
    }
}

// ── Engine surfaces ────────────────────────────────────────────────────────

@Composable
internal actual fun EngineVideoSurface(
    engine: MediaEngine?,
    effectiveZoom: Float,
    onSurfaceCreated: (Any?) -> Unit,
    onSurfaceUpdate: () -> Unit,
    onBoundsChanged: (Int, Int, Int, Int) -> Unit,
) {
    // The commonMain call site composes this seam unconditionally
    // (engine may still be null — the desktop SwingPanel host must mount
    // before the engine exists; see PlatformVideoSurfaceSeam). Android renders
    // nothing while null, exactly what the former screen-side
    // `engine != null` guard did, and keeps the per-engine view lifetime the
    // old screen-side key(currentEngine) provided: a fresh surface view per
    // engine instance, released with it.
    val currentEngine = engine ?: return
    key(currentEngine) {
        AndroidView(
            factory = { ctx ->
                val view = (currentEngine as? AndroidSurfaceProvider)?.createSurfaceView(ctx)
                    // Non-View-surface engine (desktop-style, impossible on Android
                    // today): empty surface, audio-only playback continues.
                    ?: android.view.View(ctx)
                // TV-key hardening: the engine's View must never participate
                // in focus. media3's PlayerView is focusable by default (its
                // constructor calls setFocusable(true)) and a View-level focus
                // owner outside Compose swallows every key before Compose's
                // dispatch ever runs — the same all-keys-dead symptom as the
                // null-focus case. isFocusable=false alone is the portable
                // suppression: focus search skips non-focusable views, and the
                // View#descendantFocusability API this used to also block is
                // REMOVED from the API-37 android.jar (the player's engine
                // children — AspectRatioFrameLayout/SubtitleView with
                // useController=false — are non-focusable containers anyway).
                // The surface takes no key or touch interaction, so free.
                view.isFocusable = false
                view.isFocusableInTouchMode = false
                onSurfaceCreated(view)
                view
            },
            update = { _ ->
                onSurfaceUpdate()
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = effectiveZoom
                    scaleY = effectiveZoom
                }
                // Track the surface's window bounds so the Activity can
                // supply a source-rect hint for a seamless PiP enter
                // animation (the screen gates the PiP-mode case).
                .onGloballyPositioned { coords ->
                    val r = coords.boundsInWindow()
                    onBoundsChanged(r.left.toInt(), r.top.toInt(), r.right.toInt(), r.bottom.toInt())
                },
        )
    }
}

@Composable
internal actual fun NativePinnedSubtitleHost(engine: MediaEngine) {
    AndroidView(
        factory = { ctx ->
            android.widget.FrameLayout(ctx).apply {
                layoutParams = android.view.ViewGroup.LayoutParams(
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                    android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                )
            }.also { host -> (engine as? AndroidSurfaceProvider)?.setExternalSubtitleHost(host) }
        },
        onRelease = { (engine as? AndroidSurfaceProvider)?.setExternalSubtitleHost(null) },
        // Sibling of the zoomed video — explicitly NOT in a
        // graphicsLayer, so it stays pinned to the screen.
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
internal actual fun ZoomedSubtitleOverlayHost(
    liveCueFlow: kotlinx.coroutines.flow.StateFlow<CharSequence?>,
    style: SubtitleStyle,
    viewModel: VideoPlayerViewModel,
) {
    val cue by liveCueFlow.collectAsStateWithLifecycle()
    MpvSubtitleOverlay(
        cue = cue,
        style = style,
        fontProvider = viewModel.androidFontProvider,
    )
}

internal actual fun requestVideoFrameCapture(
    surfaceView: Any?,
    engine: MediaEngine?,
    titleHint: String,
    onMessage: (String) -> Unit,
) {
    // PixelCopy needs the attached View; engine is desktop-only routing and
    // is ignored here. The null guard keeps a (narrow) engine-before-surface
    // window from NPE-ing — the caller historically gated on the view alone.
    val view = surfaceView as? android.view.View ?: run {
        onMessage("Capture failed: player surface not ready")
        return
    }
    ScreenshotSaver.capture(
        surfaceView = view,
        titleHint = titleHint,
    ) { result ->
        onMessage(
            when (result) {
                is ScreenshotSaver.Result.Saved ->
                    "Frame saved to Pictures/JellyPlay (${result.width}×${result.height})"
                is ScreenshotSaver.Result.Failed ->
                    "Capture failed: ${result.reason}"
            }
        )
    }
}
