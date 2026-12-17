package com.raulshma.jellyplay.core.model.arr

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the Download History tab's pure fold — the reference's merged *arr
 * "recently downloaded" window mirrored client-side: only imports and
 * failures survive, Sonarr's per-episode records fold back into one row per
 * season-pack grab, the merged list is newest-first and capped at 200 rows,
 * and a user scoped to their own requests sees only their titles.
 */
class ArrDownloadHistoryTest {

    private fun event(
        historyId: Int,
        eventType: String = ARR_EVENT_IMPORTED,
        downloadId: String? = null,
        dateUtc: String? = null,
        episodeNumber: Int? = null,
        tmdbId: Int? = 1396,
    ) = ArrDownloadEvent(
        historyId = historyId,
        eventType = eventType,
        dateUtc = dateUtc,
        tmdbId = tmdbId,
        tvdbId = 81189,
        title = "Breaking Bad",
        seasonNumber = 1,
        episodeNumber = episodeNumber,
        episodeTitle = "Episode $episodeNumber",
        downloadId = downloadId,
    )

    // ── outcome mapping ──────────────────────────────────────────────────────

    @Test
    fun `only imports and failures are kept, matched case-insensitively`() {
        assertEquals(ArrDownloadOutcome.IMPORTED, arrDownloadOutcomeOf("downloadFolderImported"))
        assertEquals(ArrDownloadOutcome.FAILED, arrDownloadOutcomeOf("downloadFailed"))
        assertEquals(ArrDownloadOutcome.IMPORTED, arrDownloadOutcomeOf("DownloadFolderImported"))
        assertEquals(ArrDownloadOutcome.FAILED, arrDownloadOutcomeOf("DOWNLOADFAILED"))
        // Grabs, renames, upgrades and anything else never reach the tab.
        assertNull(arrDownloadOutcomeOf("grabbed"))
        assertNull(arrDownloadOutcomeOf("episodeFileRenamed"))
        assertNull(arrDownloadOutcomeOf("downloadImported"))
        assertNull(arrDownloadOutcomeOf(""))
    }

    // ── Radarr: one record, one row ──────────────────────────────────────────

    @Test
    fun `radarr record maps to a single row keyed by instance and history id`() {
        val entry = ArrDownloadEvent(
            historyId = 77,
            eventType = "downloadFolderImported",
            dateUtc = "2026-02-02T03:04:05Z",
            tmdbId = 550,
            title = "Fight Club",
            year = 1999,
            posterPath = "/Media/9/poster.jpg",
        ).toRadarrHistoryEntry(instanceKey = "main")
        requireNotNull(entry)
        assertEquals("RADARR-main-77", entry.key)
        assertEquals(ArrServiceKind.RADARR, entry.service)
        assertEquals(ArrDownloadOutcome.IMPORTED, entry.outcome)
        assertEquals("Fight Club", entry.title)
        assertEquals(1999, entry.year)
        assertEquals(550, entry.tmdbId)
        assertEquals("/Media/9/poster.jpg", entry.posterPath)
        assertEquals(1, entry.importedCount)
        assertEquals(0, entry.failedCount)
        assertEquals(1, entry.episodeCount, "a movie event is one whole item — nothing folded")

        val failed = ArrDownloadEvent(historyId = 78, eventType = "downloadFailed", title = "Fight Club")
            .toRadarrHistoryEntry(instanceKey = "main")
        requireNotNull(failed)
        assertEquals(ArrDownloadOutcome.FAILED, failed.outcome)
        assertEquals(0, failed.importedCount)
        assertEquals(1, failed.failedCount)

        assertNull(
            ArrDownloadEvent(historyId = 79, eventType = "grabbed", title = "Fight Club")
                .toRadarrHistoryEntry(instanceKey = "main"),
            "an event the tab drops has no row",
        )
    }

    // ── Sonarr: the per-episode season-pack fold ─────────────────────────────

    @Test
    fun `season pack records sharing a download id fold into one partial row`() {
        // One grab, three episodes, the middle one's import failed — the
        // reference shows this as ONE event, not three.
        val rows = groupSonarrDownloadEvents(
            listOf(
                event(1, ARR_EVENT_IMPORTED, downloadId = "pack", dateUtc = "2026-02-02T03:04:05Z", episodeNumber = 1),
                event(2, ARR_EVENT_FAILED, downloadId = "pack", dateUtc = "2026-02-02T03:04:09Z", episodeNumber = 2),
                event(3, ARR_EVENT_IMPORTED, downloadId = "pack", dateUtc = "2026-02-02T03:04:07Z", episodeNumber = 3),
            ),
            instanceKey = "main",
        )
        assertEquals(1, rows.size)
        val pack = rows.single()
        assertEquals("SONARR-main-1-2-3", pack.key)
        assertEquals(ArrServiceKind.SONARR, pack.service)
        assertEquals(ArrDownloadOutcome.PARTIAL, pack.outcome)
        assertEquals(3, pack.episodeCount)
        assertEquals(2, pack.importedCount)
        assertEquals(1, pack.failedCount)
        assertEquals(1, pack.firstEpisode)
        assertEquals(3, pack.lastEpisode)
        assertNull(pack.episodeNumber, "a folded row has no single episode number")
        assertNull(pack.episodeTitle)
        // The group reads as its first record's title and season, and its
        // date is the NEWEST among its records (not the first one's).
        assertEquals("Breaking Bad", pack.title)
        assertEquals(1, pack.seasonNumber)
        assertEquals("2026-02-02T03:04:09Z", pack.dateUtc)
    }

    @Test
    fun `pack date picks the newest valid record and preserves tie and invalid handling`() {
        val tie = groupSonarrDownloadEvents(
            listOf(
                event(1, downloadId = "pack", dateUtc = "2026-02-02T03:04:09Z", episodeNumber = 1),
                event(2, downloadId = "pack", dateUtc = "2026-02-02T05:04:09+02:00", episodeNumber = 2),
                event(3, downloadId = "pack", dateUtc = "not-a-date", episodeNumber = 3),
            ),
            instanceKey = "main",
        ).single()
        assertEquals(
            "2026-02-02T03:04:09Z",
            tie.dateUtc,
            "equal instants tie: the first occurrence wins",
        )

        val mixed = groupSonarrDownloadEvents(
            listOf(
                event(1, downloadId = "pack", dateUtc = "not-a-date", episodeNumber = 1),
                event(2, downloadId = "pack", dateUtc = "2026-02-02T03:04:05Z", episodeNumber = 2),
                event(3, downloadId = "pack", dateUtc = "2026-02-02T03:04:09Z", episodeNumber = 3),
                event(4, downloadId = "pack", dateUtc = "yesterday", episodeNumber = 4),
            ),
            instanceKey = "main",
        ).single()
        assertEquals("2026-02-02T03:04:09Z", mixed.dateUtc)

        val allInvalid = groupSonarrDownloadEvents(
            listOf(
                event(1, downloadId = "pack", dateUtc = "first-invalid", episodeNumber = 1),
                event(2, downloadId = "pack", dateUtc = "second-invalid", episodeNumber = 2),
            ),
            instanceKey = "main",
        ).single()
        assertEquals(
            "first-invalid",
            allInvalid.dateUtc,
            "unparseable dates tie at the floor: the first occurrence wins",
        )
    }

    @Test
    fun `a fully imported pack reads imported and a fully failed one failed`() {
        val imported = groupSonarrDownloadEvents(
            listOf(
                event(1, downloadId = "a", episodeNumber = 1),
                event(2, downloadId = "a", episodeNumber = 2),
            ),
            instanceKey = "main",
        ).single()
        assertEquals(ArrDownloadOutcome.IMPORTED, imported.outcome)
        assertEquals(1, imported.firstEpisode)
        assertEquals(2, imported.lastEpisode)
        assertEquals(2, imported.episodeCount)

        val failed = groupSonarrDownloadEvents(
            listOf(
                event(1, ARR_EVENT_FAILED, downloadId = "b", episodeNumber = 1),
                event(2, ARR_EVENT_FAILED, downloadId = "b", episodeNumber = 2),
            ),
            instanceKey = "main",
        ).single()
        assertEquals(ArrDownloadOutcome.FAILED, failed.outcome)
        assertEquals(0, failed.importedCount)
        assertEquals(2, failed.failedCount)
    }

    @Test
    fun `records with distinct download ids stay separate rows with their episode identity`() {
        val rows = groupSonarrDownloadEvents(
            listOf(
                event(1, downloadId = "a", dateUtc = "2026-02-02T03:04:05Z", episodeNumber = 1),
                event(2, ARR_EVENT_FAILED, downloadId = "b", dateUtc = "2026-02-03T03:04:05Z", episodeNumber = 2),
            ),
            instanceKey = "main",
        )
        assertEquals(2, rows.size)
        assertEquals(listOf("SONARR-main-1", "SONARR-main-2"), rows.map { it.key })
        assertEquals(ArrDownloadOutcome.IMPORTED, rows[0].outcome)
        assertEquals(ArrDownloadOutcome.FAILED, rows[1].outcome)
        assertEquals(1, rows[0].episodeNumber)
        assertEquals("Episode 1", rows[0].episodeTitle)
        assertEquals(2, rows[1].episodeNumber)
        assertEquals(1, rows[0].episodeCount)
        assertEquals(1, rows[0].importedCount)
        assertEquals(1, rows[1].failedCount)
        assertEquals("2026-02-03T03:04:05Z", rows[1].dateUtc)
    }

    @Test
    fun `records without a download id each stand alone`() {
        // No shared guid means no evidence the records belong to one grab —
        // they must never be merged into a phantom pack.
        val rows = groupSonarrDownloadEvents(
            listOf(
                event(1, downloadId = null, episodeNumber = 1),
                event(2, eventType = ARR_EVENT_FAILED, downloadId = "", episodeNumber = 2),
            ),
            instanceKey = "main",
        )
        assertEquals(2, rows.size)
        assertTrue(rows.map { it.key }.toSet().size == 2, "each guideless record keys apart: ${rows.map { it.key }}")
        assertEquals(listOf(ArrDownloadOutcome.IMPORTED, ArrDownloadOutcome.FAILED), rows.map { it.outcome })
        assertEquals(listOf(1, 2), rows.map { it.episodeNumber })
    }

    @Test
    fun `a pack with no episode numbers reports its span but no episode range`() {
        val pack = groupSonarrDownloadEvents(
            listOf(
                event(1, downloadId = "a", episodeNumber = null),
                event(2, downloadId = "a", episodeNumber = null),
            ),
            instanceKey = "main",
        ).single()
        assertEquals(2, pack.episodeCount)
        assertNull(pack.firstEpisode)
        assertNull(pack.lastEpisode)
    }

    @Test
    fun `dropped events never reach a group and a row keys by its own history ids`() {
        val rows = groupSonarrDownloadEvents(
            listOf(
                event(1, eventType = "grabbed", downloadId = "pack", episodeNumber = 1),
                event(2, downloadId = "pack", episodeNumber = 2),
                event(3, eventType = "episodeFileRenamed", downloadId = null),
                event(4, downloadId = null, episodeNumber = 4),
            ),
            instanceKey = "main",
        )
        // The grabbed record did not join the pack (row 2 stands alone), and
        // the guideless row 4 keys off its OWN history id — never off a
        // positional index the dropped rows could have shifted.
        assertEquals(listOf("SONARR-main-2", "SONARR-main-4"), rows.map { it.key })
        assertEquals(1, rows[0].episodeCount)
        assertEquals(4, rows[1].episodeNumber)
    }

    // ── the merged window ────────────────────────────────────────────────────

    @Test
    fun `merged history is newest first with undated rows last and capped at 200`() {
        fun row(key: String, dateUtc: String?) =
            ArrHistoryEntry(
                key = key,
                service = ArrServiceKind.SONARR,
                outcome = ArrDownloadOutcome.IMPORTED,
                title = key,
                dateUtc = dateUtc,
            )

        val merged = mergeArrDownloadHistory(
            listOf(
                row("older", "2026-01-01T00:00:00Z"),
                row("newest", "2026-03-01T00:00:00Z"),
                row("undated", null),
                row("unparseable", "yesterday"),
                row("middle", "2026-02-01T00:00:00Z"),
            ),
        )
        assertEquals(listOf("newest", "middle", "older", "undated", "unparseable"), merged.map { it.key })

        val many = (1..ARR_DOWNLOAD_HISTORY_WINDOW + 40).map { row("row-$it", "2026-01-01T00:00:00Z") }
        assertEquals(ARR_DOWNLOAD_HISTORY_WINDOW, mergeArrDownloadHistory(many).size)
    }

    @Test
    fun `merged history keeps input order on equal instants and sorts null and unparseable dates last`() {
        fun row(key: String, dateUtc: String?) =
            ArrHistoryEntry(
                key = key,
                service = ArrServiceKind.SONARR,
                outcome = ArrDownloadOutcome.IMPORTED,
                title = key,
                dateUtc = dateUtc,
            )

        val merged = mergeArrDownloadHistory(
            listOf(
                row("undated-a", null),
                row("equal-z", "2026-01-01T00:00:00Z"),
                row("invalid-a", "not-a-date"),
                row("equal-offset", "2026-01-01T01:00:00+01:00"),
                row("older", "2025-12-31T23:59:59Z"),
                row("undated-b", null),
                row("invalid-b", "yesterday"),
            ),
        )
        // Equal instants tie: stable sort keeps their input order. Null and
        // unparseable dates all sit at the floor, last, in their input order.
        assertEquals(
            listOf("equal-z", "equal-offset", "older", "undated-a", "invalid-a", "undated-b", "invalid-b"),
            merged.map { it.key },
        )
    }

    @Test
    fun `merged window cap drops lower-ranked rows and keeps ties in input order`() {
        fun row(key: String, dateUtc: String?) =
            ArrHistoryEntry(
                key = key,
                service = ArrServiceKind.SONARR,
                outcome = ArrDownloadOutcome.IMPORTED,
                title = key,
                dateUtc = dateUtc,
            )

        val dated = (1..ARR_DOWNLOAD_HISTORY_WINDOW).map { row("row-$it", "2026-01-01T00:00:00Z") }
        val capped = mergeArrDownloadHistory(
            listOf(row("undated", null)) + dated,
        )
        assertEquals(
            dated.map { it.key },
            capped.map { it.key },
            "the undated row sorts last and is dropped by the cap; equal dates keep input order",
        )
    }

    // ── scoping ──────────────────────────────────────────────────────────────

    @Test
    fun `a null scope keeps every row`() {
        val rows = listOf(
            ArrHistoryEntry("tv", ArrServiceKind.SONARR, ArrDownloadOutcome.IMPORTED, "A", null, tmdbId = 1396),
            ArrHistoryEntry("movie", ArrServiceKind.RADARR, ArrDownloadOutcome.IMPORTED, "B", null, tmdbId = 550),
            ArrHistoryEntry("anonymous", ArrServiceKind.SONARR, ArrDownloadOutcome.IMPORTED, "C", null),
        )
        assertEquals(rows, rows.scopedToOwnRequests(null))
    }

    @Test
    fun `a scope keeps only the rows whose tmdb id is allowed for their own service`() {
        val tvRow = ArrHistoryEntry("tv", ArrServiceKind.SONARR, ArrDownloadOutcome.IMPORTED, "A", null, tmdbId = 1396)
        val movieRow = ArrHistoryEntry("movie", ArrServiceKind.RADARR, ArrDownloadOutcome.IMPORTED, "B", null, tmdbId = 1396)
        val otherMovie = ArrHistoryEntry("other", ArrServiceKind.RADARR, ArrDownloadOutcome.IMPORTED, "C", null, tmdbId = 550)
        val anonymous = ArrHistoryEntry("anonymous", ArrServiceKind.SONARR, ArrDownloadOutcome.IMPORTED, "D", null)
        val rows = listOf(tvRow, movieRow, otherMovie, anonymous)

        // The user requested the SHOW 1396 only: the movie that happens to
        // share the number is a different title, and stays hidden.
        assertEquals(listOf(tvRow), rows.scopedToOwnRequests(setOf(1396 to ArrServiceKind.SONARR)))
        assertEquals(
            listOf(tvRow, otherMovie),
            rows.scopedToOwnRequests(setOf(1396 to ArrServiceKind.SONARR, 550 to ArrServiceKind.RADARR)),
        )
        assertEquals(
            emptyList<ArrHistoryEntry>(),
            rows.scopedToOwnRequests(emptySet()),
            "blocked: Seerr unlinked, or the user has no requests of their own",
        )
    }
}
