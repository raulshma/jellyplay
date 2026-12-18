package com.raulshma.jellyplay.feature.player.video.components

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.raulshma.jellyplay.core.model.SubtitleEdgeType
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvStyleMapping
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The zoom-overlay sizing fold must reproduce native libass glyph geometry:
 * `sub-font-size=55` (pinned) × `sub-scale = fontSize/24` × `windowH/720`
 * (`sd_ass.c` configure_ass + `ass_mp.c` style scaling — the 720 reference
 * cancels PlayResY). The overlay previously rendered the raw sp size, so
 * captions changed size on pinch-zoom (worst on tall containers).
 */
@RunWith(AndroidJUnit4::class)
class MpvSubtitleOverlaySizingTest {

    @Test
    fun fontSize_atReferenceHeightAndSize_isThePinnedLibassSize() {
        assertEquals(55f, overlayFontSizeDp(containerHeightDp = 720f, effectiveFontSize = 24), 0.001f)
    }

    @Test
    fun fontSize_scalesMultiplicativelyWithUserSize() {
        // sub-scale = fontSize/24: double the user size doubles the glyphs.
        assertEquals(110f, overlayFontSizeDp(containerHeightDp = 720f, effectiveFontSize = 48), 0.001f)
    }

    @Test
    fun fontSize_scalesWithContainerHeight() {
        assertEquals(27.5f, overlayFontSizeDp(containerHeightDp = 360f, effectiveFontSize = 24), 0.001f)
    }

    @Test
    fun fontSize_heightAndUserSizeCancel() {
        // 2x window height against ½ user size renders the same glyphs
        // natively — the raw-sp overlay rendered these at 12sp vs 24sp.
        assertEquals(
            overlayFontSizeDp(containerHeightDp = 720f, effectiveFontSize = 24),
            overlayFontSizeDp(containerHeightDp = 1440f, effectiveFontSize = 12),
            0.001f,
        )
    }

    @Test
    fun borderAndShadowShareTheGlyphScale() {
        assertEquals(
            3f,
            overlayBorderSizeDp(containerHeightDp = 720f, effectiveFontSize = 24, borderWidth = 3f),
            0.001f,
        )
        assertEquals(
            8f,
            overlayBorderSizeDp(containerHeightDp = 1440f, effectiveFontSize = 48, borderWidth = 2f),
            0.001f,
        )
        assertEquals(
            2f,
            overlayShadowSizeDp(containerHeightDp = 720f, effectiveFontSize = 24, shadowOffset = 2f),
            0.001f,
        )
    }

    @Test
    fun outlineMagnitude_mirrorsNativeComputeValues() {
        // Cross-pinned against the native fold itself (not literals): if
        // MpvStyleMapping.computeValues changes its outline table, this test
        // fails until the overlay fold follows. OUTLINE → user borderWidth,
        // RAISED/DEPRESSED → mapped 1.0 (user borderWidth ignored),
        // NONE/DROP_SHADOW → 0.
        for ((edgeType, borderWidth) in listOf(
            SubtitleEdgeType.OUTLINE to 3f,
            SubtitleEdgeType.RAISED to 9f,
            SubtitleEdgeType.DEPRESSED to 9f,
            SubtitleEdgeType.NONE to 3f,
            SubtitleEdgeType.DROP_SHADOW to 3f,
        )) {
            val native = MpvStyleMapping.computeValues(
                SubtitleStyle(edgeType = edgeType, borderWidth = borderWidth),
            )
            assertEquals(
                "outline for $edgeType",
                native.outlineSize.toFloat(),
                overlayOutlineMagnitude(edgeType, borderWidth),
                0.001f,
            )
        }
    }

    @Test
    fun shadowMagnitude_mirrorsNativeComputeValues() {
        // Cross-pinned against computeValues (see above): RAISED/DEPRESSED →
        // mapped 1.5, DROP_SHADOW → user shadowOffset, OUTLINE/NONE → 0.
        for ((edgeType, shadowOffset) in listOf(
            SubtitleEdgeType.RAISED to 7f,
            SubtitleEdgeType.DEPRESSED to 7f,
            SubtitleEdgeType.DROP_SHADOW to 2.5f,
            SubtitleEdgeType.OUTLINE to 2.5f,
            SubtitleEdgeType.NONE to 2.5f,
        )) {
            val native = MpvStyleMapping.computeValues(
                SubtitleStyle(edgeType = edgeType, shadowOffset = shadowOffset),
            )
            assertEquals(
                "shadow for $edgeType",
                native.shadowOffset.toFloat(),
                overlayShadowMagnitude(edgeType, shadowOffset),
                0.001f,
            )
        }
    }

    @Test
    fun raisedOutline_scalesThroughBorderFormula() {
        // The native RAISED outline (computeValues folds it to 1.0 regardless
        // of the user's raw borderWidth 9f) under the shared glyph scale:
        // 2x container height × 2x user size renders it at 4dp.
        val nativeRaisedOutline = MpvStyleMapping.computeValues(
            SubtitleStyle(edgeType = SubtitleEdgeType.RAISED, borderWidth = 9f),
        ).outlineSize.toFloat()
        assertEquals(
            4f,
            overlayBorderSizeDp(
                containerHeightDp = 1440f,
                effectiveFontSize = 48,
                borderWidth = nativeRaisedOutline,
            ),
            0.001f,
        )
    }
}
