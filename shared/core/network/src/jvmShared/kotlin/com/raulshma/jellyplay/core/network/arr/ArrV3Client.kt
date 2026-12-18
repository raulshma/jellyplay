package com.raulshma.jellyplay.core.network.arr

import com.raulshma.jellyplay.core.model.arr.ARR_DOWNLOAD_HISTORY_WINDOW
import com.raulshma.jellyplay.core.model.arr.ArrBlocklistItem
import com.raulshma.jellyplay.core.model.arr.ArrCommand
import com.raulshma.jellyplay.core.model.arr.ArrDownloadEvent
import com.raulshma.jellyplay.core.model.arr.ArrQueueDeleteOptions
import com.raulshma.jellyplay.core.model.arr.ArrQueueItem
import com.raulshma.jellyplay.core.model.arr.ArrHistoryItem
import com.raulshma.jellyplay.core.model.arr.ArrRelease
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.arrDownloadOutcomeOf
import com.raulshma.jellyplay.core.network.api.ApiException
import com.raulshma.jellyplay.core.network.config.LongReadTimeoutTag
import com.raulshma.jellyplay.core.network.seerr.SeerrApiClientImpl
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Read budget for the interactive release search (`GET /release`): the
 * service fans the search out to every configured indexer, which routinely
 * takes 15–60s+ — past even the Very Relaxed network timeout preset — so
 * [getReleases] tags the request with this floor (see
 * `LongReadTimeoutTag`) on both the direct and plugin-brokered arms. The
 * plugin sender carries the matching 120s budget for proxied release
 * searches. Grab (`POST /release`) answers immediately and stays on the
 * preset.
 */
internal const val ARR_RELEASE_SEARCH_READ_TIMEOUT_SEC = 120

/**
 * The per-service divergences of the *arr v3 REST schema — everything the
 * shared [ArrV3Client] engine needs beyond the twelve endpoint twins both
 * Radarr and Sonarr expose identically apart from these bits. Kept to data,
 * not code: each entry is a service display name, a wanted sort key, or a
 * list of query params (preserving the exact order the clients add them).
 */
internal class ArrV3Service(
    /** User-visible service name ("Radarr" / "Sonarr") inside error texts. */
    val serviceName: String,
    /** `sortKey` for `GET /wanted/missing` — `airDateUtc` (episodes) vs `inCinemas` (movies). */
    val wantedSortKey: String,
    /** Identity params on `GET /queue` — Sonarr attaches series + episode, Radarr the movie. */
    val queueIncludeParams: List<Pair<String, String>>,
    /** Extra params on `GET /calendar` — only Sonarr needs the series sub-object. */
    val calendarIncludeParams: List<Pair<String, String>>,
    /** Identity param on `GET /history` — `includeSeries` vs `includeMovie`. */
    val historyIncludeParams: List<Pair<String, String>>,
    /** Extra params on `GET /wanted/missing` (after page/pageSize/sortKey/sortDirection). */
    val wantedIncludeParams: List<Pair<String, String>>,
) {
    companion object {
        val RADARR = ArrV3Service(
            serviceName = "Radarr",
            wantedSortKey = "inCinemas",
            queueIncludeParams = listOf("includeMovie" to "true"),
            calendarIncludeParams = emptyList(),
            historyIncludeParams = listOf("includeMovie" to "true"),
            wantedIncludeParams = emptyList(),
        )

        val SONARR = ArrV3Service(
            serviceName = "Sonarr",
            wantedSortKey = "airDateUtc",
            queueIncludeParams = listOf("includeSeries" to "true", "includeEpisode" to "true"),
            calendarIncludeParams = listOf("includeSeries" to "true"),
            historyIncludeParams = listOf("includeSeries" to "true"),
            wantedIncludeParams = listOf("includeSeries" to "true"),
        )
    }
}

/**
 * The ONE *arr v3 endpoint engine: the twelve endpoint-method twins
 * `RadarrApiClientImpl` / `SonarrApiClientImpl` used to hand-copy over the
 * identical v3 REST schema (queue read + single/bulk delete, grab, the 2-step
 * manualimport, calendar, history, blocklist read + delete, wanted/missing,
 * command, system status — plus the monitor PUT and file DELETE arms whose
 * request shape matches but whose paths/bodies the adapters own). Parameterized
 * by [ArrV3Service] (the genuinely divergent query-param bits + the service
 * name inside error texts) and per-call wire-row decoding — the envelope row
 * type is Radarr's `movie` vs Sonarr's `series`/`episode`, so each list
 * endpoint takes the row [KSerializer] and a wire→model mapper while the
 * engine owns URL assembly, param order, request building, execution, and the
 * retrying/error-shaping funnel ([ArrClientSupport]).
 *
 * Wire fidelity: params are attached in exactly the order the folded impls
 * added them; the `importQueueItem` 404 text rebuilds with the service name
 * byte-identically; bodies flow through the same lenient
 * [SeerrApiClientImpl.lenientJson]; the `{records: [...]}` envelope decodes
 * through the shared [ArrRecords] shape; and list/bulk delete bodies are the
 * shared [ArrIdsBody]. The service-specific endpoints that have no twin
 * (Sonarr's series/episode management, Radarr's movie lookups) stay on the
 * adapters, which ride this engine's URL/text/PUT/DELETE arms so the request
 * preamble still has exactly one copy.
 *
 * Every method takes the caller's [ArrServerConfig] connection as its first
 * parameter — the formerly-unnamed `(baseUrl, apiKey)` pair the folded
 * signatures carried — and reads only [ArrServerConfig.baseUrl] +
 * [ArrServerConfig.apiKey], at the request-building leaves ([getRequest], the
 * [ArrClientSupport] preamble), so the connection destructure stays in one
 * place per request.
 */
internal class ArrV3Client(
    okHttpClient: OkHttpClient,
    private val service: ArrV3Service,
    /** The plugin-broker routing context (null = direct-only); adapters read it via [bridge] for their own request arms. */
    internal val bridge: ArrBridge? = null,
) {

    /** Lenient wire JSON — shared with the adapters for their own body encoding. */
    internal val json: Json = SeerrApiClientImpl.lenientJson

    /**
     * The request preamble both services share verbatim — /api/v3 URL join,
     * `X-Api-Key` header, raw + stream-decoding executions, and the
     * per-service failure texts (the only textual delta between the two
     * folded clients was the service name inside those strings).
     */
    private val support = ArrClientSupport(
        okHttpClient = okHttpClient,
        json = json,
        serviceName = service.serviceName,
        bridge = bridge,
    )

    // ── queue ───────────────────────────────────────────────────────────────

    /** `GET /queue` — unwraps the `records` envelope; rows decoded per service. */
    suspend fun <W> getQueue(
        server: ArrServerConfig,
        row: KSerializer<W>,
        toModel: (W) -> ArrQueueItem,
    ): Result<List<ArrQueueItem>> =
        parseEnvelope(getRequest(server, "/queue", service.queueIncludeParams), row)
            .map { page -> page.records.map(toModel) }

    /** `DELETE /queue/{id}` with the removeFromClient/blocklist/skipRedownload options. */
    suspend fun deleteQueueItem(
        server: ArrServerConfig,
        id: Int,
        options: ArrQueueDeleteOptions,
    ): Result<Unit> {
        val url = support.buildUrl(server, "/queue/$id").newBuilder().withDeleteOptions(options).build()
        val request = Request.Builder().url(url).withArrAuth(server, support.bridge).delete().build()
        return support.parseUnit(request)
    }

    /** `DELETE /queue/bulk` — one call for many ids; empty list short-circuits. */
    suspend fun deleteQueueItems(
        server: ArrServerConfig,
        ids: List<Int>,
        options: ArrQueueDeleteOptions,
    ): Result<Unit> {
        if (ids.isEmpty()) return Result.success(Unit)
        val url = support.buildUrl(server, "/queue/bulk").newBuilder().withDeleteOptions(options).build()
        return deleteIdsBody(server, url, ids)
    }

    /** `POST /queue/grab/{id}` — force-send a queued release to the download client. */
    suspend fun grabQueueItem(server: ArrServerConfig, id: Int): Result<Unit> =
        support.postEmpty(server, "/queue/grab/$id")

    /**
     * The 2-step manualimport flow (the *arr v3 spec has no queue/import/{id}):
     * 1) GET the candidate import rows for this download-client guid, then
     * 2) re-post them verbatim to trigger the import. The POST body schema is
     * undocumented in the OpenAPI spec; passing the GET array through
     * unchanged is both the documented usage and immune to schema drift on
     * the 16-field ManualImportResource.
     */
    suspend fun importQueueItem(server: ArrServerConfig, downloadId: String): Result<Unit> {
        val getUrl = support.buildUrl(server, "/manualimport").newBuilder()
            .addQueryParameter("downloadId", downloadId)
            .build()
        val getRequest = Request.Builder().url(getUrl).withArrAuth(server, support.bridge).get().build()
        val rows = support.executeRequest(getRequest).mapCatching { json.decodeFromString<JsonArray>(it) }
        val rowList = rows.getOrElse { return Result.failure(it) }
        if (rowList.isEmpty()) {
            return Result.failure(
                ApiException.fromHttp(
                    404,
                    "No importable files found for this download in ${service.serviceName}.",
                ),
            )
        }
        val postRequest = Request.Builder()
            .url(support.buildUrl(server, "/manualimport"))
            .withArrAuth(server, support.bridge)
            .post(rowList.toString().toRequestBody("application/json".toMediaType()))
            .build()
        return support.parseUnit(postRequest)
    }

    // ── calendar ────────────────────────────────────────────────────────────

    /** `GET /calendar?start=...&end=...` (+ the service's identity params); bare array rows. */
    suspend fun <W, M> getCalendar(
        server: ArrServerConfig,
        start: String,
        end: String,
        row: KSerializer<W>,
        toModel: (W) -> M,
        unmonitored: Boolean = false,
    ): Result<List<M>> {
        val params = buildList {
            add("start" to start)
            add("end" to end)
            addAll(service.calendarIncludeParams)
            if (unmonitored) add("unmonitored" to "true")
        }
        return getList(server, "/calendar", params, row).map { rows -> rows.map(toModel) }
    }

    // ── history ─────────────────────────────────────────────────────────────

    /** `GET /history` — identity param first, then the optional `eventType` filter. */
    suspend fun <W> getHistory(
        server: ArrServerConfig,
        eventType: Int?,
        row: KSerializer<W>,
        toModel: (W) -> ArrHistoryItem,
    ): Result<List<ArrHistoryItem>> {
        val params = service.historyIncludeParams +
            if (eventType != null) listOf("eventType" to eventType.toString()) else emptyList()
        return parseEnvelope(getRequest(server, "/history", params), row)
            .map { page -> page.records.map(toModel) }
    }

    /**
     * `GET /history` for the Download History tab: the newest page of the
     * merged window (the reference's 200 rows), date-descending, with the
     * queue's identity params — Sonarr rows carry their `series` AND
     * `episode` (the per-episode season-pack fold needs both), Radarr rows
     * their `movie`. Only the event types the tab keeps survive here: every
     * other record (grabs, renames, upgrades) is dropped at the seam.
     */
    suspend fun <W> getDownloadHistory(
        server: ArrServerConfig,
        row: KSerializer<W>,
        toModel: (W) -> ArrDownloadEvent,
    ): Result<List<ArrDownloadEvent>> =
        parseEnvelope(
            getRequest(
                server,
                "/history",
                listOf(
                    "pageSize" to ARR_DOWNLOAD_HISTORY_WINDOW.toString(),
                    "sortKey" to "date",
                    "sortDirection" to "descending",
                ) + service.queueIncludeParams,
            ),
            row,
        ).map { page -> page.records.map(toModel).filter { arrDownloadOutcomeOf(it.eventType) != null } }

    // ── blocklist ───────────────────────────────────────────────────────────

    /** `GET /blocklist` — both services sort by `date` descending. */
    suspend fun <W> getBlocklist(
        server: ArrServerConfig,
        page: Int,
        pageSize: Int,
        row: KSerializer<W>,
        toModel: (W) -> ArrBlocklistItem,
    ): Result<List<ArrBlocklistItem>> =
        parseEnvelope(
            getRequest(
                server,
                "/blocklist",
                listOf(
                    "page" to page.toString(),
                    "pageSize" to pageSize.toString(),
                    "sortKey" to "date",
                    "sortDirection" to "descending",
                ),
            ),
            row,
        ).map { page -> page.records.map(toModel) }

    /** `DELETE /blocklist/{id}` — remove one blocklist entry (re-enables search). */
    suspend fun deleteBlocklistItem(server: ArrServerConfig, id: Int): Result<Unit> =
        support.deleteRequest(server, "/blocklist/$id")

    /** `DELETE /blocklist/bulk` — remove multiple blocklist entries; empty list short-circuits. */
    suspend fun deleteBlocklistItems(server: ArrServerConfig, ids: List<Int>): Result<Unit> {
        if (ids.isEmpty()) return Result.success(Unit)
        return deleteIdsBody(server, support.buildUrl(server, "/blocklist/bulk"), ids)
    }

    // ── wanted ──────────────────────────────────────────────────────────────

    /** `GET /wanted/missing` — the sort key is the per-service divergence. */
    suspend fun <W, M> getWanted(
        server: ArrServerConfig,
        page: Int,
        pageSize: Int,
        row: KSerializer<W>,
        toModel: (W) -> M,
    ): Result<List<M>> =
        parseEnvelope(
            getRequest(
                server,
                "/wanted/missing",
                listOf(
                    "page" to page.toString(),
                    "pageSize" to pageSize.toString(),
                    "sortKey" to service.wantedSortKey,
                    "sortDirection" to "descending",
                ) + service.wantedIncludeParams,
            ),
            row,
        ).map { page -> page.records.map(toModel) }

    // ── command / monitor / file delete / status ────────────────────────────

    /**
     * `POST /command` — the adapter encodes its own command body (the two
     * services' request field names differ on the wire); the response
     * resource is the shared shape.
     */
    suspend fun postCommand(server: ArrServerConfig, bodyJson: String): Result<ArrCommand> {
        val request = Request.Builder()
            .url(support.buildUrl(server, "/command"))
            .withArrAuth(server, support.bridge)
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        return support.parseRequest(request, ArrCommandResource.serializer()).map { it.toArrCommand() }
    }

    /** `PUT {path}` with a JSON body — the monitor toggles (`/episode/monitor`, `/movie/monitor`). */
    suspend fun putJson(server: ArrServerConfig, path: String, bodyJson: String): Result<Unit> {
        val request = Request.Builder()
            .url(support.buildUrl(server, path))
            .withArrAuth(server, support.bridge)
            .put(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        return support.parseUnit(request)
    }

    /** `DELETE {path}` — the file deletes (`/episodeFile/{id}`, `/movieFile/{id}`). */
    suspend fun deletePath(server: ArrServerConfig, path: String): Result<Unit> =
        support.deleteRequest(server, path)

    /** `GET /system/status` — connection probe. Succeeds iff 2xx. */
    suspend fun testConnection(server: ArrServerConfig): Result<Unit> {
        val request = Request.Builder()
            .url(support.buildUrl(server, "/system/status"))
            .withArrAuth(server, support.bridge)
            .get()
            .build()
        return support.parseUnit(request)
    }

    // ── arms for the adapter-owned service-specific endpoints ───────────────

    /** The server-aware URL join (plugin route or direct /api/v3), for adapters building their own service-specific requests. */
    fun buildUrl(server: ArrServerConfig, path: String): HttpUrl = support.buildUrl(server, path)

    /** Raw-text execution, for adapters decoding service-specific payloads. */
    suspend fun executeText(request: Request): Result<String> = support.executeRequest(request)

    /**
     * `GET {path}` decoding a bare JSON array with [element]'s serializer —
     * Radarr's `/movie?tmdbId=` lookups (a single-element array, or empty when
     * not tracked) and Sonarr's unfiltered `/series` full-series list.
     */
    suspend fun <T> getList(
        server: ArrServerConfig,
        path: String,
        params: List<Pair<String, String>>,
        element: KSerializer<T>,
    ): Result<List<T>> =
        support.parseRequest(getRequest(server, path, params), ListSerializer(element))

    /**
     * `GET {path}` decoding ONE bare object with [element]'s serializer —
     * Radarr's `/movie/{id}` manage read. A 404 surfaces as the execute
     * funnel's failure (callers fold it to null).
     */
    suspend fun <T> getObject(
        server: ArrServerConfig,
        path: String,
        params: List<Pair<String, String>>,
        element: KSerializer<T>,
    ): Result<T> =
        support.parseRequest(getRequest(server, path, params), element)

    /**
     * `POST {path}` with a JSON body decoding the bare-object response —
     * the add arms (`POST /movie`, `POST /series` echo the created resource).
     */
    suspend fun <T> postJsonFor(
        server: ArrServerConfig,
        path: String,
        bodyJson: String,
        element: KSerializer<T>,
    ): Result<T> {
        val request = Request.Builder()
            .url(support.buildUrl(server, path))
            .withArrAuth(server, support.bridge)
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        return support.parseRequest(request, element)
    }

    /**
     * `GET /release` — the interactive release-search rows: a bare JSON array
     * (no `{records}` envelope), decoded with the shared [ArrReleaseResource]
     * row. The adapters pass their identity params (Radarr `movieId`; Sonarr
     * `episodeId` / `seriesId` + `seasonNumber`). The services cache the
     * search decisions ~30 min and answer 404 when nothing is cached — that
     * one status remaps to [ArrReleaseCacheMiss] so the UI can offer
     * "Search again"; every other failure passes through unchanged.
     */
    suspend fun getReleases(
        server: ArrServerConfig,
        params: List<Pair<String, String>>,
    ): Result<List<ArrRelease>> =
        support.parseRequest(
            getRequest(server, "/release", params, longReadTimeoutSec = ARR_RELEASE_SEARCH_READ_TIMEOUT_SEC),
            ListSerializer(ArrReleaseResource.serializer()),
        )
            .map { list -> list.map { it.toArrRelease() } }
            .recoverCatching { e ->
                if ((e as? ApiException)?.httpCode == 404) {
                    throw ArrReleaseCacheMiss(service.serviceName, e)
                }
                throw e
            }

    /**
     * `POST /release` — the interactive grab. A 404 whose body names the
     * decision cache ("Couldn't find requested release in cache…") remaps
     * to [ArrReleaseCacheMiss] exactly like [getReleases], so the sheet
     * offers "Search again" instead of a raw HTTP failure; other 404s
     * (unmatched movie/episode) and every other failure pass through.
     */
    suspend fun postReleaseGrab(server: ArrServerConfig, bodyJson: String): Result<Unit> =
        postJson(server, "/release", bodyJson).recoverCatching { e ->
            val api = e as? ApiException
            if (api?.httpCode == 404 && api.message?.contains("cache", ignoreCase = true) == true) {
                throw ArrReleaseCacheMiss(service.serviceName, e)
            }
            throw e
        }

    /**
     * `POST {path}` with a JSON body — the release grab (`/release`), the
     * POST twin of [putJson] (which serves the monitor toggles).
     */
    suspend fun postJson(server: ArrServerConfig, path: String, bodyJson: String): Result<Unit> {
        val request = Request.Builder()
            .url(support.buildUrl(server, path))
            .withArrAuth(server, support.bridge)
            .post(bodyJson.toRequestBody("application/json".toMediaType()))
            .build()
        return support.parseUnit(request)
    }

    // ── assembly helpers ────────────────────────────────────────────────────

    /**
     * GET with the params attached in list order (the folded clients' exact
     * order). [longReadTimeoutSec] tags the request with a read-budget floor
     * above the network timeout preset (release search only — see
     * [ARR_RELEASE_SEARCH_READ_TIMEOUT_SEC]).
     */
    private fun getRequest(
        server: ArrServerConfig,
        path: String,
        params: List<Pair<String, String>>,
        longReadTimeoutSec: Int? = null,
    ): Request =
        Request.Builder()
            .url(
                support.buildUrl(server, path).newBuilder().apply {
                    params.forEach { (name, value) -> addQueryParameter(name, value) }
                }.build(),
            )
            .withArrAuth(server, support.bridge)
            .apply {
                if (longReadTimeoutSec != null) {
                    tag(LongReadTimeoutTag::class.java, LongReadTimeoutTag(longReadTimeoutSec))
                }
            }
            .get()
            .build()

    /** Stream-decodes the `{records: [...]}` page envelope around a per-service row type. */
    private suspend fun <W> parseEnvelope(request: Request, row: KSerializer<W>): Result<ArrRecords<W>> =
        support.parseRequest(request, ArrRecords.serializer(row))

    /** DELETE with the shared bare-ids body (queue/bulk + blocklist/bulk). */
    private suspend fun deleteIdsBody(server: ArrServerConfig, url: HttpUrl, ids: List<Int>): Result<Unit> {
        val body = json.encodeToString(ArrIdsBody(ids = ids))
        val request = Request.Builder()
            .url(url)
            .withArrAuth(server, support.bridge)
            .delete(body.toRequestBody("application/json".toMediaType()))
            .build()
        return support.parseUnit(request)
    }
}
