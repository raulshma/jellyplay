package com.raulshma.jellyplay.feature.player.video.engine

import android.os.Looper
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows

@RunWith(AndroidJUnit4::class)
class ExoPlayerTerminalProofTest {

    @Test
    fun terminalProofEpoch_requiresTerminalCallbackMatchingPlayerStateAndRequestTag() {
        assertEquals(
            7L,
            terminalProofEpochForCallback(
                callbackState = Player.STATE_READY,
                playerState = Player.STATE_READY,
                itemTag = 7L,
                currentRequestEpoch = 7L,
            ),
        )
        assertEquals(
            8L,
            terminalProofEpochForCallback(
                callbackState = Player.STATE_ENDED,
                playerState = Player.STATE_ENDED,
                itemTag = 8L,
                currentRequestEpoch = 8L,
            ),
        )
        assertNull(
            "a stale request's tag must not stamp the current epoch",
            terminalProofEpochForCallback(
                callbackState = Player.STATE_READY,
                playerState = Player.STATE_READY,
                itemTag = 6L,
                currentRequestEpoch = 7L,
            ),
        )
        assertNull(
            "a stale READY callback while the player is buffering is not proof",
            terminalProofEpochForCallback(
                callbackState = Player.STATE_READY,
                playerState = Player.STATE_BUFFERING,
                itemTag = 7L,
                currentRequestEpoch = 7L,
            ),
        )
        assertNull(
            "non-terminal callbacks never prove readiness",
            terminalProofEpochForCallback(
                callbackState = Player.STATE_BUFFERING,
                playerState = Player.STATE_BUFFERING,
                itemTag = 7L,
                currentRequestEpoch = 7L,
            ),
        )
        assertNull(
            "a missing item tag is not proof",
            terminalProofEpochForCallback(
                callbackState = Player.STATE_READY,
                playerState = Player.STATE_READY,
                itemTag = null,
                currentRequestEpoch = 7L,
            ),
        )
    }

    @Test
    fun loadTagsTheCurrentMediaItemWithTheRequestEpoch() {
        val engine = ExoPlayerEngine(
            context = ApplicationProvider.getApplicationContext(),
            streamingOkHttpClient = OkHttpClient(),
            fontProvider = AndroidFontProvider(ApplicationProvider.getApplicationContext()),
        )
        val request = PlaybackRequest(
            uri = "https://jellyfin.invalid/videos/1/stream.mp4",
            title = "exo-terminal-proof",
            startPositionMs = 0L,
        )
        fun drainMainThread() {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
        }

        try {
            engine.load(request)
            drainMainThread()
            val player = checkNotNull(engine.media3Player)
            assertEquals(1L, engine.loadEpoch.value)
            assertEquals(1L, player.currentMediaItem?.localConfiguration?.tag)
            assertNull(engine.terminalStateProofEpoch.value)

            engine.load(request)
            drainMainThread()
            assertEquals(2L, engine.loadEpoch.value)
            assertEquals(2L, player.currentMediaItem?.localConfiguration?.tag)
            assertNull(engine.terminalStateProofEpoch.value)
        } finally {
            engine.release()
        }
    }
}
