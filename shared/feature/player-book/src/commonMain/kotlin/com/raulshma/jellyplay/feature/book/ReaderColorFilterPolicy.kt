package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.ColorMatrix
import com.raulshma.jellyplay.core.datastore.reader.ColorFilterPreset
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore

/**
 * GPU color-matrix policy (ADR-0027 D11): maps `(preset, warmth, contrast)` to
 * a Compose 4×5 [ColorMatrix] applied via `ColorFilter.colorMatrix` on the
 * `Image` — source bitmaps stay untouched and keep `Bitmap.Config.HARDWARE`.
 *
 * Returns `null` when [ColorFilterPreset.NONE] combines with neutral warmth
 * (0) and neutral contrast (100) so callers pass `colorFilter = null` (zero
 * GPU color-matrix cost).
 *
 * Matrix layout is row-major 20-float 4×5 (`index = row * 5 + col`) with bias
 * column (`4, 9, 14`) in the 0..255 input scale and contrast pivot 128.
 */
internal object ReaderColorFilterPolicy {

    private val IDENTITY = floatArrayOf(
        1f, 0f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f, 0f,
        0f, 0f, 1f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    private val GRAYSCALE = floatArrayOf(
        0.2126f, 0.7152f, 0.0722f, 0f, 0f,
        0.2126f, 0.7152f, 0.0722f, 0f, 0f,
        0.2126f, 0.7152f, 0.0722f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    private val SEPIA = floatArrayOf(
        0.393f, 0.769f, 0.189f, 0f, 0f,
        0.349f, 0.686f, 0.168f, 0f, 0f,
        0.272f, 0.534f, 0.131f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f,
    )

    private val INVERT = floatArrayOf(
        -1f, 0f, 0f, 0f, 255f,
        0f, -1f, 0f, 0f, 255f,
        0f, 0f, -1f, 0f, 255f,
        0f, 0f, 0f, 1f, 0f,
    )

    fun colorMatrix(preset: ColorFilterPreset, warmth: Int, contrast: Int): ColorMatrix? =
        matrixValues(preset, warmth, contrast)?.let(::ColorMatrix)

    fun matrixValues(preset: ColorFilterPreset, warmth: Int, contrast: Int): FloatArray? {
        val clampedWarmth = warmth.coerceIn(ReaderStore.MIN_COLOR_WARMTH, ReaderStore.MAX_COLOR_WARMTH)
        val clampedContrast = contrast.coerceIn(ReaderStore.MIN_COLOR_CONTRAST, ReaderStore.MAX_COLOR_CONTRAST)
        if (preset == ColorFilterPreset.NONE && clampedWarmth == 0 && clampedContrast == 100) return null

        val presetBase = when (preset) {
            ColorFilterPreset.NONE, ColorFilterPreset.CUSTOM -> IDENTITY
            ColorFilterPreset.GRAYSCALE -> GRAYSCALE
            ColorFilterPreset.SEPIA -> SEPIA
            ColorFilterPreset.INVERT -> INVERT
        }
        val t = clampedWarmth / 100f
        val warmthM = floatArrayOf(
            1f + 0.06f * t, 0f, 0f, 0f, 0f,
            0f, 1f - 0.02f * t, 0f, 0f, 0f,
            0f, 0f, 1f - 0.28f * t, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )
        val c = clampedContrast / 100f
        val bias = (1f - c) * 128f
        val contrastM = floatArrayOf(
            c, 0f, 0f, 0f, bias,
            0f, c, 0f, 0f, bias,
            0f, 0f, c, 0f, bias,
            0f, 0f, 0f, 1f, 0f,
        )
        return multiply4x5(contrastM, multiply4x5(warmthM, presetBase))
    }

    /** True 4×5 homogeneous product: `out(r, c)` includes the bias column on `c == 4`. */
    internal fun multiply4x5(a: FloatArray, b: FloatArray): FloatArray {
        require(a.size == 20 && b.size == 20) { "ColorMatrix arrays must be 20 floats" }
        val out = FloatArray(20)
        for (row in 0 until 4) {
            for (col in 0 until 4) {
                out[row * 5 + col] =
                    a[row * 5 + 0] * b[0 * 5 + col] +
                        a[row * 5 + 1] * b[1 * 5 + col] +
                        a[row * 5 + 2] * b[2 * 5 + col] +
                        a[row * 5 + 3] * b[3 * 5 + col]
            }
            out[row * 5 + 4] =
                a[row * 5 + 0] * b[4] +
                    a[row * 5 + 1] * b[9] +
                    a[row * 5 + 2] * b[14] +
                    a[row * 5 + 3] * b[19] +
                    a[row * 5 + 4]
        }
        return out
    }
}
