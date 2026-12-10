package com.raulshma.jellyplay.core.network.api

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.model.JellyPlayEpisodeMarker
import com.raulshma.jellyplay.core.model.JellyPlayEpisodeScore
import com.raulshma.jellyplay.core.model.JellyPlayPluginOmdbAwards
import com.raulshma.jellyplay.core.model.JellyPlayPluginRating
import com.raulshma.jellyplay.core.model.HiddenContentEntry
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.model.HiddenTargetType
import com.raulshma.jellyplay.core.model.SpoilerGuardEntry
import com.raulshma.jellyplay.core.model.ActivityEntry
import com.raulshma.jellyplay.core.model.ArrItemProgress
import com.raulshma.jellyplay.core.model.MaintenanceLockMode
import com.raulshma.jellyplay.core.model.MaintenanceMode
import com.raulshma.jellyplay.core.model.MaintenanceState
import com.raulshma.jellyplay.core.model.normalizeServerAddress
import com.raulshma.jellyplay.core.model.HouseholdReviews
import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.model.DtddCatalogTopic
import com.raulshma.jellyplay.core.model.LiveSession
import com.raulshma.jellyplay.core.model.AniListReviews
import com.raulshma.jellyplay.core.model.Branding
import com.raulshma.jellyplay.core.model.UsagePreview
import com.raulshma.jellyplay.core.model.AdminWhatsNewEntry
import com.raulshma.jellyplay.core.model.LeavingSoonSnapshot
import com.raulshma.jellyplay.core.model.AwardRibbons
import com.raulshma.jellyplay.core.model.DtddWarnings
import com.raulshma.jellyplay.core.model.WikidataAwards
import com.raulshma.jellyplay.core.model.MediaTagEntry
import com.raulshma.jellyplay.core.model.TagCacheDelta
import com.raulshma.jellyplay.core.model.TagLookOverride
import com.raulshma.jellyplay.core.model.UserReview
import com.raulshma.jellyplay.core.model.VideoBookmark
import com.raulshma.jellyplay.core.model.SpoilerOverrideCategory
import com.raulshma.jellyplay.core.model.SpoilerOverrides
import com.raulshma.jellyplay.core.model.SpoilerPendingEntry
import com.raulshma.jellyplay.core.model.SpoilerProtectionKind
import com.raulshma.jellyplay.core.model.arr.ArrBridgeExternalServer
import com.raulshma.jellyplay.core.model.arr.ArrPathMapping
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ArrServiceKind
import com.raulshma.jellyplay.core.model.arr.ShokoCalendarEpisode
import com.raulshma.jellyplay.core.network.auth.tokenAuthHeader
import java.io.BufferedReader
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.Request

/**
 * jvmShared impl of the JellyPlay plugin seam over [JellyfinRawRequester] —
 * the same chassis the plugin-catalogue and playback-reporting clients ride.
 *
 * SSE: hand-rolled line parser over a streaming GET (no okhttp-sse dependency)
 * on a client clone with an unbounded read timeout — SSE connections idle by
 * design, and the engine's 15s read ceiling would kill them within a minute
 * of quiet. The clone shares the engine's pool/dispatcher (same trick
 * postForText uses for its long-call endpoints). Cancellation of the
 * collecting scope closes the call; reconnect/backoff policy belongs to the
 * repository layer, not here.
 */
class JellyPlayPluginApiClientImpl(
    private val engine: JellyfinApiEngine,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : JellyPlayPluginApiClient {

    private val requester = JellyfinRawRequester(engine)

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    // ------------------------------------------------------------------
    // capabilities
    // ------------------------------------------------------------------

    override suspend fun getCapabilities(): Result<JellyPlayCapabilities> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/capabilities", "JellyPlay plugin not available")
        json.decodeFromString<JellyPlayCapabilities>(text)
    }

    // ------------------------------------------------------------------
    // settings sync
    // ------------------------------------------------------------------

    override suspend fun getSettings(profile: String?): Result<JellyPlaySettingsSnapshot> = runCatchingIO {
        val text = getBodyTextOr404(profileQuery("/jellyplay/settings", profile), "JellyPlay settings fetch failed")
        json.decodeFromString<JellyPlaySettingsSnapshot>(text)
    }

    override suspend fun getChangedSettings(
        since: Long,
        profile: String?,
        limit: Int?,
        cursor: Long?,
    ): Result<JellyPlaySettingsSnapshot> = runCatchingIO {
        // limit/cursor are additive (the pagination endpoints): omitted when null so
        // the wire to a pre-pagination plugin stays byte-identical.
        val path = buildString {
            append("/jellyplay/settings/changed?since=").append(since)
            limit?.let { append("&limit=").append(it) }
            cursor?.let { append("&cursor=").append(it) }
        }
        val text = getBodyTextOr404(profileQuery(path, profile), "JellyPlay settings delta fetch failed")
        json.decodeFromString<JellyPlaySettingsSnapshot>(text)
    }

    override suspend fun applySettings(
        profile: String?,
        deviceId: String?,
        writes: List<JellyPlaySettingWrite>,
    ): Result<JellyPlaySettingsBatchResult> = runCatchingIO {
        val body = buildJsonObject {
            profile?.takeIf { it.isNotEmpty() }?.let { put("profile", it) }
            deviceId?.takeIf { it.isNotEmpty() }?.let { put("deviceId", it) }
            put("writes", json.encodeToJsonElement(ListSerializer(JellyPlaySettingWrite.serializer()), writes))
        }
        val text = requester.postForText("/jellyplay/settings", body.toString(), "JellyPlay settings push failed")
        json.decodeFromString<JellyPlaySettingsBatchResult>(text)
    }

    override suspend fun resetNamespace(ns: String, profile: String?): Result<Unit> = runCatchingIO {
        val path = profileQuery("/jellyplay/settings/$ns", profile)
        requester.deleteStatusOnly(path, "JellyPlay namespace reset failed")
    }

    override suspend fun resolveProfile(profile: String?): Result<JellyPlaySettingsSnapshot> = runCatchingIO {
        val segment = profile?.takeIf { it.isNotEmpty() }?.let { "/$it" } ?: "/"
        val text = getBodyTextOr404("/jellyplay/settings/resolved$segment", "JellyPlay resolved profile fetch failed")
        json.decodeFromString<JellyPlaySettingsSnapshot>(text)
    }

    override suspend fun getSyncStatus(): Result<JellyPlaySyncStatus?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/sync/status") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySyncStatus>(text)
    }

    override suspend fun getSyncHistory(since: Long?, limit: Int): Result<JellyPlaySyncHistory?> = runCatchingIO {
        val params = buildList {
            since?.let { add("since=$it") }
            add("limit=$limit")
        }
        val text = requester.getBodyText("/jellyplay/sync/history?" + params.joinToString("&"))
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySyncHistory>(text)
    }

    override suspend fun getSyncHistoryKeys(seq: Long, limit: Int): Result<JellyPlaySyncHistoryKeys?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/sync/history/$seq/keys?limit=$limit")
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySyncHistoryKeys>(text)
    }

    override suspend fun adminSyncOverview(): Result<JellyPlaySyncAdminOverview?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/admin/sync/overview") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySyncAdminOverview>(text)
    }

    override suspend fun getSnapshots(): Result<List<JellyPlaySnapshot>?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/settings/snapshots") ?: return@runCatchingIO null
        json.decodeFromString(ListSerializer(JellyPlaySnapshot.serializer()), text)
    }

    override suspend fun createSnapshot(): Result<JellyPlaySnapshotCreated?> = runCatchingIO {
        val text = requester.postForTextOrNull("/jellyplay/settings/snapshots", "")
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySnapshotCreated>(text)
    }

    override suspend fun restoreSnapshot(id: String): Result<JellyPlaySettingsBatchResult?> = runCatchingIO {
        val text = requester.postForTextOrNull(
            "/jellyplay/settings/snapshots/" + java.net.URLEncoder.encode(id, "UTF-8") + "/restore",
            "",
        ) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySettingsBatchResult>(text)
    }

    override suspend fun getSnapshotContent(id: String): Result<JellyPlaySnapshotContent?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/settings/snapshots/" + java.net.URLEncoder.encode(id, "UTF-8"))
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySnapshotContent>(text)
    }

    override suspend fun exportSettings(): Result<String?> = runCatchingIO {
        requester.getBodyText("/jellyplay/settings/export")
    }

    override suspend fun importSettings(bundleJson: String, deviceId: String?): Result<JellyPlaySettingsBatchResult?> = runCatchingIO {
        val suffix = deviceId?.let { "?deviceId=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""
        val text = requester.postForTextOrNull("/jellyplay/settings/import$suffix", bundleJson)
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySettingsBatchResult>(text)
    }

    override fun settingsStream(resumeFromEventId: Long): Flow<JellyPlaySseEvent> =
        sseStream("/jellyplay/settings/stream", resumeFromEventId)

    // ------------------------------------------------------------------
    // events & devices
    // ------------------------------------------------------------------

    override suspend fun registerDevice(
        deviceId: String,
        name: String,
        platform: String,
        appVersion: String,
        push: JellyPlayDevicePush,
        caps: List<String>,
        model: String?,
    ): Result<Unit> =
        runCatchingIO {
            val body = buildJsonObject {
                put("deviceId", deviceId)
                put("name", name)
                put("platform", platform)
                put("appVersion", appVersion)
                // Omitted when null — the server keeps its stored model.
                if (model != null) put("model", model)
                // Registry v7's self-reported caps (what gates silent push
                // server-side). Empty list = the field still sends (as []) —
                // the wire REPLACES caps, so an omitted field must never be
                // how a re-registration silently drops them.
                put("caps", JsonArray(caps.map { JsonPrimitive(it) }))
                // Additive push half (the plugin's push support) — an explicit
                // tri-state: Keep omits the field so the legacy wire shape is
                // byte-identical; Detach writes the JSON null that clears the
                // server-held endpoint.
                when (push) {
                    is JellyPlayDevicePush.Attach -> put(
                        "push",
                        json.encodeToJsonElement(JellyPlayPushRegistration.serializer(), push.registration),
                    )
                    JellyPlayDevicePush.Detach -> put("push", JsonNull)
                    JellyPlayDevicePush.Keep -> {}
                }
            }
            requester.postStatusOnly("/jellyplay/devices", "JellyPlay device registration failed", body.toString())
        }

    override suspend fun renameDevice(deviceId: String, name: String?, model: String?): Result<Unit> =
        runCatchingIO {
            val body = buildJsonObject {
                name?.let { put("name", it) }
                model?.let { put("model", it) }
            }
            requester.postStatusOnly(
                "/jellyplay/devices/" + java.net.URLEncoder.encode(deviceId, "UTF-8"),
                "JellyPlay device rename failed",
                body.toString(),
            )
        }

    override suspend fun revokeDevice(deviceId: String): Result<Unit> = runCatchingIO {
        // Registry v7: the DELETE is a revoke + tombstone wipe, not a row removal.
        requester.deleteStatusOnly("/jellyplay/devices/" + java.net.URLEncoder.encode(deviceId, "UTF-8"), "JellyPlay device revoke failed")
    }

    override suspend fun getDevices(): Result<List<JellyPlayDevice>> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/devices", "JellyPlay devices fetch failed")
        json.decodeFromString<List<JellyPlayDevice>>(text)
    }

    override fun eventsStream(): Flow<JellyPlaySseEvent> = sseStream("/jellyplay/events/stream", 0)

    override suspend fun broadcast(title: String, body: String, url: String?): Result<Unit> = runCatchingIO {
        val payload = buildJsonObject {
            put("title", title)
            put("body", body)
            url?.let { put("url", it) }
        }
        requester.postStatusOnly("/jellyplay/broadcast", "JellyPlay broadcast failed", payload.toString())
    }

    // ------------------------------------------------------------------
    // messages
    // ------------------------------------------------------------------

    override suspend fun getMessages(): Result<List<JellyPlayMessage>> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/messages", "JellyPlay messages fetch failed")
        val wrapper = json.decodeFromString<JsonObject>(text)
        json.decodeFromJsonElement(ListSerializer(JellyPlayMessage.serializer()), wrapper.getValue("messages"))
    }

    override suspend fun markMessageRead(messageId: String): Result<Unit> = runCatchingIO {
        requester.postStatusOnly("/jellyplay/messages/$messageId/read", "JellyPlay message read failed")
    }

    // ------------------------------------------------------------------
    // Seerr bridge
    // ------------------------------------------------------------------

    override suspend fun seerrStatus(): Result<JellyPlaySeerrStatus> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/seerr/status", "JellyPlay Seerr status failed")
        json.decodeFromString<JellyPlaySeerrStatus>(text)
    }

    override suspend fun seerrLogin(
        authType: String,
        username: String?,
        password: String?,
        quickConnectSecret: String?,
    ): Result<Unit> = runCatchingIO {
        val body = buildJsonObject {
            put("authType", authType)
            username?.let { put("username", it) }
            password?.let { put("password", it) }
            quickConnectSecret?.let { put("quickConnectSecret", it) }
        }
        requester.postStatusOnly("/jellyplay/seerr/login", "JellyPlay Seerr login failed", body.toString())
    }

    override suspend fun seerrLogout(): Result<Unit> = runCatchingIO {
        requester.deleteStatusOnly("/jellyplay/seerr/logout", "JellyPlay Seerr logout failed")
    }

    // ------------------------------------------------------------------
    // *arr bridge + Shoko
    // ------------------------------------------------------------------

    override suspend fun getPluginArrServers(): Result<List<ArrServerConfig>> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/arr/servers", "JellyPlay arr servers fetch failed")
        json.decodeFromString<JellyPlayArrServersResult>(text).servers.mapNotNull { it.toArrServerConfig() }
    }

    override suspend fun getPluginExternalServers(): Result<List<ArrBridgeExternalServer>> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/arr/servers", "JellyPlay arr servers fetch failed")
        json.decodeFromString<JellyPlayArrServersResult>(text).servers
            .filter { it.enabled && (it.kind.equals("bazarr", ignoreCase = true) || it.kind.equals("shoko", ignoreCase = true)) }
            .map { entry ->
                ArrBridgeExternalServer(
                    pluginServerId = entry.id.toString(),
                    kind = entry.kind.lowercase(),
                    name = entry.name,
                    baseUrl = entry.baseUrl,
                )
            }
    }

    override suspend fun getArrPathMappings(): Result<List<ArrPathMapping>> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/arr/pathMappings", "JellyPlay arr path mappings fetch failed")
        json.decodeFromString<JellyPlayArrPathMappingsResult>(text).mappings.map { entry ->
            ArrPathMapping(
                serverId = entry.serverId.toString(),
                jellyfinPath = entry.jellyfinPath,
                arrPath = entry.arrPath,
            )
        }
    }

    override suspend fun getShokoEpisodes(
        pluginServerId: String,
        from: String,
        to: String,
    ): Result<List<ShokoCalendarEpisode>> = runCatchingIO {
        val text = requester.getBodyText(
            "/jellyplay/shoko/$pluginServerId/Episode?includeXref=true&pageSize=1000"
        ) ?: return@runCatchingIO emptyList()
        json.decodeFromString<List<JellyPlayShokoEpisodeEntry>>(text)
            .mapNotNull { it.toShokoCalendarEpisode(pluginServerId, from, to) }
    }

    override suspend fun probeArrServer(pluginServerId: String): Result<JellyPlayArrProbe> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/arr/servers/$pluginServerId/status", "JellyPlay arr probe failed")
        json.decodeFromString<JellyPlayArrProbe>(text)
    }

    override suspend fun getArrProgress(keys: List<String>): Result<List<ArrItemProgress>> = runCatchingIO {
        if (keys.isEmpty()) return@runCatchingIO emptyList()
        val joined = keys.joinToString(",") { java.net.URLEncoder.encode(it, "UTF-8") }
        val text = requester.getBodyText("/jellyplay/arr/progress?keys=$joined")
            ?: return@runCatchingIO emptyList()
        json.decodeFromString<JellyPlayArrProgressResult>(text).progress.map { entry ->
            ArrItemProgress(key = entry.key, fraction = entry.fraction, state = entry.state, kind = entry.kind)
        }
    }

    // ------------------------------------------------------------------
    // ratings
    // ------------------------------------------------------------------

    override suspend fun getMdbListRatings(imdbId: String): Result<List<JellyPlayPluginRating>?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/mdblist/ratings?imdbId=" + java.net.URLEncoder.encode(imdbId, "UTF-8"))
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayRatingsResult>(text).toModel()
    }

    override suspend fun getTmdbSeasonRatings(tmdbId: String, seasonNumber: Int): Result<Map<Int, JellyPlayEpisodeScore>?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/tmdb/seasonRatings?tmdbId=" + java.net.URLEncoder.encode(tmdbId, "UTF-8") + "&seasonNumber=$seasonNumber")
            ?: return@runCatchingIO null
        val wrapper = json.decodeFromString<JsonObject>(text)
        val episodes = wrapper.getValue("episodes").jsonObject
        buildMap {
            episodes.forEach { (number, payload) ->
                put(
                    number.toIntOrNull() ?: return@forEach,
                    json.decodeFromJsonElement(JellyPlayEpisodeRatings.serializer(), payload).toModel(),
                )
            }
        }
    }

    override suspend fun getOmdbAwards(imdbId: String): Result<JellyPlayPluginOmdbAwards?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/omdb/awards?imdbId=" + java.net.URLEncoder.encode(imdbId, "UTF-8"))
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayOmdbAwards>(text).toModel()
    }

    // ------------------------------------------------------------------
    // recommendations
    // ------------------------------------------------------------------

    override suspend fun getJellyPlaySimilarItems(itemId: String, limit: Int): Result<List<String>> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/items/$itemId/similar?limit=$limit", "JellyPlay similar items failed")
        val wrapper = json.decodeFromString<JsonObject>(text)
        json.decodeFromJsonElement(ListSerializer(JellyPlayScoredItem.serializer()), wrapper.getValue("items"))
            .map { it.itemId }
    }

    // ------------------------------------------------------------------
    // anime markers
    // ------------------------------------------------------------------

    override suspend fun getAnimeMarkers(seriesId: String, providerSeriesId: String): Result<List<JellyPlayEpisodeMarker>?> = runCatchingIO {
        val text = requester.getBodyText(
            "/jellyplay/animemarkers/series?seriesId=" + java.net.URLEncoder.encode(seriesId, "UTF-8") +
                "&providerSeriesId=" + java.net.URLEncoder.encode(providerSeriesId, "UTF-8"),
        ) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySeriesMarkers>(text).toModel()
    }

    // ------------------------------------------------------------------
    // rows
    // ------------------------------------------------------------------

    override suspend fun getCustomRow(title: String): Result<JellyPlayRowResult?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/rows/items?title=" + java.net.URLEncoder.encode(title, "UTF-8"))
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayRowResult>(text)
    }

    override suspend fun getCustomRowCatalog(): Result<JellyPlayRowCatalog?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/rows") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayRowCatalog>(text)
    }

    override suspend fun getSeasonalRow(keyword: String?): Result<JellyPlayRowResult?> = runCatchingIO {
        val suffix = keyword?.let { "?keyword=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""
        val text = requester.getBodyText("/jellyplay/seasonal/row$suffix") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayRowResult>(text)
    }

    override suspend fun getCuratedHero(): Result<JellyPlayHeroResult?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/hero") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayHeroResult>(text)
    }

    // ------------------------------------------------------------------
    // user data
    // ------------------------------------------------------------------

    override suspend fun getBookmarks(itemId: String): Result<List<JellyPlayBookmark>> = runCatchingIO {
        val text = getBodyTextOr404(
            "/jellyplay/bookmarks/" + java.net.URLEncoder.encode(itemId, "UTF-8"),
            "JellyPlay bookmarks fetch failed",
        )
        val wrapper = json.decodeFromString<JsonObject>(text)
        json.decodeFromJsonElement(ListSerializer(JellyPlayBookmark.serializer()), wrapper.getValue("bookmarks"))
    }

    override suspend fun upsertBookmark(itemId: String, request: JellyPlayBookmarkRequest): Result<JellyPlayBookmark> = runCatchingIO {
        val text = requester.postForText(
            "/jellyplay/bookmarks/" + java.net.URLEncoder.encode(itemId, "UTF-8"),
            json.encodeToString(JellyPlayBookmarkRequest.serializer(), request),
            "JellyPlay bookmark save failed",
        )
        json.decodeFromString<JellyPlayBookmark>(text)
    }

    override suspend fun deleteBookmark(itemId: String, bookmarkId: String): Result<Unit> = runCatchingIO {
        requester.deleteStatusOnly(
            "/jellyplay/bookmarks/" + java.net.URLEncoder.encode(itemId, "UTF-8") + "/" + java.net.URLEncoder.encode(bookmarkId, "UTF-8"),
            "JellyPlay bookmark delete failed",
        )
    }

    override suspend fun getUserRatings(filter: String?): Result<List<JellyPlayUserRating>> = runCatchingIO {
        val suffix = filter?.let { "?filter=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""
        val text = getBodyTextOr404("/jellyplay/userratings/mine$suffix", "JellyPlay user ratings fetch failed")
        val wrapper = json.decodeFromString<JsonObject>(text)
        json.decodeFromJsonElement(ListSerializer(JellyPlayUserRating.serializer()), wrapper.getValue("ratings"))
    }

    // ------------------------------------------------------------------
    // transcodes
    // ------------------------------------------------------------------

    override suspend fun getActiveTranscodes(): Result<List<JellyPlayActiveTranscode>> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/transcodes/active", "JellyPlay active transcodes fetch failed")
        val wrapper = json.decodeFromString<JsonObject>(text)
        json.decodeFromJsonElement(ListSerializer(JellyPlayActiveTranscode.serializer()), wrapper.getValue("transcodes"))
    }

    override suspend fun getMyTranscodes(): Result<List<JellyPlayActiveTranscode>> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/transcodes/mine", "JellyPlay transcodes fetch failed")
        val wrapper = json.decodeFromString<JsonObject>(text)
        json.decodeFromJsonElement(ListSerializer(JellyPlayActiveTranscode.serializer()), wrapper.getValue("transcodes"))
    }

    override suspend fun cancelTranscode(sessionId: String): Result<Unit> = runCatchingIO {
        requester.deleteStatusOnly("/jellyplay/transcodes/active/" + java.net.URLEncoder.encode(sessionId, "UTF-8"), "JellyPlay transcode cancel failed")
    }

    // ------------------------------------------------------------------
    // admin analytics
    // ------------------------------------------------------------------

    override suspend fun getAnalyticsOverview(days: Int): Result<JellyPlayAnalyticsOverview?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/admin/analytics/overview?days=$days")
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayAnalyticsOverview>(text)
    }

    override suspend fun getAnalyticsSessions(userId: String?, since: Long?, limit: Int): Result<JellyPlayAnalyticsSessions?> = runCatchingIO {
        val params = buildList {
            userId?.let { add("userId=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            since?.let { add("since=$it") }
            add("limit=$limit")
        }
        val text = requester.getBodyText("/jellyplay/admin/analytics/sessions?" + params.joinToString("&"))
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayAnalyticsSessions>(text)
    }

    override suspend fun getMyAnalytics(days: Int): Result<JellyPlayMyAnalytics?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/analytics/me?days=$days")
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayMyAnalytics>(text)
    }

    // ------------------------------------------------------------------
    // spoiler guard
    // ------------------------------------------------------------------

    override suspend fun getSpoilerGuard(): Result<List<SpoilerGuardEntry>?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/spoiler/guard") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySpoilerGuardResult>(text).guard.mapNotNull { it.toModel() }
    }

    override suspend fun protectSpoilerGuard(
        itemId: String,
        kind: SpoilerProtectionKind,
        tmdbId: String?,
        tvdbId: String?,
        enabled: Boolean?,
    ): Result<SpoilerGuardEntry> = runCatchingIO {
        val body = buildJsonObject {
            put("itemId", itemId)
            put("kind", kind.wireKey)
            tmdbId?.let { put("tmdbId", it) }
            tvdbId?.let { put("tvdbId", it) }
            enabled?.let { put("enabled", it) }
        }
        val text = requester.postForText("/jellyplay/spoiler/guard", body.toString(), "JellyPlay spoiler guard save failed")
        json.decodeFromString<JellyPlaySpoilerEntryResult>(text).entry?.toModel()
            ?: throw Exception("JellyPlay spoiler guard save failed: missing entry")
    }

    override suspend fun unprotectSpoilerGuard(itemId: String): Result<Unit> = runCatchingIO {
        requester.deleteStatusOnly(
            "/jellyplay/spoiler/guard/" + java.net.URLEncoder.encode(itemId, "UTF-8"),
            "JellyPlay spoiler guard delete failed",
        )
    }

    override suspend fun getSpoilerPending(): Result<List<SpoilerPendingEntry>?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/spoiler/pending") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySpoilerPendingResult>(text).pending.map { it.toModel() }
    }

    override suspend fun addSpoilerPending(
        mediaType: String,
        tmdbId: String?,
        tvdbId: String?,
        title: String?,
    ): Result<List<SpoilerPendingEntry>> = runCatchingIO {
        val body = buildJsonObject {
            put("mediaType", mediaType)
            tmdbId?.let { put("tmdbId", it) }
            tvdbId?.let { put("tvdbId", it) }
            title?.let { put("title", it) }
        }
        val text = requester.postForText("/jellyplay/spoiler/pending", body.toString(), "JellyPlay spoiler pending save failed")
        json.decodeFromString<JellyPlaySpoilerPendingResult>(text).pending.map { it.toModel() }
    }

    override suspend fun removeSpoilerPending(providerKey: String): Result<Unit> = runCatchingIO {
        requester.deleteStatusOnly(
            "/jellyplay/spoiler/pending/" + java.net.URLEncoder.encode(providerKey, "UTF-8"),
            "JellyPlay spoiler pending delete failed",
        )
    }

    override suspend fun getSpoilerOverrides(): Result<SpoilerOverrides?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/spoiler/overrides") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlaySpoilerOverridesResult>(text).toModel()
    }

    override suspend fun setSpoilerOverride(category: SpoilerOverrideCategory, reveal: Boolean): Result<SpoilerOverrides> = runCatchingIO {
        val body = buildJsonObject {
            put("category", category.wireKey)
            put("reveal", reveal)
        }
        val text = requester.postForText("/jellyplay/spoiler/overrides", body.toString(), "JellyPlay spoiler override save failed")
        json.decodeFromString<JellyPlaySpoilerOverridesResult>(text).toModel()
    }

    // ------------------------------------------------------------------
    // hidden content
    // ------------------------------------------------------------------

    override suspend fun getHiddenContent(scope: HiddenScope?): Result<List<HiddenContentEntry>?> = runCatchingIO {
        val suffix = scope?.let { "?scope=" + it.wireKey } ?: ""
        val text = requester.getBodyText("/jellyplay/hidden$suffix") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayHiddenResult>(text).hidden.mapNotNull { it.toModel() }
    }

    override suspend fun hideContent(
        itemId: String,
        targetType: HiddenTargetType,
        scope: HiddenScope,
        seriesId: String?,
    ): Result<HiddenContentEntry> = runCatchingIO {
        val text = requester.postForText(
            "/jellyplay/hidden",
            hiddenRequestBody(itemId, targetType, scope, seriesId).toString(),
            "JellyPlay hidden save failed",
        )
        json.decodeFromString<JellyPlayHiddenEntryResult>(text).entry?.toModel()
            ?: throw Exception("JellyPlay hidden save failed: missing entry")
    }

    override suspend fun unhideContent(itemId: String, scope: HiddenScope?): Result<Unit> = runCatchingIO {
        val suffix = scope?.let { "?scope=" + it.wireKey } ?: ""
        requester.deleteStatusOnly(
            "/jellyplay/hidden/" + java.net.URLEncoder.encode(itemId, "UTF-8") + suffix,
            "JellyPlay hidden delete failed",
        )
    }

    override suspend fun clearHiddenContent(scope: HiddenScope?): Result<Int> = runCatchingIO {
        val body = buildJsonObject { scope?.let { put("scope", it.wireKey) } }
        val text = requester.postForText("/jellyplay/hidden/clear", body.toString(), "JellyPlay hidden clear failed")
        json.decodeFromString<JellyPlayHiddenClearedResult>(text).cleared
    }

    override suspend fun adminGetHiddenContent(userId: String, scope: HiddenScope?): Result<List<HiddenContentEntry>?> = runCatchingIO {
        val suffix = scope?.let { "?scope=" + it.wireKey } ?: ""
        val text = requester.getBodyText(
            "/jellyplay/hidden/admin/" + java.net.URLEncoder.encode(userId, "UTF-8") + suffix,
        ) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayHiddenResult>(text).hidden.mapNotNull { it.toModel() }
    }

    override suspend fun adminHideContent(
        userId: String,
        itemId: String,
        targetType: HiddenTargetType,
        scope: HiddenScope,
        seriesId: String?,
    ): Result<HiddenContentEntry> = runCatchingIO {
        val text = requester.postForText(
            "/jellyplay/hidden/admin/" + java.net.URLEncoder.encode(userId, "UTF-8"),
            hiddenRequestBody(itemId, targetType, scope, seriesId).toString(),
            "JellyPlay hidden admin save failed",
        )
        json.decodeFromString<JellyPlayHiddenEntryResult>(text).entry?.toModel()
            ?: throw Exception("JellyPlay hidden admin save failed: missing entry")
    }

    override suspend fun adminUnhideContent(userId: String, itemId: String, scope: HiddenScope?): Result<Unit> = runCatchingIO {
        val suffix = scope?.let { "?scope=" + it.wireKey } ?: ""
        requester.deleteStatusOnly(
            "/jellyplay/hidden/admin/" + java.net.URLEncoder.encode(userId, "UTF-8") +
                "/" + java.net.URLEncoder.encode(itemId, "UTF-8") + suffix,
            "JellyPlay hidden admin delete failed",
        )
    }

    override suspend fun adminClearHiddenContent(userId: String, scope: HiddenScope?): Result<Int> = runCatchingIO {
        val body = buildJsonObject { scope?.let { put("scope", it.wireKey) } }
        val text = requester.postForText(
            "/jellyplay/hidden/admin/" + java.net.URLEncoder.encode(userId, "UTF-8") + "/clear",
            body.toString(),
            "JellyPlay hidden admin clear failed",
        )
        json.decodeFromString<JellyPlayHiddenClearedResult>(text).cleared
    }

    private fun hiddenRequestBody(
        itemId: String,
        targetType: HiddenTargetType,
        scope: HiddenScope,
        seriesId: String?,
    ) = buildJsonObject {
        put("itemId", itemId)
        put("targetType", targetType.wireKey)
        put("scope", scope.wireKey)
        seriesId?.let { put("seriesId", it) }
    }

    // ------------------------------------------------------------------
    // video bookmarks
    // ------------------------------------------------------------------

    override suspend fun getVideoBookmarks(
        itemId: String?,
        tmdbId: String?,
        tvdbId: String?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): Result<List<VideoBookmark>?> = runCatchingIO {
        val params = buildList {
            itemId?.let { add("itemId=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            tmdbId?.let { add("tmdbId=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            tvdbId?.let { add("tvdbId=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            seasonNumber?.let { add("season=$it") }
            episodeNumber?.let { add("episode=$it") }
        }
        val suffix = if (params.isEmpty()) "" else "?" + params.joinToString("&")
        val text = requester.getBodyText("/jellyplay/video-bookmarks$suffix") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayVideoBookmarksResult>(text).bookmarks.map { it.toModel() }
    }

    override suspend fun upsertVideoBookmark(
        id: String?,
        itemId: String,
        timestampTicks: Long,
        label: String,
        tmdbId: String?,
        tvdbId: String?,
        seasonNumber: Int?,
        episodeNumber: Int?,
    ): Result<VideoBookmark> = runCatchingIO {
        val body = buildJsonObject {
            id?.let { put("id", it) }
            put("itemId", itemId)
            put("timestampTicks", timestampTicks)
            put("label", label)
            tmdbId?.let { put("tmdbId", it) }
            tvdbId?.let { put("tvdbId", it) }
            seasonNumber?.let { put("seasonNumber", it) }
            episodeNumber?.let { put("episodeNumber", it) }
        }
        val text = requester.postForText(
            "/jellyplay/video-bookmarks",
            body.toString(),
            "JellyPlay video bookmark save failed",
        )
        json.decodeFromString<JellyPlayVideoBookmarkEntryResult>(text).entry?.toModel()
            ?: throw Exception("JellyPlay video bookmark save failed: missing entry")
    }

    override suspend fun deleteVideoBookmark(id: String): Result<Unit> = runCatchingIO {
        requester.deleteStatusOnly(
            "/jellyplay/video-bookmarks/" + java.net.URLEncoder.encode(id, "UTF-8"),
            "JellyPlay video bookmark delete failed",
        )
    }

    override suspend fun mergeVideoBookmarks(ids: List<String>): Result<VideoBookmark> = runCatchingIO {
        val body = buildJsonObject { put("ids", kotlinx.serialization.json.JsonArray(ids.map { kotlinx.serialization.json.JsonPrimitive(it) })) }
        val text = requester.postForText(
            "/jellyplay/video-bookmarks/merge",
            body.toString(),
            "JellyPlay video bookmark merge failed",
        )
        json.decodeFromString<JellyPlayVideoBookmarkEntryResult>(text).entry?.toModel()
            ?: throw Exception("JellyPlay video bookmark merge failed: missing entry")
    }

    override suspend fun offsetVideoBookmarks(
        ids: List<String>,
        itemId: String?,
        deltaTicks: Long,
    ): Result<List<VideoBookmark>> = runCatchingIO {
        val body = buildJsonObject {
            put("ids", kotlinx.serialization.json.JsonArray(ids.map { kotlinx.serialization.json.JsonPrimitive(it) }))
            itemId?.let { put("itemId", it) }
            put("deltaTicks", deltaTicks)
        }
        val text = requester.postForText(
            "/jellyplay/video-bookmarks/offset",
            body.toString(),
            "JellyPlay video bookmark offset failed",
        )
        json.decodeFromString<JellyPlayVideoBookmarksResult>(text).bookmarks.map { it.toModel() }
    }

    override suspend fun relinkVideoBookmark(
        id: String,
        itemId: String,
        tmdbId: String?,
        tvdbId: String?,
    ): Result<VideoBookmark> = runCatchingIO {
        val body = buildJsonObject {
            put("itemId", itemId)
            tmdbId?.let { put("tmdbId", it) }
            tvdbId?.let { put("tvdbId", it) }
        }
        val text = requester.postForText(
            "/jellyplay/video-bookmarks/" + java.net.URLEncoder.encode(id, "UTF-8") + "/relink",
            body.toString(),
            "JellyPlay video bookmark relink failed",
        )
        json.decodeFromString<JellyPlayVideoBookmarkEntryResult>(text).entry?.toModel()
            ?: throw Exception("JellyPlay video bookmark relink failed: missing entry")
    }

    // ------------------------------------------------------------------
    // household social (reviews + activity feed)
    // ------------------------------------------------------------------

    override suspend fun getReviews(itemId: String): Result<HouseholdReviews?> = runCatchingIO {
        val text = requester.getBodyText(
            "/jellyplay/reviews?itemId=" + java.net.URLEncoder.encode(itemId, "UTF-8"),
        ) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayReviewsResult>(text).toModel()
    }

    override suspend fun upsertReview(itemId: String, rating: Double?, body: String?): Result<UserReview> = runCatchingIO {
        val requestBody = buildJsonObject {
            put("itemId", itemId)
            rating?.let { put("rating", it) }
            body?.let { put("body", it) }
        }
        val text = requester.postForText(
            "/jellyplay/reviews",
            requestBody.toString(),
            "JellyPlay review save failed",
        )
        json.decodeFromString<JellyPlayUserReviewEntryResult>(text).entry?.toModel()
            ?: throw Exception("JellyPlay review save failed: missing entry")
    }

    override suspend fun deleteReview(id: String): Result<Unit> = runCatchingIO {
        requester.deleteStatusOnly(
            "/jellyplay/reviews/" + java.net.URLEncoder.encode(id, "UTF-8"),
            "JellyPlay review delete failed",
        )
    }

    override suspend fun adminDeleteReview(id: String): Result<Unit> = runCatchingIO {
        requester.deleteStatusOnly(
            "/jellyplay/reviews/admin/" + java.net.URLEncoder.encode(id, "UTF-8"),
            "JellyPlay review admin delete failed",
        )
    }

    override suspend fun getActivity(limit: Int, since: Long?): Result<List<ActivityEntry>?> = runCatchingIO {
        val params = buildList {
            add("limit=$limit")
            since?.let { add("since=$it") }
        }
        val text = requester.getBodyText("/jellyplay/activity?" + params.joinToString("&"))
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayActivityResult>(text).activity.mapNotNull { it.toModel() }
    }

    // ------------------------------------------------------------------
    // extended media tags (tag-cache)
    // ------------------------------------------------------------------

    override suspend fun getTagCache(
        userId: String,
        since: Long,
        filterRevision: String?,
        knownStrip: String?,
        facets: Boolean,
        limit: Int,
    ): Result<TagCacheDelta?> = runCatchingIO {
        val params = buildList {
            add("since=$since")
            add("limit=$limit")
            filterRevision?.let { add("filterRevision=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            knownStrip?.let { add("knownStrip=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            if (facets) add("facets=true")
        }
        val text = requester.getBodyText(
            "/jellyplay/tag-cache/" + java.net.URLEncoder.encode(userId, "UTF-8") + "?" + params.joinToString("&"),
        ) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayTagCacheDeltaResult>(text).toModel()
    }

    override suspend fun getTagCacheItem(itemId: String): Result<MediaTagEntry?> = runCatchingIO {
        val text = requester.getBodyText(
            "/jellyplay/tag-cache/item/" + java.net.URLEncoder.encode(itemId, "UTF-8"),
        ) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayTagCacheItemResult>(text).entry?.toModel()
    }

    override suspend fun getTagLookOverrides(): Result<List<TagLookOverride>> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/tag-cache/look-overrides")
            ?: throw Exception("JellyPlay tag look overrides fetch failed")
        json.decodeFromString<JellyPlayTagLookOverridesResult>(text).overrides.map { it.toModel() }
    }

    override suspend fun putTagLookOverride(
        itemId: String,
        scope: String,
        lookJson: String,
    ): Result<TagLookOverride> = runCatchingIO {
        val body = buildJsonObject {
            put("itemId", itemId)
            put("scope", scope)
            put("lookJson", lookJson)
        }
        val text = requester.putForText(
            "/jellyplay/tag-cache/look-overrides",
            body.toString(),
            "JellyPlay tag look override save failed",
        )
        json.decodeFromString<JellyPlayTagLookOverrideResult>(text).entry?.toModel()
            ?: throw Exception("JellyPlay tag look override save failed: missing entry")
    }

    override suspend fun deleteTagLookOverride(itemId: String, scope: String): Result<Unit> = runCatchingIO {
        requester.deleteStatusOnly(
            "/jellyplay/tag-cache/look-overrides/" +
                java.net.URLEncoder.encode(itemId, "UTF-8") +
                "?scope=" + java.net.URLEncoder.encode(scope, "UTF-8"),
            "JellyPlay tag look override delete failed",
        )
    }

    override suspend fun rebuildTagCache(): Result<Int> = runCatchingIO {
        val text = requester.postForText(
            "/jellyplay/tag-cache/rebuild",
            "{}",
            "JellyPlay tag cache rebuild failed",
        )
        json.decodeFromString<JellyPlayTagCacheRebuildResult>(text).built
    }

    // ------------------------------------------------------------------
    // catch up (triage deck)
    // ------------------------------------------------------------------

    override suspend fun recordCatchUp(
        itemId: String,
        action: CatchUpAction,
        itemName: String?,
    ): Result<Unit> = runCatchingIO {
        val body = buildJsonObject {
            put("itemId", itemId)
            put("action", action.wireKey)
            itemName?.let { put("itemName", it) }
        }
        requester.postForText("/jellyplay/catchup", body.toString(), "JellyPlay catch-up record failed")
        Unit
    }

    override suspend fun undoCatchUp(): Result<Unit> = runCatchingIO {
        requester.postForText("/jellyplay/catchup/undo", "{}", "JellyPlay catch-up undo failed")
        Unit
    }

    override suspend fun getCatchUpDismissed(): Result<List<String>?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/catchup/dismissed") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayCatchUpDismissedResult>(text).itemIds
    }

    override suspend fun getCatchUpFeed(
        userId: String?,
        action: CatchUpAction?,
        search: String?,
        since: Long?,
        limit: Int,
    ): Result<List<com.raulshma.jellyplay.core.model.CatchUpEntry>?> = runCatchingIO {
        val params = buildList {
            add("limit=$limit")
            userId?.let { add("userId=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            action?.let { add("action=" + it.wireKey) }
            search?.let { add("search=" + java.net.URLEncoder.encode(it, "UTF-8")) }
            since?.let { add("since=$it") }
        }
        val text = requester.getBodyText("/jellyplay/catchup/feed?" + params.joinToString("&"))
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayCatchUpFeedResult>(text).entries.mapNotNull { it.toModel() }
    }

    override suspend fun getCatchUpSummary(): Result<com.raulshma.jellyplay.core.model.CatchUpSummary?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/catchup/summary") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayCatchUpSummaryResult>(text).summary?.toModel()
    }

    // ------------------------------------------------------------------
    // DoesTheDogDie content warnings
    // ------------------------------------------------------------------

    override suspend fun getDtddWarnings(mediaType: String, tmdbId: String): Result<DtddWarnings?> = runCatchingIO {
        val text = requester.getBodyText(
            "/jellyplay/dtdd/warnings?mediaType=" + java.net.URLEncoder.encode(mediaType, "UTF-8") +
                "&tmdbId=" + java.net.URLEncoder.encode(tmdbId, "UTF-8"),
        ) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayDtddWarningsResult>(text).warnings?.toModel()
    }

    override suspend fun getDtddCatalog(): Result<List<DtddCatalogTopic>> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/dtdd/catalog")
            ?: throw Exception("JellyPlay DTDD catalog fetch failed")
        json.decodeFromString<JellyPlayDtddCatalogResult>(text).topics.map { it.toModel() }
    }

    // ------------------------------------------------------------------
    // Wikidata awards & ribbons
    // ------------------------------------------------------------------

    override suspend fun getTitleAwards(mediaType: String, tmdbId: String): Result<WikidataAwards?> = runCatchingIO {
        val text = requester.getBodyText(
            "/jellyplay/wikidata/awards?mediaType=" + java.net.URLEncoder.encode(mediaType, "UTF-8") +
                "&tmdbId=" + java.net.URLEncoder.encode(tmdbId, "UTF-8"),
        ) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayWikidataAwardsResult>(text).awards?.toModel()
    }

    override suspend fun getPersonAwards(tmdbId: String): Result<WikidataAwards?> = runCatchingIO {
        val text = requester.getBodyText(
            "/jellyplay/wikidata/person-awards?tmdbId=" + java.net.URLEncoder.encode(tmdbId, "UTF-8"),
        ) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayWikidataAwardsResult>(text).awards?.toModel()
    }

    override suspend fun getRibbons(mediaType: String, tmdbId: String, imdbId: String?): Result<AwardRibbons?> = runCatchingIO {
        val path = buildString {
            append("/jellyplay/wikidata/ribbons?mediaType=")
            append(java.net.URLEncoder.encode(mediaType, "UTF-8"))
            append("&tmdbId=")
            append(java.net.URLEncoder.encode(tmdbId, "UTF-8"))
            imdbId?.let { append("&imdbId=").append(java.net.URLEncoder.encode(it, "UTF-8")) }
        }
        val text = requester.getBodyText(path) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayAwardRibbonsResult>(text).ribbons?.toModel()
    }

    // ------------------------------------------------------------------
    // AniList reviews & translation
    // ------------------------------------------------------------------

    override suspend fun getAniListReviews(anilistId: Int): Result<AniListReviews?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/anilist/reviews?anilistId=$anilistId")
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayAniListReviewsResult>(text).reviews?.toModel()
    }

    override suspend fun translateReview(text: String, target: String): Result<String?> = runCatchingIO {
        val body = buildJsonObject {
            put("text", text)
            put("target", target)
        }
        val response = requester.postForTextOrNull("/jellyplay/translation", body.toString())
            ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayTranslationResult>(response).result?.translated
    }

    override suspend fun getTranslationLanguages(): Result<List<String>> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/translation/languages")
            ?: throw Exception("JellyPlay translation languages fetch failed")
        json.decodeFromString<JellyPlayTranslationLanguagesResult>(text).languages
    }

    // ------------------------------------------------------------------
    // Leaving Soon (Maintainerr / Reclaimerr)
    // ------------------------------------------------------------------

    override suspend fun getLeavingSoon(): Result<LeavingSoonSnapshot?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/leaving-soon") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayLeavingSoonResult>(text).toModel()
    }

    override suspend fun refreshLeavingSoon(): Result<Int> = runCatchingIO {
        val text = requester.postForText("/jellyplay/leaving-soon/refresh", "{}", "JellyPlay leaving-soon refresh failed")
        json.decodeFromString<JellyPlayLeavingSoonRefreshResult>(text).count
    }

    override suspend fun keepLeavingSoon(jellyfinItemId: String): Result<Unit> = runCatchingIO {
        requester.postForText("/jellyplay/leaving-soon/keep", leavingSoonBody(jellyfinItemId), "JellyPlay leaving-soon keep failed")
        Unit
    }

    override suspend fun postponeLeavingSoon(jellyfinItemId: String, days: Int?): Result<Unit> = runCatchingIO {
        val body = buildJsonObject {
            put("jellyfinItemId", jellyfinItemId)
            days?.let { put("days", it) }
        }
        requester.postForText("/jellyplay/leaving-soon/postpone", body.toString(), "JellyPlay leaving-soon postpone failed")
        Unit
    }

    override suspend fun markLeavingSoon(jellyfinItemId: String): Result<Unit> = runCatchingIO {
        requester.postForText("/jellyplay/leaving-soon/mark", leavingSoonBody(jellyfinItemId), "JellyPlay leaving-soon mark failed")
        Unit
    }

    override suspend fun requestLeavingSoonRemoval(jellyfinItemId: String, reason: String?): Result<Unit> = runCatchingIO {
        val body = buildJsonObject {
            put("jellyfinItemId", jellyfinItemId)
            reason?.let { put("reason", it) }
        }
        requester.postForText("/jellyplay/leaving-soon/request-removal", body.toString(), "JellyPlay leaving-soon request removal failed")
        Unit
    }

    private fun leavingSoonBody(jellyfinItemId: String) = buildJsonObject {
        put("jellyfinItemId", jellyfinItemId)
    }.toString()

    // ------------------------------------------------------------------
    // server ops (branding / sessions / cache epoch / whatsnew / usage)
    // ------------------------------------------------------------------

    override suspend fun getBranding(): Result<Branding?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/branding") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayBrandingResult>(text).branding?.toModel()
    }

    override suspend fun getPublicBranding(serverAddress: String?): Result<Branding?> = runCatchingIO {
        // With a session the authed transport serves the anonymous route;
        // pre-login (no session) the address is asked token-free instead —
        // the getPublicMaintenance precedent.
        val text = (if (engine.session.value != null) {
            requester.getBodyText("/jellyplay/branding/public")
        } else if (serverAddress != null) {
            anonymousGetText(normalizeServerAddress(serverAddress) + "/jellyplay/branding/public")
        } else {
            null
        }) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayBrandingResult>(text).branding?.toModel()
    }

    override suspend fun setBranding(branding: Branding): Result<Branding> = runCatchingIO {
        val body = buildJsonObject {
            put("enabled", branding.enabled)
            branding.logoUrl?.let { put("logoUrl", it) }
            branding.splashUrl?.let { put("splashUrl", it) }
            branding.bannerUrl?.let { put("bannerUrl", it) }
            branding.serverName?.let { put("serverName", it) }
        }
        val text = requester.putForText("/jellyplay/branding", body.toString(), "JellyPlay branding save failed")
        json.decodeFromString<JellyPlayBrandingResult>(text).branding?.toModel()
            ?: throw Exception("JellyPlay branding save failed: missing branding")
    }

    override suspend fun getLiveSessions(): Result<List<LiveSession>?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/sessions/active") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayActiveSessionsResult>(text).sessions.map { it.toModel() }
    }

    override suspend fun getCacheEpoch(): Result<Long?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/cache/epoch") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayCacheEpochResult>(text).epoch
    }

    override suspend fun invalidateCache(): Result<Long> = runCatchingIO {
        val text = requester.postForText(
            "/jellyplay/admin/cache/invalidate",
            "{}",
            "JellyPlay cache invalidate failed",
        )
        json.decodeFromString<JellyPlayCacheEpochResult>(text).epoch
    }

    override suspend fun getWhatsNew(): Result<List<AdminWhatsNewEntry>> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/admin/whatsnew")
            ?: throw Exception("JellyPlay What's New fetch failed")
        json.decodeFromString<JellyPlayWhatsNewResult>(text).entries.map { it.toModel() }
    }

    override suspend fun getUsagePreview(): Result<UsagePreview?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/admin/usage/preview") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayUsagePreviewResult>(text).preview?.toModel()
    }

    override suspend fun sendUsage(): Result<Boolean> = runCatchingIO {
        val text = requester.postForText("/jellyplay/admin/usage/send", "{}", "JellyPlay usage send failed")
        json.decodeFromString<JellyPlayUsageSendResult>(text).sent
    }

    override suspend fun recordUsageEvent(name: String): Result<Unit> = runCatchingIO {
        val body = buildJsonObject { put("name", name) }
        requester.postForTextOrNull("/jellyplay/usage/event", body.toString())
        Unit
    }

    // ------------------------------------------------------------------
    // maintenance mode
    // ------------------------------------------------------------------

    override suspend fun getPublicMaintenance(serverAddress: String?): Result<MaintenanceState?> = runCatchingIO {
        // With a session the authed transport serves the anonymous route;
        // pre-login (no session) the address is asked token-free instead.
        val text = (if (engine.session.value != null) {
            requester.getBodyText("/jellyplay/maintenance/public")
        } else if (serverAddress != null) {
            anonymousGetText(normalizeServerAddress(serverAddress) + "/jellyplay/maintenance/public")
        } else {
            null
        }) ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayMaintenanceEntry>(text).toModel()
    }

    override suspend fun getMaintenance(): Result<MaintenanceState?> = runCatchingIO {
        val text = requester.getBodyText("/jellyplay/maintenance") ?: return@runCatchingIO null
        json.decodeFromString<JellyPlayMaintenanceResult>(text).state?.toModel()
    }

    override suspend fun setMaintenanceWindow(
        enabled: Boolean,
        mode: MaintenanceMode,
        message: String?,
        endsAtMs: Long?,
        dailyStartMinute: Int?,
        dailyEndMinute: Int?,
        lockMode: MaintenanceLockMode?,
        userIds: List<String>,
    ): Result<MaintenanceState> = runCatchingIO {
        val body = buildJsonObject {
            put("enabled", enabled)
            put("mode", mode.wireKey)
            message?.let { put("message", it) }
            endsAtMs?.let { put("endsAt", it) }
            dailyStartMinute?.let { put("dailyStartMinute", it) }
            dailyEndMinute?.let { put("dailyEndMinute", it) }
            lockMode?.let { put("lockMode", it.wireKey) }
            put(
                "userIds",
                kotlinx.serialization.json.JsonArray(userIds.map { kotlinx.serialization.json.JsonPrimitive(it) }),
            )
        }
        val text = requester.postForText(
            "/jellyplay/maintenance",
            body.toString(),
            "JellyPlay maintenance save failed",
        )
        json.decodeFromString<JellyPlayMaintenanceResult>(text).state?.toModel()
            ?: throw Exception("JellyPlay maintenance save failed: missing state")
    }

    override suspend fun clearMaintenanceWindow(): Result<MaintenanceState> = runCatchingIO {
        val text = requester.postForText(
            "/jellyplay/maintenance/clear",
            "{}",
            "JellyPlay maintenance clear failed",
        )
        json.decodeFromString<JellyPlayMaintenanceResult>(text).state?.toModel()
            ?: throw Exception("JellyPlay maintenance clear failed: missing state")
    }

    // ------------------------------------------------------------------
    // seerr automations (admin)
    // ------------------------------------------------------------------

    override suspend fun getSeerrPermissionAudit(): Result<List<JellyPlaySeerrAuditEntry>> = runCatchingIO {
        val text = getBodyTextOr404("/jellyplay/seerrautomation/audit", "JellyPlay seerr automation audit failed")
        json.decodeFromString<JellyPlaySeerrAuditResult>(text).audit
    }

    override suspend fun importSeerrUsers(): Result<Int> = runCatchingIO {
        val text = requester.postForText(
            "/jellyplay/seerrautomation/import-users",
            "{}",
            "JellyPlay seerr user import failed",
        )
        json.decodeFromString<JellyPlaySeerrImportResult>(text).created
    }

    override suspend fun syncSeerrWatchlist(): Result<Pair<Int, Int>> = runCatchingIO {
        val text = requester.postForText(
            "/jellyplay/seerrautomation/sync-watchlist",
            "{}",
            "JellyPlay seerr watchlist sync failed",
        )
        val result = json.decodeFromString<JellyPlaySeerrWatchlistSyncResult>(text)
        result.added to result.removed
    }

    /** Token-free GET for the login screen's pre-session probe (blocking — always inside [runCatchingIO]). */
    private fun anonymousGetText(url: String): String? {
        val request = Request.Builder().url(url).get().build()
        return engine.okHttpClient.newCall(request).execute().useResponse { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    }

    // ------------------------------------------------------------------
    // plumbing
    // ------------------------------------------------------------------

    private suspend fun <T> runCatchingIO(block: suspend () -> T): Result<T> =
        withContext(ioDispatcher) {
            runCatchingRethrowingCancellation { block() }
        }

    /**
     * The one GET → body-text shape every mandatory-plugin-payload endpoint
     * shares: a null body (the requester's 404 mapping — plugin absent or the
     * route predates the installed plugin version) surfaces as the endpoint's failure,
     * so the typed decode never sees a null. Optional reads (the nullable
     * result shapes) use [JellyfinRawRequester.getBodyText] directly.
     */
    private suspend fun getBodyTextOr404(path: String, failure: String): String =
        requester.getBodyText(path) ?: throw Exception("$failure: 404")

    private fun profileQuery(path: String, profile: String?): String {
        val value = profile?.takeIf { it.isNotEmpty() } ?: return path
        val separator = if (path.contains('?')) "&" else "?"
        return "$path${separator}profile=$value"
    }

    /**
     * Cold SSE flow. The parse loop runs on Dispatchers.IO inside the flow's
     * scope; collector cancellation aborts the blocking read via call.cancel()
     * from a cancellation watcher (blocking OkHttp reads do not observe
     * coroutine cancellation on their own).
     *
     * [resumeFromEventId] > 0 rides the `Last-Event-ID` header — the resume
     * cursor for streams anchored to a server-side sequence (the settings
     * stream anchors to the change-log head): the server replays everything
     * after that id. 0 omits the header, the legacy connect.
     */
    private fun sseStream(path: String, resumeFromEventId: Long): Flow<JellyPlaySseEvent> = callbackFlow {
        val session = requester.requireSession()
        val client = engine.okHttpClient.newBuilder()
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()
        val request = Request.Builder()
            .url(session.base + path)
            .tokenAuthHeader(session.token)
            .apply { if (resumeFromEventId > 0) header("Last-Event-ID", resumeFromEventId.toString()) }
            .header("Accept", "text/event-stream")
            .build()
        val call = client.newCall(request)

        val readerJob = launch(Dispatchers.IO) {
            var id = 0L
            try {
                call.execute().useResponse { response ->
                    if (!response.isSuccessful) {
                        close(IllegalStateException("JellyPlay SSE connect failed: ${response.code}"))
                        return@useResponse
                    }
                    val source = response.body?.source() ?: run { close(); return@useResponse }
                    var eventName: String? = null
                    var data = StringBuilder()
                    var eventId = 0L
                    while (isActive && !source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        when {
                            line.isEmpty() -> {
                                if (eventName != null || data.isNotEmpty()) {
                                    trySend(JellyPlaySseEvent(eventId, eventName.orEmpty(), data.toString()))
                                }
                                eventName = null
                                data = StringBuilder()
                            }
                            line.startsWith("id:") -> eventId = line.removePrefix("id:").trim().toLongOrNull() ?: ++id
                            line.startsWith("event:") -> eventName = line.removePrefix("event:").trim()
                            line.startsWith("data:") ->
                                // SSE joins a field's multiple data: lines with "\n"
                                // and strips ONE leading space per line — a multi-line
                                // JSON frame must not have its lines concatenated.
                                data.append(line.removePrefix("data:").removePrefix(" "))
                                    .append('\n')
                            // retry: and comment lines ignored
                        }
                    }
                }
                close()
            } catch (t: Throwable) {
                close(t)
            }
        }

        awaitClose {
            call.cancel()
            readerJob.cancel()
        }
    }
}

/**
 * The wire→model fold for one bridge server row: enabled Sonarr/Radarr rows
 * become ready-to-use configs (key empty — the credential stays server-side);
 * everything else (disabled, Bazarr/Shoko, unknown kinds) stops here.
 */
private fun JellyPlayArrServerEntry.toArrServerConfig(): ArrServerConfig? {
    if (!enabled) return null
    val kind = when (kind.lowercase()) {
        "radarr" -> ArrServiceKind.RADARR
        "sonarr" -> ArrServiceKind.SONARR
        else -> return null
    }
    return ArrServerConfig(
        id = "plugin:$id",
        baseUrl = baseUrl,
        apiKey = "",
        name = name,
        kind = kind,
        isManual = false,
        viaPluginServerId = id.toString(),
    )
}

/**
 * The Shoko window fold: an episode lands only with both ids AND an air date
 * inside `[from]..[to]` (the date-prefix day fold the calendar reads) —
 * undated rows have no calendar day and stop here.
 */
private fun JellyPlayShokoEpisodeEntry.toShokoCalendarEpisode(
    pluginServerId: String,
    from: String,
    to: String,
): ShokoCalendarEpisode? {
    val episodeId = id ?: return null
    val series = seriesID ?: return null
    // ISO yyyy-MM-dd prefixes compare lexicographically; the model's day fold
    // re-parses strictly downstream, so a malformed prefix still drops there.
    val day = airDate?.take(10)?.takeIf { it.length == 10 } ?: return null
    if (day < from || day > to) return null
    return ShokoCalendarEpisode(
        pluginServerId = pluginServerId,
        episodeId = episodeId,
        seriesId = series,
        seriesTitle = seriesTitle?.takeIf { it.isNotBlank() },
        episodeTitle = (title ?: name)?.takeIf { it.isNotBlank() },
        seasonNumber = seasonNumber,
        episodeNumber = episodeNumber,
        episodeType = episodeType?.takeIf { it.isNotBlank() } ?: "Episodes",
        airDateUtc = airDate,
    )
}
