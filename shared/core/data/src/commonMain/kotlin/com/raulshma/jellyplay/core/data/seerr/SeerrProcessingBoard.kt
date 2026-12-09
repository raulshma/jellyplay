package com.raulshma.jellyplay.core.data.seerr

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.concurrency.DEFAULT_FANOUT_PARALLELISM
import com.raulshma.jellyplay.core.concurrency.mapConcurrent
import com.raulshma.jellyplay.core.concurrency.withDeadlineMs
import com.raulshma.jellyplay.core.data.repository.ArrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.TtlCache
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServiceSummary
import com.raulshma.jellyplay.core.model.seerr.SeerrProcessingSplit
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestFilter
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestItem
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestPhase
import com.raulshma.jellyplay.core.model.seerr.SeerrRequestSort
import com.raulshma.jellyplay.core.model.seerr.seerrComingSoonSortDate
import com.raulshma.jellyplay.core.model.seerr.seerrDigitalReleaseDate
import com.raulshma.jellyplay.core.model.seerr.seerrInstant
import com.raulshma.jellyplay.core.model.seerr.seerrIsComingSoon
import com.raulshma.jellyplay.core.model.seerr.seerrIsOrphanCandidate
import com.raulshma.jellyplay.core.model.seerr.requestPhase
import com.raulshma.jellyplay.core.model.seerr.seerrProcessingSplit
import com.raulshma.jellyplay.core.model.seerr.seerrToday
import com.raulshma.jellyplay.core.network.arr.RadarrApiClient
import com.raulshma.jellyplay.core.network.arr.SonarrApiClient
import kotlin.time.Instant
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.datetime.LocalDate

/*
 * The Processing tab's Coming Soon vs Processing split — the reference's
 * server-side `splitsProcessing` + `EnrichWithTmdbData` + orphan lookup,
 * computed where JellyPlay reads the rows (the plugin's Seerr bridge is a
 * pass-through, so nothing shapes the response on the way back).
 */

/** One row of the split. */
@Immutable
data class SeerrProcessingRow(
    val request: SeerrRequestItem,
    /** When a Coming Soon row releases — what it sorts by; null on Processing rows and when undated. */
    val sortDate: LocalDate? = null,
    /** A TV row's next air date (Sonarr's where an instance tracks the series). */
    val nextAirDate: String? = null,
    /** A movie row's digital release, picked for the user's streaming region. */
    val digitalReleaseDate: String? = null,
    /** A movie row's theatrical release. */
    val theatricalReleaseDate: String? = null,
)

/** The Processing tab: one Seerr `processing` list divided by release date, orphaned rows left out. */
@Immutable
data class SeerrProcessingBoard(
    /** Releases still ahead — soonest first, undated rows last. */
    val comingSoon: List<SeerrProcessingRow> = emptyList(),
    /** Everything else still queued in *arr, in Seerr's order. */
    val processing: List<SeerrProcessingRow> = emptyList(),
)

/** Rows the board reads at once — the reference's `take=500`, paged client-side after the split. */
private const val BOARD_TAKE = 500

/**
 * The axes the board's read shares with the request list — every one but
 * paging and the filter (the board is always Seerr's `processing` list).
 */
@Immutable
data class SeerrProcessingQuery(
    val requestedBy: Int? = null,
    val mediaType: String? = null,
    val search: String? = null,
    val sort: String = SeerrRequestSort.ADDED.value,
    val sortDirection: String = "desc",
)

/** How long an orphan answer stands (the reference's 5-minute `OrphanCheckCache`). */
private const val ORPHAN_CACHE_TTL_MS = 5 * 60_000L

/** One title's *arr lookups give up together after this — a silent instance reads as unreachable, not as empty. */
private const val ORPHAN_LOOKUP_DEADLINE_MS = 15_000L

/** The phases that can still be coming soon; every other row never needs release dates. */
private val QUEUED_PHASES = setOf(
    SeerrRequestPhase.APPROVED,
    SeerrRequestPhase.PROCESSING,
    SeerrRequestPhase.PARTIALLY_AVAILABLE,
)

/** The columns the enrichment keys a request row by. */
private data class Title(val isTv: Boolean, val tmdbId: Int, val tvdbId: Int?)

/** What an orphan lookup asks *arr: the title's id in the *arr's own vocabulary. */
private data class LookupKey(val isTv: Boolean, val id: Int)

private class ReleaseDates(
    val nextAirDate: String?,
    val digitalReleaseDate: String?,
    val theatricalReleaseDate: String?,
)

private val NO_RELEASE_DATES = ReleaseDates(nextAirDate = null, digitalReleaseDate = null, theatricalReleaseDate = null)

private fun SeerrRequestItem.title(): Title =
    Title(isTv = type.equals("tv", ignoreCase = true), tmdbId = media.tmdbId, tvdbId = media.tvdbId)

/** The id an orphan lookup keys off: TheTVDB for a series, TMDB for a movie. */
private fun Title.lookupKey(): LookupKey? {
    val id = if (isTv) tvdbId ?: 0 else tmdbId
    return if (id > 0) LookupKey(isTv, id) else null
}

/**
 * Builds the Processing tab's [SeerrProcessingBoard] from Seerr's `processing`
 * list:
 *
 *  1. one `GET /request?filter=processing` (500 rows; [query] carries the
 *     list's search, sort, media type and requester scoping);
 *  2. release dates per title — TMDB's next air date / digital + theatrical
 *     dates, with Sonarr's own `nextAiring` overriding the air date wherever an
 *     instance tracks the series;
 *  3. the orphan check: an approved row past the ten-minute grace is asked of
 *     every enabled *arr instance of its own kind, and is dropped from both
 *     lists only when they ALL answer "not tracked". An instance that errors,
 *     or cannot answer inside the deadline, counts as "might be there".
 *
 * The *arr steps are best-effort: with no resolved instance the split still
 * works (TMDB's air date, nothing orphaned). Answers to the orphan lookups
 * stand for [ORPHAN_CACHE_TTL_MS], keyed by the instance set they were asked
 * of, so refreshing the tab does not re-ask *arr per row. The sort axes order
 * the Processing list (in Seerr's order); Coming Soon always sorts by release
 * date.
 */
class SeerrProcessingBoardLoader(
    private val seerrRepository: SeerrRepository,
    private val arrRepository: ArrRepository,
    private val sonarrApiClient: SonarrApiClient,
    private val radarrApiClient: RadarrApiClient,
    private val clock: EpochMillisSource,
) {
    private val fanout = Semaphore(DEFAULT_FANOUT_PARALLELISM)
    private val orphanCache = TtlCache<Boolean>(ttlMs = ORPHAN_CACHE_TTL_MS, clock = clock::nowEpochMillis)

    suspend fun load(query: SeerrProcessingQuery = SeerrProcessingQuery()): Result<SeerrProcessingBoard> {
        val page = seerrRepository.getRequests(
            take = BOARD_TAKE,
            skip = 0,
            filter = SeerrRequestFilter.PROCESSING.value,
            sort = query.sort,
            sortDirection = query.sortDirection,
            requestedBy = query.requestedBy,
            mediaType = query.mediaType,
            search = query.search,
        ).getOrElse { return Result.failure(it) }
        val items = page.items
        if (items.isEmpty()) return Result.success(SeerrProcessingBoard())

        val now = Instant.fromEpochMilliseconds(clock.nowEpochMillis())
        val today = seerrToday(now)
        val servers = arrRepository.resolveServers().getOrDefault(ArrServiceSummary())
        val sonarrNextAiring = sonarrNextAiring(items, servers.sonarrServers)
        val releases = releaseDates(items, sonarrNextAiring.keys, seerrRepository.preferences.value.streamingRegion)
        val missing = missingTitles(items, now, servers)

        val comingSoon = mutableListOf<SeerrProcessingRow>()
        val processing = mutableListOf<SeerrProcessingRow>()
        for (item in items) {
            val title = item.title()
            val dates = releases[title] ?: NO_RELEASE_DATES
            val nextAirDate = if (title.isTv) sonarrNextAiring[title.tvdbId ?: 0] ?: dates.nextAirDate else null
            val orphaned = title.lookupKey() in missing
            val split = seerrProcessingSplit(
                isComingSoon = seerrIsComingSoon(
                    item.requestPhase(), item.type, nextAirDate,
                    dates.digitalReleaseDate, dates.theatricalReleaseDate, today,
                ),
                isOrphaned = orphaned,
            )
            when (split) {
                SeerrProcessingSplit.COMING_SOON -> comingSoon += SeerrProcessingRow(
                    request = item,
                    sortDate = seerrComingSoonSortDate(
                        item.type, nextAirDate, dates.digitalReleaseDate, dates.theatricalReleaseDate, today,
                    ),
                    nextAirDate = nextAirDate,
                    digitalReleaseDate = dates.digitalReleaseDate,
                    theatricalReleaseDate = dates.theatricalReleaseDate,
                )
                SeerrProcessingSplit.PROCESSING -> processing += SeerrProcessingRow(request = item)
                SeerrProcessingSplit.HIDDEN -> Unit
            }
        }
        val (dated, undated) = comingSoon.partition { it.sortDate != null }
        return Result.success(
            SeerrProcessingBoard(
                comingSoon = dated.sortedBy { it.sortDate } + undated,
                processing = processing,
            ),
        )
    }

    /**
     * The request ids among [items] whose title is missing from every *arr
     * instance — the "Orphaned" mark on the lists that are not the split (All,
     * Approved, …), where an orphaned row stays listed. The same grace period,
     * lookups and five-minute answers as [load]; no release dates are read,
     * and a page with no row past the grace asks nothing.
     */
    suspend fun orphanedIds(items: List<SeerrRequestItem>): Set<Int> {
        val now = Instant.fromEpochMilliseconds(clock.nowEpochMillis())
        if (items.none { seerrIsOrphanCandidate(it.requestPhase(), it.createdAt, it.updatedAt, now) }) {
            return emptySet()
        }
        val servers = arrRepository.resolveServers().getOrDefault(ArrServiceSummary())
        val missing = missingTitles(items, now, servers)
        return items.filter { it.title().lookupKey() in missing }.map { it.id }.toSet()
    }

    /** tvdbId → earliest `nextAiring` across the instances, as an ISO timestamp; empty with no TV row or no Sonarr. */
    private suspend fun sonarrNextAiring(
        items: List<SeerrRequestItem>,
        servers: List<ArrServerConfig>,
    ): Map<Int, String> {
        if (servers.isEmpty() || items.none { it.title().isTv }) return emptyMap()
        val tracked = fanout.mapConcurrent(servers) { server ->
            sonarrApiClient.getSeriesList(server).getOrDefault(emptyList())
        }.flatten()
        val earliest = mutableMapOf<Int, Instant>()
        for (series in tracked) {
            if (series.tvdbId <= 0) continue
            val airing = seerrInstant(series.nextAiring) ?: continue
            val best = earliest[series.tvdbId]
            if (best == null || airing < best) earliest[series.tvdbId] = airing
        }
        return earliest.mapValues { (_, at) -> at.toString() }
    }

    /** TMDB's release dates per queued title; a series with a Sonarr air time skips its own lookup. */
    private suspend fun releaseDates(
        items: List<SeerrRequestItem>,
        sonarrTracked: Set<Int>,
        region: String,
    ): Map<Title, ReleaseDates> {
        val titles = items.asSequence()
            .filter { it.requestPhase() in QUEUED_PHASES }
            .map { it.title() }
            .distinct()
            .filterNot { it.isTv && it.tvdbId in sonarrTracked }
            .toList()
        return fanout.mapConcurrent(titles) { title -> title to fetchReleaseDates(title, region) }.toMap()
    }

    private suspend fun fetchReleaseDates(title: Title, region: String): ReleaseDates {
        if (title.isTv) {
            val nextAirDate = seerrRepository.getTvDetails(title.tmdbId).getOrNull()?.nextAirDate
            return ReleaseDates(nextAirDate = nextAirDate, digitalReleaseDate = null, theatricalReleaseDate = null)
        }
        val movie = seerrRepository.getMovieDetails(title.tmdbId).getOrNull()
        return ReleaseDates(
            nextAirDate = null,
            digitalReleaseDate = movie?.releases?.seerrDigitalReleaseDate(region),
            theatricalReleaseDate = movie?.releaseDate,
        )
    }

    /**
     * The titles asked of *arr and found on none of them. Each distinct title
     * is asked once however many request rows carry it, and only of the enabled
     * instances of its own kind (TV → Sonarr, movie → Radarr).
     */
    private suspend fun missingTitles(
        items: List<SeerrRequestItem>,
        now: Instant,
        servers: ArrServiceSummary,
    ): Set<LookupKey> {
        val askedOf = LinkedHashMap<LookupKey, List<ArrServerConfig>>()
        for (item in items) {
            if (!seerrIsOrphanCandidate(item.requestPhase(), item.createdAt, item.updatedAt, now)) continue
            val key = item.title().lookupKey() ?: continue
            askedOf.getOrPut(key) { if (key.isTv) servers.sonarrServers else servers.radarrServers }
        }
        return fanout.mapConcurrent(askedOf.entries.toList()) { (key, instances) ->
            key to missingFromEvery(key, instances)
        }.filter { it.second }.map { it.first }.toSet()
    }

    private suspend fun missingFromEvery(key: LookupKey, instances: List<ArrServerConfig>): Boolean {
        // No instance of this kind: nothing could be tracking the title, and
        // nothing says it is gone either — never an orphan.
        if (instances.isEmpty()) return false
        val cacheKey = "${if (key.isTv) "tv" else "movie"}:${key.id}@${fingerprint(instances)}"
        orphanCache.get(cacheKey)?.let { return it }
        val answers = withDeadlineMs(ORPHAN_LOOKUP_DEADLINE_MS) {
            coroutineScope { instances.map { server -> async { trackedOn(server, key) } }.awaitAll() }
        } ?: return false
        val missing = answers.all { it.isSuccess && it.getOrNull() == null }
        orphanCache.put(cacheKey, missing)
        return missing
    }

    private suspend fun trackedOn(server: ArrServerConfig, key: LookupKey): Result<Int?> =
        if (key.isTv) {
            sonarrApiClient.findSeriesByTvdb(server, key.id)
        } else {
            radarrApiClient.findMovieIdByTmdb(server, key.id)
        }

    /**
     * Which instances an answer was asked of — their URLs and API keys, hashed
     * so the secret never sits in a cache key (the reference's SHA256
     * fingerprint). A changed instance set is a new key, never a stale answer.
     */
    private fun fingerprint(instances: List<ArrServerConfig>): Int =
        instances.sortedBy { it.id }.joinToString("\n") { "${it.baseUrl.trimEnd('/')}\t${it.apiKey}" }.hashCode()
}
