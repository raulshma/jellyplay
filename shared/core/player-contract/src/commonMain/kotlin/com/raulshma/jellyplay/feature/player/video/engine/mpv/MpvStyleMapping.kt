package com.raulshma.jellyplay.feature.player.video.engine.mpv

import com.raulshma.jellyplay.core.model.AssOverrideMode
import com.raulshma.jellyplay.core.model.SubtitleBorderStyle
import com.raulshma.jellyplay.core.model.SubtitleColor
import com.raulshma.jellyplay.core.model.SubtitleEdgeType
import com.raulshma.jellyplay.core.model.SubtitleRenderDefaults
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.model.resolveAgainst
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvUserSubtitleKeys.ASS_OVERRIDE_KEY

/**
 * Pure, testable mapping from [SubtitleStyle] to mpv `sub-*` property key/value
 * pairs. Extracted from MpvPlayerEngine's private style-apply methods so the
 * mapping can be unit-tested without a live mpv handle. The engine applies the
 * returned pairs via its own setter (safeSetPropertyString / safeSetOption).
 *
 * Also the single source for mpv/libass caption defaults consumed by the
 * Compose zoom overlay ([MpvSubtitleOverlay]) — previously the overlay kept a
 * third hand-mirrored copy of the same literals. [resolveForCompose] returns
 * the resolved magnitudes (ARGB ints + outline/shadow) for both the custom and
 * default branches, so native captions, the Compose overlay, and these unit
 * tests all read one set of values.
 *
 * Public (not internal) because the desktop `MpvDesktopEngine` adapter applies
 * this same mapping to its JNA mpv handle (its former private
 * `argbCss`/edge-table mirror is deleted). Consumers stay the engine adapters
 * and the mapping test; this is not a stable API surface (the
 * `mergeAccumulatedCues` / `PlaybackVolumePolicy` precedent).
 *
 * Lives in player-contract (same `engine` package it always declared — the
 * module's recorded package anomaly, zero import churn) since
 * [MpvSubtitleStyleApplier] folded the two engines' apply choreography over
 * these tables: the contract cannot depend on the feature module, so the
 * tables moved WITH the applier. Color resolution swapped to the model's
 * `SubtitleStyle.resolveAgainst` at the move (same ARGB-wins-over-enum rule
 * the feature-local `SubtitleColorResolver` encoded).
 */
object MpvStyleMapping {

    /**
     * mpv's `sub-font-size` reference value — libass's default for a 720p
     * canvas. The user's size is applied multiplicatively via
     * `sub-scale = fontSize / [SubtitleRenderDefaults.REFERENCE_FONT_SIZE]`
     * so libass layout matches across container sizes (the documented libass
     * canvas rule; the applier below made this the mpv engines' single
     * home — the feature module's former delegating alias has been
     * retired with it).
     */
    const val MPV_LIBASS_REFERENCE_FONT_SIZE: Int = 55

    /**
     * mpv/libass native caption defaults. Color/edge/font-size/bold/italic read
     * from the shared [SubtitleRenderDefaults] table so they cannot drift from
     * the other engines; mpv keeps a **documented override** for border (3.0)
     * and shadow (0.0) — libass's native outline look, thicker than the model
     * default. Both the mpv property-string reset ([defaultEntries],
     * [defaultBorderSize], [defaultShadowOffset], [defaultScale]) and the
     * Compose-overlay resolver ([defaultResolvedValues]) derive from these, so
     * the native reset path and the zoomed Compose overlay cannot drift apart.
     */
    private object DEFAULTS {
        val TEXT_COLOR_ARGB: Int get() = SubtitleColor.WHITE.value
        val BACKGROUND_COLOR_ARGB: Int get() = SubtitleRenderDefaults.DEFAULT.backgroundColor
        val BACKGROUND_ALPHA: Float get() = SubtitleRenderDefaults.DEFAULT.backgroundAlpha
        val EDGE_COLOR_ARGB: Int get() = SubtitleRenderDefaults.DEFAULT.edgeColor
        val EDGE_TYPE: SubtitleEdgeType get() = SubtitleRenderDefaults.DEFAULT.edgeType
        const val BORDER_WIDTH: Float = 3.0f // mpv/libass override (model default is 2.0)
        const val SHADOW_OFFSET: Float = 0.0f // mpv/libass override (model default is 1.0)
        val FONT_SIZE: Int get() = SubtitleRenderDefaults.REFERENCE_FONT_SIZE
        const val SCALE: Double = 1.0
        val BOLD: Boolean get() = SubtitleRenderDefaults.DEFAULT.bold
        val ITALIC: Boolean get() = SubtitleRenderDefaults.DEFAULT.italic
    }

    /**
     * Resolved caption magnitudes for a (Compose or engine) renderer, in ARGB
     * ints + plain floats — no mpv property strings, no Compose `Color`. The
     * custom branch resolves the user's [SubtitleStyle] via
     * [SubtitleColorResolver]; the default branch returns [DEFAULTS].
     */
    data class ResolvedMpvStyle(
        val textColorArgb: Int,
        val backgroundColorArgb: Int,
        val backgroundAlpha: Float,
        val edgeColorArgb: Int,
        val edgeType: SubtitleEdgeType,
        val borderWidth: Float,
        val shadowOffset: Float,
        val fontSize: Int,
        val bold: Boolean,
        val italic: Boolean,
    )

    /**
     * Resolves [style] into the magnitudes a Compose (or engine) renderer needs.
     * Dispatches on [SubtitleStyle.applyCustomStyle]: custom → resolved user
     * values; `false` → [defaultResolvedValues]. The native mpv reset path and
     * the Compose overlay both end up at [DEFAULTS], so captions cannot drift
     * between the native and zoomed-Compose paths.
     */
    fun resolveForCompose(style: SubtitleStyle): ResolvedMpvStyle =
        if (style.applyCustomStyle) {
            // ARGB-fields-win-over-enum resolution comes from the model's
            // single resolution entry point (what the former feature-local
            // SubtitleColorResolver folded in module-locally).
            val resolved = style.resolveAgainst()
            ResolvedMpvStyle(
                textColorArgb = resolved.fontColorArgb,
                backgroundColorArgb = resolved.backgroundColorArgb,
                backgroundAlpha = style.backgroundOpacity.coerceIn(0f, 1f),
                edgeColorArgb = resolved.edgeColorArgb,
                edgeType = style.edgeType,
                borderWidth = style.borderWidth,
                shadowOffset = style.shadowOffset,
                fontSize = style.fontSize,
                bold = style.bold,
                italic = style.italic,
            )
        } else {
            defaultResolvedValues()
        }

    /**
     * mpv/libass native default caption style as resolved magnitudes, sourced
     * from [DEFAULTS]. The Compose zoom overlay's default branch reads this.
     */
    fun defaultResolvedValues(): ResolvedMpvStyle = ResolvedMpvStyle(
        textColorArgb = DEFAULTS.TEXT_COLOR_ARGB,
        backgroundColorArgb = DEFAULTS.BACKGROUND_COLOR_ARGB,
        backgroundAlpha = DEFAULTS.BACKGROUND_ALPHA,
        edgeColorArgb = DEFAULTS.EDGE_COLOR_ARGB,
        edgeType = DEFAULTS.EDGE_TYPE,
        borderWidth = DEFAULTS.BORDER_WIDTH,
        shadowOffset = DEFAULTS.SHADOW_OFFSET,
        fontSize = DEFAULTS.FONT_SIZE,
        bold = DEFAULTS.BOLD,
        italic = DEFAULTS.ITALIC,
    )


    data class MpvStyleValues(
        val textColor: String,
        /**
         * `sub-back-color`: the colour of whatever [borderStyle] paints in
         * libass's single BackColour slot — the background box, or the drop
         * shadow. Never "the background colour at [SubtitleStyle.backgroundOpacity]"
         * on its own; see [MpvBorderStyle.paintsBackColourBox].
         */
        val backColor: String,
        val edgeColor: String,
        val fontSize: Int,
        val marginY: Int,
        val outlineSize: Double,
        val shadowOffset: Double,
        /** `sub-border-style`: the libass mode [backColor] was derived for. */
        val borderStyle: String,
    )

    fun computeValues(style: SubtitleStyle): MpvStyleValues {
        val marginY = 0
        val outlineSize: Double
        val shadowOffset: Double
        when (style.edgeType) {
            com.raulshma.jellyplay.core.model.SubtitleEdgeType.NONE -> {
                outlineSize = 0.0; shadowOffset = 0.0
            }
            com.raulshma.jellyplay.core.model.SubtitleEdgeType.OUTLINE -> {
                outlineSize = style.borderWidth.toDouble(); shadowOffset = 0.0
            }
            com.raulshma.jellyplay.core.model.SubtitleEdgeType.DROP_SHADOW -> {
                outlineSize = 0.0; shadowOffset = style.shadowOffset.toDouble()
            }
            com.raulshma.jellyplay.core.model.SubtitleEdgeType.RAISED,
            com.raulshma.jellyplay.core.model.SubtitleEdgeType.DEPRESSED -> {
                outlineSize = 1.0; shadowOffset = 1.5
            }
        }
        // The color triple resolves through the model's single resolver
        // (ARGB field wins over the enum) — the values the custom-branch
        // consumers of these fields read; callers on the default branch use
        // their own colors and only the size/edge magnitudes from here.
        val resolved = style.resolveAgainst()
        val borderStyle = style.borderStyle.toMpvBorderStyle(style.backgroundOpacity)
        return MpvStyleValues(
            textColor = colorToMpvHex(resolved.fontColorArgb, 1f),
            // BackColour paints either the box or the shadow, never both:
            // background colour at the requested opacity where the mode has a
            // box, the opaque edge colour where the mode only has a shadow.
            // (Zeroing the shadow's alpha is how the drop shadow went
            // invisible at the default opacity.)
            backColor = if (borderStyle.paintsBackColourBox) {
                colorToMpvHex(resolved.backgroundColorArgb, style.backgroundOpacity)
            } else {
                colorToMpvHex(resolved.edgeColorArgb, 1f)
            },
            edgeColor = colorToMpvHex(resolved.edgeColorArgb, 1f),
            fontSize = style.fontSize.coerceIn(10, 72),
            marginY = marginY,
            outlineSize = outlineSize,
            shadowOffset = shadowOffset,
            borderStyle = borderStyle.propertyValue,
        )
    }

    fun customStyleEntries(style: SubtitleStyle): List<Pair<String, String>> = buildList {
        val values = computeValues(style)
        add("sub-color" to values.textColor)
        add("sub-back-color" to values.backColor)
        // sub-border-color is the canonical mpv name; sub-outline-color is a
        // deprecated alias that some libass versions silently ignore. mpvkt
        // uses sub-border-color exclusively.
        // Do not emit sub-shadow-color here: in mpv it aliases sub-back-color,
        // so it would overwrite the back colour derived for the border style.
        add("sub-border-color" to values.edgeColor)
        add("sub-border-style" to values.borderStyle)
        add(ASS_OVERRIDE_KEY to style.assOverride.toMpvAssOverride())
        // Apply justification to ASS tracks too. With sub-ass-override active,
        // sub-justify alone only affects SRT/VTT; sub-ass-justify=yes extends
        // the user's alignment to ASS/SSA events. mpvkt pairs these the same way.
        add("sub-ass-justify" to "yes")
        add("sub-bold" to if (style.bold) "yes" else "no")
        add("sub-italic" to if (style.italic) "yes" else "no")
        // sub-font is owned by the engine (set conditionally depending on
        // applyCustomStyle) so the user font family is honored only when
        // applyCustomStyle is true. It is intentionally NOT emitted here.
    }

    /**
     * The string-typed `sub-*` reset pairs emitted when the user has disabled a
     * custom subtitle style, restoring mpv/libass native defaults (white text,
     * transparent background, black outline + shadow, outline-and-shadow border
     * style, no ASS override, no justification, plain typeface). Color hexes
     * derive from [DEFAULTS] via [colorToMpvHex]; numeric reset magnitudes the
     * engine applies via typed setters come from [defaultBorderSize] /
     * [defaultShadowOffset] / [defaultScale]. The whole reset branch —
     * previously inline and untested — is now exercised by unit tests.
     */
    fun defaultEntries(): List<Pair<String, String>> = listOf(
        "sub-color" to colorToMpvHex(DEFAULTS.TEXT_COLOR_ARGB, 1f),
        "sub-back-color" to colorToMpvHex(DEFAULTS.BACKGROUND_COLOR_ARGB, DEFAULTS.BACKGROUND_ALPHA),
        "sub-border-color" to colorToMpvHex(DEFAULTS.EDGE_COLOR_ARGB, 1f),
        "sub-border-style" to "outline-and-shadow",
        ASS_OVERRIDE_KEY to "no",
        "sub-ass-justify" to "no",
        "sub-bold" to if (DEFAULTS.BOLD) "yes" else "no",
        "sub-italic" to if (DEFAULTS.ITALIC) "yes" else "no",
    )

    /**
     * The string-typed `sub-*` reset pairs the engine applies at **init time**
     * via `setOptionString` (before the mpv handle accepts runtime property
     * writes) — the keys whose default is a plain string option. Derived by
     * filtering [defaultEntries] so the init path reads the same [DEFAULTS]
     * table and cannot drift from the runtime reset branch. Previously the
     * engine's init branch hand-coded `"no"` literals here that silently
     * duplicated the [DEFAULTS] booleans.
     */
    fun defaultInitEntries(): List<Pair<String, String>> {
        val initKeys = setOf(ASS_OVERRIDE_KEY, "sub-bold", "sub-italic")
        return defaultEntries().filter { it.first in initKeys }
    }

    /** Reset magnitude for `sub-border-size` (sourced from [DEFAULTS]). */
    val defaultBorderSize: Double = DEFAULTS.BORDER_WIDTH.toDouble()

    /** Reset magnitude for `sub-shadow-offset` (sourced from [DEFAULTS]). */
    val defaultShadowOffset: Double = DEFAULTS.SHADOW_OFFSET.toDouble()

    /** Reset magnitude for `sub-scale` (sourced from [DEFAULTS]). */
    val defaultScale: Double = DEFAULTS.SCALE

    /**
     * `sub-pos` is measured bottom-up in percent while the app's
     * [SubtitleStyle.verticalPosition] is top-down (0 = top edge). Shared by
     * both platform engines so the conversion cannot drift — the desktop
     * engine formerly kept a private untruncated floating-point copy of this
     * math that rounded differently from Android's integer form.
     */
    fun subPosPercent(style: SubtitleStyle): Int =
        (100 - (style.verticalPosition * 100).toInt()).coerceIn(0, 100)

    /** Canonical `sub-ass-override` string (`"no"`, `"scale"`, `"force"`) for [style]. */
    fun assOverridePropertyValue(style: SubtitleStyle): String =
        if (style.applyCustomStyle) style.assOverride.toMpvAssOverride() else "no"

    /**
     * Whether `sub-ass-override` changes how a subtitle track renders — true
     * only for mpv's native ASS tracks. Every other text track (subrip,
     * WebVTT, ...) is converted to ASS by libavcodec, and mpv's
     * `configure_ass` styles a converted track from the `sub-*` options
     * whatever the override says; bitmap tracks never reach libass. Writing
     * the flag on those changes nothing on screen, yet mpv flags the property
     * `UPDATE_SUB_HARD`: a changed value re-initializes libass and flushes
     * every decoded cue. Mirrors mpv's own test in `sd_ass.get_bitmaps`: a
     * track is "converted" unless it reached `sd_ass` as "ass" (or the "null"
     * alias of EDL delay-open subtitle streams). The one conversion mpv treats
     * as styled, teletext, is unstyled under its default `--teletext-page`.
     *
     * A null [codec] (row not in the track-list yet, read failure) counts as
     * significant: a runtime write may only be skipped when it is provably
     * inert.
     */
    fun assOverrideAffects(codec: String?): Boolean = codec == null || codec == "ass" || codec == "null"


    private fun colorToMpvHex(color: Int, opacity: Float): String {
        val alpha = (opacity.coerceIn(0f, 1f) * 255).toInt().coerceIn(0, 255)
        val rgb = color and 0x00FFFFFF
        val chars = "0123456789ABCDEF"
        val s = CharArray(9)
        s[0] = '#'
        s[1] = chars[(alpha shr 4) and 0xF]; s[2] = chars[alpha and 0xF]
        var v = rgb
        for (i in 8 downTo 3) { s[i] = chars[v and 0xF]; v = v shr 4 }
        return String(s)
    }
}

internal fun AssOverrideMode.toMpvAssOverride(): String = when (this) {
    AssOverrideMode.SCALE -> "scale"
    AssOverrideMode.FORCE -> "force"
}

/**
 * The libass border-style modes `sub-border-style` selects, each tagged with
 * what that mode paints in libass's ONE BackColour slot (`sub-back-color`).
 * [paintsBackColourBox] decides the back colour, so the border-style /
 * back-colour pair can only ever be derived together — deriving either one
 * alone is the F-D defect family (box painted opaque, or shadow painted clear).
 */
internal enum class MpvBorderStyle(
    val propertyValue: String,
    val paintsBackColourBox: Boolean,
) {
    /** libass BorderStyle 1: outline; a drop shadow in BackColour only while the shadow offset is non-zero. */
    OUTLINE_AND_SHADOW(propertyValue = "outline-and-shadow", paintsBackColourBox = false),

    /** libass BorderStyle 3: an opaque box per line in OutlineColour; BackColour paints only its shadow box. */
    OPAQUE_BOX(propertyValue = "opaque-box", paintsBackColourBox = false),

    /**
     * libass BorderStyle 4: one box behind the whole event in BackColour with
     * its alpha honoured; the outline stays, shadows are never drawn, and the
     * shadow offset acts as the box margin.
     */
    BACKGROUND_BOX(propertyValue = "background-box", paintsBackColourBox = true),
}

/**
 * [SubtitleBorderStyle] → the [MpvBorderStyle] to run libass in at
 * [backgroundOpacity] (0..1).
 *
 * libass draws no box under BorderStyle 1, so a non-zero background opacity
 * promotes OUTLINE_AND_SHADOW to BorderStyle 4: that is the only way the
 * always-visible Background Opacity control paints what ExoPlayer, the
 * settings preview and the mpv Compose zoom overlay already paint for this
 * style. At opacity 0 the mode stays BorderStyle 1 (no box, shadow kept).
 */
internal fun SubtitleBorderStyle.toMpvBorderStyle(backgroundOpacity: Float): MpvBorderStyle = when (this) {
    SubtitleBorderStyle.OUTLINE_AND_SHADOW ->
        if (backgroundOpacity > 0f) MpvBorderStyle.BACKGROUND_BOX else MpvBorderStyle.OUTLINE_AND_SHADOW
    SubtitleBorderStyle.OPAQUE_BOX -> MpvBorderStyle.OPAQUE_BOX
    SubtitleBorderStyle.BACKGROUND_BOX -> MpvBorderStyle.BACKGROUND_BOX
}
