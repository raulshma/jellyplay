package com.raulshma.jellyplay.core.network.arr

import com.raulshma.jellyplay.core.model.arr.ArrBlocklistItem
import com.raulshma.jellyplay.core.model.arr.ArrCalendarItem
import com.raulshma.jellyplay.core.model.arr.ArrCommand
import com.raulshma.jellyplay.core.model.arr.ArrCommandName
import com.raulshma.jellyplay.core.model.arr.ArrDownloadEvent
import com.raulshma.jellyplay.core.model.arr.ArrHistoryItem
import com.raulshma.jellyplay.core.model.arr.ArrQueueDeleteOptions
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrRelease
import com.raulshma.jellyplay.core.model.arr.SonarrReleaseIdentity
import com.raulshma.jellyplay.core.model.arr.ArrSeriesEpisode
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrWantedItem
import com.raulshma.jellyplay.core.network.api.ApiException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.decodeFromJsonElement
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * OkHttp-backed implementation of [SonarrApiClient] — a thin adapter over the
 * shared [ArrV3Client] engine: the twelve endpoint-method twins Radarr
 * exposes identically (queue read + delete, grab, manualimport, calendar,
 * history, blocklist, wanted, command, system status) are the engine's
 * methods parameterized by [ArrV3Service.SONARR] and Sonarr's wire-row
 * decoders ([ArrWireDto]); the genuinely Sonarr-specific surface — the
 * `/series` + `/episode` management endpoints with their client-side tvdbId
 * defense, season/episode lookup ladder, and monitor toggle — stays here,
 * riding the engine's URL/text/list/PUT/DELETE arms so the request preamble
 * still has exactly one copy.
 *
 * Structure mirrors [com.raulshma.jellyplay.core.network.seerr.SeerrApiClientImpl]
 * and [RadarrApiClientImpl]: injected unqualified [OkHttpClient], the shared
 * lenient JSON (`SeerrApiClientImpl.lenientJson` — now via the engine), and
 * `ApiException` routing for [com.raulshma.jellyplay.core.network.RetryPolicy]
 * (all inside [ArrClientSupport], the engine's funnel).
 *
 * Sonarr-specific notes (unchanged by the fold):
 * - `/queue` wraps records in a `{ records: [...] }` envelope; [getQueue]
 *   unwraps it via the shared [ArrRecords] shape.
 * - `/calendar` rows are episodes; the parent series tvdbId + title are
 *   attached via the `series` sub-object so a calendar row can carry stable
 *   identity even when the per-episode tmdbId is absent.
 * - `/series?tvdbId=` is treated as untrusted (some versions ignore the param
 *   and return ALL series), so [findSeriesByTvdb] / [getSeriesInfo] filter
 *   client-side on each row's own `tvdbId` field.
 */
class SonarrApiClientImpl(
    private val okHttpClient: OkHttpClient,
    bridge: ArrBridge? = null,
) : SonarrApiClient {

    /** The one v3 endpoint engine, carrying Sonarr's divergent bits. */
    private val engine = ArrV3Client(okHttpClient, ArrV3Service.SONARR, bridge)

    override suspend fun getQueue(server: ArrServerConfig): Result<List<ArrQueueItem>> =
        engine.getQueue(server, SonarrQueueResource.serializer(), SonarrQueueResource::toArrQueueItem)

    override suspend fun deleteQueueItem(
        server: ArrServerConfig,
        id: Int,
        options: ArrQueueDeleteOptions,
    ): Result<Unit> = engine.deleteQueueItem(server, id, options)

    override suspend fun deleteQueueItems(
        server: ArrServerConfig,
        ids: List<Int>,
        options: ArrQueueDeleteOptions,
    ): Result<Unit> = engine.deleteQueueItems(server, ids, options)

    override suspend fun grabQueueItem(server: ArrServerConfig, id: Int): Result<Unit> =
        engine.grabQueueItem(server, id)

    override suspend fun importQueueItem(server: ArrServerConfig, downloadId: String): Result<Unit> =
        engine.importQueueItem(server, downloadId)

    override suspend fun getCalendar(
        server: ArrServerConfig,
        start: String,
        end: String,
    ): Result<List<ArrCalendarItem>> =
        getCalendar(server, start, end, unmonitored = false)

    override suspend fun getCalendar(
        server: ArrServerConfig,
        start: String,
        end: String,
        unmonitored: Boolean,
    ): Result<List<ArrCalendarItem>> =
        engine.getCalendar(
            server = server,
            start = start,
            end = end,
            row = SonarrEpisodeResource.serializer(),
            toModel = SonarrEpisodeResource::toCalendarItem,
            unmonitored = unmonitored,
        )

    override suspend fun getHistory(
        server: ArrServerConfig,
        eventType: Int?,
    ): Result<List<ArrHistoryItem>> =
        engine.getHistory(server, eventType, SonarrHistoryRecord.serializer(), SonarrHistoryRecord::toArrHistoryItem)

    override suspend fun getDownloadHistory(server: ArrServerConfig): Result<List<ArrDownloadEvent>> =
        engine.getDownloadHistory(server, SonarrHistoryRecord.serializer(), SonarrHistoryRecord::toArrDownloadEvent)

    override suspend fun getBlocklist(
        server: ArrServerConfig,
        page: Int,
        pageSize: Int,
    ): Result<List<ArrBlocklistItem>> =
        engine.getBlocklist(
            server, page, pageSize,
            SonarrBlocklistRecord.serializer(), SonarrBlocklistRecord::toArrBlocklistItem,
        )

    override suspend fun deleteBlocklistItem(server: ArrServerConfig, id: Int): Result<Unit> =
        engine.deleteBlocklistItem(server, id)

    override suspend fun deleteBlocklistItems(server: ArrServerConfig, ids: List<Int>): Result<Unit> =
        engine.deleteBlocklistItems(server, ids)

    override suspend fun getWanted(
        server: ArrServerConfig,
        page: Int,
        pageSize: Int,
    ): Result<List<ArrWantedItem>> =
        engine.getWanted(server, page, pageSize, SonarrEpisodeResource.serializer(), SonarrEpisodeResource::toArrWantedItem)

    override suspend fun postCommand(
        server: ArrServerConfig,
        commandName: ArrCommandName,
        seriesId: Int?,
        episodeIds: List<Int>?,
        seasonNumber: Int?,
    ): Result<ArrCommand> = engine.postCommand(
        server,
        engine.json.encodeToString(
            SonarrCommandRequest(
                name = commandName.serialName,
                seriesId = seriesId,
                episodeIds = episodeIds,
                seasonNumber = seasonNumber,
            ),
        ),
    )

    override suspend fun searchReleases(
        server: ArrServerConfig,
        episodeId: Int?,
        seriesId: Int?,
        seasonNumber: Int?,
    ): Result<List<ArrRelease>> {
        // Exactly one query form: a single episode's releases, or a whole
        // season's (seriesId + seasonNumber). Anything else is a caller bug —
        // fail before the request rather than sending Sonarr a partial query.
        val params = when {
            episodeId != null -> listOf("episodeId" to episodeId.toString())
            seriesId != null && seasonNumber != null -> listOf(
                "seriesId" to seriesId.toString(),
                "seasonNumber" to seasonNumber.toString(),
            )
            else -> return Result.failure(
                ApiException.fromHttp(
                    400,
                    "Release search requires an episodeId, or a seriesId + seasonNumber pair.",
                ),
            )
        }
        return engine.getReleases(server, params)
    }

    override suspend fun grabRelease(
        server: ArrServerConfig,
        release: ArrRelease,
        identity: SonarrReleaseIdentity,
        shouldOverride: Boolean,
    ): Result<Unit> = engine.postReleaseGrab(
        server,
        engine.json.encodeToString(
            releaseGrabBody(release, shouldOverride, identity = identity),
        ),
    )

    override suspend fun findSeriesByTvdb(server: ArrServerConfig, tvdbId: Int): Result<Int?> {
        val url = engine.buildUrl(server, "/series").newBuilder()
            .addQueryParameter("tvdbId", tvdbId.toString())
            .build()
        val request = Request.Builder().url(url).withArrAuth(server, engine.bridge).get().build()
        // /series?tvdbId= SHOULD return only the matching series, but some
        // Sonarr versions/configs ignore the param and return ALL series. Do
        // NOT trust `firstOrNull()` here — it would pick the wrong series and
        // every downstream lookup (episode, delete, search) would target it.
        // Filter client-side by the tvdbId field on each row.
        return engine.executeText(request).mapCatching { body ->
            val arr = engine.json.decodeFromString<JsonArray>(body)
            arr.asSequence()
                .map { engine.json.decodeFromJsonElement(SonarrSeriesResource.serializer(), it) }
                .firstOrNull { it.tvdbId == tvdbId }
                ?.id
        }
    }

    override suspend fun getEpisodeInfo(
        server: ArrServerConfig,
        seriesId: Int,
        seasonNumber: Int,
        episodeNumber: Int,
    ): Result<SonarrEpisodeInfo?> {
        // Fast path: query the single season + filter client-side.
        val seasonUrl = engine.buildUrl(server, "/episode").newBuilder()
            .addQueryParameter("seriesId", seriesId.toString())
            .addQueryParameter("seasonNumber", seasonNumber.toString())
            .build()
        val seasonReq = Request.Builder().url(seasonUrl).withArrAuth(server, engine.bridge).get().build()
        val fastPath = engine.executeText(seasonReq).mapCatching { body ->
            parseEpisodeList(body)
                .firstOrNull { it.seasonNumber == seasonNumber && it.episodeNumber == episodeNumber }
        }
        // Fast-path network/parse error → propagate (don't mask with fallback).
        if (fastPath.isFailure) {
            return Result.failure(fastPath.exceptionOrNull() ?: IllegalStateException("Episode lookup failed"))
        }
        // Fast-path hit → done.
        fastPath.getOrNull()?.let { hit ->
            return Result.success(hit.toSonarrEpisodeInfo())
        }

        // Miss (episode not in this season under Jellyfin's numbering). Fall
        // back to ALL episodes and match on episodeNumber across seasons —
        // handles split seasons, anime absolute numbering, specials placement.
        return getAllEpisodes(server, seriesId).map { all ->
            all.firstOrNull { it.episodeNumber == episodeNumber }?.toSonarrEpisodeInfo()
        }
    }

    override suspend fun getSeasonSummaries(
        server: ArrServerConfig,
        seriesId: Int,
    ): Result<List<SonarrSeasonSummary>> =
        getAllEpisodes(server, seriesId).map { all ->
            all.groupBy { it.seasonNumber }
                .toSortedMap()
                .map { (season, eps) ->
                    SonarrSeasonSummary(season, eps.map { it.episodeNumber }.sorted())
                }
        }

    /**
     * Fetches every episode for [seriesId] (no season filter) and decodes to
     * the raw lookup resource. Shared by [getEpisodeInfo]'s fallback path and
     * [getSeasonSummaries].
     */
    private suspend fun getAllEpisodes(
        server: ArrServerConfig,
        seriesId: Int,
    ): Result<List<SonarrEpisodeLookupResource>> {
        val url = engine.buildUrl(server, "/episode").newBuilder()
            .addQueryParameter("seriesId", seriesId.toString())
            .build()
        val request = Request.Builder().url(url).withArrAuth(server, engine.bridge).get().build()
        return engine.executeText(request).map { body -> parseEpisodeList(body) }
    }

    private fun parseEpisodeList(body: String): List<SonarrEpisodeLookupResource> {
        val arr = engine.json.decodeFromString<JsonArray>(body)
        return arr.map { engine.json.decodeFromJsonElement(SonarrEpisodeLookupResource.serializer(), it) }
    }

    override suspend fun deleteEpisodeFile(server: ArrServerConfig, episodeFileId: Int): Result<Unit> =
        engine.deletePath(server, "/episodeFile/$episodeFileId")

    override suspend fun monitorEpisodes(
        server: ArrServerConfig,
        episodeIds: List<Int>,
        monitored: Boolean,
    ): Result<Unit> {
        if (episodeIds.isEmpty()) return Result.success(Unit)
        return engine.putJson(
            server,
            "/episode/monitor",
            engine.json.encodeToString(
                SonarrEpisodeMonitorRequest(episodeIds = episodeIds, monitored = monitored),
            ),
        )
    }

    override suspend fun getSeriesInfo(server: ArrServerConfig, tvdbId: Int): Result<SonarrSeriesInfo?> {
        val url = engine.buildUrl(server, "/series").newBuilder()
            .addQueryParameter("tvdbId", tvdbId.toString())
            .build()
        val request = Request.Builder().url(url).withArrAuth(server, engine.bridge).get().build()
        // Same defensive client-side filter as findSeriesByTvdb: some Sonarr
        // versions ignore the ?tvdbId= param and return ALL series.
        return engine.executeText(request).mapCatching { body ->
            val arr = engine.json.decodeFromString<JsonArray>(body)
            arr.asSequence()
                .map { engine.json.decodeFromJsonElement(SonarrSeriesResource.serializer(), it) }
                .firstOrNull { it.tvdbId == tvdbId }
                ?.toSonarrSeriesInfo()
        }
    }

    override suspend fun getSeriesList(server: ArrServerConfig): Result<List<SonarrSeriesInfo>> =
        engine.getList(server, "/series", emptyList(), SonarrSeriesResource.serializer())
            .map { rows -> rows.map { it.toSonarrSeriesInfo() } }

    override suspend fun getEpisodesForSeries(
        server: ArrServerConfig,
        seriesId: Int,
    ): Result<List<ArrSeriesEpisode>> {
        // Same /episode?seriesId= path as getAllEpisodes but decoding the rich
        // projection (title, airDate, overview, file size/quality) the
        // management UI needs. getAllEpisodes itself decodes the leaner
        // SonarrEpisodeLookupResource, so we issue the request directly here.
        val url = engine.buildUrl(server, "/episode").newBuilder()
            .addQueryParameter("seriesId", seriesId.toString())
            .build()
        val request = Request.Builder().url(url).withArrAuth(server, engine.bridge).get().build()
        return engine.executeText(request).mapCatching { body ->
            val arr = engine.json.decodeFromString<JsonArray>(body)
            arr.map { engine.json.decodeFromJsonElement(SonarrManagedEpisodeResource.serializer(), it) }
                .map { it.toArrSeriesEpisode() }
        }
    }

    override suspend fun lookupSeries(server: ArrServerConfig, tvdbId: Int): Result<SonarrSeriesInfo?> =
        engine.getList(server, "/series/lookup", listOf("tvdbId" to tvdbId.toString()), SonarrSeriesResource.serializer())
            .mapCatching { rows -> filterSeriesByTvdb(rows, tvdbId)?.toSonarrSeriesInfo() }

    override suspend fun addSeries(
        server: ArrServerConfig,
        request: com.raulshma.jellyplay.core.model.arr.ArrAddSeriesRequest,
    ): Result<SonarrSeriesInfo> {
        val lookup = lookupSeries(server, request.tvdbId)
        val info = lookup.getOrNull() ?: return Result.failure(
            lookup.exceptionOrNull()
                ?: com.raulshma.jellyplay.core.network.api.ApiException.fromHttp(
                    404, "Sonarr lookup found no series for this TVDB id.",
                ),
        )
        val body = SonarrSeriesAddBody(
            title = info.title,
            tvdbId = request.tvdbId,
            qualityProfileId = request.qualityProfileId,
            rootFolderPath = request.rootFolderPath,
            monitored = request.monitored,
            seasonFolder = request.seasonFolder,
            seriesType = request.seriesType.wire,
            addOptions = SonarrAddOptions(searchForMissingEpisodes = request.searchForMissingEpisodes),
        )
        return engine.postJsonFor(
            server, "/series", engine.json.encodeToString(body), SonarrSeriesResource.serializer(),
        ).map { it.toSonarrSeriesInfo() }
    }

    override suspend fun getRootFolders(server: ArrServerConfig): Result<List<com.raulshma.jellyplay.core.model.arr.ArrRootFolderOption>> =
        engine.getList(server, "/rootfolder", emptyList(), ArrRootFolderResource.serializer())
            .map { rows -> rows.map { it.toOption() } }

    override suspend fun getQualityProfiles(server: ArrServerConfig): Result<List<com.raulshma.jellyplay.core.model.arr.ArrQualityProfileOption>> =
        engine.getList(server, "/qualityprofile", emptyList(), ArrQualityProfileResource.serializer())
            .map { rows -> rows.map { it.toOption() } }

    override suspend fun testConnection(server: ArrServerConfig): Result<Unit> =
        engine.testConnection(server)
}
