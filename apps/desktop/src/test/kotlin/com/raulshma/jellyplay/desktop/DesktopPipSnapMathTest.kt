package com.raulshma.jellyplay.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopPipSnapMathTest {

    private val screen = PipScreenBounds(x = 0, y = 0, width = 1920, height = 1080)

    @Test
    fun `computeAspectLockedSize locks height to aspect ratio and clamps width`() {
        val wide = DesktopPipSnapMath.computeAspectLockedSize(480, 16f / 9f)
        assertEquals(480, wide.width)
        assertEquals(270, wide.height)

        val tooSmall = DesktopPipSnapMath.computeAspectLockedSize(100, 16f / 9f)
        assertEquals(DesktopPipSnapMath.MIN_WIDTH_DP, tooSmall.width)
        assertEquals(DesktopPipSnapMath.MIN_HEIGHT_DP, tooSmall.height)

        val tooWide = DesktopPipSnapMath.computeAspectLockedSize(1200, 2f)
        assertEquals(DesktopPipSnapMath.MAX_WIDTH_DP, tooWide.width)
        assertEquals(360, tooWide.height)
    }

    @Test
    fun `defaultCornerOrigin anchors inside bottom right with margin`() {
        val size = PipWindowSize(420, 236)
        val origin = DesktopPipSnapMath.defaultCornerOrigin(size, screen)
        assertEquals(1920 - 420 - DesktopPipSnapMath.CORNER_MARGIN_DP, origin.x)
        assertEquals(1080 - 236 - DesktopPipSnapMath.CORNER_MARGIN_DP, origin.y)
    }

    @Test
    fun `snapToNearestCorner snaps to each of the four inset corners`() {
        val size = PipWindowSize(400, 225)
        val m = DesktopPipSnapMath.CORNER_MARGIN_DP
        val rightX = 1920 - 400 - m
        val bottomY = 1080 - 225 - m

        assertEquals(PipWindowOrigin(m, m), DesktopPipSnapMath.snapToNearestCorner(PipWindowOrigin(100, 90), size, screen))
        assertEquals(PipWindowOrigin(rightX, m), DesktopPipSnapMath.snapToNearestCorner(PipWindowOrigin(1400, 120), size, screen))
        assertEquals(PipWindowOrigin(m, bottomY), DesktopPipSnapMath.snapToNearestCorner(PipWindowOrigin(180, 800), size, screen))
        assertEquals(PipWindowOrigin(rightX, bottomY), DesktopPipSnapMath.snapToNearestCorner(PipWindowOrigin(1500, 900), size, screen))
    }

    @Test
    fun `clampToScreen prevents off-screen dragging`() {
        val size = PipWindowSize(400, 225)
        assertEquals(PipWindowOrigin(0, 0), DesktopPipSnapMath.clampToScreen(PipWindowOrigin(-50, -30), size, screen))
        assertEquals(PipWindowOrigin(1520, 855), DesktopPipSnapMath.clampToScreen(PipWindowOrigin(2500, 1500), size, screen))
    }
}
