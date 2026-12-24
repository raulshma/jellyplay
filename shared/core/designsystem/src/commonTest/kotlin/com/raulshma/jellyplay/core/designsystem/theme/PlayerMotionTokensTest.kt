package com.raulshma.jellyplay.core.designsystem.theme

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins for the video-player amendment role tokens (ADR-0025 amendment
 * P2/P3/P5): the settle spec tracks each level scheme's default spatial
 * spring, and the press spec is a fast-effects tween at every level —
 * transport feedback never rides the bouncy spatial springs.
 */
class PlayerMotionTokensTest {

    @Test
    fun settle_instant_isSnap() {
        assertTrue(playerSettleSpec<Float>(MotionLevel.INSTANT) is SnapSpec<*>)
    }

    @Test
    fun settle_restrained_matchesRestrainedDefaultSpatial() {
        val token = playerSettleSpec<Float>(MotionLevel.RESTRAINED) as SpringSpec<*>
        val scheme = RestrainedMotionScheme.defaultSpatialSpec<Float>() as SpringSpec<*>
        assertEquals(scheme.dampingRatio, token.dampingRatio)
        assertEquals(scheme.stiffness, token.stiffness)
        assertEquals(Spring.DampingRatioNoBouncy, token.dampingRatio)
        assertEquals(Spring.StiffnessMedium, token.stiffness)
    }

    @Test
    fun settle_expressive_matchesExpressiveDefaultSpatial() {
        val token = playerSettleSpec<Float>(MotionLevel.EXPRESSIVE) as SpringSpec<*>
        val scheme = ExpressiveLevelMotionScheme.defaultSpatialSpec<Float>() as SpringSpec<*>
        assertEquals(scheme.dampingRatio, token.dampingRatio)
        assertEquals(scheme.stiffness, token.stiffness)
        assertEquals(Spring.DampingRatioLowBouncy, token.dampingRatio)
        assertEquals(Spring.StiffnessMedium, token.stiffness)
    }

    @Test
    fun press_instant_isSnap() {
        assertTrue(playerPressSpec(MotionLevel.INSTANT) is SnapSpec<*>)
    }

    @Test
    fun press_restrained_isFastEffectsTween() {
        val token = playerPressSpec(MotionLevel.RESTRAINED) as TweenSpec<*>
        val scheme = RestrainedMotionScheme.fastEffectsSpec<Float>() as TweenSpec<*>
        assertEquals(scheme.durationMillis, token.durationMillis)
        assertEquals(250, token.durationMillis)
    }

    @Test
    fun press_expressive_isFastEffectsTween() {
        val token = playerPressSpec(MotionLevel.EXPRESSIVE) as TweenSpec<*>
        val scheme = ExpressiveLevelMotionScheme.fastEffectsSpec<Float>() as TweenSpec<*>
        assertEquals(scheme.durationMillis, token.durationMillis)
        assertEquals(ExpressiveMotionTokens.STATE_CHANGE_MILLIS, token.durationMillis)
    }

    @Test
    fun press_neverSpring_atAnyLevel() {
        // Amendment P2: transport press feedback must never bounce, so
        // no level may resolve the press spec to a spring.
        for (level in MotionLevel.entries) {
            assertTrue(
                playerPressSpec(level) !is SpringSpec<*>,
                "press spec at $level must not be a spring",
            )
        }
    }
}
