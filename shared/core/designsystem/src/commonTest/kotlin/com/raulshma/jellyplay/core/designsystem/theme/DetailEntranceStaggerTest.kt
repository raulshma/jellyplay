package com.raulshma.jellyplay.core.designsystem.theme

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins for [detailStaggerProgress] (ADR-0025 decision 9): restrained and
 * instant levels reveal synchronously on the shared scalar; the
 * expressive dial remaps it with a capped per-index offset (first batch
 * only), so items composed after the scalar settles render revealed.
 */
class DetailEntranceStaggerTest {

    @Test
    fun restrained_isSynchronous() {
        assertEquals(0.5f, detailStaggerProgress(0.5f, itemIndex = 4, level = MotionLevel.RESTRAINED))
        assertEquals(0f, detailStaggerProgress(0f, itemIndex = 4, level = MotionLevel.RESTRAINED))
        assertEquals(1f, detailStaggerProgress(1f, itemIndex = 4, level = MotionLevel.RESTRAINED))
    }

    @Test
    fun instant_isSynchronous() {
        assertEquals(0.5f, detailStaggerProgress(0.5f, itemIndex = 4, level = MotionLevel.INSTANT))
    }

    @Test
    fun tv_isSynchronousUnderExpressive() {
        assertEquals(
            0.5f,
            detailStaggerProgress(0.5f, itemIndex = 4, level = MotionLevel.EXPRESSIVE, isTv = true),
        )
        assertEquals(
            0f,
            detailStaggerProgress(0f, itemIndex = 4, level = MotionLevel.EXPRESSIVE, isTv = true),
        )
        assertEquals(
            1f,
            detailStaggerProgress(1f, itemIndex = 4, level = MotionLevel.EXPRESSIVE, isTv = true),
        )
    }

    @Test
    fun expressive_firstItem_leadsTheScalar() {
        // Index 0 has no offset; its span is 1 - maxOffset = 0.7, so the
        // shared scalar's midpoint is already >halfway for the lead item.
        assertEquals(0f, detailStaggerProgress(0f, itemIndex = 0, level = MotionLevel.EXPRESSIVE))
        assertEquals(0.5f, detailStaggerProgress(0.35f, itemIndex = 0, level = MotionLevel.EXPRESSIVE), 0.0001f)
        assertEquals(1f, detailStaggerProgress(1f, itemIndex = 0, level = MotionLevel.EXPRESSIVE))
    }

    @Test
    fun expressive_offsetIsCappedPastTheFirstBatch() {
        // Index 100 would offset 5.0 uncapped; the cap holds it at the max
        // offset (0.30), so it starts exactly when the scalar passes 0.30
        // and completes with the scalar.
        assertEquals(0f, detailStaggerProgress(0.30f, itemIndex = 100, level = MotionLevel.EXPRESSIVE), 0.0001f)
        assertEquals(0.5f, detailStaggerProgress(0.65f, itemIndex = 100, level = MotionLevel.EXPRESSIVE), 0.0001f)
        assertEquals(1f, detailStaggerProgress(1f, itemIndex = 100, level = MotionLevel.EXPRESSIVE))
    }

    @Test
    fun expressive_customStepFraction_rescalesTheOffset() {
        // The detail stagger-style preference rides as the fold's step
        // input: FAST (0.03) starts index 4 at scalar 0.12 where the
        // default step (0.05) starts it at 0.20; the cap still applies.
        assertEquals(
            0f,
            detailStaggerProgress(0.12f, itemIndex = 4, level = MotionLevel.EXPRESSIVE, stepFraction = 0.03f),
            0.0001f,
        )
        assertEquals(
            0.5f,
            detailStaggerProgress(0.47f, itemIndex = 4, level = MotionLevel.EXPRESSIVE, stepFraction = 0.03f),
            0.0001f,
        )
        assertEquals(
            0f,
            detailStaggerProgress(0.12f, itemIndex = 4, level = MotionLevel.EXPRESSIVE, stepFraction = 0.06f),
            0.0001f,
        )
        // Restrained stays synchronous whatever the step.
        assertEquals(
            0.5f,
            detailStaggerProgress(0.5f, itemIndex = 4, level = MotionLevel.RESTRAINED, stepFraction = 0.03f),
        )
    }

    @Test
    fun expressive_negativeIndex_behavesAsFirst() {
        assertEquals(
            detailStaggerProgress(0.35f, itemIndex = 0, level = MotionLevel.EXPRESSIVE),
            detailStaggerProgress(0.35f, itemIndex = -2, level = MotionLevel.EXPRESSIVE),
        )
    }
}
