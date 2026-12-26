package com.raulshma.jellyplay.feature.player.video.engine

import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaEngineSessionPlayerTest {
    @Test
    fun stopDuringBufferingClearsPlayIntentAndAllowsControllerRestart() {
        val engine = object : NoOpMediaEngine() {
            override val playbackState = MutableStateFlow(EnginePlaybackState.BUFFERING)
            var stopped = false
            var plays = 0

            override fun stopForController() {
                stopped = true
                playbackState.value = EnginePlaybackState.IDLE
            }

            override fun play() {
                plays++
            }
        }
        val player = MediaEngineSessionPlayer(engine)
        try {
            assertTrue(player.playWhenReady)
            player.stop()
            assertTrue(engine.stopped)
            assertFalse(player.playWhenReady)
            player.prepare()
            player.play()
            assertEquals(1, engine.plays)
        } finally {
            player.releaseAdapter()
        }
    }
}
