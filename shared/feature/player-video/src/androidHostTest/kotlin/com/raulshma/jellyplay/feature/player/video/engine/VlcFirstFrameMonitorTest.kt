package com.raulshma.jellyplay.feature.player.video.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VlcFirstFrameMonitorTest {
    @Test
    fun movingClockWithDecodedButUndisplayedVideoFailsOncePerAttempt() {
        val monitor = VlcFirstFrameMonitor()
        repeat(3) {
            monitor.reset()
            assertFalse(monitor.stalled(90_000, 100, 0))
            repeat(9) { assertFalse(monitor.stalled(91_000L + it * 1000, 110, 0)) }
            assertTrue(monitor.stalled(100_000, 120, 0))
            assertFalse(monitor.stalled(101_000, 130, 0))
        }
    }

    @Test
    fun audioOnlySeekAndDetachedSurfacesDoNotTriggerFailure() {
        val monitor = VlcFirstFrameMonitor()
        repeat(20) { assertFalse(monitor.stalled(1_000L * it, 0, 0)) }
        assertFalse(monitor.stalled(120_000, 10, 0))
        assertFalse(monitor.shouldSample(100, false))
        assertTrue(monitor.shouldSample(200, true))
        assertFalse(monitor.shouldSample(300, true))
        assertFalse(monitor.stalled(130_000, 100, 1))
        assertFalse(monitor.shouldSample(30_000, true))
    }
}
