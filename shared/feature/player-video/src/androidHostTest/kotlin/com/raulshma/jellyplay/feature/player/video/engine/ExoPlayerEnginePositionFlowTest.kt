package com.raulshma.jellyplay.feature.player.video.engine

import android.os.Looper
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows

/**
 * Regression suite for [ExoPlayerEngine.positionFlow] and
 * [ExoPlayerEngine.internalPositionFlow]:
 *
 * 1. Pre-load collection (`player == null`, e.g. `DiagnosticsTelemetry`
 *    subscribing on `engineFlow` before `load()`) must neither close
 *    prematurely nor pin `internalPositionFlow` to the pre-`load()`
 *    `engineScope` generation cancelled by `load()`'s internal `release()`.
 * 2. Post-load subscribers (`PlaybackProgressReporter` -> seek bar) must
 *    receive both the loaded start position and subsequent seeks.
 * 3. Reusing the same [ExoPlayerEngine] across a `load()` rebuild (new
 *    `ExoPlayer` instance) must keep delivering positions to both existing and
 *    newly attached subscribers.
 */
@RunWith(AndroidJUnit4::class)
class ExoPlayerEnginePositionFlowTest {

    private fun engine(): ExoPlayerEngine = ExoPlayerEngine(
        context = ApplicationProvider.getApplicationContext(),
        streamingOkHttpClient = OkHttpClient(),
        fontProvider = AndroidFontProvider(ApplicationProvider.getApplicationContext()),
    )

    private fun request(
        startPositionMs: Long,
        minBufferMs: Int = 15_000,
    ) = PlaybackRequest(
        uri = "https://jellyfin.invalid/videos/1/stream.mp4",
        title = "exo-position-flow",
        startPositionMs = startPositionMs,
        minBufferMs = minBufferMs,
    )

    private fun drainMainThread() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun preLoadSubscriber_doesNotFreezePostLoadOrExistingSeekbarStreams() {
        val engine = engine()
        val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val preLoadInternal = mutableListOf<Long>()
        val preLoadPublic = mutableListOf<Long>()
        val postLoadInternal = mutableListOf<Long>()

        try {
            // Reproduces DiagnosticsTelemetry subscribing on engineFlow while
            // player == null, before load() executes release()+build().
            collectorScope.launch {
                engine.internalPositionFlow.collect { preLoadInternal += it }
            }
            collectorScope.launch {
                engine.positionFlow.collect { preLoadPublic += it }
            }
            drainMainThread()

            engine.load(request(startPositionMs = 45_000L))
            drainMainThread()

            // Reproduces PlaybackProgressReporter.startPositionTracking()
            // subscribing after load() settles.
            collectorScope.launch {
                engine.internalPositionFlow.collect { postLoadInternal += it }
            }
            drainMainThread()

            assertTrue(
                "post-load internalPositionFlow must receive resume start position, got $postLoadInternal",
                45_000L in postLoadInternal,
            )
            assertTrue(
                "pre-load internalPositionFlow must rebind onto the loaded generation, got $preLoadInternal",
                45_000L in preLoadInternal,
            )
            assertTrue(
                "pre-load public positionFlow must survive player==null and release-as-reset, got $preLoadPublic",
                45_000L in preLoadPublic,
            )

            engine.seekTo(90_000L)
            drainMainThread()

            assertEquals(90_000L, postLoadInternal.lastOrNull())
            assertEquals(90_000L, preLoadInternal.lastOrNull())
            assertEquals(90_000L, preLoadPublic.lastOrNull())
        } finally {
            collectorScope.cancel()
            engine.release()
        }
    }

    @Test
    fun loadRebuild_replacesExoPlayer_andKeepsPositionStreamsLive() {
        val engine = engine()
        val collectorScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val existingSubscriber = mutableListOf<Long>()
        val postRebuildSubscriber = mutableListOf<Long>()

        try {
            engine.load(request(startPositionMs = 15_000L, minBufferMs = 15_000))
            val firstPlayer: Player = checkNotNull(engine.media3Player)
            collectorScope.launch {
                engine.internalPositionFlow.collect { existingSubscriber += it }
            }
            drainMainThread()
            assertEquals(15_000L, existingSubscriber.lastOrNull())

            // Changing minBufferMs forces LoadRebuildInputs to differ, so load()
            // takes the full release()+rebuild path and creates a new ExoPlayer.
            engine.load(request(startPositionMs = 60_000L, minBufferMs = 20_000))
            val rebuiltPlayer: Player = checkNotNull(engine.media3Player)
            assertNotSame("buffer change must rebuild the underlying ExoPlayer", firstPlayer, rebuiltPlayer)

            collectorScope.launch {
                engine.internalPositionFlow.collect { postRebuildSubscriber += it }
            }
            drainMainThread()

            assertEquals(60_000L, existingSubscriber.lastOrNull())
            assertEquals(60_000L, postRebuildSubscriber.lastOrNull())

            engine.seekTo(120_000L)
            drainMainThread()

            assertEquals(120_000L, existingSubscriber.lastOrNull())
            assertEquals(120_000L, postRebuildSubscriber.lastOrNull())
        } finally {
            collectorScope.cancel()
            engine.release()
        }
    }
}
