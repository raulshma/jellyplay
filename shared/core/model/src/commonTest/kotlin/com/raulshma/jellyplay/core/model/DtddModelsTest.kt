package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

/** Wave 4.3 DTDD folds: severity bands, yes-percent, unreported-tracked derivation. */
class DtddModelsTest {

    @Test
    fun `severity bands at the boundaries`() {
        assertEquals(DtddSeverity.RED, dtddSeverity(100))
        assertEquals(DtddSeverity.RED, dtddSeverity(90))
        assertEquals(DtddSeverity.ORANGE, dtddSeverity(89))
        assertEquals(DtddSeverity.ORANGE, dtddSeverity(75))
        assertEquals(DtddSeverity.YELLOW, dtddSeverity(74))
        assertEquals(DtddSeverity.YELLOW, dtddSeverity(50))
        assertEquals(DtddSeverity.NEUTRAL, dtddSeverity(49))
        assertEquals(DtddSeverity.NEUTRAL, dtddSeverity(0))
    }

    @Test
    fun `yes percent and totals`() {
        val warning = ContentWarning(1, "A dog dies", yes = 91, no = 9)
        assertEquals(91, warning.yesPercent)
        assertEquals(100, warning.totalVotes)
        assertEquals(0, ContentWarning(2, "x", 0, 0).yesPercent)
    }

    @Test
    fun `unreported tracked excludes reported topics case-insensitively`() {
        val warnings = DtddWarnings(
            mediaType = "movie",
            tmdbId = "1",
            found = true,
            confirmed = true,
            topics = listOf(ContentWarning(1, "A dog dies", 91, 9)),
        )
        assertEquals(
            listOf("Gore"),
            dtddUnreportedTracked(listOf("a dog dies", "Gore"), warnings),
        )
        // Not-found payloads keep every tracked trigger unreported.
        val missing = warnings.copy(found = false, topics = emptyList())
        assertEquals(listOf("A dog dies"), dtddUnreportedTracked(listOf("A dog dies"), missing))
        assertEquals(emptyList(), dtddUnreportedTracked(emptyList(), warnings))
    }
}
