package com.raulshma.jellyplay.feature.player.video.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvWatchdogWakeTest {

    @Test
    fun watchdogStaysAwakeWhileLoadVerifyIsArmedEvenBeforePlaybackIsReady() {
        // Deferred surface attach: load() starts the ticker with mpvView == null,
        // and createView() -> playDirect() arms loadVerify while the engine is still
        // IDLE and not playing. The watchdog must stay/wake active to retry a
        // dropped loadfile.
        assertTrue(
            shouldWatchdogRun(
                hasPendingLoadVerify = true,
                isPlaying = false,
                playbackState = EnginePlaybackState.IDLE,
            ),
        )
        assertTrue(
            shouldWatchdogRun(
                hasPendingLoadVerify = true,
                isPlaying = false,
                playbackState = EnginePlaybackState.BUFFERING,
            ),
        )
    }

    @Test
    fun watchdogRunsDuringActiveReadyPlaybackAndSuspendsWhenPausedOrIdleWithoutVerify() {
        assertTrue(
            shouldWatchdogRun(
                hasPendingLoadVerify = false,
                isPlaying = true,
                playbackState = EnginePlaybackState.READY,
            ),
        )
        assertFalse(
            shouldWatchdogRun(
                hasPendingLoadVerify = false,
                isPlaying = false,
                playbackState = EnginePlaybackState.READY,
            ),
        )
        assertFalse(
            shouldWatchdogRun(
                hasPendingLoadVerify = false,
                isPlaying = true,
                playbackState = EnginePlaybackState.BUFFERING,
            ),
        )
        assertFalse(
            shouldWatchdogRun(
                hasPendingLoadVerify = false,
                isPlaying = false,
                playbackState = EnginePlaybackState.ENDED,
            ),
        )
    }
}
