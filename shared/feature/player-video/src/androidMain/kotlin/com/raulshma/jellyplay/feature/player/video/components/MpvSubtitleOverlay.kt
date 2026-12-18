package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raulshma.jellyplay.core.model.SubtitleEdgeType
import com.raulshma.jellyplay.core.model.SubtitleRenderDefaults
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.feature.player.video.engine.mpv.MpvStyleMapping
import com.raulshma.jellyplay.feature.player.video.subtitle.AndroidFontProvider

/**
 * Zoom-safe subtitle overlay for engines whose native rendering cannot be
 * reparented out of the video surface (mpv: libass composites into the GPU
 * video surface). Renders the single live line exposed via
 * [com.raulshma.jellyplay.feature.player.video.engine.MediaEngine.liveSubtitleCue]
 * as a bottom-aligned [Text], pinned to the screen (a sibling of the zoomed
 * video, outside the pinch/crop transform).
 *
 * Style is resolved from [SubtitleStyle] to match native mpv (libass) captions
 * rendered at zoom == 1:
 * - Honors [SubtitleStyle.applyCustomStyle]: when false, falls back to mpv's
 *   default native caption style (white text, black 3.0 outline, bold=false, italic=false).
 * - Resolves font typeface (custom user font or bundled fallback) via the injected
 *   [AndroidFontProvider] singleton, so its LRU cache and startup prewarm serve the overlay too.
 * - Sizes glyphs, outline and shadow with mpv's own libass formula
 *   ([overlayFontSizeDp] and siblings): `55 * (fontSize/24) * containerHeight/720`,
 *   the pinned `sub-font-size=55` at a 720 reference height times the
 *   multiplicative `sub-scale` the native path writes — previously the overlay
 *   used the raw sp size, so captions visibly shrank/jumped on pinch-zoom
 *   (by >2x on tall containers). The Compose size is derived in dp and
 *   converted through `fontScale` so the Android system font-scale setting,
 *   which native libass ignores, cannot skew the match either.
 * - Places bottom margin at container height * [SubtitleStyle.verticalPosition] (matching `sub-pos`).
 * - Renders a crisp 360° stroke outline at the resolved outline magnitude
 *   ([overlayOutlineMagnitude]: OUTLINE's user width, RAISED/DEPRESSED's native
 *   1.0) and wraps background boxes tightly around text lines.
 *
 * Known limits (inherent to rendering `sub-text` instead of libass bitmaps):
 * ASS-native styling (per-event fonts/colors/positioning, signs, karaoke) is
 * not represented, and a user `mpv.conf` that owns the `sub-*` keys makes the
 * native size diverge from this formula — the in-app style is already a no-op
 * for those keys natively, so the overlay cannot match what it cannot read.
 */
@Composable
internal fun MpvSubtitleOverlay(
    cue: CharSequence?,
    style: SubtitleStyle,
    fontProvider: AndroidFontProvider,
    modifier: Modifier = Modifier,
) {
    if (cue.isNullOrBlank()) return

    val effectiveStyle = remember(style) { resolveEffectiveStyle(style) }

    val typeface = remember(effectiveStyle.rawStyle, fontProvider) {
        fontProvider.typefaceFor(effectiveStyle.rawStyle)
    }
    val fontFamily = remember(typeface) { FontFamily(typeface) }
    val fontWeight = if (effectiveStyle.bold) FontWeight.Bold else FontWeight.Normal
    val fontStyle = if (effectiveStyle.italic) FontStyle.Italic else FontStyle.Normal

    // Transparent outer box: never intercepts pointer events needed by gestures.
    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        val density = LocalDensity.current

        // Native libass sizing, in dp against the container (window) height —
        // see overlayFontSizeDp. Converted to sp by dividing out the system
        // fontScale: Compose would otherwise multiply the size by the user's
        // Android font-scale preference, which the native mpv path ignores.
        val containerHeightDp = maxHeight.value
        val fontSizeDp = overlayFontSizeDp(containerHeightDp, effectiveStyle.fontSize)
        val fontSizeSp = (fontSizeDp / density.fontScale.coerceAtLeast(0.01f)).sp
        val bottomPaddingDp = maxHeight * effectiveStyle.verticalPosition.coerceIn(0f, 0.5f)
        val strokeWidthPx = with(density) {
            overlayBorderSizeDp(
                containerHeightDp,
                effectiveStyle.fontSize,
                overlayOutlineMagnitude(effectiveStyle.edgeType, effectiveStyle.borderWidth),
            ).dp.toPx()
        }
        // Native shadow magnitude (MpvStyleMapping.computeValues): the
        // mapped 1.5 for RAISED/DEPRESSED, the user's shadowOffset for
        // DROP_SHADOW, 0 otherwise.
        val shadowMagnitude =
            overlayShadowMagnitude(effectiveStyle.edgeType, effectiveStyle.shadowOffset)
        val shadowOffsetPx = with(density) {
            overlayShadowSizeDp(containerHeightDp, effectiveStyle.fontSize, shadowMagnitude).dp.toPx()
        }
        val strokeTextStyle = remember(strokeWidthPx) {
            androidx.compose.ui.text.TextStyle(
                drawStyle = Stroke(
                    width = strokeWidthPx,
                    join = StrokeJoin.Round,
                ),
            )
        }
        val fillTextStyle = remember(effectiveStyle, shadowOffsetPx) {
            androidx.compose.ui.text.TextStyle(
                drawStyle = Fill,
                shadow = computeShadow(effectiveStyle, shadowOffsetPx),
            )
        }
        val backgroundModifier = remember(effectiveStyle.backgroundAlpha, effectiveStyle.backgroundColor, fontSizeDp) {
            if (effectiveStyle.backgroundAlpha > 0f) {
                Modifier
                    .background(
                        color = effectiveStyle.backgroundColor.copy(alpha = effectiveStyle.backgroundAlpha),
                        shape = RoundedCornerShape(6.dp),
                    )
                    // Box padding tracks the matched glyph size (≈0.5em/0.18em,
                    // the ratios the previous fixed 12dp/4dp held at 24sp).
                    .padding(
                        horizontal = (fontSizeDp * 0.5f).dp.coerceAtLeast(8.dp),
                        vertical = (fontSizeDp * 0.18f).dp.coerceAtLeast(2.dp),
                    )
            } else {
                Modifier
            }
        }

        val cueText = cue.toString()

        Box(
            modifier = Modifier
                // Wrap width follows mpv's default sub-margin-x (19) through
                // configure_ass's PlayResX fix: ≈19/384 of the window width.
                .padding(horizontal = (maxWidth.value * 19f / 384f).dp.coerceAtLeast(12.dp))
                .padding(bottom = bottomPaddingDp.coerceAtLeast(8.dp))
                .then(backgroundModifier),
            contentAlignment = Alignment.Center,
        ) {
            // Background stroke layer for crisp 360° outline. Gated purely on
            // the resolved outline magnitude (0 for NONE/DROP_SHADOW), so
            // RAISED/DEPRESSED draw their native 1.0 outline too — gating on
            // OUTLINE alone dropped it under zoom (native libass keeps it).
            if (strokeWidthPx > 0f) {
                Text(
                    text = cueText,
                    color = effectiveStyle.edgeColor,
                    fontSize = fontSizeSp,
                    fontFamily = fontFamily,
                    fontWeight = fontWeight,
                    fontStyle = fontStyle,
                    textAlign = TextAlign.Center,
                    style = strokeTextStyle,
                )
            }

            // Foreground fill layer + drop shadow.
            Text(
                text = cueText,
                color = effectiveStyle.textColor,
                fontSize = fontSizeSp,
                fontFamily = fontFamily,
                fontWeight = fontWeight,
                fontStyle = fontStyle,
                textAlign = TextAlign.Center,
                style = fillTextStyle,
            )
        }
    }
}

private data class EffectiveMpvSubtitleStyle(
    val rawStyle: SubtitleStyle,
    val textColor: Color,
    val backgroundColor: Color,
    val backgroundAlpha: Float,
    val edgeColor: Color,
    val edgeType: SubtitleEdgeType,
    val borderWidth: Float,
    val shadowOffset: Float,
    val fontSize: Int,
    val verticalPosition: Float,
    val bold: Boolean,
    val italic: Boolean,
)

private fun resolveEffectiveStyle(style: SubtitleStyle): EffectiveMpvSubtitleStyle {
    // The resolved caption magnitudes (colors, edge type/width, shadow, size,
    // bold/italic) come from MpvStyleMapping — the single source shared with the
    // native mpv path and the style-mapping unit tests. Previously this overlay
    // kept a third hand-mirrored copy of mpv/libass defaults; a drift here made
    // captions visibly change on pinch-zoom. verticalPosition + typeface fields
    // are overlay-local (Compose layout concerns, not mpv properties).
    val resolved = MpvStyleMapping.resolveForCompose(style)
    return EffectiveMpvSubtitleStyle(
        rawStyle = style.copy(bold = resolved.bold, italic = resolved.italic),
        textColor = Color(resolved.textColorArgb),
        backgroundColor = Color(resolved.backgroundColorArgb),
        backgroundAlpha = resolved.backgroundAlpha,
        edgeColor = Color(resolved.edgeColorArgb),
        edgeType = resolved.edgeType,
        borderWidth = resolved.borderWidth,
        shadowOffset = resolved.shadowOffset,
        fontSize = resolved.fontSize,
        verticalPosition = style.verticalPosition,
        bold = resolved.bold,
        italic = resolved.italic,
    )
}

/**
 * The libass reference height every `sub-*` magnitude is expressed against
 * (mpv's `--sub-font-size` unit: scaled pixels at a window height of 720;
 * `sd_ass.c`/`ass_mp.c` scale style sizes by `PlayResY/720` and render them
 * at `frameH/PlayResY`, so the PlayResY cancels and 720 is what remains).
 */
private const val MPV_REFERENCE_HEIGHT_DP = 720f

/**
 * Glyph size in dp at which native libass renders the converted/forced track
 * the overlay stands in for: the pinned `sub-font-size`
 * ([MpvStyleMapping.MPV_LIBASS_REFERENCE_FONT_SIZE]) times the multiplicative
 * `sub-scale = fontSize / REFERENCE` the style applier writes, scaled from
 * the 720 reference height to the container (window) height.
 */
internal fun overlayFontSizeDp(containerHeightDp: Float, effectiveFontSize: Int): Float =
    MpvStyleMapping.MPV_LIBASS_REFERENCE_FONT_SIZE *
        (effectiveFontSize.toFloat() / SubtitleRenderDefaults.REFERENCE_FONT_SIZE) *
        (containerHeightDp / MPV_REFERENCE_HEIGHT_DP)

/**
 * Outline width in dp under the same scaling: libass scales the style's
 * outline (PlayRes units at the 720 reference) by the font scale and the
 * frame/PlayRes ratio, exactly like the glyph size.
 */
internal fun overlayBorderSizeDp(
    containerHeightDp: Float,
    effectiveFontSize: Int,
    borderWidth: Float,
): Float = borderWidth *
    (effectiveFontSize.toFloat() / SubtitleRenderDefaults.REFERENCE_FONT_SIZE) *
    (containerHeightDp / MPV_REFERENCE_HEIGHT_DP)

/** Shadow offset in dp under the same scaling as [overlayBorderSizeDp]. */
internal fun overlayShadowSizeDp(
    containerHeightDp: Float,
    effectiveFontSize: Int,
    shadowOffset: Float,
): Float = shadowOffset *
    (effectiveFontSize.toFloat() / SubtitleRenderDefaults.REFERENCE_FONT_SIZE) *
    (containerHeightDp / MPV_REFERENCE_HEIGHT_DP)

/**
 * Native outline magnitude for [edgeType], mirroring
 * `MpvStyleMapping.computeValues`: the user's border width for OUTLINE, the
 * mapped 1.0 for RAISED/DEPRESSED, 0 for NONE/DROP_SHADOW. (The resolved
 * style's borderWidth is the raw user/default value for every edge type, so
 * the edge-type fold must happen here — the stroke layer previously gated
 * on OUTLINE and dropped the RAISED/DEPRESSED outline entirely.)
 */
internal fun overlayOutlineMagnitude(edgeType: SubtitleEdgeType, borderWidth: Float): Float =
    when (edgeType) {
        SubtitleEdgeType.OUTLINE -> borderWidth
        SubtitleEdgeType.RAISED, SubtitleEdgeType.DEPRESSED -> 1.0f
        SubtitleEdgeType.NONE, SubtitleEdgeType.DROP_SHADOW -> 0f
    }

/**
 * Native shadow magnitude for [edgeType], mirroring
 * `MpvStyleMapping.computeValues`: the mapped 1.5 for RAISED/DEPRESSED, the
 * user's shadow offset for DROP_SHADOW, 0 otherwise.
 */
internal fun overlayShadowMagnitude(edgeType: SubtitleEdgeType, shadowOffset: Float): Float =
    when (edgeType) {
        SubtitleEdgeType.RAISED, SubtitleEdgeType.DEPRESSED -> 1.5f
        SubtitleEdgeType.DROP_SHADOW -> shadowOffset
        SubtitleEdgeType.NONE, SubtitleEdgeType.OUTLINE -> 0f
    }

private fun computeShadow(style: EffectiveMpvSubtitleStyle, shadowOffsetPx: Float): Shadow? {
    return when (style.edgeType) {
        SubtitleEdgeType.NONE,
        SubtitleEdgeType.OUTLINE -> null
        SubtitleEdgeType.DROP_SHADOW -> {
            Shadow(
                color = style.edgeColor,
                offset = Offset(shadowOffsetPx, shadowOffsetPx),
                // libass drop shadows are hard-edged; a whisper of blur keeps
                // Compose's shadow from aliasing at large sizes.
                blurRadius = (shadowOffsetPx * 0.75f).coerceAtLeast(1f),
            )
        }
        SubtitleEdgeType.RAISED -> {
            Shadow(
                color = style.edgeColor.copy(alpha = 0.8f),
                offset = Offset(shadowOffsetPx, shadowOffsetPx),
                blurRadius = (shadowOffsetPx * 0.5f).coerceAtLeast(0.5f),
            )
        }
        SubtitleEdgeType.DEPRESSED -> {
            Shadow(
                color = style.edgeColor.copy(alpha = 0.8f),
                offset = Offset(-shadowOffsetPx, -shadowOffsetPx),
                blurRadius = (shadowOffsetPx * 0.5f).coerceAtLeast(0.5f),
            )
        }
    }
}

