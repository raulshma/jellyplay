package com.raulshma.jellyplay.core.ui.image

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.size.Size
import com.raulshma.jellyplay.core.model.ImageDecodeCap
import com.raulshma.jellyplay.core.model.PerformanceConfigResolver
import com.raulshma.jellyplay.core.model.PerformanceLevel
import com.raulshma.jellyplay.core.model.PerformanceOverride
import com.raulshma.jellyplay.core.model.PerformanceOverrides
import com.raulshma.jellyplay.core.model.ResolvedPerformanceConfig
import com.raulshma.jellyplay.core.ui.adaptive.AdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.WindowSizeClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins [mediaImageDecodeSize]'s decode policy — the ONE clamp definition the
 * display path, the list→detail handoff key and the hero rotation prefetch
 * all share (a size mismatch between any two produces a cache-key miss or a
 * re-decode). The compatibility contract: the AUTO folds reproduce the
 * legacy `performanceMode` boolean's decode behavior exactly (OFF = no
 * clamp, ON = the tiered 768²/256² clamp), while the explicit
 * [ImageDecodeCap] rows and UNLIMITED add the new semantics without touching
 * the AUTO poles.
 */
class MediaImageDecodeSizeTest {

    private val allAuto = PerformanceOverrides()

    private fun resolved(
        level: PerformanceLevel = PerformanceLevel.STANDARD,
        decodeCap: ImageDecodeCap = ImageDecodeCap.AUTO,
        suppressAnimations: PerformanceOverride = PerformanceOverride.AUTO,
    ): ResolvedPerformanceConfig = PerformanceConfigResolver.resolve(
        level = level,
        reduceMotionEnabled = false,
        overrides = allAuto.copy(
            imageDecodeCap = decodeCap,
            suppressAnimations = suppressAnimations,
        ),
    )

    // -- AUTO poles (the byte-identical contract) ----------------------------

    @Test
    fun autoStandard_appliesNoClamp() {
        // Today's performance-OFF: the requested bounds pass through, so the
        // default-install hero decodes full-res and cards at their adaptive
        // bounds. The resolver's STANDARD/BALANCED AUTO pair is (null, null)
        // — no clamp — matching the legacy `else -> size` branch.
        val config = resolved(level = PerformanceLevel.STANDARD)
        assertEquals(Size(360, 540), mediaImageDecodeSize(Size(360, 540), config))
        assertEquals(Size(1920, 1080), mediaImageDecodeSize(Size(1920, 1080), config))
    }

    @Test
    fun autoBalanced_appliesNoClamp() {
        val config = resolved(level = PerformanceLevel.BALANCED)
        assertEquals(Size(360, 540), mediaImageDecodeSize(Size(360, 540), config))
    }

    @Test
    fun autoPerformance_tiersLargeRequestsTo768AndSmallTo256() {
        // Today's performance-ON: the tiered clamp keeps full-bleed requests
        // (hero) crisp and collapses card requests to the thumbnail tier.
        val config = resolved(level = PerformanceLevel.PERFORMANCE)
        assertEquals(Size(768, 768), mediaImageDecodeSize(Size(1920, 1080), config))
        assertEquals(Size(768, 768), mediaImageDecodeSize(Size(1080, 1080), config))
        assertEquals(Size(256, 256), mediaImageDecodeSize(Size(360, 540), config))
    }

    // -- Structural opt-outs --------------------------------------------------

    @Test
    fun originalSize_neverClamped() {
        val config = resolved(level = PerformanceLevel.PERFORMANCE)
        assertEquals(Size.ORIGINAL, mediaImageDecodeSize(Size.ORIGINAL, config))
    }

    @Test
    fun unawareCaller_neverClamped() {
        // The full-bleed hero/backdrop opt-out: no posture level clamps these.
        val config = resolved(level = PerformanceLevel.PERFORMANCE)
        assertEquals(Size(1920, 1080), mediaImageDecodeSize(Size(1920, 1080), config, performanceModeAware = false))
        assertEquals(Size(360, 540), mediaImageDecodeSize(Size(360, 540), config, performanceModeAware = false))
    }

    // -- Explicit caps (the new rows) ------------------------------------------

    @Test
    fun explicitCap_atStandard_flattensEveryRequest() {
        // The explicit rows have no small/large tiering: the chosen pixel
        // height caps EVERY non-original request.
        val config = resolved(decodeCap = ImageDecodeCap.P512)
        assertEquals(Size(512, 512), mediaImageDecodeSize(Size(1920, 1080), config))
        assertEquals(Size(512, 512), mediaImageDecodeSize(Size(360, 540), config))
    }

    @Test
    fun unlimited_removesEveryClamp_atAnyLevel() {
        for (level in PerformanceLevel.entries) {
            val config = resolved(level = level, decodeCap = ImageDecodeCap.UNLIMITED)
            assertEquals(Size(1920, 1080), mediaImageDecodeSize(Size(1920, 1080), config), level.name)
            assertEquals(Size(360, 540), mediaImageDecodeSize(Size(360, 540), config), level.name)
        }
    }

    @Test
    fun animationsForcedOn_atStandard_keepsDecodeUnclamped() {
        // Decode policy is ORTHOGONAL to animation suppression: forcing
        // perfAnimations=ON at STANDARD arms the motion fold but the decode
        // pair stays (null, null) — only the PERFORMANCE level's AUTO fold
        // (or an explicit cap row) clamps decode.
        val config = resolved(suppressAnimations = PerformanceOverride.ON)
        assertTrue(config.suppressAnimations)
        assertEquals(Size(1920, 1080), mediaImageDecodeSize(Size(1920, 1080), config))
        assertEquals(Size(360, 540), mediaImageDecodeSize(Size(360, 540), config))
    }

    // -- Display-path key helpers ----------------------------------------------

    @Test
    fun defaultDecodeSize_passesThroughAtAutoStandard() {
        // The composable's 384² default: unchanged at the OFF pole.
        assertEquals(
            Size(384, 384),
            mediaImageDecodeSize(Size(384, 384), ResolvedPerformanceConfig.DEFAULT),
        )
    }

    @Test
    fun dpDecodeSize_scalesByDensityAndHonorsMaxCap() {
        val density2x = Density(2f)
        val density3x = Density(3f)
        assertEquals(Size(96, 96), dpDecodeSize(density2x, 48.dp))
        assertEquals(Size(192, 144), dpDecodeSize(density3x, width = 64.dp, height = 48.dp))
        assertEquals(Size(168, 168), dpDecodeSize(density3x, 56.dp))
        assertEquals(Size(300, 300), dpDecodeSize(density2x, 150.dp, maxPx = 384))
        assertEquals(Size(384, 384), dpDecodeSize(density3x, 150.dp, maxPx = 384))
    }

    @Test
    fun wideCardDecodeSize_andHandoffKey_matchAcrossTiersAndQualityCaps() {
        val compact = AdaptiveInfo(WindowSizeClass.Compact, isLandscape = false)
        val tv = AdaptiveInfo(WindowSizeClass.Expanded, isLandscape = true)
        assertEquals(Size(520, 292), wideCardDecodeSize(compact, isTv = false))
        assertEquals(Size(768, 432), wideCardDecodeSize(tv, isTv = true))

        val perf = resolved(level = PerformanceLevel.PERFORMANCE)
        val wideUrl = "https://server/Items/abc/Images/Backdrop?maxWidth=960&tag=t1"
        val wideKey = mediaImageMemoryCacheKey(
            url = wideUrl,
            size = wideCardDecodeSize(compact, isTv = false),
            perfConfig = perf,
            qualityCap = 75,
        )
        val expected = mediaImageMemoryCacheKey(
            url = wideUrl,
            size = wideCardDecodeSize(compact, isTv = false),
            perfConfig = perf,
            qualityCap = 75,
        )
        assertEquals(expected, wideKey)
        assertEquals("$wideUrl&quality=75", wideKey?.key)
        assertEquals(Size(256, 256).toString(), wideKey?.extras?.get("coil#size"))
    }
}
