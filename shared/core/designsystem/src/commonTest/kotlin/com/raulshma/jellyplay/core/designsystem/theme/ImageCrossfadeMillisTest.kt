package com.raulshma.jellyplay.core.designsystem.theme

import com.raulshma.jellyplay.core.model.ImageCrossfadeTokens
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins for [imageCrossfadeMillis] (ADR-0025 decisions 10+17): artwork
 * crossfades ride the fast-effects token per dial level and snap to zero
 * under the reduced posture or the INSTANT level.
 */
class ImageCrossfadeMillisTest {

    @Test
    fun restrained_ridesTheFastEffectsToken() {
        assertEquals(
            ImageCrossfadeTokens.RESTRAINED_MILLIS,
            imageCrossfadeMillis(level = MotionLevel.RESTRAINED, reducedMotion = false),
        )
    }

    @Test
    fun expressive_ridesTheStateChangeToken() {
        assertEquals(
            ExpressiveMotionTokens.STATE_CHANGE_MILLIS,
            imageCrossfadeMillis(level = MotionLevel.EXPRESSIVE, reducedMotion = false),
        )
    }

    @Test
    fun instant_snaps() {
        assertEquals(0, imageCrossfadeMillis(level = MotionLevel.INSTANT, reducedMotion = false))
    }

    @Test
    fun reducedPosture_snapsEveryLevel() {
        assertEquals(0, imageCrossfadeMillis(level = MotionLevel.RESTRAINED, reducedMotion = true))
        assertEquals(0, imageCrossfadeMillis(level = MotionLevel.EXPRESSIVE, reducedMotion = true))
        assertEquals(0, imageCrossfadeMillis(level = MotionLevel.INSTANT, reducedMotion = true))
    }
}
