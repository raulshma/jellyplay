package com.raulshma.jellyplay.feature.player.video.subtitle

import kotlin.test.Test
import kotlin.test.assertEquals

class SubtitleCueNormalizationTest {

    @Test
    fun `ASCII path lowercases, keeps digits and collapses punctuation and control chars`() {
        assertEquals("hello world 123", SubtitleCueSearch.normalize("  Hello,\tWORLD---123!!  "))
        assertEquals("a1 b2", SubtitleCueSearch.normalize("\u0000A1\u0001...b2\u007f"))
        assertEquals("", SubtitleCueSearch.normalize(" \t\r\n!@#  "))
    }

    @Test
    fun `mixed Unicode keeps accent stripping and non-ASCII characters`() {
        assertEquals("cafe resume 42", SubtitleCueSearch.normalize("  Café — résumé 42!  "))
        assertEquals("uber naive", SubtitleCueSearch.normalize("ÜBER\u0301 naïve"))
        assertEquals("episode ٣ cafe", SubtitleCueSearch.normalize("Episode ٣ Café"))
    }
}
