package com.raulshma.jellyplay.core.ui.image

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BlurHashDecoderEquivalenceTest {

    @Test
    fun separableDecodeMatchesReference2dIdct() {
        val samples = listOf(
            "LEHV6nWB2yk8pyo0adR*.7kCMdnj",
            "LGF5]+Yk^6#M@-5c,1J5@[or[Q6.",
            "L6PZfSi_.AyE_3t7t7R**0o#DgR4",
            "LKO2?U%2Tw=w]~RBVZRi};RPxuwH",
            "UbC\$x*R%x^WV~qWBj[fQ-;j[j[ayj[ayfQfQ",
        )
        for (hash in samples) {
            val actual = assertNotNull(BlurHashDecoder.decode(hash, 32, 32), "hash=$hash")
            val expected = assertNotNull(referenceDecode(hash, 32, 32), "hash=$hash")
            assertEquals(expected.size, actual.size)
            for (i in expected.indices) {
                val e = expected[i]
                val a = actual[i]
                assertEquals(e ushr 24, a ushr 24, "alpha mismatch at $i for $hash")
                assertTrue(abs(((e shr 16) and 0xFF) - ((a shr 16) and 0xFF)) <= 1, "R mismatch at $i")
                assertTrue(abs(((e shr 8) and 0xFF) - ((a shr 8) and 0xFF)) <= 1, "G mismatch at $i")
                assertTrue(abs((e and 0xFF) - (a and 0xFF)) <= 1, "B mismatch at $i")
            }
        }
    }

    @Test
    fun shortOrTruncatedHashesReturnNull() {
        assertNull(BlurHashDecoder.decode("", 32, 32))
        assertNull(BlurHashDecoder.decode("LEHV6", 32, 32))
        assertNull(BlurHashDecoder.decode("LEHV6nWB2yk8", 32, 32))
    }

    private fun referenceDecode(blurHash: String, width: Int, height: Int): IntArray? {
        val chars = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz#\$%*+,-.:;=?@[]^_{|}~"
        fun decode83(from: Int, to: Int): Int {
            var res = 0
            for (i in from until to) {
                val idx = chars.indexOf(blurHash[i])
                if (idx < 0) return 0
                res = res * 83 + idx
            }
            return res
        }
        fun srgbToLinear(c: Int): Float {
            val v = c / 255f
            return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        }
        val linearToSrgbLut = IntArray(1024) { i ->
            val v = i / 1023f
            val s = if (v <= 0.0031308f) v * 12.92f else 1.055f * v.pow(1f / 2.4f) - 0.055f
            (s.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        }
        fun linearToSrgb(value: Float): Int {
            val v = value.coerceIn(0f, 1f)
            val idx = (v * 1023f + 0.5f).toInt().coerceIn(0, 1023)
            return linearToSrgbLut[idx]
        }
        fun signPow(v: Float): Float = if (v < 0f) -((-v).pow(2f)) else v.pow(2f)

        val sizeFlag = decode83(0, 1)
        val numY = sizeFlag / 9 + 1
        val numX = sizeFlag % 9 + 1
        val maxValue = (decode83(1, 2) + 1) / 166f
        val total = numX * numY
        val colors = FloatArray(total * 3)
        val dc = decode83(2, 6)
        colors[0] = srgbToLinear((dc shr 16) and 0xFF)
        colors[1] = srgbToLinear((dc shr 8) and 0xFF)
        colors[2] = srgbToLinear(dc and 0xFF)
        for (idx in 1 until total) {
            val v = decode83(4 + idx * 2, 6 + idx * 2)
            val o = idx * 3
            colors[o] = signPow((v / (19 * 19) - 9f) / 9f) * maxValue
            colors[o + 1] = signPow(((v / 19) % 19 - 9f) / 9f) * maxValue
            colors[o + 2] = signPow((v % 19 - 9f) / 9f) * maxValue
        }
        val pixels = IntArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var r = 0f
                var g = 0f
                var b = 0f
                for (j in 0 until numY) {
                    val cy = cos(PI * y * j / height).toFloat()
                    for (i in 0 until numX) {
                        val basis = cos(PI * x * i / width).toFloat() * cy
                        val o = (j * numX + i) * 3
                        r += colors[o] * basis
                        g += colors[o + 1] * basis
                        b += colors[o + 2] * basis
                    }
                }
                pixels[y * width + x] =
                    0xFF000000.toInt() or (linearToSrgb(r) shl 16) or (linearToSrgb(g) shl 8) or linearToSrgb(b)
            }
        }
        return pixels
    }
}
