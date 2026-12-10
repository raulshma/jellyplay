package com.raulshma.jellyplay.core.model.seerr

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the moderation decision tables — the reference's `GetMediaStatus` /
 * `IsOrphanedRequest` / `IsComingSoonRequest`, the digital-release pick and
 * the quota reset enrichment, which JellyPlay computes client-side.
 */
class SeerrModerationDecisionsTest {

    private val now: Instant = Instant.parse("2026-03-10T12:00:00Z")
    private val today: LocalDate = LocalDate.parse("2026-03-10")

    private fun minutesAgo(minutes: Long): String =
        Instant.fromEpochMilliseconds(now.toEpochMilliseconds() - minutes * 60_000L).toString()

    private fun daysAgo(days: Long): String = minutesAgo(days * 1_440)

    private fun request(
        requestStatus: SeerrRequestStatus,
        mediaStatus: SeerrMediaStatus,
        downloads: Int = 0,
        downloads4k: Int = 0,
    ) = SeerrRequestItem(
        status = requestStatus,
        media = SeerrRequestMedia(
            status = mediaStatus,
            downloadStatus = List(downloads) { SeerrDownloadStatus(status = "DOWNLOADING") },
            downloadStatus4k = List(downloads4k) { SeerrDownloadStatus(status = "DOWNLOADING") },
        ),
    )

    // ── seerrRequestPhase (GetMediaStatus) ──────────────────────────────────

    @Test
    fun `processing media reads as processing only with an active download`() {
        assertEquals(SeerrRequestPhase.PROCESSING, request(SeerrRequestStatus.APPROVED, SeerrMediaStatus.PROCESSING, downloads = 1).requestPhase())
        assertEquals(SeerrRequestPhase.PROCESSING, request(SeerrRequestStatus.APPROVED, SeerrMediaStatus.PROCESSING, downloads4k = 1).requestPhase())
        // Approved-but-queued: no download in flight on either column.
        assertEquals(SeerrRequestPhase.APPROVED, request(SeerrRequestStatus.APPROVED, SeerrMediaStatus.PROCESSING).requestPhase())
    }

    @Test
    fun `media availability outranks the request status`() {
        assertEquals(
            SeerrRequestPhase.PARTIALLY_AVAILABLE,
            request(SeerrRequestStatus.PENDING, SeerrMediaStatus.PARTIALLY_AVAILABLE).requestPhase(),
        )
        // A pending request on already-available media is not a moderation row.
        assertEquals(SeerrRequestPhase.OTHER, request(SeerrRequestStatus.PENDING, SeerrMediaStatus.AVAILABLE).requestPhase())
        // Neither a deleted nor a blocklisted title is an approved row, even
        // when its request still reads APPROVED (the wire tail: 6, 7).
        assertEquals(SeerrRequestPhase.OTHER, request(SeerrRequestStatus.APPROVED, SeerrMediaStatus.DELETED).requestPhase())
        assertEquals(SeerrRequestPhase.OTHER, request(SeerrRequestStatus.APPROVED, SeerrMediaStatus.BLOCKLISTED).requestPhase())
        assertEquals(SeerrRequestPhase.OTHER, request(SeerrRequestStatus.APPROVED, SeerrMediaStatus.PENDING).requestPhase())
    }

    @Test
    fun `unknown availability falls back to the request status`() {
        assertEquals(SeerrRequestPhase.APPROVED, request(SeerrRequestStatus.APPROVED, SeerrMediaStatus.UNKNOWN).requestPhase())
        for (status in listOf(SeerrRequestStatus.PENDING, SeerrRequestStatus.DECLINED, SeerrRequestStatus.FAILED, SeerrRequestStatus.COMPLETED)) {
            assertEquals(SeerrRequestPhase.OTHER, request(status, SeerrMediaStatus.UNKNOWN).requestPhase())
        }
    }

    // ── seerrIsOrphanCandidate (IsOrphanedRequest) ──────────────────────────

    @Test
    fun `only approved and processing rows past the ten minute grace are candidates`() {
        assertTrue(seerrIsOrphanCandidate(SeerrRequestPhase.APPROVED, minutesAgo(11), null, now))
        assertTrue(seerrIsOrphanCandidate(SeerrRequestPhase.PROCESSING, minutesAgo(11), null, now))
        assertFalse(seerrIsOrphanCandidate(SeerrRequestPhase.APPROVED, minutesAgo(9), null, now))
        // Strictly older than the grace: exactly ten minutes is still inside it.
        assertFalse(seerrIsOrphanCandidate(SeerrRequestPhase.APPROVED, minutesAgo(10), null, now))
    }

    @Test
    fun `the grace counts from the later of created and updated`() {
        // Created an hour ago, approved two minutes ago: not yet looked up.
        assertFalse(seerrIsOrphanCandidate(SeerrRequestPhase.APPROVED, minutesAgo(60), minutesAgo(2), now))
        // An updated timestamp older than the created one does not shorten the wait.
        assertTrue(seerrIsOrphanCandidate(SeerrRequestPhase.APPROVED, minutesAgo(20), minutesAgo(30), now))
    }

    @Test
    fun `every other phase and an unparseable creation time is never a candidate`() {
        for (phase in listOf(SeerrRequestPhase.PARTIALLY_AVAILABLE, SeerrRequestPhase.OTHER)) {
            assertFalse(seerrIsOrphanCandidate(phase, minutesAgo(600), null, now))
        }
        assertFalse(seerrIsOrphanCandidate(SeerrRequestPhase.APPROVED, null, minutesAgo(600), now))
        assertFalse(seerrIsOrphanCandidate(SeerrRequestPhase.APPROVED, "not a date", null, now))
        // An unparseable update time is ignored; the creation time still decides.
        assertTrue(seerrIsOrphanCandidate(SeerrRequestPhase.APPROVED, minutesAgo(30), "not a date", now))
    }

    // ── seerrIsComingSoon (IsComingSoonRequest) ─────────────────────────────

    @Test
    fun `a tv row is coming soon on a future air date in any queued phase`() {
        for (phase in TV_QUEUED_PHASES) {
            assertTrue(seerrIsComingSoon(phase, "tv", "2026-04-01", null, null, today), "$phase")
        }
    }

    @Test
    fun `a tv row without a future air date is not coming soon`() {
        for (phase in TV_QUEUED_PHASES) {
            assertFalse(seerrIsComingSoon(phase, "tv", "2026-03-09", null, null, today), "$phase past")
            assertFalse(seerrIsComingSoon(phase, "tv", "2026-03-10", null, null, today), "$phase today")
            assertFalse(seerrIsComingSoon(phase, "tv", null, null, null, today), "$phase none")
        }
        assertFalse(seerrIsComingSoon(SeerrRequestPhase.OTHER, "tv", "2026-04-01", null, null, today))
    }

    @Test
    fun `a movie is coming soon on a future digital or theatrical date`() {
        for (phase in MOVIE_QUEUED_PHASES) {
            assertTrue(seerrIsComingSoon(phase, "movie", null, "2026-04-01", "2026-03-01", today), "$phase digital")
            assertTrue(seerrIsComingSoon(phase, "movie", null, null, "2026-04-01", today), "$phase theatrical")
            // In cinemas already, no digital date announced yet.
            assertTrue(seerrIsComingSoon(phase, "movie", null, "", "2026-03-01", today), "$phase cinema only")
            assertTrue(seerrIsComingSoon(phase, "movie", null, null, "2026-03-01", today), "$phase cinema only null")
        }
    }

    @Test
    fun `a released movie or any other phase is not coming soon`() {
        for (phase in MOVIE_QUEUED_PHASES) {
            assertFalse(seerrIsComingSoon(phase, "movie", null, "2026-03-10", "2026-02-01", today), "$phase released today")
            assertFalse(seerrIsComingSoon(phase, "movie", null, "2026-03-01", "2026-02-01", today), "$phase released")
        }
        // A partly available movie is not "coming soon" the way a partly available show is.
        assertFalse(seerrIsComingSoon(SeerrRequestPhase.PARTIALLY_AVAILABLE, "movie", null, null, "2026-04-01", today))
        assertFalse(seerrIsComingSoon(SeerrRequestPhase.OTHER, "movie", null, "2026-04-01", null, today))
    }

    // ── seerrComingSoonSortDate ──────────────────────────────────────────────

    @Test
    fun `coming soon rows sort by their earliest future date`() {
        assertEquals(LocalDate.parse("2026-04-05"), seerrComingSoonSortDate("tv", "2026-04-05", null, null, today))
        assertNull(seerrComingSoonSortDate("tv", "2026-03-01", null, null, today))
        assertEquals(LocalDate.parse("2026-04-03"), seerrComingSoonSortDate("movie", null, "2026-04-10", "2026-04-03", today))
        assertEquals(LocalDate.parse("2026-04-10"), seerrComingSoonSortDate("movie", null, "2026-04-10", "2026-03-01", today))
        assertNull(seerrComingSoonSortDate("movie", null, null, null, today))
        // A full timestamp resolves to its UTC calendar date.
        assertEquals(LocalDate.parse("2026-04-06"), seerrComingSoonSortDate("tv", "2026-04-06T01:30:00.000Z", null, null, today))
    }

    // ── seerrComingSoonWait ──────────────────────────────────────────────────

    @Test
    fun `a coming soon row waits on its next air date or its earliest future release`() {
        assertEquals(SeerrComingSoonWait.NextAir(LocalDate.parse("2026-04-05")), seerrComingSoonWait("tv", "2026-04-05", null, null, today))
        assertEquals(SeerrComingSoonWait.Premiere(LocalDate.parse("2026-04-03")), seerrComingSoonWait("movie", null, "2026-04-10", "2026-04-03", today))
        // Already in cinemas: the digital release is what is still ahead.
        assertEquals(SeerrComingSoonWait.Digital(LocalDate.parse("2026-04-10")), seerrComingSoonWait("movie", null, "2026-04-10", "2026-03-01", today))
        // A tie reads as the premiere; a digital release ahead of it as the digital date.
        assertEquals(SeerrComingSoonWait.Premiere(LocalDate.parse("2026-04-10")), seerrComingSoonWait("movie", null, "2026-04-10", "2026-04-10", today))
        assertEquals(SeerrComingSoonWait.Digital(LocalDate.parse("2026-04-10")), seerrComingSoonWait("movie", null, "2026-04-10", "2026-05-01", today))
    }

    @Test
    fun `a film in cinemas with no digital release announced waits on nothing to date`() {
        assertEquals(SeerrComingSoonWait.InTheaters, seerrComingSoonWait("movie", null, "", "2026-03-01", today))
        assertEquals(SeerrComingSoonWait.InTheaters, seerrComingSoonWait("movie", null, null, "2026-03-01", today))
        // Released, undated, or a series with no future air date: nothing ahead.
        assertNull(seerrComingSoonWait("movie", null, "2026-03-01", "2026-02-01", today))
        assertNull(seerrComingSoonWait("movie", null, null, null, today))
        assertNull(seerrComingSoonWait("tv", "2026-03-10", null, null, today))
    }

    @Test
    fun `the split and the sort date read the same wait`() {
        val rows = listOf(
            "tv" to listOf("2026-04-05", null, null),
            "tv" to listOf(null, null, null),
            "movie" to listOf(null, "2026-04-10", "2026-04-03"),
            "movie" to listOf(null, "2026-04-10", "2026-03-01"),
            "movie" to listOf(null, "", "2026-03-01"),
            "movie" to listOf(null, null, null),
        )
        for ((type, dates) in rows) {
            val (nextAir, digital, theatrical) = dates
            val wait = seerrComingSoonWait(type, nextAir, digital, theatrical, today)
            assertEquals(wait != null, seerrIsComingSoon(SeerrRequestPhase.PROCESSING, type, nextAir, digital, theatrical, today), "$dates")
            assertEquals(wait?.date, seerrComingSoonSortDate(type, nextAir, digital, theatrical, today), "$dates")
        }
    }

    // ── seerrProcessingSplit ─────────────────────────────────────────────────

    @Test
    fun `the processing split drops orphaned rows from both lists`() {
        assertEquals(SeerrProcessingSplit.HIDDEN, seerrProcessingSplit(isComingSoon = true, isOrphaned = true))
        assertEquals(SeerrProcessingSplit.HIDDEN, seerrProcessingSplit(isComingSoon = false, isOrphaned = true))
        assertEquals(SeerrProcessingSplit.COMING_SOON, seerrProcessingSplit(isComingSoon = true, isOrphaned = false))
        assertEquals(SeerrProcessingSplit.PROCESSING, seerrProcessingSplit(isComingSoon = false, isOrphaned = false))
    }

    // ── seerrDigitalReleaseDate (PickDigitalReleaseDate) ────────────────────

    private fun country(iso: String, vararg digital: String, theatrical: String = "2020-01-01") =
        SeerrReleaseDateRegion(
            iso31661 = iso,
            releaseDates = buildList {
                add(SeerrReleaseDate(releaseDate = theatrical, type = SeerrReleaseDateType.THEATRICAL))
                digital.forEach { add(SeerrReleaseDate(releaseDate = it, type = SeerrReleaseDateType.DIGITAL)) }
            },
        )

    @Test
    fun `the digital date prefers the region then US then TMDB order`() {
        val regions = listOf(country("DE", "2026-05-01"), country("FR", "2026-04-01"), country("US", "2026-06-01"))

        assertEquals("2026-05-01", regions.seerrDigitalReleaseDate("DE"))
        assertEquals("2026-06-01", regions.seerrDigitalReleaseDate("BR"))
    }

    @Test
    fun `the digital date is the earliest one in the chosen country`() {
        val regions = listOf(country("US", "2026-07-01", "2026-06-15", "2026-06-20"))

        assertEquals("2026-06-15", regions.seerrDigitalReleaseDate("US"))
    }

    @Test
    fun `countries without a digital date are skipped and none at all yields null`() {
        val regions = listOf(country("DE"), country("GB"), country("US", "2026-05-01"))

        assertEquals("2026-05-01", regions.seerrDigitalReleaseDate("DE"))
        assertNull(listOf(country("DE"), country("US")).seerrDigitalReleaseDate("DE"))
        assertNull(emptyList<SeerrReleaseDateRegion>().seerrDigitalReleaseDate("US"))
    }

    // ── seerrQuotaResetAt (formatNextReset) ─────────────────────────────────

    @Test
    fun `a blank or unparseable reset time yields nothing`() {
        assertNull(seerrQuotaResetAt(null, now))
        assertNull(seerrQuotaResetAt("", now))
        assertNull(seerrQuotaResetAt("soon", now))
    }

    @Test
    fun `a passed reset time reads as now`() {
        assertEquals(SeerrQuotaReset.Now, seerrQuotaResetAt("2026-03-10T11:59:59.000Z", now))
    }

    @Test
    fun `the wait reads in minutes then hours then days`() {
        fun at(secondsFromNow: Long) = Instant.fromEpochMilliseconds(now.toEpochMilliseconds() + secondsFromNow * 1_000L).toString()

        assertEquals(SeerrQuotaReset.Now, seerrQuotaResetAt(at(0), now))
        assertEquals(SeerrQuotaReset.Minutes(1), seerrQuotaResetAt(at(20), now), "never less than a minute")
        assertEquals(SeerrQuotaReset.Minutes(30), seerrQuotaResetAt(at(30 * 60), now))
        assertEquals(SeerrQuotaReset.Minutes(59), seerrQuotaResetAt(at(59 * 60 + 10), now))
        assertEquals(SeerrQuotaReset.Hours(1), seerrQuotaResetAt(at(59 * 60 + 40), now), "59m40s rounds to 60 minutes, so hours take over")
        assertEquals(SeerrQuotaReset.Hours(2), seerrQuotaResetAt(at(90 * 60), now), "an hour and a half rounds up")
        assertEquals(SeerrQuotaReset.Hours(35), seerrQuotaResetAt(at(35 * 3_600), now))
        assertEquals(SeerrQuotaReset.Days(2), seerrQuotaResetAt(at(36 * 3_600), now), "36 hours rounds to a day and a half, so days take over")
        assertEquals(SeerrQuotaReset.Days(7), seerrQuotaResetAt(at(7 * 86_400), now))
    }

    // ── seerrQuotaNextResetAt ────────────────────────────────────────────────

    private fun quotaRequest(id: Int, status: SeerrRequestStatus, createdAt: String) =
        SeerrRequestItem(id = id, status = status, createdAt = createdAt)

    @Test
    fun `the next reset is the oldest in-window request plus the window`() {
        val side = SeerrQuotaSide(limit = 5, used = 3, days = 7)

        val requests = listOf(
            quotaRequest(1, SeerrRequestStatus.APPROVED, daysAgo(6)),
            quotaRequest(2, SeerrRequestStatus.APPROVED, daysAgo(3)),
            // Older than the first, but declined: the quota does not count it.
            quotaRequest(3, SeerrRequestStatus.DECLINED, minutesAgo(6 * 1_440 + 600)),
        )

        // Six days ago plus a seven-day window: tomorrow at the same instant.
        assertEquals(
            Instant.fromEpochMilliseconds(now.toEpochMilliseconds() + 86_400_000L).toString(),
            seerrQuotaNextResetAt(side, requests, now),
        )
    }

    @Test
    fun `requests older than the window and declined ones never set the reset`() {
        val side = SeerrQuotaSide(limit = 5, used = 2, days = 7)

        // Only a request from before the window: nothing is rolling off.
        assertNull(seerrQuotaNextResetAt(side, listOf(quotaRequest(1, SeerrRequestStatus.APPROVED, daysAgo(8))), now))
        // A declined request inside the window is not counted by the quota, nor here.
        assertNull(
            seerrQuotaNextResetAt(
                side,
                listOf(
                    quotaRequest(1, SeerrRequestStatus.DECLINED, daysAgo(1)),
                    quotaRequest(2, SeerrRequestStatus.APPROVED, daysAgo(8)),
                ),
                now,
            ),
        )
    }

    @Test
    fun `an unlimited unused or windowless side has no reset`() {
        val requests = listOf(quotaRequest(1, SeerrRequestStatus.APPROVED, daysAgo(1)))

        assertNull(seerrQuotaNextResetAt(null, requests, now))
        assertNull(seerrQuotaNextResetAt(SeerrQuotaSide(limit = 0, used = 3, days = 7), requests, now))
        assertNull(seerrQuotaNextResetAt(SeerrQuotaSide(limit = 5, used = 0, days = 7), requests, now))
        assertNull(seerrQuotaNextResetAt(SeerrQuotaSide(limit = 5, used = 3, days = 0), requests, now))
    }

    // ── date parsing ─────────────────────────────────────────────────────────

    @Test
    fun `a date stamp resolves to its UTC calendar date`() {
        assertEquals(LocalDate.parse("2026-03-10"), seerrUtcDate("2026-03-10"))
        assertEquals(LocalDate.parse("2026-03-10"), seerrUtcDate("2026-03-10T23:30:00.000Z"))
        // 01:30 already on the 11th in +02:00 is still the 10th in UTC.
        assertEquals(LocalDate.parse("2026-03-10"), seerrUtcDate("2026-03-11T01:30:00.000+02:00"))
        assertNull(seerrUtcDate(""))
        assertNull(seerrUtcDate(null))
        assertNull(seerrUtcDate("2026-13-40"))
    }

    @Test
    fun `an instant parses a full timestamp and nothing else`() {
        assertEquals(Instant.parse("2026-03-10T12:00:00Z"), seerrInstant("2026-03-10T12:00:00.000Z"))
        assertNull(seerrInstant("2026-03-10"))
        assertNull(seerrInstant(" "))
    }

    @Test
    fun `today is the UTC calendar date of now`() {
        assertEquals(LocalDate.parse("2026-03-10"), seerrToday(Instant.parse("2026-03-10T23:59:59Z")))
        assertEquals(LocalDate.parse("2026-03-11"), seerrToday(Instant.parse("2026-03-11T00:00:00Z")))
        // 01:30 already on the 11th in +02:00 is still the 10th in UTC.
        assertEquals(LocalDate.parse("2026-03-10"), seerrToday(Instant.parse("2026-03-11T01:30:00.000+02:00")))
    }

    // ── seerrIsQuotaExceeded (isQuotaError) ──────────────────────────────────

    @Test
    fun `only a 403 whose message mentions the quota is a spent quota`() {
        assertTrue(seerrIsQuotaExceeded(403, "Movie Quota exceeded."))
        assertTrue(seerrIsQuotaExceeded(403, "TV quota   EXCEEDED"))
        // A plain permission denial keeps its generic error path.
        assertFalse(seerrIsQuotaExceeded(403, "You do not have permission to request this"))
        assertFalse(seerrIsQuotaExceeded(401, "Quota exceeded"))
        assertFalse(seerrIsQuotaExceeded(null, "Quota exceeded"))
        assertFalse(seerrIsQuotaExceeded(403, null))
    }

    // ── seerrEditRequest (edit before approve) ───────────────────────────────

    private fun tvRequest(
        seasons: List<Int> = listOf(1, 2),
        serverId: Int? = null,
        profileId: Int? = null,
        rootFolder: String? = null,
        tags: List<Int>? = null,
        languageProfileId: Int? = null,
        requesterId: Int = 0,
    ) = SeerrRequestItem(
        id = 7,
        type = "tv",
        media = SeerrRequestMedia(tmdbId = 1398, tvdbId = 121361),
        requestedBy = SeerrUser(id = requesterId),
        serverId = serverId,
        profileId = profileId,
        rootFolder = rootFolder,
        seasons = seasons.map { SeerrRequestSeason(id = it, seasonNumber = it) },
        tags = tags,
        languageProfileId = languageProfileId,
    )

    @Test
    fun `a tv edit carries the current values the options leave unset`() {
        val current = tvRequest(serverId = 3, profileId = 5, rootFolder = "/tv", tags = listOf(9), languageProfileId = 2, requesterId = 11)

        val edit = seerrEditRequest(current, SeerrApproveOptions(profileId = 8))

        assertEquals("tv", edit.mediaType)
        assertEquals(1398, edit.mediaId)
        assertEquals(3, edit.serverId)
        assertEquals(8, edit.profileId)
        assertEquals("/tv", edit.rootFolder)
        assertEquals(listOf(9), edit.tags)
        assertEquals(listOf(1, 2), edit.seasons)
        assertEquals(2, edit.languageProfileId)
        assertEquals(11, edit.userId)
    }

    @Test
    fun `every option overrides its current value`() {
        val current = tvRequest(serverId = 3, profileId = 5, rootFolder = "/tv", tags = listOf(9), languageProfileId = 2, requesterId = 11)

        val edit = seerrEditRequest(
            current,
            SeerrApproveOptions(serverId = 4, profileId = 8, rootFolder = "/media/tv", tags = listOf(1, 2), languageProfileId = 6, userId = 12),
        )

        assertEquals(4, edit.serverId)
        assertEquals(8, edit.profileId)
        assertEquals("/media/tv", edit.rootFolder)
        assertEquals(listOf(1, 2), edit.tags)
        assertEquals(6, edit.languageProfileId)
        assertEquals(12, edit.userId)
    }

    @Test
    fun `a request without overrides keeps empty tags and drops its unset values`() {
        val edit = seerrEditRequest(tvRequest(), SeerrApproveOptions())

        assertNull(edit.serverId)
        assertNull(edit.profileId)
        assertNull(edit.rootFolder)
        // Neither side names tags: the edit still sends an empty list.
        assertEquals(emptyList(), edit.tags)
        assertNull(edit.languageProfileId)
        // No requester on the wire: nobody to reassign to.
        assertNull(edit.userId)
    }

    @Test
    fun `a movie edit carries neither seasons nor a language profile`() {
        val current = SeerrRequestItem(
            id = 9,
            type = "movie",
            media = SeerrRequestMedia(tmdbId = 101),
            requestedBy = SeerrUser(id = 4),
            serverId = 1,
        )

        val edit = seerrEditRequest(current, SeerrApproveOptions(serverId = 2, languageProfileId = 6))

        assertEquals("movie", edit.mediaType)
        assertEquals(101, edit.mediaId)
        assertEquals(2, edit.serverId)
        assertNull(edit.seasons)
        // A language profile is a Sonarr concept: never sent for a movie.
        assertNull(edit.languageProfileId)
        assertEquals(4, edit.userId)
    }

    @Test
    fun `an option set is empty only when every override is unset`() {
        assertFalse(SeerrApproveOptions().hasOverrides)
        assertTrue(SeerrApproveOptions(serverId = 1).hasOverrides)
        assertTrue(SeerrApproveOptions(tags = emptyList()).hasOverrides)
        assertTrue(SeerrApproveOptions(userId = 3).hasOverrides)
    }

    private val TV_QUEUED_PHASES = listOf(
        SeerrRequestPhase.PROCESSING,
        SeerrRequestPhase.APPROVED,
        SeerrRequestPhase.PARTIALLY_AVAILABLE,
    )

    private val MOVIE_QUEUED_PHASES = listOf(SeerrRequestPhase.PROCESSING, SeerrRequestPhase.APPROVED)
}
