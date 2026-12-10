package com.raulshma.jellyplay.core.data.playback

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins the persistence-edge contract of [AudioRepeatMode]: the historical
 * 0/1/2 codes round-trip, the cycle wraps OFF → ALL → ONE → OFF, and a
 * corrupt/out-of-range persisted value clamps into range (the former
 * `coerceIn(0, 2)` restore behavior) instead of crashing.
 */
class AudioRepeatModeTest {

    @Test
    fun persistedCodesAreTheHistoricalZeroOneTwo() {
        assertEquals(0, AudioRepeatMode.OFF.persistedCode)
        assertEquals(1, AudioRepeatMode.ALL.persistedCode)
        assertEquals(2, AudioRepeatMode.ONE.persistedCode)
    }

    @Test
    fun fromPersistedCodeRoundTripsEveryMode() {
        for (mode in AudioRepeatMode.entries) {
            assertEquals(mode, AudioRepeatMode.fromPersistedCode(mode.persistedCode))
        }
    }

    @Test
    fun fromPersistedCodeClampsOutOfRangeValuesInsteadOfCrashing() {
        assertEquals(AudioRepeatMode.OFF, AudioRepeatMode.fromPersistedCode(-1))
        assertEquals(AudioRepeatMode.OFF, AudioRepeatMode.fromPersistedCode(-4))
        assertEquals(AudioRepeatMode.OFF, AudioRepeatMode.fromPersistedCode(Int.MIN_VALUE))
        assertEquals(AudioRepeatMode.ONE, AudioRepeatMode.fromPersistedCode(3))
        assertEquals(AudioRepeatMode.ONE, AudioRepeatMode.fromPersistedCode(7))
        assertEquals(AudioRepeatMode.ONE, AudioRepeatMode.fromPersistedCode(Int.MAX_VALUE))
    }

    @Test
    fun fromRemoteLabelMapsKnownLabelsAndDefaultsUnknownToOff() {
        assertEquals(AudioRepeatMode.ONE, AudioRepeatMode.fromRemoteLabel("RepeatOne"))
        assertEquals(AudioRepeatMode.ALL, AudioRepeatMode.fromRemoteLabel("RepeatAll"))
        assertEquals(AudioRepeatMode.OFF, AudioRepeatMode.fromRemoteLabel("RepeatNone"))
        assertEquals(AudioRepeatMode.OFF, AudioRepeatMode.fromRemoteLabel(""))
        assertEquals(AudioRepeatMode.OFF, AudioRepeatMode.fromRemoteLabel("repeatone"))
    }

    @Test
    fun nextCyclesOffAllOneAndWraps() {
        assertEquals(AudioRepeatMode.ALL, AudioRepeatMode.OFF.next())
        assertEquals(AudioRepeatMode.ONE, AudioRepeatMode.ALL.next())
        assertEquals(AudioRepeatMode.OFF, AudioRepeatMode.ONE.next(), "(mode+1)%3 wraps")
    }
}
