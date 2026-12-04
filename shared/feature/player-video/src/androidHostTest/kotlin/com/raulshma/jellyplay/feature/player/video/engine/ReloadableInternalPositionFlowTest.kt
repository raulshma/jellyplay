package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.model.TrackType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows
import java.time.Duration

/**
 * Regression suite for [ReloadablePlayerEngine.internalPositionFlow] and
 * [ReloadablePlayerEngine.positionFlowWithTicker] across `release()` -> `load()`
 * cycles and concurrent internal subscribers.
 *
 * Pins the PR #236 ExoPlayer frozen-seekbar root cause at the base layer:
 *  - A pre-load subscriber (e.g. `DiagnosticsTelemetry` on `engineFlow`) that
 *    attaches before `load()` runs `release()`-as-reset must NOT pin
 *    `internalPositionFlow` onto a dead `engineScope` generation.
 *  - Multiple internal subscribers must share ONE active upstream `positionFlow`
 *    collection (one `EnginePositionTicker`) per live generation.
 *  - Terminal `release()` without a subsequent `load()` stops ticks and does
 *    not revive `engineScope`.
 */
@RunWith(AndroidJUnit4::class)
class ReloadableInternalPositionFlowTest {

    private class Harness(context: Context) : ReloadablePlayerEngine(context) {
        override val capabilities: EngineCapabilities = EngineCapabilities()
        override val displayName: String = "InternalPositionHarness"
        override val durationMs: Long get() = 600_000L

        var ready: Boolean = false
        var pos: Long = 0L
        var activeUpstreamCount: Int = 0
        var totalUpstreamStarts: Int = 0

        override val currentPositionMs: Long get() = pos

        override val positionFlow: Flow<Long> = positionFlowWithTicker(
            isReady = { ready },
            onActive = { pos += 100L },
        )
            .onStart {
                activeUpstreamCount++
                totalUpstreamStarts++
            }
            .onCompletion {
                activeUpstreamCount--
            }

        fun setPlaying(value: Boolean) {
            _isPlaying.value = value
        }

        fun setPolling(ms: Long) {
            setPollingIntervalMs(ms)
        }

        override fun load(request: PlaybackRequest) {
            // Mirror ExoPlayerEngine.load()'s rebuild path: release-as-reset
            // cancels the prior generation, then load() initializes and revives.
            release()
            pos = request.startPositionMs
            ready = true
            ensureLiveEngineScope()
        }

        override fun play() {
            _isPlaying.value = true
        }

        override fun pause() {
            _isPlaying.value = false
        }

        override fun stop() {
            _isPlaying.value = false
        }

        override fun release() {
            ready = false
            _isPlaying.value = false
            engineScope.cancel()
        }

        override fun seekTo(positionMs: Long) {
            pos = positionMs.coerceAtLeast(0L)
        }

        override fun applyNativeVolume(normalized: Float) {}
        override fun readNativeVolume(): Float? = 1f
        override fun nativeVolumeRestore(muted: Boolean): PlaybackVolumePolicy.NativeVolumeRestore =
            PlaybackVolumePolicy.NativeVolumeRestore.LEAVE_UNCHANGED
        override fun applySubtitleStyle(style: SubtitleStyle) {}
        override fun selectTrack(type: TrackType, index: Int) {}
        override fun setMaxVideoBitrate(bps: Int?) {}
        override fun setAspectRatio(ratio: AspectRatio) {}
        override val audioSessionId: Int get() = -1
        override val playbackSpeed: Float get() = 1f
        override fun setPlaybackSpeed(speed: Float) {}
        override val volume: Float get() = 1f
        override fun onConfigChanged(oldConfig: EngineConfig, newConfig: EngineConfig) {}
    }

    private fun newHarness(): Harness =
        Harness(ApplicationProvider.getApplicationContext()).apply {
            setPolling(100L)
        }

    private fun request(startPositionMs: Long = 0L) = PlaybackRequest(
        uri = "https://jellyfin.invalid/videos/1/stream.mp4",
        title = "internal-position-test",
        startPositionMs = startPositionMs,
    )

    @Test
    fun preLoadAndPostLoadSubscribers_shareOneTicker_andAdvanceAfterLoadReset() {
        val h = newHarness()
        val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val preLoadPositions = mutableListOf<Long>()
        val postLoadPositions = mutableListOf<Long>()

        try {
            // DiagnosticsTelemetry-style subscriber attaches immediately when the
            // engine is published, BEFORE load() (ready=false) and BEFORE the
            // internal release()-as-reset runs.
            collectorScope.launch {
                h.internalPositionFlow.collect { preLoadPositions += it }
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            assertEquals(1, h.activeUpstreamCount)

            // load() cancels the initial scope generation via release(), initializes
            // at 10_000ms, and revives engineScope.
            h.load(request(startPositionMs = 10_000L))
            h.setPlaying(true)

            // PlaybackProgressReporter-style subscriber attaches after load() settles.
            collectorScope.launch {
                h.internalPositionFlow.collect { postLoadPositions += it }
            }
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(650L))

            assertEquals(
                "concurrent internal subscribers must share a single upstream ticker",
                1,
                h.activeUpstreamCount,
            )
            assertTrue(
                "pre-load subscriber must survive load()'s release-as-reset and advance, got $preLoadPositions",
                preLoadPositions.last() > 10_000L,
            )
            assertTrue(
                "post-load subscriber (seekbar) must receive advancing positions, got $postLoadPositions",
                postLoadPositions.last() > 10_000L,
            )
        } finally {
            collectorScope.cancel()
            h.release()
        }
    }

    @Test
    fun directPositionFlow_survivesReleaseAndLoadReset() {
        val h = newHarness()
        val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val positions = mutableListOf<Long>()

        try {
            collectorScope.launch {
                h.positionFlow.collect { positions += it }
            }
            Shadows.shadowOf(Looper.getMainLooper()).idle()

            h.load(request(startPositionMs = 5_000L))
            h.setPlaying(true)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(650L))

            assertTrue(
                "direct positionFlow subscriber must resume advancing after release()+load(), got $positions",
                positions.last() > 5_000L,
            )
        } finally {
            collectorScope.cancel()
            h.release()
        }
    }

    @Test
    fun terminalRelease_stopsTickerWithoutReviving() {
        val h = newHarness()
        val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val positions = mutableListOf<Long>()

        try {
            h.load(request(startPositionMs = 1_000L))
            h.setPlaying(true)
            collectorScope.launch {
                h.internalPositionFlow.collect { positions += it }
            }
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(450L))
            assertTrue(positions.isNotEmpty())

            h.release()
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            val countAtRelease = positions.size

            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(600L))
            assertEquals(
                "terminal release() must stop the ticker and never revive until load()",
                countAtRelease,
                positions.size,
            )
            assertEquals(0, h.activeUpstreamCount)
        } finally {
            collectorScope.cancel()
        }
    }
}
