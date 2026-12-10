package com.raulshma.jellyplay.feature.details

import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.seerr.SeerrIssueTarget
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The issue-surface bind mapping (the VM init collector's pure half): movies
 * bind as themselves, the TV family binds as the series, everything else —
 * and any title without a TMDB id — binds nothing.
 */
class DetailIssueBindTest {

    @Test
    fun `a movie binds as a movie target`() {
        assertEquals(
            SeerrIssueTarget(tmdbId = 603, kind = SeerrMediaKind.MOVIE),
            seerrIssueTargetFor(MediaType.MOVIE, 603),
        )
    }

    @Test
    fun `series season and episode bind as TV targets`() {
        val expected = SeerrIssueTarget(tmdbId = 1399, kind = SeerrMediaKind.TV)
        assertEquals(expected, seerrIssueTargetFor(MediaType.SERIES, 1399))
        assertEquals(expected, seerrIssueTargetFor(MediaType.SEASON, 1399))
        assertEquals(expected, seerrIssueTargetFor(MediaType.EPISODE, 1399))
    }

    @Test
    fun `a missing TMDB id binds nothing for every kind`() {
        MediaType.entries.forEach { type ->
            assertNull(seerrIssueTargetFor(type, null), "expected null for $type without tmdb id")
        }
    }

    @Test
    fun `non-video kinds bind nothing even with a TMDB id`() {
        assertNull(seerrIssueTargetFor(MediaType.AUDIO, 603))
        assertNull(seerrIssueTargetFor(MediaType.BOOK, 603))
        assertNull(seerrIssueTargetFor(MediaType.PLAYLIST, 603))
        assertNull(seerrIssueTargetFor(MediaType.PHOTO, 603))
    }
}
