package com.raulshma.jellyplay.core.data.seerr

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrCurrentUser
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaRequest
import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrSeason
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrTvDetails
import com.raulshma.jellyplay.core.model.seerr.pick
import com.raulshma.jellyplay.core.model.seerr.seerrIsQuotaExceeded
import com.raulshma.jellyplay.core.model.seerr.toMediaType
import com.raulshma.jellyplay.core.network.api.ApiException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

data class SeerrServiceDetailsResult(
    val radarrServers: List<SeerrRadarrServiceDetail> = emptyList(),
    val sonarrServers: List<SeerrSonarrServiceDetail> = emptyList(),
)

/** How a batch collection request ended — what the "Requested N of M movies" toast reads. */
@Immutable
data class SeerrCollectionBatchResult(
    val requested: Int = 0,
    val failed: Int = 0,
    /** The batch stopped early on a spent quota; the movies after that one were not asked for. */
    val quotaExceeded: Boolean = false,
) {
    /** How many movies were attempted before the batch ended. */
    val attempted: Int get() = requested + failed
}

class SeerrRequestDelegate(
    private val seerrRepository: SeerrRepository,
) {
    suspend fun requestMedia(
        mediaType: String,
        tmdbId: Int,
        seasons: List<Int>? = null,
        serverId: Int? = null,
        profileId: Int? = null,
        rootFolder: String? = null,
        tags: List<Int>? = null,
        tvdbId: Int? = null,
    ): Result<SeerrMediaRequest> = seerrRepository.requestMedia(
        mediaType = mediaType,
        tmdbId = tmdbId,
        seasons = seasons,
        serverId = serverId,
        profileId = profileId,
        rootFolder = rootFolder,
        tags = tags,
        tvdbId = tvdbId,
    )

    /**
     * Requests every movie of a collection in list order, one after another
     * (Seerr's own collection modal): each goes through [requestMedia] with
     * default options and any failure is counted and skipped. A spent quota
     * ends the batch — the movies after it are not asked for — only while
     * [stopOnQuotaExceeded] holds (the user's quota info is on, so the refusal
     * is recognized and the quota panel opens); otherwise it is one more
     * failure.
     */
    suspend fun requestCollection(tmdbIds: List<Int>, stopOnQuotaExceeded: Boolean = true): SeerrCollectionBatchResult {
        var requested = 0
        var failed = 0
        for (tmdbId in tmdbIds) {
            requestMedia(mediaType = "movie", tmdbId = tmdbId)
                .onSuccess { requested++ }
                .onFailure {
                    if (stopOnQuotaExceeded && it.isSeerrQuotaExceeded()) {
                        return SeerrCollectionBatchResult(requested = requested, failed = failed, quotaExceeded = true)
                    }
                    failed++
                }
        }
        return SeerrCollectionBatchResult(requested = requested, failed = failed)
    }

    suspend fun fetchServiceDetails(mediaType: String): SeerrServiceDetailsResult = coroutineScope {
        // The kind folds through the model's SeerrMediaKind (one ignoreCase
        // parse) and forks on its [pick] — the model's one movie/TV fork,
        // same as [prefetchDetails]: the former `== "movie"` compare was
        // case-SENSITIVE, so a "Movie" payload misrouted to the sonarr leg —
        // routing through the model fixes that (declared delta of this fold).
        SeerrMediaKind.fromWire(mediaType).pick(
            movie = {
                val radarrServers = seerrRepository.getServiceRadarrServers().getOrNull()?.let { servers ->
                    servers.map { server ->
                        // The kind fold returns the sealed parent; the filter
                        // narrows back to the typed list this result carries.
                        async { seerrRepository.getServiceDetail(server.id, ArrServiceKind.RADARR).getOrNull() }
                    }.awaitAll().filterIsInstance<SeerrRadarrServiceDetail>()
                } ?: emptyList()
                SeerrServiceDetailsResult(radarrServers = radarrServers)
            },
            tv = {
                val sonarrServers = seerrRepository.getServiceSonarrServers().getOrNull()?.let { servers ->
                    servers.map { server ->
                        async { seerrRepository.getServiceDetail(server.id, ArrServiceKind.SONARR).getOrNull() }
                    }.awaitAll().filterIsInstance<SeerrSonarrServiceDetail>()
                } ?: emptyList()
                SeerrServiceDetailsResult(sonarrServers = sonarrServers)
            },
        )
    }

    suspend fun fetchTvSeasons(tmdbId: Int): List<SeerrSeason> {
        return fetchTvDetails(tmdbId)
            ?.seasons?.filter { it.seasonNumber > 0 }
            ?: emptyList()
    }

    suspend fun fetchTvDetails(tmdbId: Int): SeerrTvDetails? {
        return seerrRepository.getTvDetails(tmdbId).getOrNull()
    }

    /** The stamped current account, if one has been read yet — the quota read's user id source. */
    fun currentUser(): SeerrCurrentUser? = seerrRepository.currentUser.value

    /** Reads (and stamps) the current account — the quota read's fallback when none is stamped yet. */
    suspend fun fetchCurrentUser(): SeerrCurrentUser? =
        seerrRepository.getCurrentUser().getOrNull() ?: seerrRepository.currentUser.value

    suspend fun prefetchDetails(tmdbId: Int, mediaType: String) {
        try {
            // The kind fold + fetch fork are the model's (one ignoreCase
            // parse; the former `== "movie"` compares were case-sensitive —
            // the same declared fix as [fetchServiceDetails]).
            val kind = SeerrMediaKind.fromWire(mediaType)
            coroutineScope {
                kind.pick(
                    movie = { seerrRepository.getMovieDetails(tmdbId) },
                    tv = { seerrRepository.getTvDetails(tmdbId) },
                )
                val type = kind.toMediaType()
                launch { seerrRepository.getRatings(tmdbId, mediaType) }
                launch { seerrRepository.getRecommendations(tmdbId, type) }
                launch { seerrRepository.getSimilar(tmdbId, type) }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            // Never swallow cancellation — breaks structured concurrency.
            throw ce
        } catch (_: Exception) {
        }
    }
}

/**
 * Whether a failed request was refused by Seerr because the user's quota is
 * spent — the model's [seerrIsQuotaExceeded] read off the network layer's
 * [ApiException]. Callers outside core:data only ever see the flag
 * ([SeerrRequestResult.quotaExceeded]): the feature layer never touches the
 * exception type.
 */
internal fun Throwable.isSeerrQuotaExceeded(): Boolean =
    generateSequence(this) { it.cause }
        .filterIsInstance<ApiException>()
        .any { seerrIsQuotaExceeded(it.httpCode, it.message) }
