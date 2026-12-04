package com.raulshma.jellyplay.core.ui.image

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow

internal object BlurHashDecoder {

    private const val BASE83_CHARS =
        "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#\$%*+,-.:;=?@[]^_{|}~"

    private val BASE83_LUT = IntArray(128) { -1 }.apply {
        for (i in BASE83_CHARS.indices) {
            this[BASE83_CHARS[i].code] = i
        }
    }

    private val SRGB_TO_LINEAR = FloatArray(256) { i ->
        val v = i / 255f
        if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
    }

    private val LINEAR_TO_SRGB = IntArray(1024) { i ->
        val v = i / 1023f
        val srgb = if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
        (srgb.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
    }

    /** Decodes to ARGB-packed pixels; the caller turns them into a platform bitmap. */
    fun decode(blurHash: String, width: Int, height: Int): IntArray? {
        if (blurHash.length < 6) return null

        val sizeFlag = decode83(blurHash, 0, 1)
        val numY = sizeFlag / 9 + 1
        val numX = sizeFlag % 9 + 1

        val quantizedMaxValue = decode83(blurHash, 1, 2)
        val maxValue = (quantizedMaxValue + 1) / 166f

        val totalComponents = numX * numY
        val expectedLength = 4 + totalComponents * 2
        if (blurHash.length < expectedLength) return null

        val colors = FloatArray(totalComponents * 3)

        val dcValue = decode83(blurHash, 2, 6)
        colors[0] = SRGB_TO_LINEAR[(dcValue shr 16) and 0xFF]
        colors[1] = SRGB_TO_LINEAR[(dcValue shr 8) and 0xFF]
        colors[2] = SRGB_TO_LINEAR[dcValue and 0xFF]

        for (idx in 1 until totalComponents) {
            val start = 4 + idx * 2
            val value = decode83(blurHash, start, start + 2)
            val quantR = value / (19 * 19)
            val quantG = (value / 19) % 19
            val quantB = value % 19
            val offset = idx * 3
            colors[offset] = signPow((quantR - 9f) / 9f) * maxValue
            colors[offset + 1] = signPow((quantG - 9f) / 9f) * maxValue
            colors[offset + 2] = signPow((quantB - 9f) / 9f) * maxValue
        }

        val cosX = Array(numX) { i ->
            FloatArray(width) { x -> cos(PI * x * i / width).toFloat() }
        }
        val cosY = Array(numY) { j ->
            FloatArray(height) { y -> cos(PI * y * j / height).toFloat() }
        }

        val pixels = IntArray(width * height)
        val rowR = FloatArray(numX)
        val rowG = FloatArray(numX)
        val rowB = FloatArray(numX)

        for (y in 0 until height) {
            for (i in 0 until numX) {
                var sr = 0f
                var sg = 0f
                var sb = 0f
                for (j in 0 until numY) {
                    val cy = cosY[j][y]
                    val offset = (j * numX + i) * 3
                    sr += colors[offset] * cy
                    sg += colors[offset + 1] * cy
                    sb += colors[offset + 2] * cy
                }
                rowR[i] = sr
                rowG[i] = sg
                rowB[i] = sb
            }

            val rowOffset = y * width
            for (x in 0 until width) {
                var r = 0f
                var g = 0f
                var b = 0f
                for (i in 0 until numX) {
                    val cx = cosX[i][x]
                    r += rowR[i] * cx
                    g += rowG[i] * cx
                    b += rowB[i] * cx
                }

                pixels[rowOffset + x] =
                    0xFF000000.toInt() or
                        (linearToSRGB(r) shl 16) or
                        (linearToSRGB(g) shl 8) or
                        linearToSRGB(b)
            }
        }

        return pixels
    }

    private fun decode83(str: String, from: Int, to: Int): Int {
        var result = 0
        for (i in from until to) {
            val code = str[i].code
            val index = if (code < 128) BASE83_LUT[code] else -1
            if (index < 0) return 0
            result = result * 83 + index
        }
        return result
    }

    private fun linearToSRGB(value: Float): Int {
        val v = value.coerceIn(0f, 1f)
        val idx = (v * 1023f + 0.5f).toInt().coerceIn(0, 1023)
        return LINEAR_TO_SRGB[idx]
    }

    private fun signPow(value: Float): Float {
        val sq = value * value
        return if (value < 0f) -sq else sq
    }
}
