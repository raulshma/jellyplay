package com.raulshma.jellyplay.core.ui.components.seerr

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.model.seerr.SeerrSeason
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceProfile
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceRootFolder
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceTag
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.kind

/**
 * The request sheet's selection state, extracted from [SeerrRequestPanel]'s
 * eight `remember(item.id)` vars and five default-applying `LaunchedEffect`s.
 * The panel is now a renderer over this holder: it `remember`s one instance
 * per item (the same keying the former vars carried — a manual pick still
 * dies with the composition / process, no saved-state was added), feeds it
 * the current [SeerrRequestInputs] via [onInputs] during composition, renders
 * from the readable state below, forwards every picker callback to the manual
 * commands, and submits [selection].
 *
 * State is Compose snapshot state (the `InlineConfirmState` precedent in
 * core:ui), not a `StateFlow`: the sole consumer is a composable reading the
 * fields in composition, and snapshot reads/writes keep the renderer's
 * `selectedIndex = session.selectedServerIndex` lines verbatim-shaped.
 *
 * Constructor deviation (brief said "(item, singleSeasonOnly) approx"):
 * `singleSeasonOnly` is deliberately NOT a constructor copy — it rides every
 * [SeerrRequestInputs] and the former seasons effect re-read it on each
 * inputs change (flipping the preference mid-session forces all-seasons off),
 * so a constructor copy would go stale. The constructor keeps only the item
 * identity: [onInputs] resets the whole session when the fed item's id
 * differs (mirroring `remember(item.id)` recreation on reuse), and the media
 * gates are re-derived from each inputs bundle.
 *
 * ## Default re-application — per-field guards preserved exactly
 *
 * [onInputs] is a single transition, but each field keeps the guard its
 * former `LaunchedEffect` actually had (keyed at [onInputs] replay, compared
 * by structural equality exactly as effect keys were):
 *  - server: re-derived when `(isTv, radarrServers, sonarrServers)` changes —
 *    unconditionally on that change, so a manual pick survives replays of
 *    equal inputs and dies on the next server-list change;
 *  - profile / root folder: re-derived when `(currentProfiles, isAnime)` /
 *    `(currentRootFolders, isAnime)` changes. Deliberately NOT keyed on the
 *    server id: the former effects keyed on the current list itself, so on a
 *    server switch the reset fires because the new server's list differs —
 *    and in the edge where two servers carry equal profile lists it did NOT
 *    fire (the manual index survived, coerced at render). Unifying these to a
 *    server-id key would reset in that edge and change observable behavior,
 *    so the list keys stay. A manual pick therefore survives a re-emission
 *    whose lists are equal, and resets when the lists actually change (a
 *    refresh with new contents, or switching between servers whose lists
 *    differ);
 *  - tags: the former effect ran on `(currentTags, isAnime)` with an inner
 *    `(serverId, isAnime)` gate — both layers stay: the inner
 *    [SeerrRequestDefaults.tagsApplicationKey] must change AND the effect key
 *    must have changed since last evaluation, so switching to a server with a
 *    structurally equal tag list does not reapply defaults (the same
 *    equal-list quirk profile/root keep), preserving manual edits within a
 *    server;
 *  - seasons: re-derived when `(effectiveSeasons, singleSeasonOnly)` changes.
 *    The predicate reads the manual pick list at transition time but the key
 *    does not include it — clearing every manual pick does not re-arm the
 *    all-seasons default until the seasons (or the cap flag) change.
 *
 * Ordering note: the former effects settled over multiple frames (server
 * effect → recomposition → profile/tags effects re-ran for the new server).
 * One [onInputs] transition applies server first, then derives the current
 * server's lists and applies profile/root/tags for it, landing directly on
 * the same settled state without the intermediate frame. [selectServer]
 * likewise applies the new server's profile/root/tag defaults immediately
 * (after the former callback's tag clear), which is the state the effect
 * cascade settled into.
 *
 * The pure decision table stays in [SeerrRequestDefaults] (untouched); this
 * holder owns only the choreography of when each decision re-applies.
 */
@Stable
internal class SeerrRequestSelectionSession(item: SeerrSearchItem) {

    private var itemId: Int = item.id
    private var lastInputs: SeerrRequestInputs? = null

    // Per-field applied keys — `null` is the never-applied sentinel each
    // former effect started from (its first run always applied).
    private var appliedServerKey: Triple<Boolean, List<SeerrRadarrServiceDetail>, List<SeerrSonarrServiceDetail>>? = null
    private var appliedProfileKey: Pair<List<SeerrServiceProfile>?, Boolean>? = null
    private var appliedRootFolderKey: Pair<List<SeerrServiceRootFolder>?, Boolean>? = null
    private var appliedTagsKey: Pair<Int?, Boolean>? = null
    private var appliedTagsEffectKey: Pair<List<SeerrServiceTag>?, Boolean>? = null
    private var appliedSeasonsKey: Pair<List<SeerrSeason>, Boolean>? = null

    // ── Selection state (formerly the eight remember(item.id) vars) ──

    var selectedServerIndex: Int by mutableStateOf(0)
        private set
    var selectedProfileIndex: Int by mutableStateOf(0)
        private set
    var selectedRootFolderIndex: Int by mutableStateOf(0)
        private set
    var selectedTags: List<Int> by mutableStateOf(emptyList())
        private set
    var selectAllSeasons: Boolean by mutableStateOf(true)
        private set
    var selectedSeasonNumbers: List<Int> by mutableStateOf(emptyList())
        private set

    /** Manual TVDB match candidate index (-1 = none / let Seerr resolve). */
    var selectedTvdbIndex: Int by mutableStateOf(-1)
        private set

    /** Hand-typed TVDB id text (digits only, filtered in [setManualTvdb]). */
    var manualTvdbId: String by mutableStateOf("")
        private set

    // ── Derived state, recomputed per transition from the fed inputs ──

    var isTv: Boolean by mutableStateOf(false)
        private set
    var isAnime: Boolean by mutableStateOf(false)
        private set
    var effectiveSeasons: List<SeerrSeason> by mutableStateOf(emptyList())
        private set
    var availableSeasonNumbers: List<Int> by mutableStateOf(emptyList())
        private set
    var sortedSeasons: List<SeerrSeason> by mutableStateOf(emptyList())
        private set
    var currentProfiles: List<SeerrServiceProfile>? by mutableStateOf(null)
        private set
    var currentRootFolders: List<SeerrServiceRootFolder>? by mutableStateOf(null)
        private set
    var currentTags: List<SeerrServiceTag>? by mutableStateOf(null)
        private set

    private var currentRadarrServer: SeerrRadarrServiceDetail? = null
    private var currentSonarrServer: SeerrSonarrServiceDetail? = null

    /**
     * The single inputs transition (replaces the five default-applying
     * effects): apply each field's default iff that field's applied key
     * changed, in the former declaration order — server, then the profiles /
     * root folders / tags of the (possibly just re-defaulted) current server,
     * then seasons. Replaying equal inputs is a no-op per field.
     */
    fun onInputs(inputs: SeerrRequestInputs) {
        if (inputs.item.id != itemId) resetForItem(inputs.item.id)
        lastInputs = inputs

        val tv = inputs.item.kind == SeerrMediaKind.TV

        // Default server (isDefault && !is4k, else first) — re-derived on any
        // (isTv, radarrServers, sonarrServers) change, as the effect keyed.
        val serverKey = Triple(tv, inputs.radarrServers, inputs.sonarrServers)
        if (serverKey != appliedServerKey) {
            appliedServerKey = serverKey
            selectedServerIndex = if (tv) {
                SeerrRequestDefaults.defaultSonarrServerIndex(inputs.sonarrServers)
            } else {
                SeerrRequestDefaults.defaultRadarrServerIndex(inputs.radarrServers)
            }
        }

        recomputeDerived(inputs, tv)
        applyProfileDefaultIfChanged()
        applyRootFolderDefaultIfChanged()
        applyTagsDefaultIfChanged()

        // Seasons: the cap forces all-seasons off; otherwise the default
        // (all on) applies only while no manual per-season pick exists.
        val seasonsKey = effectiveSeasons to inputs.singleSeasonRequestOnly
        if (seasonsKey != appliedSeasonsKey) {
            appliedSeasonsKey = seasonsKey
            if (inputs.singleSeasonRequestOnly) {
                selectAllSeasons = false
            } else if (SeerrRequestDefaults.selectAllSeasonsByDefault(effectiveSeasons, selectedSeasonNumbers)) {
                selectAllSeasons = true
            }
        }
    }

    // ── Manual commands (the panel callbacks, verbatim semantics) ──

    /**
     * Destination-server pick: set the index and clear the tags (the former
     * dropdown callback), then settle the new server's profile/root/tag
     * defaults through the same per-field guards their effects used — the
     * state the effect cascade (`currentProfiles`/`currentTags` changed →
     * effects re-ran) landed in. Re-picking the same server clears tags and
     * reapplies nothing (tags key unchanged), exactly as before.
     */
    fun selectServer(index: Int) {
        selectedServerIndex = index
        selectedTags = emptyList()
        val inputs = lastInputs ?: return
        recomputeDerived(inputs, isTv)
        applyProfileDefaultIfChanged()
        applyRootFolderDefaultIfChanged()
        applyTagsDefaultIfChanged()
    }

    fun selectProfile(index: Int) {
        selectedProfileIndex = index
    }

    fun selectRootFolder(index: Int) {
        selectedRootFolderIndex = index
    }

    fun toggleTag(tagId: Int) {
        selectedTags = if (tagId in selectedTags) selectedTags - tagId else selectedTags + tagId
    }

    /**
     * Per-season pick for the season row tap (and the checkbox, whose
     * callback the panel forwards here except for its former cap-arm guard:
     * under the single-season cap an uncheck is a no-op, preserved at that
     * call site). Under the cap this is a radio pick (clear + add — the row
     * tap's former semantics); otherwise picking while "all seasons" is on
     * first expands to the manual full set with all off, then toggles the
     * tapped season in/out.
     */
    fun toggleSeason(seasonNumber: Int) {
        if (lastInputs?.singleSeasonRequestOnly == true) {
            selectedSeasonNumbers = listOf(seasonNumber)
            return
        }
        val wasSelected = selectAllSeasons || seasonNumber in selectedSeasonNumbers
        var manual = selectedSeasonNumbers
        var all = selectAllSeasons
        if (all) {
            all = false
            manual = availableSeasonNumbers
        }
        manual = if (wasSelected) manual - seasonNumber else manual + seasonNumber
        selectAllSeasons = all
        selectedSeasonNumbers = manual
    }

    /**
     * The all-seasons switch (and its row-tap twin): turning it on clears the
     * manual picks; turning it off seeds the manual set with every available
     * season so individual rows can be unchecked from the full set.
     */
    fun setAllSeasonsSelected(selected: Boolean) {
        selectAllSeasons = selected
        selectedSeasonNumbers = if (selected) emptyList() else availableSeasonNumbers
    }

    fun selectTvdbCandidate(index: Int) {
        selectedTvdbIndex = index
    }

    fun setManualTvdb(text: String) {
        manualTvdbId = text.filter(Char::isDigit)
    }

    // ── Submission ──

    /**
     * What the Request button submits — the former inline resolution verbatim:
     * ids/paths read off the current server by index (out-of-range → null),
     * an empty tag set submits null, movies submit `seasons = null`, the TV
     * season resolution follows the cap / all-switch / manual picks, and a
     * hand-typed TVDB id wins over the picked candidate. Before any
     * [onInputs] there is nothing to resolve from, so every arm is null.
     */
    fun selection(): SeerrRequestSelection {
        val inputs = lastInputs ?: return SeerrRequestSelection()
        val radarrServer = inputs.radarrServers.getOrNull(selectedServerIndex)
        val sonarrServer = inputs.sonarrServers.getOrNull(selectedServerIndex)
        val profiles = if (isTv) sonarrServer?.profiles else radarrServer?.profiles
        val rootFolders = if (isTv) sonarrServer?.rootFolders else radarrServer?.rootFolders

        val serverId = if (isTv) sonarrServer?.id else radarrServer?.id
        val profileId = profiles?.getOrNull(selectedProfileIndex)?.id
        val rootFolder = rootFolders?.getOrNull(selectedRootFolderIndex)?.path
        val tags = selectedTags.toList().ifEmpty { null }

        val resolvedSeasons = if (isTv) {
            if (inputs.singleSeasonRequestOnly) {
                selectedSeasonNumbers.toList()
            } else if (selectAllSeasons) {
                availableSeasonNumbers
            } else {
                selectedSeasonNumbers.toList()
            }
        } else null

        val tvdbId = if (isTv && inputs.needsTvdbMatch) {
            manualTvdbId.toIntOrNull()
                ?: inputs.tvdbCandidates.getOrNull(selectedTvdbIndex)?.tvdbId
        } else null

        return SeerrRequestSelection(
            serverId = serverId,
            profileId = profileId,
            rootFolder = rootFolder,
            tags = tags,
            seasons = resolvedSeasons,
            tvdbId = tvdbId,
        )
    }

    // ── Internals ──

    private fun applyProfileDefaultIfChanged() {
        val key = currentProfiles to isAnime
        if (key == appliedProfileKey) return
        appliedProfileKey = key
        selectedProfileIndex = if (isTv) {
            SeerrRequestDefaults.defaultProfileIndex(currentSonarrServer, currentProfiles, isAnime)
        } else {
            SeerrRequestDefaults.defaultProfileIndex(currentRadarrServer, currentProfiles)
        }
    }

    private fun applyRootFolderDefaultIfChanged() {
        val key = currentRootFolders to isAnime
        if (key == appliedRootFolderKey) return
        appliedRootFolderKey = key
        selectedRootFolderIndex = if (isTv) {
            SeerrRequestDefaults.defaultRootFolderIndex(currentSonarrServer, currentRootFolders, isAnime)
        } else {
            SeerrRequestDefaults.defaultRootFolderIndex(currentRadarrServer, currentRootFolders)
        }
    }

    private fun applyTagsDefaultIfChanged() {
        val effectKey = currentTags to isAnime
        if (effectKey == appliedTagsEffectKey) return
        appliedTagsEffectKey = effectKey
        val serverId = if (isTv) currentSonarrServer?.id else currentRadarrServer?.id
        val key = SeerrRequestDefaults.tagsApplicationKey(serverId, isAnime)
        if (key == appliedTagsKey) return
        appliedTagsKey = key
        selectedTags = if (isTv) {
            SeerrRequestDefaults.defaultTags(currentSonarrServer, isAnime)
        } else {
            SeerrRequestDefaults.defaultTags(currentRadarrServer)
        }
    }

    /** Re-derive the gates and current-server option lists for [inputs]. */
    private fun recomputeDerived(inputs: SeerrRequestInputs, tv: Boolean) {
        isTv = tv
        isAnime = tv && inputs.tvIsAnime
        effectiveSeasons = if (tv) inputs.seasons else emptyList()
        availableSeasonNumbers = effectiveSeasons.mapNotNull { season -> season.seasonNumber }
        sortedSeasons = effectiveSeasons.sortedBy { it.seasonNumber }
        currentRadarrServer = inputs.radarrServers.getOrNull(selectedServerIndex)
        currentSonarrServer = inputs.sonarrServers.getOrNull(selectedServerIndex)
        currentProfiles = if (tv) currentSonarrServer?.profiles else currentRadarrServer?.profiles
        currentRootFolders = if (tv) currentSonarrServer?.rootFolders else currentRadarrServer?.rootFolders
        currentTags = if (tv) currentSonarrServer?.tags else currentRadarrServer?.tags
    }

    /** Fresh-session state for a new item id (the `remember(item.id)` reset). */
    private fun resetForItem(newItemId: Int) {
        itemId = newItemId
        lastInputs = null
        appliedServerKey = null
        appliedProfileKey = null
        appliedRootFolderKey = null
        appliedTagsKey = null
        appliedTagsEffectKey = null
        appliedSeasonsKey = null
        selectedServerIndex = 0
        selectedProfileIndex = 0
        selectedRootFolderIndex = 0
        selectedTags = emptyList()
        selectAllSeasons = true
        selectedSeasonNumbers = emptyList()
        selectedTvdbIndex = -1
        manualTvdbId = ""
        isTv = false
        isAnime = false
        effectiveSeasons = emptyList()
        availableSeasonNumbers = emptyList()
        sortedSeasons = emptyList()
        currentProfiles = null
        currentRootFolders = null
        currentTags = null
        currentRadarrServer = null
        currentSonarrServer = null
    }
}
