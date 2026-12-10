package com.raulshma.jellyplay.core.network.api

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * The Jellyfin-plugin-jellyplay client seam — every `jellyplay/` route the
 * companion server plugin serves (see the plugin repo's docs/CONTRACT.md).
 * Split from the other families so the sync engine (data layer) can depend on
 * THIS interface alone, mirroring the NewsletterApiClient pass-through idiom.
 *
 * Since the roles endpoints landed, THIS type is the FAMILY composite: it extends every
 * role interface in [JellyPlayPluginApiRoles] (one per docs/CONTRACT.md
 * contract area) and adds nothing of its own. ADR-0010 §5 stands — all routes
 * ride the one family impl ([JellyPlayPluginApiClientImpl]) over the raw
 * requester — while consumers and test fakes depend on the single narrow
 * role they use. The composite is what the network module's family singles
 * register (the retired `JellyfinApiClient` composite's registration role).
 *
 * Availability contract: every call 404s when the plugin is absent. The
 * capability probe ([JellyPlayCapabilitiesRoutes.getCapabilities]) is the ONE
 * bootstrap check — callers gate on the resulting feature set, never on
 * per-endpoint 404 handling.
 */
interface JellyPlayPluginApiClient :
    JellyPlayCapabilitiesRoutes,
    JellyPlaySettingsSyncRoutes,
    JellyPlayDeviceRegistryRoutes,
    JellyPlayEventsRoutes,
    JellyPlaySeerrRoutes,
    JellyPlayRatingsRoutes,
    JellyPlayRecommendationsRoutes,
    JellyPlayMarkersRoutes,
    JellyPlayRowsRoutes,
    JellyPlayUserDataRoutes,
    JellyPlayTranscodesRoutes,
    JellyPlayAnalyticsRoutes,
    JellyPlayArrRoutes,
    JellyPlaySpoilerGuardRoutes,
    JellyPlayHiddenContentRoutes,
    JellyPlayVideoBookmarksRoutes,
    JellyPlaySocialRoutes,
    JellyPlayMaintenanceRoutes,
    JellyPlaySeerrAutomationsRoutes,
    JellyPlayMediaTagsRoutes,
    JellyPlayCatchUpRoutes,
    JellyPlayDtddRoutes,
    JellyPlayWikidataRoutes,
    JellyPlayReviewsRoutes,
    JellyPlayLeavingSoonRoutes,
    JellyPlayOpsRoutes

@Serializable
data class JellyPlayRatingEntry(
    val source: String,
    val score: Double? = null,
    val votes: Int? = null,
    val url: String? = null,
)

@Serializable
data class JellyPlayRatingsResult(
    val imdbId: String,
    val ratings: List<JellyPlayRatingEntry> = emptyList(),
)

@Serializable
data class JellyPlayEpisodeRatings(
    val tmdbScore: Double? = null,
    val tmdbVotes: Int? = null,
)

/** The OMDb awards enrichment (`GET jellyplay/omdb/awards`) — fields absent upstream decode null. */
@Serializable
data class JellyPlayOmdbAwards(
    val imdbId: String,
    val awards: String? = null,
    val boxOffice: String? = null,
    val imdbRating: String? = null,
)

@Serializable
data class JellyPlayScoredItem(
    val itemId: String,
    val name: String,
    val score: Double,
)

@Serializable
data class JellyPlayAnimeMarker(
    val type: String,
    val episodeNumber: Int,
    val note: String? = null,
)

@Serializable
data class JellyPlaySeriesMarkers(
    val seriesId: String,
    val aniListId: String? = null,
    val malId: String? = null,
    val markers: List<JellyPlayAnimeMarker> = emptyList(),
)

@Serializable
data class JellyPlayRowItem(
    val title: String,
    val year: String? = null,
    val imdbId: String? = null,
    val tmdbId: String? = null,
    val localItemId: String? = null,
)

@Serializable
data class JellyPlayRowTitle(
    val title: String,
    val source: String = "",
    val limit: Int = 20,
)

@Serializable
data class JellyPlayRowCatalog(
    val rows: List<JellyPlayRowTitle> = emptyList(),
)

@Serializable
data class JellyPlayRowResult(
    val title: String,
    val source: String,
    val items: List<JellyPlayRowItem> = emptyList(),
)

/**
 * One admin-curated hero billboard candidate (the `hero` feature's wire item).
 * Item id only — the client resolves it against its own library so art and
 * metadata are always the local read; `headline`/`subhead` are optional
 * overrides rendered over the item's own metadata when present. [weight] is
 * already consumed server-side (serve order = weight descending, config order
 * breaking ties) and rides the wire verbatim for observability.
 */
@Serializable
data class JellyPlayHeroCandidate(
    val itemId: String,
    val headline: String? = null,
    val subhead: String? = null,
    val weight: Int = 0,
)

@Serializable
data class JellyPlayHeroResult(
    val candidates: List<JellyPlayHeroCandidate> = emptyList(),
)

@Serializable
data class JellyPlayBookmark(
    val id: String,
    val itemId: String,
    val position: Double = 0.0,
    val chapterIndex: Int? = null,
    val label: String = "",
    val notes: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class JellyPlayBookmarkRequest(
    val id: String? = null,
    val position: Double = 0.0,
    val chapterIndex: Int? = null,
    val label: String = "",
    val notes: String = "",
)

@Serializable
data class JellyPlayUserRating(
    val itemId: String,
    val name: String,
    val itemType: String = "",
    val likes: Boolean? = null,
    val rating: Int? = null,
    val lastPlayedDate: String? = null,
    val playCount: Int = 0,
)

@Serializable
data class JellyPlayActiveTranscode(
    val sessionId: String,
    val userName: String? = null,
    val deviceName: String? = null,
    val itemName: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val playMethod: String? = null,
    val videoBitrate: Int? = null,
    /** Named flag bits the server decomposed its `[Flags]` reason word into. */
    val transcodeReasons: List<String>? = null,
    val positionTicks: Long = 0,
    val isPaused: Boolean = false,
)

@Serializable
data class JellyPlayCapabilities(
    val contractVersion: Int,
    val pluginVersion: String,
    val features: List<String> = emptyList(),
    val serverNow: Long = 0,
    val deviceProfiles: List<String> = emptyList(),
    /**
     * The plugin registered its scorer into the HOST's similar-items pipeline
     * (a Jellyfin-12+ reflection-guarded registration; no-op on 10.11 — the
     * plugin knows, the client cannot). Additive, default false: only when
     * true does the stock `/Items/{id}/Similar` return the same scored list
     * the plugin row renders — the detail screen's stock-row suppression
     * reads this, never assumes it.
     */
    val serverSimilarPipeline: Boolean = false,
)

@Serializable
data class JellyPlaySettingsEntry(
    val ns: String,
    val key: String,
    val schemaVersion: Int = 1,
    val updatedAt: Long,
    val deviceId: String = "",
    val profile: String = "",
    val value: JsonElement,
)

@Serializable
data class JellyPlaySettingsSnapshot(
    val head: Long = 0,
    val profile: String = "",
    val settings: List<JellyPlaySettingsEntry> = emptyList(),
    /**
     * The keys deleted since the delta cursor (the change-log's tombstones),
     * additive on `GET settings/changed` pages. Absent/empty = an older plugin
     * (no tombstone machinery on the wire) or nothing deleted — the read
     * behaves exactly as before either way.
     */
    val deleted: List<JellyPlaySettingDelete> = emptyList(),
    /**
     * The pagination continuation for `GET settings` / `GET settings/changed`
     * pages (null = last page). Absent = an older plugin — the unpaged read.
     */
    val nextCursor: Long? = null,
    /**
     * The admin-defaults tri-state per synced key, addressed by the composite
     * `"ns/key"` form (`"prefs/pluginFeature.events.enabled"`) →
     * `"unset" | "suggested" | "forced"`. Absent = an older plugin (no
     * admin-default machinery on the wire) — `null` reads as "no mode is in
     * force anywhere". A `"forced"` key is overwritten server-side every
     * cycle: its UI switch renders disabled.
     */
    val modes: Map<String, String>? = null,
)

/** One tombstoned key inside a delta snapshot's [JellyPlaySettingsSnapshot.deleted] list. */
@Serializable
data class JellyPlaySettingDelete(val ns: String, val key: String)

@Serializable
data class JellyPlaySettingWrite(
    val ns: String,
    val key: String,
    val schemaVersion: Int = 1,
    val updatedAt: Long,
    val value: JsonElement,
    /**
     * Tombstone marker for the plugin's delete op. `true` removes the stored
     * value server-side and appends a change-log 'del' row so the delete roams
     * to peers via the delta's `deleted[]`. This flag is the only tombstone
     * form on the wire — a JSON-null [value] without it is stored verbatim.
     */
    val deleted: Boolean = false,
)

@Serializable
data class JellyPlayAppliedSetting(
    val ns: String,
    val key: String,
    val updatedAt: Long,
    val seq: Long,
    /** True when the applied write was a tombstone (the server's delete op). */
    val deleted: Boolean = false,
)

/**
 * One rejected write. `reason` is the plugin's vocabulary — `stale-write`
 * (LWW loss, retryable), `key-too-large`/`quota-exceeded`/`key-limit-reached`,
 * and the non-retryable `clock-skew` (the write's `updatedAt` runs ahead of
 * the server clock) and `device-revoked` (the `deviceId` was revoked) — the
 * last two must surface in sync state, never silently retry.
 */
@Serializable
data class JellyPlayRejectedSetting(val ns: String, val key: String, val reason: String)

@Serializable
data class JellyPlaySettingsBatchResult(
    val head: Long = 0,
    val applied: List<JellyPlayAppliedSetting> = emptyList(),
    val rejected: List<JellyPlayRejectedSetting> = emptyList(),
)

// ---------------------------------------------------------------------------
// sync status / history / admin overview (the `jellyplay/sync/*` routes) — the
// usage-and-ledger face of the settings-sync engine. Every shape carries
// defaults so a payload trimmed by an older plugin still decodes.
// ---------------------------------------------------------------------------

/** Server-side sync usage: totals, quotas, per-namespace and per-device split. */
@Serializable
data class JellyPlaySyncStatus(
    val head: Long = 0,
    val keys: Int = 0,
    val bytes: Long = 0,
    val quotaBytes: Long = 0,
    val quotaKeys: Int = 0,
    val historyRetentionDays: Int = 0,
    val namespaces: List<JellyPlaySyncNamespaceUsage> = emptyList(),
    val perDevice: List<JellyPlaySyncDeviceStat> = emptyList(),
)

/** One namespace's contribution to the synced store. */
@Serializable
data class JellyPlaySyncNamespaceUsage(
    val ns: String,
    val keys: Int = 0,
    val bytes: Long = 0,
)

/** One device's last sync outcome as the server recorded it. */
@Serializable
data class JellyPlaySyncDeviceStat(
    val deviceId: String,
    val lastSyncAt: Long = 0,
    val lastOp: String = "",
)

/** The sync history ledger (newest first). */
@Serializable
data class JellyPlaySyncHistory(
    val entries: List<JellyPlaySyncHistoryEntry> = emptyList(),
)

/** One applied sync operation a device performed against the server. */
@Serializable
data class JellyPlaySyncHistoryEntry(
    val seq: Long,
    val ts: Long = 0,
    val deviceId: String = "",
    /** `push` | `pull` | `reset` | `wipe` — loosely matched by the UI, unknown → plain label. */
    val op: String = "",
    val keysApplied: Int = 0,
    val keysRejected: Int = 0,
    val rejects: List<JellyPlaySyncReject>? = null,
)

/** One per-key rejection inside a history entry. */
@Serializable
data class JellyPlaySyncReject(
    val ns: String,
    val key: String,
    val reason: String = "",
)

/** The changed keys behind one sync-history entry (the per-key diff detail). */
@Serializable
data class JellyPlaySyncHistoryKeys(
    val seq: Long,
    /** `push` | `pull` | `reset` | `wipe`; rows without a usable range (pre-v7 resets, no-ops) carry an empty [keys]. */
    val op: String = "",
    val keys: List<JellyPlaySyncHistoryKey> = emptyList(),
)

/** One changed key inside a sync-history entry's diff. */
@Serializable
data class JellyPlaySyncHistoryKey(
    val ns: String,
    val key: String,
    val updatedAt: Long = 0,
)

/** The admin's cross-user sync usage overview (`admin/sync/overview`). */
@Serializable
data class JellyPlaySyncAdminOverview(
    val users: List<JellyPlaySyncAdminUser> = emptyList(),
)

/** One user's synced-store usage as the admin overview reports it. */
@Serializable
data class JellyPlaySyncAdminUser(
    val userId: String,
    val userName: String = "",
    val keys: Int = 0,
    val bytes: Long = 0,
    val lastSyncAt: Long = 0,
    val deviceCount: Int = 0,
)

// ---------------------------------------------------------------------------
// restore points (the `jellyplay/settings/snapshots` routes) — the rolling
// per-user server-side snapshots of the WHOLE synced store. Defaults keep a
// payload trimmed by an older plugin decoding.
// ---------------------------------------------------------------------------

/**
 * One restore point: a server-held settings snapshot (newest-first list order).
 * The id is a NUMERIC wire value (the plugin's `long Id` serializes as an
 * unquoted JSON number) — a String here would fail the strict decode.
 */
@Serializable
data class JellyPlaySnapshot(
    val id: Long,
    val createdAt: Long = 0,
    /** `manual` | `admin-push` | `profile-copy` — loosely matched by the UI. */
    val origin: String = "",
    val keys: Int = 0,
    val bytes: Long = 0,
)

/** The create-snapshot response — the new restore point's handle (numeric, see [JellyPlaySnapshot.id]). */
@Serializable
data class JellyPlaySnapshotCreated(val id: Long)

/**
 * One restore point's full row content (`GET jellyplay/settings/snapshots/{id}`
 * — the restore-preview read): the stored rows grouped per device profile
 * exactly like the export bundle's `profiles` half, so the client parses it
 * with the same mindset. No modes map — a snapshot stores rows only.
 */
@Serializable
data class JellyPlaySnapshotContent(
    val id: Long,
    val createdAt: Long = 0,
    /** `manual` | `admin-push` | `profile-copy` — loosely matched by the UI. */
    val origin: String = "",
    val profiles: List<JellyPlaySnapshotProfile> = emptyList(),
)

/** One device profile's slice of a snapshot's stored rows. */
@Serializable
data class JellyPlaySnapshotProfile(
    /** Device profile: `""` base, `desktop`, `phone`, `tv`. */
    val profile: String = "",
    val settings: List<JellyPlaySettingsEntry> = emptyList(),
)

// ---------------------------------------------------------------------------
// admin analytics (the `jellyplay/admin/analytics/*` routes) — the play-history
// aggregates the plugin computes server-side. Every shape carries defaults so
// a payload trimmed by an older plugin still decodes.
// ---------------------------------------------------------------------------

/** The admin analytics overview: totals plus per-day/per-user/top-item splits. */
@Serializable
data class JellyPlayAnalyticsOverview(
    val days: Int = 30,
    val totals: JellyPlayAnalyticsTotals = JellyPlayAnalyticsTotals(),
    val perDay: List<JellyPlayAnalyticsDay> = emptyList(),
    val perUser: List<JellyPlayAnalyticsUser> = emptyList(),
    val topItems: List<JellyPlayAnalyticsTopItem> = emptyList(),
)

/** The window's roll-up numbers (playSeconds/transcodeSeconds are wall-clock sums). */
@Serializable
data class JellyPlayAnalyticsTotals(
    val plays: Long = 0,
    val playSeconds: Long = 0,
    val transcodeSeconds: Long = 0,
    val uniqueUsers: Int = 0,
    val uniqueItems: Int = 0,
)

/** One calendar day's play/watch/transcode counts (`day` is `yyyy-MM-dd`). */
@Serializable
data class JellyPlayAnalyticsDay(
    val day: String,
    val plays: Long = 0,
    val playSeconds: Long = 0,
    val transcodeSeconds: Long = 0,
)

/** One user's contribution to the window (the sessions filter's vocabulary). */
@Serializable
data class JellyPlayAnalyticsUser(
    val userId: String,
    val userName: String = "",
    val plays: Long = 0,
    val playSeconds: Long = 0,
    val transcodeSeconds: Long = 0,
)

/** One most-played item of the window (server-ranked, top 10). */
@Serializable
data class JellyPlayAnalyticsTopItem(
    val itemId: String,
    val itemName: String = "",
    val itemType: String = "",
    val plays: Long = 0,
    val playSeconds: Long = 0,
)

/** The admin's recent play-sessions page. */
@Serializable
data class JellyPlayAnalyticsSessions(
    val sessions: List<JellyPlayAnalyticsSession> = emptyList(),
)

/**
 * One recorded play session. [playMethod] is the plugin's free string
 * (`"DirectPlay"` | `"Transcode"` in practice — loosely matched by the UI,
 * the transcodes monitor's idiom); [since]/[endedAt] are the server's epoch
 * stamps ([endedAt] doubling as the pagination cursor).
 */
@Serializable
data class JellyPlayAnalyticsSession(
    val userId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val itemType: String = "",
    val seriesName: String? = null,
    val playMethod: String = "",
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val bitrate: Long? = null,
    val transcodeReasons: List<String>? = null,
    val positionTicks: Long = 0,
    val durationTicks: Long? = null,
    val startedAt: Long = 0,
    val endedAt: Long = 0,
    val clientName: String? = null,
    val deviceName: String? = null,
)

// ---------------------------------------------------------------------------
// my analytics (the `jellyplay/analytics/me` routes) — the signed-in user's own
// face of the play-history aggregates (the admin overview's per-user slice).
// Every shape carries defaults so a payload trimmed by an older plugin still
// decodes; the per-day / top-item rows reuse the admin endpoints' DTOs verbatim.
// ---------------------------------------------------------------------------

/** The user's own analytics overview: window totals, per-day split, top items. */
@Serializable
data class JellyPlayMyAnalytics(
    val days: Int = 30,
    val totals: JellyPlayMyAnalyticsTotals = JellyPlayMyAnalyticsTotals(),
    val perDay: List<JellyPlayAnalyticsDay> = emptyList(),
    val topItems: List<JellyPlayAnalyticsTopItem> = emptyList(),
)

/** The user's window roll-up (the admin totals minus the cross-user counts). */
@Serializable
data class JellyPlayMyAnalyticsTotals(
    val plays: Long = 0,
    val playSeconds: Long = 0,
    val transcodeSeconds: Long = 0,
    val uniqueItems: Int = 0,
)

/**
 * One row of the device registry (`GET jellyplay/devices`). The registry-v7
 * fields ([model], [caps], [revoked], [push]) are additive with defaults, so
 * a payload from a pre-registry plugin still decodes; [push] (holding
 * the secret endpoint URL) is only ever present on the caller's OWN rows.
 */
@Serializable
data class JellyPlayDevice(
    val deviceId: String,
    val userId: String = "",
    val name: String = "",
    val platform: String = "",
    val appVersion: String = "",
    val lastSeen: Long = 0,
    /** Self-reported hardware model (registry v7, informational). */
    val model: String? = null,
    /** Self-reported capability strings (registry v7) — what gates silent push. */
    val caps: List<String> = emptyList(),
    /** True once the device was revoked server-side (its writes reject, its rows were wiped). */
    val revoked: Boolean = false,
    /** The device's push registration, present only on the caller's own rows. */
    val push: JellyPlayPushRegistration? = null,
)

/**
 * The `push` half of a device registration (the plugin's push support): the
 * kind mirrors the plugin contract's `"generic" | "ntfy" | "fcm"` (the app
 * only ever sends `"generic"`; the others are server/admin surfaces) and
 * [endpoint] is the UnifiedPush endpoint URL the distributor handed out.
 * Re-POSTing the same deviceId with a new endpoint rotates the registration
 * server-side.
 */
@Serializable
data class JellyPlayPushRegistration(
    val kind: String,
    val endpoint: String,
)

/**
 * The one device capability this client self-reports (registry v7): opts the
 * device into the `sync-nudge` SILENT push (a data-only frame the app turns
 * into a [profile-sync][com.raulshma.jellyplay.core.data.repository.ProfileSyncRepository]
 * cycle, never a tray notification). Old clients that render unknown kinds as
 * visible notifications simply never send the cap, and the server never
 * nudges them. Every registerDevice call asserts it — the wire REPLACES caps.
 */
const val CAP_SILENT_PUSH = "silent-push"

/**
 * The wire tri-state of a registration's push half — attach, explicit
 * detach (`"push": null`), or leave the field out (keep whatever push state
 * the server holds). A nullable [JellyPlayPushRegistration] cannot express
 * all three: Kotlin `null` would have to mean both "detach" and "omit".
 */
sealed interface JellyPlayDevicePush {
    /** Attach/rotate the push endpoint (`"push": {kind, endpoint}`). */
    data class Attach(val registration: JellyPlayPushRegistration) : JellyPlayDevicePush

    /** Explicit push-off: `"push": null` clears the server-held endpoint. */
    data object Detach : JellyPlayDevicePush

    /** Omit the field — the legacy wire shape; the server's push state stands. */
    data object Keep : JellyPlayDevicePush
}

@Serializable
data class JellyPlayMessage(
    val id: String,
    val title: String,
    val body: String = "",
    val color: String = "",
    val linkUrl: String = "",
    val linkLabel: String = "",
    val startsAt: Long? = null,
    val endsAt: Long? = null,
    val orderIndex: Int = 0,
    val createdAt: Long = 0,
    val read: Boolean = false,
)

@Serializable
data class JellyPlaySeerrStatus(
    val configured: Boolean = false,
    val serverUrl: String? = null,
    val linked: Boolean = false,
    val createdAt: Long? = null,
)

/** One key-free *arr-bridge server row (`GET jellyplay/arr/servers`) — the stored key never crosses. */
@Serializable
data class JellyPlayArrServerEntry(
    val id: Long,
    val kind: String,
    val name: String,
    val baseUrl: String,
    val enabled: Boolean = true,
    val hasApiKey: Boolean = false,
)

@Serializable
data class JellyPlayArrServersResult(
    val servers: List<JellyPlayArrServerEntry> = emptyList(),
)

/** One per-instance path mapping row (`GET jellyplay/arr/pathMappings`). */
@Serializable
data class JellyPlayArrPathMappingEntry(
    val id: Long,
    val serverId: Long,
    val jellyfinPath: String,
    val arrPath: String,
)

@Serializable
data class JellyPlayArrPathMappingsResult(
    val mappings: List<JellyPlayArrPathMappingEntry> = emptyList(),
)

/** The admin reachability probe outcome (`GET jellyplay/arr/servers/{id}/status`). */
@Serializable
data class JellyPlayArrProbe(
    val id: Long,
    val reachable: Boolean,
    val statusCode: Int? = null,
)

/**
 * One tolerant Shoko v3 Episode row — every field optional so an
 * upstream shape drift degrades to coordinate-only calendar rows instead
 * of a decode failure. Title spellings ride both `title` and `name`
 * (and `seriesTitle` when the payload embeds it); the impl folds them.
 */
@Serializable
data class JellyPlayShokoEpisodeEntry(
    val id: Int? = null,
    val seriesID: Int? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val episodeType: String? = null,
    val airDate: String? = null,
    val title: String? = null,
    val name: String? = null,
    val seriesTitle: String? = null,
)

/** One Spoiler Guard protection row (`GET jellyplay/spoiler/guard`). */
@Serializable
data class JellyPlaySpoilerGuardEntry(
    val itemId: String,
    val kind: String,
    val tmdbId: String? = null,
    val tvdbId: String? = null,
    val enabled: Boolean = true,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class JellyPlaySpoilerGuardResult(
    val guard: List<JellyPlaySpoilerGuardEntry> = emptyList(),
)

@Serializable
data class JellyPlaySpoilerEntryResult(
    val entry: JellyPlaySpoilerGuardEntry? = null,
)

/** One pending Seerr pre-arm row (`GET jellyplay/spoiler/pending`). */
@Serializable
data class JellyPlaySpoilerPendingEntry(
    val providerKey: String,
    val mediaType: String,
    val title: String? = null,
    val createdAt: Long = 0,
)

@Serializable
data class JellyPlaySpoilerPendingResult(
    val pending: List<JellyPlaySpoilerPendingEntry> = emptyList(),
)

/** One category override row (`GET jellyplay/spoiler/overrides`). */
@Serializable
data class JellyPlaySpoilerOverrideEntry(
    val category: String,
    val reveal: Boolean,
    val updatedAt: Long = 0,
)

@Serializable
data class JellyPlaySpoilerOverridesResult(
    val overrides: List<JellyPlaySpoilerOverrideEntry> = emptyList(),
    val advancedMode: Boolean = false,
)

/** One hidden-content row (`GET jellyplay/hidden`). */
@Serializable
data class JellyPlayHiddenEntry(
    val itemId: String,
    val targetType: String,
    val scope: String,
    val seriesId: String? = null,
    val createdAt: Long = 0,
)

@Serializable
data class JellyPlayHiddenResult(
    val hidden: List<JellyPlayHiddenEntry> = emptyList(),
)

@Serializable
data class JellyPlayHiddenEntryResult(
    val entry: JellyPlayHiddenEntry? = null,
)

@Serializable
data class JellyPlayHiddenClearedResult(
    val cleared: Int = 0,
)

/** One video bookmark row (`GET jellyplay/video-bookmarks`). */
@Serializable
data class JellyPlayVideoBookmarkEntry(
    val id: String,
    val itemId: String,
    val timestampTicks: Long,
    val label: String = "",
    val tmdbId: String? = null,
    val tvdbId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val matchKind: String = "exact",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
)

@Serializable
data class JellyPlayVideoBookmarksResult(
    val bookmarks: List<JellyPlayVideoBookmarkEntry> = emptyList(),
)

@Serializable
data class JellyPlayVideoBookmarkEntryResult(
    val entry: JellyPlayVideoBookmarkEntry? = null,
)

/** One household review row (`GET jellyplay/reviews`). */
@Serializable
data class JellyPlayUserReviewEntry(
    val id: String,
    val userId: String,
    val userName: String = "",
    val itemId: String,
    val rating: Double? = null,
    val body: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
    val mine: Boolean = false,
)

@Serializable
data class JellyPlayReviewsResult(
    val reviews: List<JellyPlayUserReviewEntry> = emptyList(),
    val householdAverage: Double? = null,
)

@Serializable
data class JellyPlayUserReviewEntryResult(
    val entry: JellyPlayUserReviewEntry? = null,
)

/** One activity-feed sighting (`GET jellyplay/activity`). */
@Serializable
data class JellyPlayActivityEntry(
    val id: Long,
    val userId: String,
    val userName: String = "",
    val itemId: String,
    val itemName: String = "",
    val kind: String,
    val detail: String? = null,
    val ts: Long = 0,
)

@Serializable
data class JellyPlayActivityResult(
    val activity: List<JellyPlayActivityEntry> = emptyList(),
)

/** The evaluated maintenance state (`GET jellyplay/maintenance[/public]`). */
@Serializable
data class JellyPlayMaintenanceEntry(
    val active: Boolean = false,
    val mode: String = "manual",
    val message: String = "",
    val endsAt: Long? = null,
    val dailyStartMinute: Int? = null,
    val dailyEndMinute: Int? = null,
    val lockMode: String? = null,
    val lockedCount: Int = 0,
)

@Serializable
data class JellyPlayMaintenanceResult(
    val state: JellyPlayMaintenanceEntry? = null,
)

/** One *arr queue progress row (`GET jellyplay/arr/progress`). */
@Serializable
data class JellyPlayArrProgressEntry(
    val key: String,
    val fraction: Float = 0f,
    val state: String = "",
    val kind: String = "",
)

@Serializable
data class JellyPlayArrProgressResult(
    val progress: List<JellyPlayArrProgressEntry> = emptyList(),
)

/** One Seerr permission-audit row (`GET jellyplay/seerrautomation/audit`). */
@Serializable
data class JellyPlaySeerrAuditEntry(
    val jellyfinUserId: String,
    val jellyfinUsername: String = "",
    val jellyfinIsAdmin: Boolean = false,
    val hasSeerrAccount: Boolean = false,
    val seerrUsername: String? = null,
    val seerrPermissions: Int? = null,
    val mismatch: Boolean = false,
)

@Serializable
data class JellyPlaySeerrAuditResult(
    val audit: List<JellyPlaySeerrAuditEntry> = emptyList(),
)

@Serializable
data class JellyPlaySeerrImportResult(
    val created: Int = 0,
)

@Serializable
data class JellyPlaySeerrWatchlistSyncResult(
    val added: Int = 0,
    val removed: Int = 0,
)

/** One named-rating fact (`tag-cache` entries). */
@Serializable
data class JellyPlayTagNamedRating(
    val source: String,
    val value: Double = 0.0,
    val scaleMax: Int = 10,
    val votes: Int? = null,
)

/** One logo fact (`tag-cache` entries). */
@Serializable
data class JellyPlayTagLogo(
    val label: String = "",
    val kind: String = "",
)

/** Quality-group stream facts (`tag-cache` entries). */
@Serializable
data class JellyPlayTagStreamFacts(
    val resolution: String? = null,
    val interlaced: Boolean = false,
    val source: String? = null,
    val edition: String? = null,
    val versions: Int = 1,
    val videoCodecs: List<String> = emptyList(),
    val hdrFormats: List<String> = emptyList(),
    val audioCodecs: List<String> = emptyList(),
    val runtimeTicks: Long? = null,
    val aspectRatio: String? = null,
    val frameRate: Double? = null,
    val bitrateBps: Long? = null,
    val is3D: Boolean = false,
    val mixedQuality: Boolean = false,
)

/** People-tag facts (`tag-cache` person entries). */
@Serializable
data class JellyPlayTagPeople(
    val age: Int? = null,
    val deathDate: Long? = null,
    val birthPlace: String? = null,
    val ageAtRelease: Int? = null,
)

/** Leaving-soon fact (`tag-cache` entries). */
@Serializable
data class JellyPlayTagLeaving(
    val leavesAt: Long = 0,
    val providerKey: String = "",
)

/** One precomputed tag entry (`GET jellyplay/tag-cache…`). */
@Serializable
data class JellyPlayTagCacheEntry(
    val itemId: String,
    val type: String = "",
    val tmdbId: String? = null,
    val seriesTmdbId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val seriesId: String? = null,
    val libraryId: String? = null,
    val genres: List<String> = emptyList(),
    val communityRating: Double? = null,
    val criticRating: Double? = null,
    val officialRating: String? = null,
    val namedRatings: List<JellyPlayTagNamedRating> = emptyList(),
    val awards: List<String> = emptyList(),
    val logos: List<JellyPlayTagLogo> = emptyList(),
    val audioLanguages: List<String> = emptyList(),
    val partialAudioLanguages: List<String> = emptyList(),
    val subtitleLanguages: List<String> = emptyList(),
    val sdhSubtitleLanguages: List<String> = emptyList(),
    val stream: JellyPlayTagStreamFacts? = null,
    val status: String? = null,
    val dateCreated: Long? = null,
    val premiereDate: Long? = null,
    val latestEpisodeAdded: Long? = null,
    val latestEpisodeAired: Long? = null,
    val nextEpisodePremiere: Long? = null,
    val seasonPremiereSeason: Int? = null,
    val seasonPremiereAired: Long? = null,
    val episodeIsLast: Boolean? = null,
    val customTags: List<String> = emptyList(),
    val people: JellyPlayTagPeople? = null,
    val leaving: JellyPlayTagLeaving? = null,
    val lookJson: String? = null,
    val revision: Long = 0,
)

@Serializable
data class JellyPlayTagCacheItemResult(
    val entry: JellyPlayTagCacheEntry? = null,
)

@Serializable
data class JellyPlayTagCacheDeltaResult(
    val entries: List<JellyPlayTagCacheEntry> = emptyList(),
    val filterRevision: String = "",
    val stripDigest: String = "",
    val knownStripMatches: Boolean = false,
    val full: Boolean = false,
    val headRevision: Long = 0,
    val facets: Map<String, Map<String, Int>>? = null,
)

/** One admin look override (`jellyplay/tag-cache/look-overrides`). */
@Serializable
data class JellyPlayTagLookOverrideEntry(
    val itemId: String,
    val scope: String = "item",
    val lookJson: String = "",
    val updatedAt: Long = 0,
    val updatedBy: String = "",
)

@Serializable
data class JellyPlayTagLookOverridesResult(
    val overrides: List<JellyPlayTagLookOverrideEntry> = emptyList(),
)

@Serializable
data class JellyPlayTagLookOverrideResult(
    val entry: JellyPlayTagLookOverrideEntry? = null,
)

@Serializable
data class JellyPlayTagCacheRebuildResult(
    val built: Int = 0,
)

/** One Catch Up deck-action sighting (`GET jellyplay/catchup/feed`). */
@Serializable
data class JellyPlayCatchUpEntry(
    val id: Long,
    val userId: String,
    val userName: String = "",
    val itemId: String,
    val itemName: String = "",
    val action: String = "",
    val ts: Long = 0,
)

@Serializable
data class JellyPlayCatchUpFeedResult(
    val entries: List<JellyPlayCatchUpEntry> = emptyList(),
)

@Serializable
data class JellyPlayCatchUpDismissedResult(
    val itemIds: List<String> = emptyList(),
)

@Serializable
data class JellyPlayCatchUpUserSummary(
    val userId: String,
    val userName: String = "",
    val watched: Int = 0,
    val dismissed: Int = 0,
    val watchlisted: Int = 0,
)

@Serializable
data class JellyPlayCatchUpTopTitle(
    val itemId: String,
    val title: String = "",
    val count: Int = 0,
)

@Serializable
data class JellyPlayCatchUpSummaryEntry(
    val users: List<JellyPlayCatchUpUserSummary> = emptyList(),
    val topWatched: List<JellyPlayCatchUpTopTitle> = emptyList(),
    val topDismissed: List<JellyPlayCatchUpTopTitle> = emptyList(),
    val topWatchlisted: List<JellyPlayCatchUpTopTitle> = emptyList(),
)

@Serializable
data class JellyPlayCatchUpSummaryResult(
    val summary: JellyPlayCatchUpSummaryEntry? = null,
)

/** One DoesTheDogDie topic verdict (`GET jellyplay/dtdd/warnings`). */
@Serializable
data class JellyPlayDtddTopic(
    val id: Int,
    val name: String = "",
    val yes: Int = 0,
    val no: Int = 0,
)

@Serializable
data class JellyPlayDtddWarningsEntry(
    val mediaType: String = "movie",
    val tmdbId: String = "",
    val found: Boolean = false,
    val confirmed: Boolean = false,
    val name: String? = null,
    val topics: List<JellyPlayDtddTopic> = emptyList(),
)

@Serializable
data class JellyPlayDtddWarningsResult(
    val warnings: JellyPlayDtddWarningsEntry? = null,
)

@Serializable
data class JellyPlayDtddCatalogTopicEntry(
    val id: Int,
    val name: String = "",
    val category: String = "",
    val group: String = "",
)

@Serializable
data class JellyPlayDtddCatalogResult(
    val topics: List<JellyPlayDtddCatalogTopicEntry> = emptyList(),
)

/** One Wikidata award claim (`GET jellyplay/wikidata/awards|person-awards`). */
@Serializable
data class JellyPlayWikidataAwardEntry(
    val award: String,
    val result: String = "",
    val year: Int? = null,
    val recipients: List<String> = emptyList(),
    val works: List<String> = emptyList(),
)

@Serializable
data class JellyPlayWikidataAwardsEntry(
    val cacheKey: String = "",
    val found: Boolean = false,
    val awards: List<JellyPlayWikidataAwardEntry> = emptyList(),
)

@Serializable
data class JellyPlayWikidataAwardsResult(
    val awards: JellyPlayWikidataAwardsEntry? = null,
)

@Serializable
data class JellyPlayAwardRibbonsEntry(
    val certifiedFresh: Boolean = false,
    val letterboxdRank: Int? = null,
)

@Serializable
data class JellyPlayAwardRibbonsResult(
    val ribbons: JellyPlayAwardRibbonsEntry? = null,
)

/** One AniList review (`GET jellyplay/anilist/reviews`). */
@Serializable
data class JellyPlayAniListReviewEntry(
    val author: String? = null,
    val authorUrl: String? = null,
    val summary: String? = null,
    val body: String = "",
    val score: Int? = null,
    val rating: Int = 0,
    val ratingAmount: Int = 0,
    val createdAt: String? = null,
    val url: String? = null,
)

@Serializable
data class JellyPlayAniListReviewsEntry(
    val siteUrl: String? = null,
    val reviews: List<JellyPlayAniListReviewEntry> = emptyList(),
)

@Serializable
data class JellyPlayAniListReviewsResult(
    val reviews: JellyPlayAniListReviewsEntry? = null,
)

@Serializable
data class JellyPlayTranslationResultEntry(
    val translated: String = "",
    val target: String = "",
)

@Serializable
data class JellyPlayTranslationResult(
    val result: JellyPlayTranslationResultEntry? = null,
)

@Serializable
data class JellyPlayTranslationLanguagesResult(
    val languages: List<String> = emptyList(),
)

/** One dated removal (`GET jellyplay/leaving-soon`). */
@Serializable
data class JellyPlayLeavingSoonEntry(
    val itemKey: String,
    val jellyfinItemId: String? = null,
    val title: String = "",
    val leavesAt: Long = 0,
    val providerKey: String = "",
    val sizeBytes: Long = 0,
)

@Serializable
data class JellyPlayLeavingSoonResult(
    val entries: List<JellyPlayLeavingSoonEntry> = emptyList(),
    val totalReclaimableBytes: Long = 0,
)

@Serializable
data class JellyPlayLeavingSoonRefreshResult(
    val count: Int = 0,
)

/** Server branding face (`jellyplay/branding`). */
@Serializable
data class JellyPlayBrandingEntry(
    val enabled: Boolean = false,
    val logoUrl: String? = null,
    val splashUrl: String? = null,
    val bannerUrl: String? = null,
    val serverName: String? = null,
)

@Serializable
data class JellyPlayBrandingResult(
    val branding: JellyPlayBrandingEntry? = null,
)

/** One live session (`GET jellyplay/sessions/active`). */
@Serializable
data class JellyPlayActiveSessionEntry(
    val userId: String? = null,
    val userName: String? = null,
    val deviceName: String? = null,
    val clientName: String? = null,
    val itemId: String? = null,
    val itemName: String? = null,
    val mediaType: String? = null,
    val playMethod: String? = null,
    val transcodeReasons: List<String> = emptyList(),
    val progressPercent: Int? = null,
    val isPaused: Boolean = false,
    val remoteEndPoint: String? = null,
)

@Serializable
data class JellyPlayActiveSessionsResult(
    val sessions: List<JellyPlayActiveSessionEntry> = emptyList(),
)

@Serializable
data class JellyPlayCacheEpochResult(
    val epoch: Long = 0,
)

@Serializable
data class JellyPlayWhatsNewEntry(
    val id: String,
    val title: String = "",
    val settingKey: String? = null,
    val routeKind: String = "",
    val version: String = "",
)

@Serializable
data class JellyPlayWhatsNewResult(
    val entries: List<JellyPlayWhatsNewEntry> = emptyList(),
)

@Serializable
data class JellyPlayUsageCounterEntry(
    val eventName: String,
    val day: String = "",
    val count: Long = 0,
)

@Serializable
data class JellyPlayUsagePreviewEntry(
    val events: List<JellyPlayUsageCounterEntry> = emptyList(),
    val generatedAt: Long = 0,
    val payloadJson: String = "",
)

@Serializable
data class JellyPlayUsagePreviewResult(
    val preview: JellyPlayUsagePreviewEntry? = null,
)

@Serializable
data class JellyPlayUsageSendResult(
    val sent: Boolean = false,
)

/** One decoded server-sent event. [data] stays raw JSON — consumers decode per [event]. */
data class JellyPlaySseEvent(
    val id: Long,
    val event: String,
    val data: String,
)
