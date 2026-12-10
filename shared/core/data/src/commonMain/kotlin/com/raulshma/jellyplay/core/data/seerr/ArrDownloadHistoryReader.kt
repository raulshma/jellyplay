package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.concurrency.DEFAULT_FANOUT_PARALLELISM
import com.raulshma.jellyplay.core.concurrency.mapConcurrent
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.arr.ArrHistoryEntry
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.groupSonarrDownloadEvents
import com.raulshma.jellyplay.core.model.arr.mergeArrDownloadHistory
import com.raulshma.jellyplay.core.model.arr.scopedToOwnRequests
import com.raulshma.jellyplay.core.model.arr.toRadarrHistoryEntry
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSort
import com.raulshma.jellyplay.core.model.seerr.kind
import com.raulshma.jellyplay.core.model.seerr.pick
import com.raulshma.jellyplay.core.network.arr.RadarrApiClient
import com.raulshma.jellyplay.core.network.arr.SonarrApiClient
import kotlinx.coroutines.sync.Semaphore

/** How many of the user's own requests the history scope reads — the whole board's worth, oldest first. */
private const val OWN_REQUESTS_TAKE = 500

/**
 * The Download History tab's read: every resolved *arr instance's recent
 * imports and failures, merged newest first into one window (at most
 * [com.raulshma.jellyplay.core.model.arr.ARR_DOWNLOAD_HISTORY_WINDOW] rows) —
 * the reference's "recently downloaded" list, assembled where JellyPlay reads
 * it. A Radarr event is a whole movie; Sonarr's one-record-per-episode rows
 * fold back into one row per grab.
 *
 * Who sees which rows follows the reference's rule: an administrator sees
 * everything; anyone else only the titles their own requests name, and a user
 * with no request of their own sees nothing. Seerr unconfigured or no linked
 * account reads the same way — an empty window.
 *
 * Each instance is asked once per load; one that fails simply contributes no
 * rows (a single unreachable host never blanks the tab).
 */
class ArrDownloadHistoryReader(
    private val arrRepository: ArrRepository,
    private val sonarrApiClient: SonarrApiClient,
    private val radarrApiClient: RadarrApiClient,
    private val seerrRepository: SeerrRepository,
) {
    private val fanout = Semaphore(DEFAULT_FANOUT_PARALLELISM)

    suspend fun load(): Result<List<ArrHistoryEntry>> {
        val servers = arrRepository.resolveServers().getOrElse { return Result.failure(it) }
        if (servers.isEmpty) return Result.success(emptyList())
        val allowed = allowedRequests()
        val entries = fanout.mapConcurrent(servers.sonarrServers + servers.radarrServers) { server ->
            val events = historyOf(server).getOrDefault(emptyList())
            if (server.kind == ArrServiceKind.RADARR) {
                events.mapNotNull { it.toRadarrHistoryEntry(server.id) }
            } else {
                groupSonarrDownloadEvents(events, instanceKey = server.id)
            }
        }
        return Result.success(mergeArrDownloadHistory(entries.flatten()).scopedToOwnRequests(allowed))
    }

    private suspend fun historyOf(server: ArrServerConfig) =
        if (server.kind == ArrServiceKind.RADARR) {
            radarrApiClient.getDownloadHistory(server)
        } else {
            sonarrApiClient.getDownloadHistory(server)
        }

    /**
     * `null` means unscoped — every row stays; otherwise the (tmdbId, service)
     * pairs the user's own requests name, and an empty set hides every row.
     */
    private suspend fun allowedRequests(): Set<Pair<Int, ArrServiceKind>>? {
        // The shared flow can still be cold on the first load: ask Seerr once
        // rather than scope a known user as unknown.
        val user = seerrRepository.currentUser.value
            ?: seerrRepository.getCurrentUser().getOrNull()
            ?: return emptySet()
        if (user.isAdmin) return null
        val own = seerrRepository.getRequests(
            take = OWN_REQUESTS_TAKE,
            skip = 0,
            sort = SeerrRequestSort.ADDED.value,
            requestedBy = user.id,
        ).getOrNull()
            ?.items
            ?.filter { it.requestedBy.id == user.id }
            .orEmpty()
        return own.mapNotNull(::allowedPair).toSet()
    }

    private fun allowedPair(item: SeerrRequestItem): Pair<Int, ArrServiceKind>? =
        item.media.tmdbId.takeIf { it > 0 }?.let { tmdbId ->
            tmdbId to item.kind.pick(movie = { ArrServiceKind.RADARR }, tv = { ArrServiceKind.SONARR })
        }
}
