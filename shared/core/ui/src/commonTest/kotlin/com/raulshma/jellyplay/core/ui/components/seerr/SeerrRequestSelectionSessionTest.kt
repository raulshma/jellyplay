package com.raulshma.jellyplay.core.ui.components.seerr

import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.SeerrSeason
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceProfile
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceRootFolder
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceServerDefaults
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceTag
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrTvdbCandidate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins [SeerrRequestSelectionSession] — the request sheet's selection holder
 * extracted from the panel's five default-applying effects (ADR-0006:
 * pure commonMain subject → commonTest; the pure decision table itself stays
 * pinned by the jvmTest `SeerrRequestDefaultsTest`).
 *
 * The choreography pins are the point: each field keeps the guard its former
 * effect had, so these assert the exact observable behaviour, including the
 * quirks — profile/root re-apply when their LIST changes (not on a server-id
 * key), tags only on a (serverId, anime) change, and the seasons default
 * does not re-arm until its key changes.
 */
class SeerrRequestSelectionSessionTest {

    private val movieItem = SeerrSearchItem(id = 1, mediaType = "movie")
    private val tvItem = SeerrSearchItem(id = 2, mediaType = "tv")

    private fun profile(id: Int) = SeerrServiceProfile(id = id, name = "Profile$id")

    private fun folder(id: Int, path: String) = SeerrServiceRootFolder(id = id, path = path)

    private fun tag(id: Int) = SeerrServiceTag(id = id, label = "Tag$id")

    private val defaultProfiles = listOf(profile(1), profile(2))
    private val defaultFolders = listOf(folder(1, "/media/movies"), folder(2, "/media/alt"))
    private val defaultTags = listOf(tag(7), tag(8), tag(9))

    private fun nested(
        id: Int,
        activeProfileId: Int? = null,
        activeAnimeProfileId: Int? = null,
        activeDirectory: String? = null,
        activeAnimeDirectory: String? = null,
        activeTags: List<Int> = emptyList(),
        activeAnimeTags: List<Int> = emptyList(),
    ) = SeerrServiceServerDefaults(
        id = id,
        name = "Server$id",
        activeProfileId = activeProfileId,
        activeAnimeProfileId = activeAnimeProfileId,
        activeDirectory = activeDirectory,
        activeAnimeDirectory = activeAnimeDirectory,
        activeTags = activeTags,
        activeAnimeTags = activeAnimeTags,
    )

    private fun radarr(
        id: Int,
        isDefault: Boolean = false,
        profiles: List<SeerrServiceProfile> = defaultProfiles,
        rootFolders: List<SeerrServiceRootFolder> = defaultFolders,
        tags: List<SeerrServiceTag> = defaultTags,
        activeProfileId: Int? = null,
        activeDirectory: String? = null,
        activeTags: List<Int> = emptyList(),
    ) = SeerrRadarrServiceDetail(
        id = id,
        name = "Radarr$id",
        isDefault = isDefault,
        profiles = profiles,
        rootFolders = rootFolders,
        tags = tags,
        server = nested(id, activeProfileId = activeProfileId, activeDirectory = activeDirectory, activeTags = activeTags),
    )

    private fun sonarr(
        id: Int,
        isDefault: Boolean = false,
        profiles: List<SeerrServiceProfile> = defaultProfiles,
        rootFolders: List<SeerrServiceRootFolder> = defaultFolders,
        tags: List<SeerrServiceTag> = defaultTags,
        activeProfileId: Int? = null,
        activeAnimeProfileId: Int? = null,
        activeDirectory: String? = null,
        activeAnimeDirectory: String? = null,
        activeTags: List<Int> = emptyList(),
        activeAnimeTags: List<Int> = emptyList(),
    ) = SeerrSonarrServiceDetail(
        id = id,
        name = "Sonarr$id",
        isDefault = isDefault,
        profiles = profiles,
        rootFolders = rootFolders,
        tags = tags,
        server = nested(
            id,
            activeProfileId = activeProfileId,
            activeAnimeProfileId = activeAnimeProfileId,
            activeDirectory = activeDirectory,
            activeAnimeDirectory = activeAnimeDirectory,
            activeTags = activeTags,
            activeAnimeTags = activeAnimeTags,
        ),
    )

    private fun movieInputs(vararg servers: SeerrRadarrServiceDetail) =
        SeerrRequestInputs(item = movieItem, radarrServers = servers.toList())

    private fun tvInputs(
        vararg servers: SeerrSonarrServiceDetail,
        seasons: List<SeerrSeason> = listOf(SeerrSeason(seasonNumber = 1), SeerrSeason(seasonNumber = 2)),
        isAnime: Boolean = false,
        singleSeasonOnly: Boolean = false,
        needsTvdbMatch: Boolean = false,
        tvdbCandidates: List<SeerrTvdbCandidate> = emptyList(),
    ) = SeerrRequestInputs(
        item = tvItem,
        sonarrServers = servers.toList(),
        seasons = seasons,
        tvIsAnime = isAnime,
        singleSeasonRequestOnly = singleSeasonOnly,
        needsTvdbMatch = needsTvdbMatch,
        tvdbCandidates = tvdbCandidates,
    )

    // ── first-input defaults ────────────────────────────────────────────────

    @Test
    fun defaultsOnFirstInputs_movieSelectsDefaultServerProfileFolderAndTags() {
        val regular = radarr(id = 1, activeProfileId = 1, activeDirectory = "/media/movies", activeTags = listOf(7))
        val defaultServer = radarr(
            id = 2,
            isDefault = true,
            activeProfileId = 2,
            activeDirectory = "/media/alt",
            activeTags = listOf(8),
        )
        val session = SeerrRequestSelectionSession(movieItem)

        session.onInputs(movieInputs(regular, defaultServer))

        assertEquals(1, session.selectedServerIndex)
        assertEquals(1, session.selectedProfileIndex)
        assertEquals(1, session.selectedRootFolderIndex)
        assertEquals(listOf(8), session.selectedTags)
        assertEquals(
            SeerrRequestSelection(
                serverId = 2,
                profileId = 2,
                rootFolder = "/media/alt",
                tags = listOf(8),
                seasons = null,
                tvdbId = null,
            ),
            session.selection(),
        )
    }

    @Test
    fun defaultsOnFirstInputs_tvAnimeUsesAnimeDefaultsAndSelectsAllSeasons() {
        val server = sonarr(
            id = 1,
            isDefault = true,
            activeProfileId = 1,
            activeAnimeProfileId = 2,
            activeDirectory = "/media/movies",
            activeAnimeDirectory = "/media/alt",
            activeTags = listOf(7),
            activeAnimeTags = listOf(5, 6),
        )
        val seasons = listOf(SeerrSeason(seasonNumber = 2), SeerrSeason(seasonNumber = 1))
        val session = SeerrRequestSelectionSession(tvItem)

        session.onInputs(tvInputs(server, seasons = seasons, isAnime = true))

        assertTrue(session.isTv)
        assertTrue(session.isAnime)
        assertEquals(1, session.selectedProfileIndex)
        assertEquals(1, session.selectedRootFolderIndex)
        assertEquals(listOf(5, 6), session.selectedTags)
        assertTrue(session.selectAllSeasons)
        // Available numbers keep effective-seasons order; the grid renders sorted.
        assertEquals(listOf(2, 1), session.availableSeasonNumbers)
        assertEquals(listOf(1, 2), session.sortedSeasons.map { it.seasonNumber })
        assertEquals(listOf(2, 1), session.selection().seasons)
    }

    // ── server guard ────────────────────────────────────────────────────────

    @Test
    fun manualServerPickSurvivesEqualReEmission_resetsWhenServerListsChange() {
        val regular = radarr(id = 1, activeProfileId = 1, activeDirectory = "/media/movies", activeTags = listOf(7))
        val defaultServer = radarr(id = 2, isDefault = true, activeProfileId = 2, activeDirectory = "/media/alt", activeTags = listOf(8))
        val session = SeerrRequestSelectionSession(movieItem)
        session.onInputs(movieInputs(regular, defaultServer))
        assertEquals(1, session.selectedServerIndex)

        session.selectServer(0)
        // Same lists re-emitted (fresh instances, equal content): the former
        // effect keys are unchanged, so the manual pick survives.
        session.onInputs(movieInputs(regular.copy(), defaultServer.copy()))
        assertEquals(0, session.selectedServerIndex)

        // The lists actually change (a server arrives): the server default
        // re-derives, as the unconditional effect did.
        session.onInputs(movieInputs(regular, defaultServer, radarr(id = 3)))
        assertEquals(1, session.selectedServerIndex)
        assertEquals(2, session.selection().serverId)
    }

    // ── profile/root guards (list-keyed, exactly as the effects were) ──────

    @Test
    fun manualProfileSurvivesReEmission_whenProfileListUnchanged() {
        val server = radarr(id = 1, isDefault = true, activeProfileId = 2, activeDirectory = "/media/alt", activeTags = listOf(8))
        val session = SeerrRequestSelectionSession(movieItem)
        session.onInputs(movieInputs(server))
        assertEquals(1, session.selectedProfileIndex)

        session.selectProfile(0)
        // Equal re-emission: currentProfiles compares equal, the effect would
        // not have re-run, and neither does the session.
        val reEmitted = server.copy(
            profiles = server.profiles.map { it.copy() },
            rootFolders = server.rootFolders.map { it.copy() },
            tags = server.tags.map { it.copy() },
        )
        session.onInputs(movieInputs(reEmitted))
        assertEquals(0, session.selectedProfileIndex)
    }

    @Test
    fun manualProfileResets_whenProfileListChanges() {
        val server = radarr(id = 1, isDefault = true, activeProfileId = 2, activeDirectory = "/media/alt", activeTags = listOf(8))
        val session = SeerrRequestSelectionSession(movieItem)
        session.onInputs(movieInputs(server))
        session.selectProfile(0)

        // A refresh changing the profile list re-runs the former
        // LaunchedEffect(currentProfiles) — the manual pick dies even though
        // the server did not change. (This is why the guard stays list-keyed.)
        session.onInputs(movieInputs(server.copy(profiles = server.profiles + profile(3))))
        assertEquals(1, session.selectedProfileIndex)
    }

    @Test
    fun profileAndRootResetOnServerChange_viaManualSelectServer() {
        val first = radarr(id = 1, isDefault = true, activeProfileId = 2, activeDirectory = "/media/alt", activeTags = listOf(7))
        val second = radarr(
            id = 2,
            profiles = listOf(profile(10), profile(20)),
            rootFolders = listOf(folder(3, "/media/second"), folder(4, "/media/second-alt")),
            tags = listOf(tag(9)),
            activeProfileId = 20,
            activeDirectory = "/media/second-alt",
            activeTags = listOf(9),
        )
        val session = SeerrRequestSelectionSession(movieItem)
        session.onInputs(movieInputs(first, second))
        session.selectProfile(0)
        session.selectRootFolder(0)

        session.selectServer(1)

        assertEquals(1, session.selectedServerIndex)
        assertEquals(1, session.selectedProfileIndex)
        assertEquals(1, session.selectedRootFolderIndex)
        assertEquals(listOf(9), session.selectedTags)
        assertEquals(20, session.selection().profileId)
        assertEquals("/media/second-alt", session.selection().rootFolder)
    }

    @Test
    fun profileStaysManual_whenNewServerProfilesAreEqual_oldListKeyQuirkPreserved() {
        // Both servers carry equal profile lists but different defaults. The
        // former effect keyed on (currentProfiles, isAnime) only, so switching
        // servers did NOT re-apply the profile default here. Preserved
        // verbatim — a server-id key would have reset to index 1.
        val first = radarr(id = 1, isDefault = true, activeProfileId = 2)
        val second = radarr(id = 2, activeProfileId = 2)
        val session = SeerrRequestSelectionSession(movieItem)
        session.onInputs(movieInputs(first, second))
        assertEquals(1, session.selectedProfileIndex)
        session.selectProfile(0)

        session.selectServer(1)

        assertEquals(0, session.selectedProfileIndex)
        // Tags are server-id keyed, so they DO reset on the same switch.
        assertEquals(2, session.selection().serverId)
    }

    // ── tags guard ──────────────────────────────────────────────────────────

    @Test
    fun tagsManualEditsSurviveSameServerReEmission_resetOnAnimeAndServerChange() {
        val server = sonarr(id = 1, isDefault = true, activeTags = listOf(7), activeAnimeTags = listOf(5))
        val other = sonarr(id = 2, activeTags = listOf(8), activeAnimeTags = listOf(6))
        val session = SeerrRequestSelectionSession(tvItem)
        session.onInputs(tvInputs(server, other))
        assertEquals(listOf(7), session.selectedTags)

        session.toggleTag(9)
        session.toggleTag(7)
        assertEquals(listOf(9), session.selectedTags)

        // Same server + same anime flag, but the tag catalogue and even the
        // server's default tags changed: the (serverId, anime) key is
        // unchanged, so manual edits survive (the former inner guard).
        val refreshed = server.copy(
            tags = server.tags + tag(10),
            server = server.server?.copy(activeTags = listOf(70)),
        )
        session.onInputs(tvInputs(refreshed, other))
        assertEquals(listOf(9), session.selectedTags)

        // Anime transition → key changes → anime defaults re-apply.
        session.onInputs(tvInputs(refreshed, other, isAnime = true))
        assertEquals(listOf(5), session.selectedTags)

        // Server transition → key changes → the new server's defaults apply.
        session.selectServer(1)
        assertEquals(listOf(6), session.selectedTags)
    }

    @Test
    fun reselectingSameServerClearsTags_withoutReapplyingDefaults() {
        // The former dropdown callback cleared tags before the effects ran;
        // re-picking the same server left the (unchanged) tags key applied,
        // so the clear stuck. Preserved.
        val session = SeerrRequestSelectionSession(movieItem)
        session.onInputs(movieInputs(radarr(id = 1, isDefault = true, activeTags = listOf(7))))
        session.toggleTag(8)
        assertEquals(listOf(7, 8), session.selectedTags)

        session.selectServer(0)

        assertEquals(emptyList(), session.selectedTags)
        assertNull(session.selection().tags)
    }

    @Test
    fun tagsNotReappliedOnAutoSwitchToServerWithEqualTagList() {
        // The former tags effect keyed on (currentTags, isAnime) OUTSIDE its
        // (serverId, anime) gate: an auto-switch (server default flips) to a
        // server carrying a structurally equal tag list never re-ran the
        // effect, so manual edits survived despite the server-id change —
        // the same equal-list quirk profile/root keep. Pinned.
        val first = sonarr(id = 1, isDefault = true, activeTags = listOf(7))
        val second = sonarr(id = 2, activeTags = listOf(8))
        val session = SeerrRequestSelectionSession(tvItem)
        session.onInputs(tvInputs(first, second))
        assertEquals(listOf(7), session.selectedTags)

        session.toggleTag(9)
        assertEquals(listOf(7, 9), session.selectedTags)

        // Default flips to the second server; tag lists are equal (defaultTags).
        session.onInputs(tvInputs(first.copy(isDefault = false), second.copy(isDefault = true)))
        assertEquals(2, session.selection().serverId)
        assertEquals(listOf(7, 9), session.selectedTags)
    }

    // ── seasons ─────────────────────────────────────────────────────────────

    @Test
    fun toggleSeasonFromAllExpandsToManualSet_thenTogglesMembership() {
        val session = SeerrRequestSelectionSession(tvItem)
        session.onInputs(
            tvInputs(sonarr(id = 1, isDefault = true), seasons = listOf(1, 2, 3).map { SeerrSeason(seasonNumber = it) }),
        )
        assertTrue(session.selectAllSeasons)

        session.toggleSeason(1)
        assertFalse(session.selectAllSeasons)
        assertEquals(listOf(2, 3), session.selectedSeasonNumbers)
        assertEquals(listOf(2, 3), session.selection().seasons)

        session.toggleSeason(1)
        assertEquals(listOf(2, 3, 1), session.selectedSeasonNumbers)

        // Switch off seeds the full manual set; switch on clears it.
        session.setAllSeasonsSelected(false)
        assertEquals(listOf(1, 2, 3), session.selectedSeasonNumbers)
        session.setAllSeasonsSelected(true)
        assertTrue(session.selectAllSeasons)
        assertEquals(emptyList(), session.selectedSeasonNumbers)
        assertEquals(listOf(1, 2, 3), session.selection().seasons)
    }

    @Test
    fun seasonsDefaultDoesNotRearm_whenManualPicksClearedWithoutSeasonChange() {
        // The former effect read selectedSeasonNumbers but was not keyed on
        // it: emptying the manual set does not re-arm "all" until the seasons
        // (or the cap flag) actually change. Preserved via the seasons key.
        val session = SeerrRequestSelectionSession(tvItem)
        val seasons = listOf(1, 2, 3).map { SeerrSeason(seasonNumber = it) }
        session.onInputs(tvInputs(sonarr(id = 1, isDefault = true), seasons = seasons))
        session.toggleSeason(1)
        session.toggleSeason(2)
        session.toggleSeason(3)
        assertEquals(emptyList(), session.selectedSeasonNumbers)
        assertFalse(session.selectAllSeasons)

        session.onInputs(tvInputs(sonarr(id = 1, isDefault = true), seasons = seasons))
        assertFalse(session.selectAllSeasons)

        session.onInputs(tvInputs(sonarr(id = 1, isDefault = true), seasons = seasons + SeerrSeason(seasonNumber = 4)))
        assertTrue(session.selectAllSeasons)
    }

    @Test
    fun singleSeasonOnly_forcesAllOff_radioPickAndSelection() {
        val session = SeerrRequestSelectionSession(tvItem)
        val server = sonarr(id = 1, isDefault = true)
        val seasons = listOf(1, 2, 3).map { SeerrSeason(seasonNumber = it) }
        session.onInputs(tvInputs(server, seasons = seasons, singleSeasonOnly = true))
        assertFalse(session.selectAllSeasons)
        // TV under the cap submits the (still empty) manual list, not null.
        assertEquals(emptyList(), session.selection().seasons)

        session.toggleSeason(2)
        assertEquals(listOf(2), session.selectedSeasonNumbers)
        session.toggleSeason(3)
        assertEquals(listOf(3), session.selectedSeasonNumbers)
        session.toggleSeason(3)
        assertEquals(listOf(3), session.selectedSeasonNumbers)
        assertEquals(listOf(3), session.selection().seasons)

        // Lifting the cap re-keys the seasons default, but the manual pick
        // still blocks it (the predicate), so "all" stays off.
        session.onInputs(tvInputs(server, seasons = seasons, singleSeasonOnly = false))
        assertFalse(session.selectAllSeasons)
        assertEquals(listOf(3), session.selection().seasons)
    }

    @Test
    fun singleSeasonCapFlipKeepsManualPicks_untilRowRadioPick() {
        // The former seasons effect only forced selectAllSeasons off when the
        // cap flipped on — a multi-season manual set survived the flip (the
        // Request button stays disabled at size != 1 until a row radio-pick
        // collapses it). Preserved: onInputs never clears the manual list.
        val session = SeerrRequestSelectionSession(tvItem)
        val server = sonarr(id = 1, isDefault = true)
        val seasons = listOf(1, 2, 3).map { SeerrSeason(seasonNumber = it) }
        session.onInputs(tvInputs(server, seasons = seasons))
        session.toggleSeason(1)
        assertEquals(listOf(2, 3), session.selectedSeasonNumbers)

        session.onInputs(tvInputs(server, seasons = seasons, singleSeasonOnly = true))
        assertFalse(session.selectAllSeasons)
        assertEquals(listOf(2, 3), session.selectedSeasonNumbers)
        assertEquals(listOf(2, 3), session.selection().seasons)

        session.toggleSeason(2)
        assertEquals(listOf(2), session.selectedSeasonNumbers)
    }

    // ── TVDB manual match ───────────────────────────────────────────────────

    @Test
    fun manualTvdbFiltersDigitsAndWinsOverCandidate() {
        val candidates = listOf(SeerrTvdbCandidate(tvdbId = 111), SeerrTvdbCandidate(tvdbId = 222))
        val session = SeerrRequestSelectionSession(tvItem)
        session.onInputs(tvInputs(sonarr(id = 1, isDefault = true), needsTvdbMatch = true, tvdbCandidates = candidates))

        assertNull(session.selection().tvdbId)
        session.selectTvdbCandidate(1)
        assertEquals(222, session.selection().tvdbId)

        session.setManualTvdb("12a3")
        assertEquals("123", session.manualTvdbId)
        assertEquals(123, session.selection().tvdbId)

        session.setManualTvdb("")
        assertEquals(222, session.selection().tvdbId)
        session.selectTvdbCandidate(-1)
        assertNull(session.selection().tvdbId)
    }

    // ── selection() null arms ───────────────────────────────────────────────

    @Test
    fun selectionBeforeAnyInputsIsAllNull() {
        val session = SeerrRequestSelectionSession(movieItem)
        assertEquals(SeerrRequestSelection(), session.selection())
    }

    @Test
    fun selectionNullArms_whenServersAndProfilesAbsent() {
        val movie = SeerrRequestSelectionSession(movieItem)
        movie.onInputs(movieInputs())
        assertEquals(SeerrRequestSelection(), movie.selection())

        val bare = radarr(id = 1, profiles = emptyList(), rootFolders = emptyList(), tags = emptyList())
        movie.onInputs(movieInputs(bare))
        val selection = movie.selection()
        assertEquals(1, selection.serverId)
        assertNull(selection.profileId)
        assertNull(selection.rootFolder)
        assertNull(selection.tags)
        assertNull(selection.seasons)
        assertNull(selection.tvdbId)
    }

    @Test
    fun selectionTvdbIdStaysNull_whenMatchNotNeeded() {
        val session = SeerrRequestSelectionSession(tvItem)
        session.onInputs(tvInputs(sonarr(id = 1, isDefault = true), needsTvdbMatch = false))
        session.setManualTvdb("999")
        assertNull(session.selection().tvdbId)
    }

    // ── item identity ───────────────────────────────────────────────────────

    @Test
    fun feedingADifferentItemResetsTheSession() {
        val server = radarr(id = 1, isDefault = true, activeProfileId = 2, activeTags = listOf(8))
        val session = SeerrRequestSelectionSession(movieItem)
        session.onInputs(movieInputs(server))
        session.selectProfile(0)
        session.toggleTag(7)

        session.onInputs(SeerrRequestInputs(item = movieItem.copy(id = 99), radarrServers = listOf(server)))

        assertEquals(1, session.selectedProfileIndex)
        assertEquals(listOf(8), session.selectedTags)
    }
}
