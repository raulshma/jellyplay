package com.raulshma.jellyplay.core.datastore.reader

import kotlinx.serialization.Serializable

@Serializable
enum class ComicFit { FIT_WIDTH, FIT_PAGE, ORIGINAL, FIT_HEIGHT, STRETCH, SMART }

@Serializable
enum class ZoomStart { AUTO, LEFT, CENTER, RIGHT }

@Serializable
enum class WideRotation { OFF, CLOCKWISE, COUNTERCLOCKWISE }

@Serializable
enum class PageFlash { OFF, BLACK, WHITE, WHITE_BLACK }

@Serializable
enum class TintBlend { NORMAL, MULTIPLY, SCREEN, OVERLAY, DARKEN, LIGHTEN, DIFFERENCE }

@Serializable
enum class TurnEffect {
    SLIDE, FLIP, FLIP_LEFT, FLIP_RIGHT, STACK_LEFT, STACK_RIGHT, STACK_UP, STACK_DOWN,
    SPHERE, CUBE_IN, CUBE_OUT, FADE, FADE_WHITE, NONE,
}

@Serializable
enum class PageRail { OFF, LEFT, RIGHT }

/** Install-local reader controls. Null strip overrides retain older shared settings. */
@Serializable
data class ComicOptions(
    val transition: TurnEffect = TurnEffect.SLIDE,
    val spreadTransition: TurnEffect = TurnEffect.SLIDE,
    val highQuality: Boolean = false,
    val fit: ComicFit = ComicFit.FIT_PAGE,
    val zoomStart: ZoomStart = ZoomStart.AUTO,
    val reverseSplit: Boolean = false,
    val rotateWide: WideRotation = WideRotation.OFF,
    val stripSplit: Boolean = false,
    val stripReverse: Boolean = false,
    val stripRotation: WideRotation = WideRotation.OFF,
    val stripCrop: Boolean? = null,
    val stripZones: TapZonePreset? = null,
    val stripInvert: Boolean? = null,
    val mirrorX: Boolean = false,
    val mirrorY: Boolean = false,
    val stripMirrorX: Boolean = false,
    val stripMirrorY: Boolean = false,
    val invertVolume: Boolean = false,
    val doubleTap: Boolean = true,
    val stripDoubleTap: Boolean = true,
    val zoomMillis: Int = 250,
    val navigatePan: Boolean = true,
    val landscapeZoom: Boolean = false,
    val showNumber: Boolean = false,
    val showMode: Boolean = false,
    val showZones: Boolean = false,
    val fullscreen: Boolean = true,
    val underCutout: Boolean = true,
    val longPress: Boolean = true,
    val intervalSeconds: Int = 8,
    val flash: PageFlash = PageFlash.OFF,
    val flashMillis: Int = 100,
    val flashInterval: Int = 1,
    val rails: Map<ComicReadingMode, PageRail> = emptyMap(),
    val stripWidth: Int = 100,
    val guideSeen: Boolean = false,
    val fastZoom: Boolean = false,
    val spreadUnderCutout: Boolean = true,
    val railHeight: Int = 65,
    val tintRed: Int = 255,
    val tintGreen: Int = 180,
    val tintBlue: Int = 80,
    val tintAlpha: Int = 0,
    val tintBlend: TintBlend = TintBlend.NORMAL,
    val grayscale: Boolean = false,
    val invert: Boolean = false,
    val skipRead: Boolean = false,
    val skipDuplicates: Boolean = false,
    val seriesFolders: Boolean = false,
    val screenBrightness: Int = 0,
    val hideDistance: Int = 0,
) {
    /** Freeze the old shared values before the first pager-only edit. */
    fun separateStripSettings(crop: Boolean, zones: TapZonePreset, invert: Boolean): ComicOptions = copy(
        stripCrop = stripCrop ?: crop,
        stripZones = stripZones ?: zones,
        stripInvert = stripInvert ?: invert,
    )

    fun bounded(): ComicOptions = copy(
        zoomMillis = zoomMillis.coerceIn(0, 1000),
        intervalSeconds = intervalSeconds.coerceIn(1, 30),
        flashMillis = flashMillis.coerceIn(10, 1000),
        flashInterval = flashInterval.coerceIn(1, 100),
        stripWidth = stripWidth.coerceIn(1, 100),
        railHeight = railHeight.coerceIn(25, 100),
        tintRed = tintRed.coerceIn(0, 255),
        tintGreen = tintGreen.coerceIn(0, 255),
        tintBlue = tintBlue.coerceIn(0, 255),
        tintAlpha = tintAlpha.coerceIn(0, 255),
        screenBrightness = screenBrightness.coerceIn(0, 100),
        hideDistance = hideDistance.coerceIn(0, 200),
    )
}
