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
    fun expressive_negativeIndex_behavesAsFirst() {
        assertEquals(
            detailStaggerProgress(0.35f, itemIndex = 0, level = MotionLevel.EXPRESSIVE),
            detailStaggerProgress(0.35f, itemIndex = -2, level = MotionLevel.EXPRESSIVE),
        )
    }
}
