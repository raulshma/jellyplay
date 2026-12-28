package com.raulshma.jellyplay.startup

import com.raulshma.jellyplay.core.model.PlayerType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VlcFontCacheWarmupTest {

    @Test
    fun `never warms for ExoPlayer or MPV`() = runTest {
        val preferred = MutableStateFlow(PlayerType.EXO_PLAYER)
        var warms = 0

        val job = observeVlcFontWarmup(
            preferredPlayer = preferred,
            scope = backgroundScope,
            warm = { warms++ },
            nowMs = { testScheduler.currentTime },
        )

        runCurrent()
        advanceTimeBy(10_000L)
        preferred.value = PlayerType.MPV
        runCurrent()
        advanceTimeBy(10_000L)
        assertEquals(0, warms)
        job.cancel()
    }

    @Test
    fun `defers initial LibVLC warmup past the cold-start window`() = runTest {
        val preferred = MutableStateFlow(PlayerType.EXO_PLAYER)
        var warms = 0

        val job = observeVlcFontWarmup(
            preferredPlayer = preferred,
            scope = backgroundScope,
            warm = { warms++ },
            nowMs = { testScheduler.currentTime },
        )

        // Simulates DataStore hydrating LIBVLC 100 ms after process start.
        advanceTimeBy(100L)
        preferred.value = PlayerType.LIBVLC
        runCurrent()
        assertEquals(0, warms)

        advanceTimeBy(VLC_FONT_WARMUP_DEFERRAL_MS - 101L)
        runCurrent()
        assertEquals(0, warms)

        advanceTimeBy(1L)
        runCurrent()
        assertEquals(1, warms)
        job.cancel()
    }

    @Test
    fun `warms immediately when switching to LibVLC after cold start`() = runTest {
        val preferred = MutableStateFlow(PlayerType.EXO_PLAYER)
        var warms = 0

        val job = observeVlcFontWarmup(
            preferredPlayer = preferred,
            scope = backgroundScope,
            warm = { warms++ },
            nowMs = { testScheduler.currentTime },
        )

        advanceTimeBy(5_000L)
        preferred.value = PlayerType.LIBVLC
        runCurrent()
        assertEquals(1, warms)
        job.cancel()
    }
}
