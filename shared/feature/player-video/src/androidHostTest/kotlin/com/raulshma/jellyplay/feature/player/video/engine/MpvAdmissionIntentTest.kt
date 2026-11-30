package com.raulshma.jellyplay.feature.player.video.engine

import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvCore
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

class MpvAdmissionIntentTest {

    @Test
    fun admittedFileStartsWhenPauseWasNotRequested() {
        val core = mockk<MpvCore>(relaxed = true)

        applyMpvAdmissionIntent(core, pauseRequested = false)

        verify(exactly = 1) { core.play() }
        verify(exactly = 0) { core.pause() }
    }

    @Test
    fun admittedFileHonorsAnExplicitPauseVeto() {
        val core = mockk<MpvCore>(relaxed = true)

        applyMpvAdmissionIntent(core, pauseRequested = true)

        verify(exactly = 0) { core.play() }
        verify(exactly = 1) { core.pause() }
    }
}
