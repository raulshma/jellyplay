package com.raulshma.jellyplay.core.network.api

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
import com.raulshma.jellyplay.core.model.HouseholdReviews
import com.raulshma.jellyplay.core.model.UserReview
import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.model.CatchUpEntry
import com.raulshma.jellyplay.core.model.CatchUpSummary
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
import com.raulshma.jellyplay.core.model.VideoBookmark
import com.raulshma.jellyplay.core.model.SpoilerOverrideCategory
import com.raulshma.jellyplay.core.model.SpoilerOverrides
import com.raulshma.jellyplay.core.model.SpoilerPendingEntry
import com.raulshma.jellyplay.core.model.SpoilerProtectionKind
import com.raulshma.jellyplay.core.model.arr.ArrBridgeExternalServer
import com.raulshma.jellyplay.core.model.arr.ArrPathMapping
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.model.arr.ShokoCalendarEpisode
import kotlinx.coroutines.flow.Flow

/**
 * The role split of the JellyPlay plugin seam (ADR-0010 §5's one-family rule,
 * applied at the type level): [JellyPlayPluginApiClient] remains THE family —
 * every `jellyplay/` route still rides the one family impl over
 * [com.raulshma.jellyplay.core.network.JellyfinRawRequester] — but consumers
 * and test fakes depend on the narrow ROLE their feature actually reads, one
 * per docs/CONTRACT.md contract area (and per the [com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures]
 * registry keys). The composite extends every role, so the same instance
 * satisfies them all and Koin resolution never re-instantiates.
 *
 * Roles extend nothing shared by default; capabilities is its own tiny role
 * because it is the ONE cross-cutting bootstrap probe every face gates
 * through (the plugin status store's availability pattern — never per-endpoint
 * 404 handling).
 */

/**
 * The bootstrap probe role — `GET jellyplay/capabilities`, the ONE
 * availability/feature-gate check in the whole contract. Every 404 elsewhere
 * means "route predates the installed plugin version"; only THIS endpoint's 404
 * means "plugin absent". Main consumer: the core:data plugin status store
 * (`JellyPlayPluginStatusStore`), whose single probe feeds every feature gate.
 */
interface JellyPlayCapabilitiesRoutes {
    suspend fun getCapabilities(): Result<JellyPlayCapabilities>
}

/**
 * The settings-sync role — the `jellyplay/settings*` + `jellyplay/sync/…`
 * contract area (`settings-sync` and its additive batches: the change-log
 * delta, pagination, sync observability ledger, restore points, export/
 * import, and the settings SSE stream). Main consumers: the core:data sync
 * engine (`ProfileSyncRepository`), its live re-sync connector, and the
 * settings-sync screen's view model.
 */
interface JellyPlaySettingsSyncRoutes {
    suspend fun getSettings(profile: String? = null): Result<JellyPlaySettingsSnapshot>

    /**
     * The delta since the change-log cursor [since], optionally paged: [limit]
     * caps the page and [cursor] continues a previous page (the response's
     * `nextCursor`, null = last page). Both null = the legacy unpaged read —
     * byte-identical wire to pre-pagination plugins, which ignore the params.
     */
    suspend fun getChangedSettings(
        since: Long,
        profile: String? = null,
        limit: Int? = null,
        cursor: Long? = null,
    ): Result<JellyPlaySettingsSnapshot>

    suspend fun applySettings(
        profile: String?,
        deviceId: String?,
        writes: List<JellyPlaySettingWrite>,
    ): Result<JellyPlaySettingsBatchResult>

    suspend fun resetNamespace(ns: String, profile: String? = null): Result<Unit>

    suspend fun resolveProfile(profile: String? = null): Result<JellyPlaySettingsSnapshot>

    /**
     * The sync engine's server-side status (usage, quotas, per-device last
     * sync). null = the server's plugin predates the sync-status endpoint (404) —
     * callers degrade quietly (hide the status/history surfaces), never error.
     */
    suspend fun getSyncStatus(): Result<JellyPlaySyncStatus?>

    /**
     * The sync history ledger, newest first. null = the same old-plugin 404
     * degradation contract as [getSyncStatus].
     */
    suspend fun getSyncHistory(since: Long? = null, limit: Int = 50): Result<JellyPlaySyncHistory?>

    /**
     * The changed keys behind one history entry ([seq]) — the per-key diff
     * face of the ledger. Reset rows and entries the server no longer details
     * return an empty [JellyPlaySyncHistoryKeys.keys]; null = the server's
     * plugin predates the per-key history endpoint (404) — callers degrade
     * quietly, never error. [limit] is server-clamped (default 200).
     */
    suspend fun getSyncHistoryKeys(seq: Long, limit: Int = 200): Result<JellyPlaySyncHistoryKeys?>

    /**
     * The admin's cross-user sync usage overview. Admin-only route: a 403
     * (non-admin) degrades to null exactly like a 404 (old plugin) — the
     * sync screen hides the admin face quietly, never errors.
     */
    suspend fun adminSyncOverview(): Result<JellyPlaySyncAdminOverview?>

    /**
     * The user's rolling restore points (server-side settings snapshots),
     * newest first. null = the server's plugin predates the restore-points
     * endpoint (404) — callers degrade quietly (hide the surface), never error.
     */
    suspend fun getSnapshots(): Result<List<JellyPlaySnapshot>?>

    /** Captures a manual restore point; [JellyPlaySnapshotCreated.id] is its handle. null = the old-plugin 404. */
    suspend fun createSnapshot(): Result<JellyPlaySnapshotCreated?>

    /**
     * Restores [id]: a server-orchestrated tombstone batch over the current
     * rows followed by the snapshot re-applied (the restore always wins LWW).
     * The result rides the ordinary batch pipeline's shape. null = the old-plugin
     * 404 (or the snapshot is not the caller's).
     */
    suspend fun restoreSnapshot(id: String): Result<JellyPlaySettingsBatchResult?>

    /**
     * One restore point's full row content (the restore-preview read): the
     * stored rows grouped per device profile exactly like the export bundle,
     * values verbatim. null = the id is unknown or not the caller's, or the
     * server's plugin predates the read (the old-plugin 404) — callers degrade
     * quietly (hide the snapshot PREVIEW; full restore via [restoreSnapshot]
     * stays available), never error.
     */
    suspend fun getSnapshotContent(id: String): Result<JellyPlaySnapshotContent?>

    /**
     * The caller's whole synced store as one JSON export bundle (all profiles
     * + resolved modes + catalog stamp), verbatim — the payload is opaque to
     * the client (share/save it; hand it back to [importSettings]). null =
     * the old-plugin 404.
     */
    suspend fun exportSettings(): Result<String?>

    /**
     * Re-applies a bundle produced by [exportSettings] (the same wire shape)
     * for the caller, server-now stamped — it beats anything older but never
     * clobbers a legitimately newer local change. [deviceId] attributes the
     * import. null = the old-plugin 404.
     */
    suspend fun importSettings(bundleJson: String, deviceId: String? = null): Result<JellyPlaySettingsBatchResult?>

    /**
     * Cold SSE stream of `settings.changed` / `settings.reset` events for the
     * signed-in user. Cancelling collection closes the connection.
     *
     * [resumeFromEventId] rides the `Last-Event-ID` header (0/omitted = no
     * header — the legacy connect): a stream whose ids are anchored to the
     * change-log head replays everything after that id, closing the reconnect
     * gap. Callers own the cursor: read it off [JellyPlaySseEvent.id] and pass
     * the last seen value back on the next (re)connect.
     */
    fun settingsStream(resumeFromEventId: Long = 0): Flow<JellyPlaySseEvent>
}

/**
 * The device-registry role — `jellyplay/devices` (the registry-v7 rows,
 * re/rename/revoke and the push-registration half of a registration). Main
 * consumers: the core:data push registration flow (`JellyPushRepository`),
 * the events repository's startup registration, and the sync screen's device
 * rows (rename/revoke).
 */
interface JellyPlayDeviceRegistryRoutes {
    /**
     * Registers (or re-registers) this device. [push] is the explicit
     * tri-state push half (the plugin's push support): [JellyPlayDevicePush.Attach]
     * attaches/rotates the push endpoint for [deviceId],
     * [JellyPlayDevicePush.Detach] sends `push: null` — an explicit push-off
     * re-registration that clears any endpoint the server holds — and
     * [JellyPlayDevicePush.Keep] (the default) omits the field entirely, so
     * the legacy wire shape stays byte-identical and the server keeps
     * whatever push state it already holds.
     *
     * [caps] is the registry-v7 self-reported capability list (what gates
     * silent push kinds server-side). It REPLACES the stored caps on every
     * registration — a re-POST (push rotation, re-registration) that omits it
     * wipes the device's caps — so every caller asserts its caps on every
     * registration ([CAP_SILENT_PUSH] today).
     */
    suspend fun registerDevice(
        deviceId: String,
        name: String,
        platform: String,
        appVersion: String,
        push: JellyPlayDevicePush = JellyPlayDevicePush.Keep,
        caps: List<String> = emptyList(),
        /** Hardware model (e.g. "Nokia 6.1 Plus") for the dashboard's device rows. */
        model: String? = null,
    ): Result<Unit>

    /**
     * Renames (and/or re-models) a registered device — registry v7's
     * `POST jellyplay/devices/{id}`. Null fields keep their stored value.
     * 404 surfaces as a failed Result (unknown id, or a pre-registry plugin).
     */
    suspend fun renameDevice(deviceId: String, name: String? = null, model: String? = null): Result<Unit>

    /**
     * Revokes a device — registry v7's `DELETE jellyplay/devices/{id}` is a
     * REVOKE + wipe, not a row removal: the row survives flagged `revoked`,
     * every push fan-out excludes it, and every settings row it wrote is
     * tombstone-wiped server-side. 404 surfaces as a failed Result.
     */
    suspend fun revokeDevice(deviceId: String): Result<Unit>

    suspend fun getDevices(): Result<List<JellyPlayDevice>>
}

/**
 * The events/messages role — the live SSE face (`jellyplay/events/stream`),
 * the admin broadcast fan-out (`POST jellyplay/broadcast`), and the inbox
 * messages (`jellyplay/messages*`). Main consumers: the events repository
 * (stream + inbox) and the admin dashboard's broadcast composer.
 */
interface JellyPlayEventsRoutes {
    /** Cold SSE stream of the events channel (new-media, broadcast, session notices). */
    fun eventsStream(): Flow<JellyPlaySseEvent>

    suspend fun broadcast(title: String, body: String, url: String? = null): Result<Unit>

    suspend fun getMessages(): Result<List<JellyPlayMessage>>

    suspend fun markMessageRead(messageId: String): Result<Unit>
}

/**
 * The Seerr-bridge role — `jellyplay/seerr/…` (status, login, logout of the
 * "via server" bridge). Main consumer: the settings screen's Seerr section
 * view model.
 */
interface JellyPlaySeerrRoutes {
    suspend fun seerrStatus(): Result<JellyPlaySeerrStatus>

    suspend fun seerrLogin(
        authType: String,
        username: String?,
        password: String?,
        quickConnectSecret: String?,
    ): Result<Unit>

    suspend fun seerrLogout(): Result<Unit>
}

/**
 * The ratings role — the `ratings` feature family (`jellyplay/mdblist/…`,
 * `jellyplay/tmdb/seasonRatings`). Main consumer: the detail screen's plugin
 * enrichments (the mdblist chips row and the per-season TMDB episode scores).
 * Returns the core:model projections ([JellyPlayPluginRating],
 * [JellyPlayEpisodeScore]) — the wire DTOs stop at the impl (the
 * JellyPlayDtoMappers convention).
 */
interface JellyPlayRatingsRoutes {
    /**
     * null = MDBList unconfigured or no data for the id (plugin 404). The
     * entries map field-for-field (scoreless ones ride along) — dropping them
     * is the detail feature's presentation rule, not this role's.
     */
    suspend fun getMdbListRatings(imdbId: String): Result<List<JellyPlayPluginRating>?>

    suspend fun getTmdbSeasonRatings(tmdbId: String, seasonNumber: Int): Result<Map<Int, JellyPlayEpisodeScore>?>

    /**
     * The OMDb awards enrichment (awards line, box office, IMDb rating); null
     * = OMDb unconfigured or no data for the id (plugin 404). Absent fields
     * render nothing — the empty-badge suppression is the detail feature's
     * presentation rule.
     */
    suspend fun getOmdbAwards(imdbId: String): Result<JellyPlayPluginOmdbAwards?>
}

/**
 * The recommendations role — `jellyplay/items/{id}/similar` (the plugin's
 * server-scored similar-items row). Main consumer: the detail screen's
 * "More like this" plugin enrichment. Returns the scored item ids in the
 * plugin's serve order — the only wire field the client consumes (each id is
 * hydrated through the local detail read; the score/name fields ride the DTO
 * verbatim and stop at the impl).
 */
interface JellyPlayRecommendationsRoutes {
    suspend fun getJellyPlaySimilarItems(itemId: String, limit: Int = 12): Result<List<String>>
}

/**
 * The anime-markers role — `jellyplay/animemarkers/…` (series-level
 * filler/recap markers). Main consumer: the detail screen's seasons section
 * badges. Returns the core:model marker projections in the wire's list order —
 * the wrapper's series/provider-id echoes stop at the impl.
 */
interface JellyPlayMarkersRoutes {
    /** null = no markers cached for the series (plugin 404). */
    suspend fun getAnimeMarkers(seriesId: String, providerSeriesId: String): Result<List<JellyPlayEpisodeMarker>?>
}

/**
 * The rows role — the admin-defined home rows (`custom-rows`,
 * `seasonal-rows`: catalog, per-row items, seasonal row) and the curated hero
 * billboards (`hero`) beside them. Main consumer: the home fetcher's
 * plugin-row transport (`JellyPlayHomeSectionSources`, core:network library).
 */
interface JellyPlayRowsRoutes {
    /** null = the admin-defined row does not exist (plugin 404). */
    suspend fun getCustomRow(title: String): Result<JellyPlayRowResult?>

    /** The admin-defined custom row catalog (titles + sources, plugin config order). */
    suspend fun getCustomRowCatalog(): Result<JellyPlayRowCatalog?>

    /** null = seasonal rows unconfigured (no TMDB key / no keyword this season). */
    suspend fun getSeasonalRow(keyword: String? = null): Result<JellyPlayRowResult?>

    /**
     * The admin-curated hero billboards in the plugin's serve order (weight
     * descending, config order breaking ties); null = the hero feature is
     * absent on the installed plugin batch (plugin 404) — the caller degrades
     * to the local candidate pool quietly, never an error.
     */
    suspend fun getCuratedHero(): Result<JellyPlayHeroResult?>
}

/**
 * The user-data role — the `user-ratings` + `bookmarks` feature families
 * (`jellyplay/bookmarks/…`, `jellyplay/userratings/…`). Main consumers: the
 * bookmarks sync repository and the settings screen's "My ratings" view model.
 */
interface JellyPlayUserDataRoutes {
    suspend fun getBookmarks(itemId: String): Result<List<JellyPlayBookmark>>

    suspend fun upsertBookmark(itemId: String, request: JellyPlayBookmarkRequest): Result<JellyPlayBookmark>

    suspend fun deleteBookmark(itemId: String, bookmarkId: String): Result<Unit>

    suspend fun getUserRatings(filter: String? = null): Result<List<JellyPlayUserRating>>
}

/**
 * The transcodes role — the active-streams monitor (`jellyplay/transcodes/…`:
 * the admin's all-sessions read, the user's own, and cancel). Main consumer:
 * the admin transcodes monitor view model.
 */
interface JellyPlayTranscodesRoutes {
    /** Admin-only route; 403 for non-admins surfaces as a failed Result. */
    suspend fun getActiveTranscodes(): Result<List<JellyPlayActiveTranscode>>

    suspend fun getMyTranscodes(): Result<List<JellyPlayActiveTranscode>>

    suspend fun cancelTranscode(sessionId: String): Result<Unit>
}

/**
 * The analytics role — the playback-activity reporting face (`analytics`:
 * the admin overview + sessions pagination, and the signed-in user's own
 * `jellyplay/analytics/me`). Main consumers: the admin analytics screen and
 * the settings screen's "Your watching" view model.
 */
interface JellyPlayAnalyticsRoutes {
    /**
     * The admin analytics overview (plays / watch-time / transcode-time
     * aggregates over a [days] window the server clamps to 1..365). Admin-only
     * route: a 403 (non-admin) degrades to null exactly like a 404 (old
     * plugin / absent `analytics` key) — callers degrade quietly (hide the
     * surface), never error.
     */
    suspend fun getAnalyticsOverview(days: Int = 30): Result<JellyPlayAnalyticsOverview?>

    /**
     * The admin's recent play sessions, newest first, optionally scoped to
     * [userId] and to sessions ending at/after [since] (pagination cursor =
     * the oldest `endedAt` of the previous page). [limit] is server-clamped
     * (default 50, max 200). null = the same old-plugin 404 degradation contract
     * as [getAnalyticsOverview].
     */
    suspend fun getAnalyticsSessions(
        userId: String? = null,
        since: Long? = null,
        limit: Int = 50,
    ): Result<JellyPlayAnalyticsSessions?>

    /**
     * The signed-in user's OWN analytics (`jellyplay/analytics/me` — any
     * user, unlike the admin routes above; [days] is server-clamped to
     * 1..365). null = the server's plugin predates the per-user analytics
     * face or the `analytics` key is absent (404) — callers degrade quietly
     * (the "not available" state), never error.
     */
    suspend fun getMyAnalytics(days: Int = 30): Result<JellyPlayMyAnalytics?>
}

/**
 * The *arr-bridge role — the `arr-bridge` + `shoko` contract areas
 * (`jellyplay/arr/…`, `jellyplay/shoko/…`): the key-free server listings the
 * repository merges ahead of its direct connections, the per-instance path
 * mappings, and the Shoko episode read behind the calendar source. Main
 * consumer: `ArrRepositoryImpl` (core:data) — the typed *arr calls themselves
 * still ride the direct clients, whose transport routes plugin-brokered
 * servers (see `ArrServerConfig.viaPluginServerId`) through the plugin proxy.
 */
interface JellyPlayArrRoutes {
    /**
     * The enabled Sonarr/Radarr instances the plugin brokers, as ready-to-use
     * [ArrServerConfig]s ([ArrServerConfig.viaPluginServerId] set, key empty —
     * the key never leaves the server). Disabled rows and other kinds stop at
     * the impl.
     */
    suspend fun getPluginArrServers(): Result<List<ArrServerConfig>>

    /** The enabled Bazarr/Shoko instances as key-free refs, in plugin list order. */
    suspend fun getPluginExternalServers(): Result<List<ArrBridgeExternalServer>>

    /** Every configured path mapping, in plugin list order. */
    suspend fun getArrPathMappings(): Result<List<ArrPathMapping>>

    /**
     * One Shoko instance's episodes airing inside `[from]..[to]` (inclusive
     * ISO `yyyy-MM-dd` days — strings because core:network carries no datetime
     * dependency), fetched through the bridge proxy and window-filtered at the
     * seam: rows without an air date never land on a calendar day and stop here.
     */
    suspend fun getShokoEpisodes(
        pluginServerId: String,
        from: String,
        to: String,
    ): Result<List<ShokoCalendarEpisode>>

    /** Admin reachability probe for one bridge server; 403 for non-admins surfaces as a failed Result. */
    suspend fun probeArrServer(pluginServerId: String): Result<JellyPlayArrProbe>

    /**
     * Live queue progress for provider keys ("tmdb:{id}"/"tvdb:{id}");
     * only keys currently downloading/importing appear. 404 (old plugin)
     * degrades to an empty list — rings simply never render.
     */
    suspend fun getArrProgress(keys: List<String>): Result<List<ArrItemProgress>>
}

/**
 * The Spoiler Guard role — the `spoiler-guard` contract area
 * (`jellyplay/spoiler/…`): the caller's protections, pending Seerr
 * pre-arms, and category overrides. Returns the core:model projections —
 * wire DTOs stop at the impl. Reads degrade to null on the old-plugin 404
 * (hide the surface); writes surface failures as failed Results.
 */
interface JellyPlaySpoilerGuardRoutes {
    /** null = the server's plugin predates the spoiler-guard endpoint (404) — callers degrade quietly. */
    suspend fun getSpoilerGuard(): Result<List<SpoilerGuardEntry>?>

    /** Protects (or re-enables) one item; the returned entry is the server row. */
    suspend fun protectSpoilerGuard(
        itemId: String,
        kind: SpoilerProtectionKind,
        tmdbId: String? = null,
        tvdbId: String? = null,
        enabled: Boolean? = null,
    ): Result<SpoilerGuardEntry>

    /** Removes one protection outright; 404 surfaces as a failed Result. */
    suspend fun unprotectSpoilerGuard(itemId: String): Result<Unit>

    /** null = old-plugin 404 degradation, same contract as [getSpoilerGuard]. */
    suspend fun getSpoilerPending(): Result<List<SpoilerPendingEntry>?>

    /** Records one Seerr-side pre-arm; returns the refreshed pending list. */
    suspend fun addSpoilerPending(
        mediaType: String,
        tmdbId: String? = null,
        tvdbId: String? = null,
        title: String? = null,
    ): Result<List<SpoilerPendingEntry>>

    /** Drops one pending pre-arm by provider key ("tmdb:123"). */
    suspend fun removeSpoilerPending(providerKey: String): Result<Unit>

    /** null = old-plugin 404 degradation, same contract as [getSpoilerGuard]. */
    suspend fun getSpoilerOverrides(): Result<SpoilerOverrides?>

    /** Reveals/conceals one category; returns the refreshed overrides face. */
    suspend fun setSpoilerOverride(category: SpoilerOverrideCategory, reveal: Boolean): Result<SpoilerOverrides>
}

/**
 * The Hidden Content role — the `hidden-content` contract area
 * (`jellyplay/hidden…`): the caller's global/scoped suppressions plus the
 * admin cross-user faces. Returns core:model projections; reads degrade
 * to null on the old-plugin 404.
 */
interface JellyPlayHiddenContentRoutes {
    /** null = the server's plugin predates the hidden-content endpoint (404). [scope] null = every scope. */
    suspend fun getHiddenContent(scope: HiddenScope? = null): Result<List<HiddenContentEntry>?>

    /** Records one suppression for the caller; the returned entry is the server row. */
    suspend fun hideContent(
        itemId: String,
        targetType: HiddenTargetType,
        scope: HiddenScope = HiddenScope.GLOBAL,
        seriesId: String? = null,
    ): Result<HiddenContentEntry>

    /** Lifts a suppression (all scopes, or one when [scope] is set); 404 surfaces as a failed Result. */
    suspend fun unhideContent(itemId: String, scope: HiddenScope? = null): Result<Unit>

    /** Clears the caller's suppressions (one scope, or everything when [scope] is null); returns the count. */
    suspend fun clearHiddenContent(scope: HiddenScope? = null): Result<Int>

    /** Admin cross-user list; a 403 (non-admin) degrades to null exactly like a 404. */
    suspend fun adminGetHiddenContent(userId: String, scope: HiddenScope? = null): Result<List<HiddenContentEntry>?>

    /** Admin cross-user hide. */
    suspend fun adminHideContent(
        userId: String,
        itemId: String,
        targetType: HiddenTargetType,
        scope: HiddenScope = HiddenScope.GLOBAL,
        seriesId: String? = null,
    ): Result<HiddenContentEntry>

    /** Admin cross-user unhide. */
    suspend fun adminUnhideContent(userId: String, itemId: String, scope: HiddenScope? = null): Result<Unit>

    /** Admin cross-user clear; returns the count. */
    suspend fun adminClearHiddenContent(userId: String, scope: HiddenScope? = null): Result<Int>
}

/**
 * The video-bookmarks role — the `video-bookmarks` contract area
 * (`jellyplay/video-bookmarks…`): timestamped playback pins with
 * provider-fallback resolution, merge/offset/relink management ops.
 * Returns core:model projections; reads degrade to null on the old-plugin 404.
 */
interface JellyPlayVideoBookmarksRoutes {
    /**
     * With [itemId] (+ optional provider/season/episode coordinates): the
     * item's resolved bookmarks (exact + provider fallback). Without:
     * every bookmark the caller owns. null = old-plugin 404 degradation.
     */
    suspend fun getVideoBookmarks(
        itemId: String? = null,
        tmdbId: String? = null,
        tvdbId: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): Result<List<VideoBookmark>?>

    /** Creates or updates one bookmark; the returned entry is the server row. */
    suspend fun upsertVideoBookmark(
        id: String?,
        itemId: String,
        timestampTicks: Long,
        label: String,
        tmdbId: String? = null,
        tvdbId: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
    ): Result<VideoBookmark>

    /** Deletes one bookmark; 404 surfaces as a failed Result. */
    suspend fun deleteVideoBookmark(id: String): Result<Unit>

    /** Merge duplicates to the earliest-created primary; returns the survivor row. */
    suspend fun mergeVideoBookmarks(ids: List<String>): Result<VideoBookmark>

    /** Batch time offset; returns the shifted rows. */
    suspend fun offsetVideoBookmarks(ids: List<String>, itemId: String?, deltaTicks: Long): Result<List<VideoBookmark>>

    /** Re-links an orphaned bookmark to its replacement item. */
    suspend fun relinkVideoBookmark(
        id: String,
        itemId: String,
        tmdbId: String? = null,
        tvdbId: String? = null,
    ): Result<VideoBookmark>
}

/**
 * The household-social role — the `user-reviews` + `activity-feed` contract
 * areas (`jellyplay/reviews…`, `jellyplay/activity`): shared reviews with
 * the visible household average, and the viewer-filtered activity feed.
 * Returns core:model projections; reads degrade to null on the old-plugin 404.
 */
interface JellyPlaySocialRoutes {
    /** null = old-plugin 404 degradation (or feature gated off server-side). */
    suspend fun getReviews(itemId: String): Result<HouseholdReviews?>

    /** Upserts the caller's review (rating 1.0–5.0 by 0.5 and/or body); the returned entry is the server row. */
    suspend fun upsertReview(itemId: String, rating: Double?, body: String?): Result<UserReview>

    /** Deletes the caller's own review. */
    suspend fun deleteReview(id: String): Result<Unit>

    /** Admin delete: removes any author's review. */
    suspend fun adminDeleteReview(id: String): Result<Unit>

    /** The viewer-filtered activity feed, newest first. null = old-plugin 404 degradation. */
    suspend fun getActivity(limit: Int = 50, since: Long? = null): Result<List<ActivityEntry>?>
}

/**
 * The Maintenance Mode role — the `maintenance-mode` contract area
 * (`jellyplay/maintenance…`): the anonymous public state for the login
 * screen, the authenticated full state, and the admin window writes.
 */
interface JellyPlayMaintenanceRoutes {
    /**
     * Anonymous state for [serverAddress] (the login screen, pre-session):
     * with a session the authed transport answers instead. null = unreachable.
     */
    suspend fun getPublicMaintenance(serverAddress: String? = null): Result<MaintenanceState?>

    /** Authenticated full state; null = gated off / old plugin. */
    suspend fun getMaintenance(): Result<MaintenanceState?>

    /** Admin window write; returns the applied state. */
    suspend fun setMaintenanceWindow(
        enabled: Boolean,
        mode: MaintenanceMode,
        message: String?,
        endsAtMs: Long?,
        dailyStartMinute: Int?,
        dailyEndMinute: Int?,
        lockMode: MaintenanceLockMode?,
        userIds: List<String>,
    ): Result<MaintenanceState>

    /** Admin clear: disables the window and restores journaled accounts. */
    suspend fun clearMaintenanceWindow(): Result<MaintenanceState>
}

/**
 * The Seerr automations admin role — the `seerr-automations` contract area
 * (`jellyplay/seerrautomation…`): permission audit + on-demand import/sync
 * runs. Admin-only routes; failures surface as failed Results.
 */
interface JellyPlaySeerrAutomationsRoutes {
    /** Per-user Jellyfin-vs-Seerr permission audit rows. */
    suspend fun getSeerrPermissionAudit(): Result<List<JellyPlaySeerrAuditEntry>>

    /** Runs the Jellyfin→Seerr user import now; returns the created count. */
    suspend fun importSeerrUsers(): Result<Int>

    /** Runs one bidirectional watchlist sync pass for every user; returns (added, removed). */
    suspend fun syncSeerrWatchlist(): Result<Pair<Int, Int>>
}

/**
 * The extended-media-tags role — the `tag-cache` contract area
 * (`jellyplay/tag-cache…`): the incremental per-user delta feed, on-demand
 * single-item entries (person items included), and the admin look
 * overrides. Returns core:model projections; reads degrade to null on the
 * old-plugin 404.
 */
interface JellyPlayMediaTagsRoutes {
    /**
     * One delta page for [userId] (the caller, or an admin viewing for
     * someone): entries after [since], full snapshot when [filterRevision]
     * moved. null = old-plugin 404 degradation.
     */
    suspend fun getTagCache(
        userId: String,
        since: Long = 0,
        filterRevision: String? = null,
        knownStrip: String? = null,
        facets: Boolean = false,
        limit: Int = 5000,
    ): Result<TagCacheDelta?>

    /** One item's entry, built on demand server-side; null = unknown item / old plugin. */
    suspend fun getTagCacheItem(itemId: String): Result<MediaTagEntry?>

    /** Every admin look override (admin only). */
    suspend fun getTagLookOverrides(): Result<List<TagLookOverride>>

    /** Sets one admin look override (item|series scope); returns the stored row. */
    suspend fun putTagLookOverride(itemId: String, scope: String, lookJson: String): Result<TagLookOverride>

    /** Deletes one admin look override. */
    suspend fun deleteTagLookOverride(itemId: String, scope: String): Result<Unit>

    /** On-demand full rebuild (admin only); returns the built entry count. */
    suspend fun rebuildTagCache(): Result<Int>
}

/**
 * The Catch Up role — the `catch-up` contract area (`jellyplay/catchup…`):
 * deck-action recording + undo, the caller's dismissed set, and the
 * admin feed/summary. Returns core:model projections; reads degrade to
 * null on the old-plugin 404.
 */
interface JellyPlayCatchUpRoutes {
    /** Records one deck action for the caller. */
    suspend fun recordCatchUp(itemId: String, action: CatchUpAction, itemName: String?): Result<Unit>

    /** Undo: deletes the caller's newest deck action. */
    suspend fun undoCatchUp(): Result<Unit>

    /** The caller's dismissed item ids. null = old-plugin 404 degradation. */
    suspend fun getCatchUpDismissed(): Result<List<String>?>

    /** The feed as this viewer may see it (admins: filtered; others: own rows). */
    suspend fun getCatchUpFeed(
        userId: String? = null,
        action: CatchUpAction? = null,
        search: String? = null,
        since: Long? = null,
        limit: Int = 50,
    ): Result<List<CatchUpEntry>?>

    /** Admin summary (per-user totals + top titles). */
    suspend fun getCatchUpSummary(): Result<CatchUpSummary?>
}

/**
 * The DoesTheDogDie role — the `dtdd` contract area (`jellyplay/dtdd…`):
 * cached per-title verdicts and the topic catalog. Returns core:model
 * projections; null = old-plugin 404 degradation (silent absence).
 */
interface JellyPlayDtddRoutes {
    /** Warnings for one title (mediaType "movie"|"tv", tmdb id). */
    suspend fun getDtddWarnings(mediaType: String, tmdbId: String): Result<DtddWarnings?>

    /** The topic catalog for the tracked-triggers picker. */
    suspend fun getDtddCatalog(): Result<List<DtddCatalogTopic>>
}

/**
 * The Wikidata awards role — the `wikidata-awards` contract area
 * (`jellyplay/wikidata…`): cached SPARQL award claims + chart ribbons.
 * Returns core:model projections; null = old-plugin 404 degradation.
 */
interface JellyPlayWikidataRoutes {
    /** Detailed awards for one movie/series (mediaType "movie"|"tv", TMDB id). */
    suspend fun getTitleAwards(mediaType: String, tmdbId: String): Result<WikidataAwards?>

    /** Detailed awards for one person (TMDB person id). */
    suspend fun getPersonAwards(tmdbId: String): Result<WikidataAwards?>

    /** Chart ribbons (RT Certified Fresh + Letterboxd Top 250 rank). */
    suspend fun getRibbons(mediaType: String, tmdbId: String, imdbId: String?): Result<AwardRibbons?>
}

/**
 * The AniList reviews + translation role — the `anilist-reviews` +
 * `translation` contract areas (`jellyplay/anilist…`, `jellyplay/translation…`):
 * sanitized top reviews and LibreTranslate-backed review translation.
 * Returns core:model projections; null = old-plugin 404 degradation.
 */
interface JellyPlayReviewsRoutes {
    /** Top AniList reviews for one anime (AniList media id). */
    suspend fun getAniListReviews(anilistId: Int): Result<AniListReviews?>

    /** Translates one English review body into [target] (ISO code); null when unconfigured/failed. */
    suspend fun translateReview(text: String, target: String): Result<String?>

    /** Target language codes the configured instance accepts from English. */
    suspend fun getTranslationLanguages(): Result<List<String>>
}

/**
 * The Leaving Soon role — the `leaving-soon` contract area
 * (`jellyplay/leaving-soon…`): the dated-removal snapshot and
 * keep/postpone/mark/request-removal actions. Returns core:model
 * projections; null = old-plugin 404 degradation.
 */
interface JellyPlayLeavingSoonRoutes {
    /** The snapshot (soonest first) with the total reclaimable size. */
    suspend fun getLeavingSoon(): Result<LeavingSoonSnapshot?>

    /** Forces a snapshot refresh; returns the row count. */
    suspend fun refreshLeavingSoon(): Result<Int>

    /** Keep: remove from the removal collection / protect the candidate. */
    suspend fun keepLeavingSoon(jellyfinItemId: String): Result<Unit>

    /** Postpone the removal by [days] (null resets the Maintainerr timer). */
    suspend fun postponeLeavingSoon(jellyfinItemId: String, days: Int?): Result<Unit>

    /** Mark for removal (Maintainerr manual collection). */
    suspend fun markLeavingSoon(jellyfinItemId: String): Result<Unit>

    /** Request removal in Reclaimerr as the current user. */
    suspend fun requestLeavingSoonRemoval(jellyfinItemId: String, reason: String?): Result<Unit>
}

/**
 * The server-ops role — branding, live sessions, cache epoch, Admin
 * What's New, and usage counters (`jellyplay/branding…`, `jellyplay/sessions…`,
 * `jellyplay/cache…`, `jellyplay/admin/…`, `jellyplay/usage…`).
 * Returns core:model projections; null = old-plugin 404 degradation.
 */
interface JellyPlayOpsRoutes {
    /** Authenticated branding face. */
    suspend fun getBranding(): Result<Branding?>

    /** Anonymous branding face for the login screen ([serverAddress] pre-session). */
    suspend fun getPublicBranding(serverAddress: String?): Result<Branding?>

    /** Saves the branding singleton (admin). */
    suspend fun setBranding(branding: Branding): Result<Branding>

    /** Live sessions for the header widget (IPs redacted server-side for non-admins). */
    suspend fun getLiveSessions(): Result<List<LiveSession>?>

    /** The current cache-invalidation epoch. */
    suspend fun getCacheEpoch(): Result<Long?>

    /** Bumps the epoch + broadcasts the wipe signal (admin). */
    suspend fun invalidateCache(): Result<Long>

    /** Admin What's New jump entries (admin). */
    suspend fun getWhatsNew(): Result<List<AdminWhatsNewEntry>>

    /** Local usage preview (admin). */
    suspend fun getUsagePreview(): Result<UsagePreview?>

    /** Sends the usage payload to the configured endpoint now (admin). */
    suspend fun sendUsage(): Result<Boolean>

    /** Records one opt-in usage event (no-op server-side while disabled). */
    suspend fun recordUsageEvent(name: String): Result<Unit>
}
