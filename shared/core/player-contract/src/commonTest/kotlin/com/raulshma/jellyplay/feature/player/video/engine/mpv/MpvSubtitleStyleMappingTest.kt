package com.raulshma.jellyplay.feature.player.video.engine.mpv

import com.raulshma.jellyplay.core.model.AssOverrideMode
import com.raulshma.jellyplay.core.model.SubtitleBorderStyle
import com.raulshma.jellyplay.core.model.SubtitleColor
import com.raulshma.jellyplay.core.model.SubtitleEdgeType
import com.raulshma.jellyplay.core.model.SubtitleStyle
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class MpvSubtitleStyleMappingTest {

    @Test
    fun assOverrideMode_toMpvProperty() {
        assertEquals(AssOverrideMode.SCALE.toMpvAssOverride(), "scale")
        assertEquals(AssOverrideMode.FORCE.toMpvAssOverride(), "force")
    }

    @Test
    fun borderStyle_toMpvProperty() {
        // libass BorderStyle 1 / 3 / 4. "box" — the former OPAQUE_BOX value —
        // is not an mpv choice, so the property write was rejected and the
        // "Opaque box" control silently did nothing.
        assertEquals("outline-and-shadow", SubtitleBorderStyle.OUTLINE_AND_SHADOW.toMpvBorderStyle(0f).propertyValue)
        assertEquals("opaque-box", SubtitleBorderStyle.OPAQUE_BOX.toMpvBorderStyle(0f).propertyValue)
        assertEquals("background-box", SubtitleBorderStyle.BACKGROUND_BOX.toMpvBorderStyle(0f).propertyValue)
    }

    @Test
    fun borderStyle_outlineAndShadow_promotesToBackgroundBoxOnceOpacityIsSet() {
        // libass paints no box under BorderStyle 1, so OUTLINE_AND_SHADOW with a
        // non-zero background opacity has to run as BorderStyle 4 for the
        // opacity to be visible. The fixed modes are unaffected by opacity.
        val promoted = SubtitleBorderStyle.OUTLINE_AND_SHADOW.toMpvBorderStyle(0.36f)
        assertEquals("background-box", promoted.propertyValue)
        assertTrue(promoted.paintsBackColourBox)
        assertFalse(SubtitleBorderStyle.OUTLINE_AND_SHADOW.toMpvBorderStyle(0f).paintsBackColourBox)
        assertFalse(SubtitleBorderStyle.OPAQUE_BOX.toMpvBorderStyle(0.36f).paintsBackColourBox)
        assertTrue(SubtitleBorderStyle.BACKGROUND_BOX.toMpvBorderStyle(0f).paintsBackColourBox)
    }

    @Test
    fun backgroundOpacity36_withDefaultBorderStyle_paintsASemiTransparentBox() {
        // R3 F-D on-device case: Background Opacity 36% on an SRT track with the
        // default OUTLINE_AND_SHADOW border style. The former mapping left the
        // border style at outline-and-shadow (libass BorderStyle 1 paints no
        // box), so the slider had no effect at all on mpv.
        val entries = MpvStyleMapping.customStyleEntries(
            SubtitleStyle(applyCustomStyle = true, backgroundOpacity = 0.36f),
        ).toMap()

        assertEquals("background-box", entries["sub-border-style"])
        // 36% of 255 = 91.8 -> 0x5B: the box alpha, on the background colour.
        assertEquals("#5B000000", entries["sub-back-color"])
        // The glyph fill and outline stay fully opaque — the alpha belongs to
        // the box layer only.
        assertEquals("#FFFFFFFF", entries["sub-color"])
        assertEquals("#FF000000", entries["sub-border-color"])
    }

    @Test
    fun backColor_followsWhatTheDerivedBorderStylePaints() {
        fun entries(style: SubtitleStyle) = MpvStyleMapping.customStyleEntries(style.copy(applyCustomStyle = true)).toMap()

        // Box modes paint BackColour as the box: background colour at opacity.
        assertEquals("#5B112233", entries(
            SubtitleStyle(borderStyle = SubtitleBorderStyle.BACKGROUND_BOX, backgroundOpacity = 0.36f, backgroundColorArgb = 0xFF112233.toInt()),
        )["sub-back-color"])
        assertEquals("#00000000", entries(
            SubtitleStyle(borderStyle = SubtitleBorderStyle.BACKGROUND_BOX, backgroundOpacity = 0f),
        )["sub-back-color"])

        // Shadow-only modes paint BackColour as the drop shadow: the opaque
        // edge colour, whatever the background opacity is. Folding the
        // (default, zero) background opacity in here made every drop shadow
        // invisible.
        assertEquals("#FFFF0000", entries(
            SubtitleStyle(edgeType = SubtitleEdgeType.DROP_SHADOW, edgeColorArgb = 0xFFFF0000.toInt(), backgroundOpacity = 0f),
        )["sub-back-color"])
        assertEquals("#FFFF0000", entries(
            SubtitleStyle(borderStyle = SubtitleBorderStyle.OPAQUE_BOX, edgeColorArgb = 0xFFFF0000.toInt(), backgroundOpacity = 0.36f),
        )["sub-back-color"])

        // A set opacity promotes OUTLINE_AND_SHADOW to the box, even where a
        // shadow was asked for: libass cannot paint both from one slot.
        val promotedShadow = entries(
            SubtitleStyle(edgeType = SubtitleEdgeType.DROP_SHADOW, backgroundOpacity = 0.36f),
        )
        assertEquals("background-box", promotedShadow["sub-border-style"])
        assertEquals("#5B000000", promotedShadow["sub-back-color"])
    }

    @Test
    fun customStyle_usesOverrideModeFromStyle() {
        // STYLE path should read assOverride from the style, not hardcode "scale".
        val style = SubtitleStyle(applyCustomStyle = true, assOverride = AssOverrideMode.FORCE)
        val entries = MpvStyleMapping.customStyleEntries(style)
        val overrideEntry = entries.first { it.first == "sub-ass-override" }
        assertEquals(overrideEntry.second, "force")
    }

    @Test
    fun assOverridePropertyValue_isThePropertyValueForAnyStyle() {
        // The runtime funnel compares this against what mpv holds; it must
        // read exactly what the pair lists write — the style's mode on the
        // custom branch, the reset "no" otherwise.
        assertEquals("scale", MpvStyleMapping.assOverridePropertyValue(SubtitleStyle(applyCustomStyle = true)))
        assertEquals(
            "force",
            MpvStyleMapping.assOverridePropertyValue(
                SubtitleStyle(applyCustomStyle = true, assOverride = AssOverrideMode.FORCE),
            ),
        )
        assertEquals(
            "no",
            MpvStyleMapping.assOverridePropertyValue(
                SubtitleStyle(applyCustomStyle = false, assOverride = AssOverrideMode.FORCE),
            ),
        )
    }

    @Test
    fun assOverrideAffects_onlyNativeAssTracks() {
        // mpv styles every lavc-converted text track from the sub-* options
        // whatever sub-ass-override says; only sd_ass ("ass", plus the "null"
        // alias of EDL delay-open subtitle streams) reads the flag. R3 F-C:
        // writing it on an SRT track changed nothing on screen but still
        // flushed the paused 3-cue stack.
        assertTrue(MpvStyleMapping.assOverrideAffects("ass"))
        assertTrue(MpvStyleMapping.assOverrideAffects("null"))
        for (codec in listOf("subrip", "webvtt", "mov_text", "hdmv_pgs_subtitle", "dvd_subtitle", "dvb_subtitle")) {
            assertFalse(MpvStyleMapping.assOverrideAffects(codec), "codec=$codec is styled from sub-* alone")
        }
        // An unknown codec (row not enumerated yet, read failure) is
        // significant: a runtime write may only be skipped when provably inert.
        assertTrue(MpvStyleMapping.assOverrideAffects(null))
    }

    @Test
    fun customStyle_mapsBothTypefaceToggles() {
        val style = SubtitleStyle(applyCustomStyle = true, bold = true, italic = true)
        val entries = MpvStyleMapping.customStyleEntries(style).toMap()

        assertEquals(entries["sub-bold"], "yes")
        assertEquals(entries["sub-italic"], "yes")
    }

    @Test
    fun computeValues_marginYIsZeroBecauseSubPosOwnsVerticalPosition() {
        // Vertical position is owned by mpv's `sub-pos` (a 0–100 frame
        // percentage set by the engine). A non-zero margin-y would double-offset
        // captions and diverge from ExoPlayer's view-fraction basis; the old
        // `* 720` scale assumed a 720p frame and drifted on other resolutions.
        listOf(0.0f, 0.05f, 0.2f, 0.4f).forEach { pos ->
            val values = MpvStyleMapping.computeValues(SubtitleStyle(verticalPosition = pos))
            assertEquals(0, values.marginY, "marginY must be 0 for verticalPosition=$pos")
        }
    }

    @Test
    fun defaultEntries_resetToMpvNativeLibassDefaults() {
        // When applyCustomStyle is false, the engine restores mpv/libass native
        // defaults (white text, transparent background, black outline + shadow,
        // outline-and-shadow border style, no ASS override, no justification,
        // plain typeface). Previously this reset branch was inline-only in the
        // engine and untested; now the mapping owns it.
        val entries = MpvStyleMapping.defaultEntries().toMap()

        assertEquals(entries["sub-color"], "#FFFFFFFF")
        assertEquals(entries["sub-back-color"], "#00000000")
        assertEquals(entries["sub-border-color"], "#FF000000")
        assertEquals(entries["sub-border-style"], "outline-and-shadow")
        assertEquals(entries["sub-ass-override"], "no")
        assertEquals(entries["sub-ass-justify"], "no")
        assertEquals(entries["sub-bold"], "no")
        assertEquals(entries["sub-italic"], "no")
    }

    @Test
    fun defaultNumericMagnitudes_restoreBorderShadowAndScale() {
        // The engine applies these via typed safeSetPropertyDouble; the literal
        // magnitudes are sourced from the mapping's single DEFAULTS table so the
        // reset branch is unit-covered end-to-end and cannot drift from the
        // Compose overlay's defaultResolvedValues.
        assertEquals(3.0, MpvStyleMapping.defaultBorderSize, 0.0)
        assertEquals(0.0, MpvStyleMapping.defaultShadowOffset, 0.0)
        assertEquals(1.0, MpvStyleMapping.defaultScale, 0.0)
    }

    @Test
    fun defaultInitEntries_subsetOfDefaultEntries_andAllMandatoryInitKeysPresent() {
        // The engine's init branch applies only string-option keys via
        // setOptionString before the mpv handle accepts runtime writes.
        // defaultInitEntries must (a) be a strict subset of defaultEntries,
        // (b) cover every key the old hand-coded init branch wrote
        // (ass-override/bold/italic), and (c) read DEFAULTS so it cannot drift
        // from the runtime reset path.
        val initEntries = MpvStyleMapping.defaultInitEntries().toMap()
        val defaultEntries = MpvStyleMapping.defaultEntries().toMap()

        assertEquals(setOf("sub-ass-override", "sub-bold", "sub-italic"), initEntries.keys)
        initEntries.forEach { (k, v) ->
            assertEquals(defaultEntries[k], v, "init value for $k must match the runtime reset value")
        }
        assertEquals(initEntries["sub-ass-override"], "no")
        assertEquals(initEntries["sub-bold"], "no")
        assertEquals(initEntries["sub-italic"], "no")
    }

    @Test
    fun resolveForCompose_customBranchMirrorsSubtitleColorResolver() {
        // ARGB fields must win over the enum via SubtitleColorResolver, matching
        // the native mpv custom path. Free-form ARGB (0xFF112233) beats WHITE.
        val style = SubtitleStyle(
            applyCustomStyle = true,
            fontColor = SubtitleColor.WHITE,
            fontColorArgb = 0xFF112233.toInt(),
            edgeColor = SubtitleColor.BLACK,
            edgeColorArgb = 0xFF778899.toInt(),
            borderWidth = 4.5f,
            shadowOffset = 2.0f,
            fontSize = 30,
            bold = true,
            italic = true,
        )
        val resolved = MpvStyleMapping.resolveForCompose(style)

        assertEquals(0xFF112233.toInt(), resolved.textColorArgb)
        assertEquals(0xFF778899.toInt(), resolved.edgeColorArgb)
        assertEquals(4.5f, resolved.borderWidth)
        assertEquals(2.0f, resolved.shadowOffset)
        assertEquals(30, resolved.fontSize)
        assertTrue(resolved.bold)
        assertTrue(resolved.italic)
    }

    @Test
    fun resolveForCompose_defaultBranchReturnsMpvLibassDefaults() {
        // The Compose zoom overlay's default-branch values are sourced from here
        // (single source, no third hand-mirrored copy). These literals mirror
        // defaultEntries / defaultNumericValues — white text, transparent black
        // background, black 3.0 outline, no shadow, 24px, no bold/italic.
        val resolved = MpvStyleMapping.resolveForCompose(SubtitleStyle(applyCustomStyle = false))

        assertEquals(0xFFFFFFFF.toInt(), resolved.textColorArgb) // white
        assertEquals(0xFF000000.toInt(), resolved.backgroundColorArgb) // black
        assertEquals(0f, resolved.backgroundAlpha) // transparent
        assertEquals(0xFF000000.toInt(), resolved.edgeColorArgb) // black outline
        assertEquals(SubtitleEdgeType.OUTLINE, resolved.edgeType)
        assertEquals(3.0f, resolved.borderWidth)
        assertEquals(0.0f, resolved.shadowOffset)
        assertEquals(24, resolved.fontSize) // SubtitleDefaults.REFERENCE_FONT_SIZE
        assertFalse(resolved.bold)
        assertFalse(resolved.italic)
    }
}
