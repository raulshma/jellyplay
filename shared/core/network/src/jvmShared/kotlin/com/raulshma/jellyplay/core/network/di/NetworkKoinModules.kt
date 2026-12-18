package com.raulshma.jellyplay.core.network.di

import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.datastore.SeerrSecureCredentialsStore
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import com.raulshma.jellyplay.core.model.CACHE_SIZE_DISABLED
import com.raulshma.jellyplay.core.model.seerr.SeerrAuthMethod
import com.raulshma.jellyplay.core.model.seerr.SeerrCredentials
import com.raulshma.jellyplay.core.model.seerr.SeerrDiscoverParams
import com.raulshma.jellyplay.core.model.seerr.SeerrSearchItem
import com.raulshma.jellyplay.core.network.LrcLibApi
import com.raulshma.jellyplay.core.network.LyricsApi
import com.raulshma.jellyplay.core.network.ServerDiscoveryService
import com.raulshma.jellyplay.core.network.api.AdminApiClient
import com.raulshma.jellyplay.core.network.api.AdminApiClientImpl
import com.raulshma.jellyplay.core.network.api.AuthApiClient
import com.raulshma.jellyplay.core.network.api.AuthApiClientImpl
import com.raulshma.jellyplay.core.network.api.CollectionApiClient
import com.raulshma.jellyplay.core.network.api.CollectionApiClientImpl
import com.raulshma.jellyplay.core.network.api.DeviceProfileProvider
import com.raulshma.jellyplay.core.network.api.HomeLayoutApiClient
import com.raulshma.jellyplay.core.network.api.HomeLayoutApiClientImpl
import com.raulshma.jellyplay.core.network.api.ImageUrlApiClient
import com.raulshma.jellyplay.core.network.api.ImageUrlApiClientImpl
import com.raulshma.jellyplay.core.network.api.JellyfinApiEngine
import com.raulshma.jellyplay.core.network.api.LazyProvider
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.network.api.PlaylistApiClient
import com.raulshma.jellyplay.core.network.api.PlaylistApiClientImpl
import com.raulshma.jellyplay.core.network.api.PlaylistEntriesApiClient
import com.raulshma.jellyplay.core.network.api.LibraryApiClientImpl
import com.raulshma.jellyplay.core.network.api.UserDataApiClient
import com.raulshma.jellyplay.core.network.api.UserDataApiClientImpl
import com.raulshma.jellyplay.core.network.api.currentCacheIdentity
import com.raulshma.jellyplay.core.network.cache.StructureWriteFeed
import com.raulshma.jellyplay.core.network.api.LiveTvApiClient
import com.raulshma.jellyplay.core.network.api.LiveTvApiClientImpl
import com.raulshma.jellyplay.core.network.api.MediaInfoApiClient
import com.raulshma.jellyplay.core.network.api.JellyPlayPluginApiClient
import com.raulshma.jellyplay.core.network.api.JellyPlayAnalyticsRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayArrRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayHiddenContentRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayMaintenanceRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrAutomationsRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayMediaTagsRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayCatchUpRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayDtddRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayWikidataRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayReviewsRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayLeavingSoonRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayOpsRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySocialRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayVideoBookmarksRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySpoilerGuardRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayCapabilitiesRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayDeviceRegistryRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayEventsRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayMarkersRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayRecommendationsRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayRatingsRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayRowsRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySeerrRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlaySettingsSyncRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayTranscodesRoutes
import com.raulshma.jellyplay.core.network.api.JellyPlayUserDataRoutes
import com.raulshma.jellyplay.core.network.seerr.SeerrBridge
import com.raulshma.jellyplay.core.network.api.JellyPlayPluginApiClientImpl
import com.raulshma.jellyplay.core.network.api.MediaInfoApiClientImpl
import com.raulshma.jellyplay.core.network.api.MetadataApiClient
import com.raulshma.jellyplay.core.network.api.MetadataApiClientImpl
import com.raulshma.jellyplay.core.network.api.PlaybackApiClient
import com.raulshma.jellyplay.core.network.api.PlaybackApiClientImpl
import com.raulshma.jellyplay.core.network.api.PluginApiClient
import com.raulshma.jellyplay.core.network.api.PluginApiClientImpl
import com.raulshma.jellyplay.core.network.api.SyncPlayApiClient
import com.raulshma.jellyplay.core.network.api.SyncPlayApiClientImpl
import com.raulshma.jellyplay.core.network.api.TmdbApiClient
import com.raulshma.jellyplay.core.network.api.TmdbApiClientImpl
import com.raulshma.jellyplay.core.network.api.UserApiClient
import com.raulshma.jellyplay.core.network.api.UserApiClientImpl
import com.raulshma.jellyplay.core.network.arr.RadarrApiClient
import com.raulshma.jellyplay.core.network.arr.RadarrApiClientImpl
import com.raulshma.jellyplay.core.network.arr.SonarrApiClient
import com.raulshma.jellyplay.core.network.arr.SonarrApiClientImpl
import com.raulshma.jellyplay.core.network.config.ClientCertificateProvider
import com.raulshma.jellyplay.core.network.config.LongReadTimeoutTag
import com.raulshma.jellyplay.core.network.config.OkHttpConfigProvider
import com.raulshma.jellyplay.core.network.config.ServerTrustConfig
import com.raulshma.jellyplay.core.network.config.applyTls
import com.raulshma.jellyplay.core.network.config.selfSignedTrustHostsReader
import com.raulshma.jellyplay.core.network.failover.ServerAddressRouter
import com.raulshma.jellyplay.core.network.failover.ServerFailoverInterceptor
import com.raulshma.jellyplay.core.network.github.GitHubReleasesApi
import com.raulshma.jellyplay.core.network.github.GitHubReleasesApiImpl
import com.raulshma.jellyplay.core.network.library.JellyPlayHomeSectionSources
import com.raulshma.jellyplay.core.network.library.SeerrHomeSectionSources
import com.raulshma.jellyplay.core.network.library.HomeSectionsCachePort
import com.raulshma.jellyplay.core.network.cache.HttpCachePolicy
import com.raulshma.jellyplay.core.network.interceptor.BandwidthInterceptor
import com.raulshma.jellyplay.core.network.interceptor.BrowseCacheFreshnessInterceptor
import com.raulshma.jellyplay.core.network.interceptor.RandomSortCacheBusterInterceptor
import com.raulshma.jellyplay.core.network.interceptor.StructureWriteInterceptor
import com.raulshma.jellyplay.core.network.realtime.ActivityLogRealtimeChannel
import com.raulshma.jellyplay.core.network.realtime.ScheduledTasksRealtimeChannel
import com.raulshma.jellyplay.core.network.realtime.UserDataRealtimeChannel
import com.raulshma.jellyplay.core.network.seerr.SeerrApiClient
import com.raulshma.jellyplay.core.network.seerr.SeerrApiClientImpl
import com.raulshma.jellyplay.core.network.subtitle.OpenSubtitlesSubtitleProvider
import com.raulshma.jellyplay.core.network.subtitle.SubtitleProvider
import com.raulshma.jellyplay.core.network.subtitle.WyzieSubtitleProvider
import com.raulshma.jellyplay.core.model.subtitle.SubtitleProviderKind
import com.raulshma.jellyplay.core.network.websocket.JellyfinWebSocketClient
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.serialization.json.Json
import okhttp3.Cache
import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.logging.HttpLoggingInterceptor
import org.jellyfin.sdk.Jellyfin
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin construction owner for the platform-independent network stack
 * The base `OkHttpClient`, the Jellyfin SDK instance, and the
 * `DeviceCodecCapabilities` / `DiscoveryMulticastGuard` platform picks live in
 * [androidNetworkModule] / [desktopNetworkModule]; everything here resolves
 * them via cross-module `get()`.
 *
 * Koin is the single construction owner for every impl bound here — the
 * vestigial javax decoration annotations (kept for the deleted Hilt shim)
 * have been stripped along with their compile-only dependency.
 */
val networkJvmModule: Module = module {
    single { Json { ignoreUnknownKeys = true } }
    // Resolves OkHttpConfigProvider + ClientCertificateProvider cross-module
    // (dataJvmModule provides the config impl; the platform network modules
    // provide the certificate manager): the router's probe client installs
    // the SAME TLS layer (self-signed grants + client certificate, both live
    // at handshake time) as the app client so granted / mTLS-requiring
    // servers probe as reachable.
    single { ServerAddressRouter(get(), get()) }
    single { BandwidthInterceptor() }
    // The write→read seam over the base client's response cache (see the
    // class): the base client's two interceptors feed off it and core:data
    // re-exports its feed as the catalog-change trigger for paged grids. The
    // TimeSource resolves cross-module like the engine's collaborators do.
    single { StructureWriteFeed(get()) }
    single { DeviceProfileProvider(get()) }
    single {
        JellyfinApiEngine(
            jellyfinLazy = memoizingLazy { get<Jellyfin>() },
            okHttpClientLazy = memoizingLazy { get<OkHttpClient>() },
            deviceProfileProvider = get(),
            addressRouter = get(),
        )
    }
    single { AuthApiClientImpl(get(), get()) }
    single<AuthApiClient> { get<AuthApiClientImpl>() }
    // The get()-resolved TimeSource single is dataJvmModule's SystemTimeSource
    // (the seam moved to core:model precisely so this module below
    // core:data could adopt it; Koin resolves it from the merged graph).
    // The 4th arg is the Seerr discover-row leaf source for the home fetcher
    // (SeerrHomeSectionSourcesImpl below — session-aware, built here because
    // only this module's jvmShared sees both the Seerr transport and the
    // datastore-layer session stores).
    // The 5th arg is the plugin-row leaf source (JellyPlayHomeSectionSources —
    // the companion plugin's seasonal row for the home fetcher): DECLARED by
    // dataJvmModule's plugin cluster (its capability probe,
    // JellyPlayPluginStatusStore, is a core:data single), so this module —
    // which cannot see core:data — resolves it cross-module and ABSENT in
    // graphs that load only the network stack (unit-test graphs fetch no
    // plugin rows; getOrNull, not get, is the whole contract).
    single {
        LibraryApiClientImpl(
            get(),
            get(),
            get(),
            SeerrHomeSectionSourcesImpl(get(), get(), get()),
            jellyPlayHomeSectionSources = getOrNull<JellyPlayHomeSectionSources>(),
            // The collection family adapter single — the same instance the
            // CollectionApiClient seam binds below — also backs the home
            // fetcher's collection-members source (HomeSectionSources'
            // getCollectionItems), so the family's members exist in one place.
            collectionApiClient = get(),
        )
    }
    single<LibraryApiClient> { get<LibraryApiClientImpl>() }
    // The library family seams are their own impl singles (the families
    // moved off LibraryApiClientImpl): each adapter is constructed
    // over the SAME engine single — no duplicate network state — and
    // single-family consumers (PlaylistRepositoryImpl, MediaRepositoryImpl's
    // collection reads/writes, the outbox drain's user-data writes,
    // HomeLayoutSyncController's DisplayPreferences pair, the image-URL
    // builders' memoising provider) inject the seam, never the wide library
    // surface.
    single { PlaylistApiClientImpl(get()) }
    single<PlaylistApiClient> { get<PlaylistApiClientImpl>() }
    single<PlaylistEntriesApiClient> { get<PlaylistApiClientImpl>() }
    single { CollectionApiClientImpl(get()) }
    single<CollectionApiClient> { get<CollectionApiClientImpl>() }
    single {
        UserDataApiClientImpl(
            engine = get(),
            // The same atomic-session identity the wide client's home caches
            // key off (the shared engine extension — one derivation).
            cacheIdentity = { get<JellyfinApiEngine>().currentCacheIdentity() },
        )
    }
    single<UserDataApiClient> { get<UserDataApiClientImpl>() }
    single { HomeLayoutApiClientImpl(get(), get()) }
    single<HomeLayoutApiClient> { get<HomeLayoutApiClientImpl>() }
    single { ImageUrlApiClientImpl(get()) }
    single<ImageUrlApiClient> { get<ImageUrlApiClientImpl>() }
    // The home cache-maintenance verbs ride their own port (beside the fetcher
    // that owns the caches): the data layer's write/roll paths drop/seed the
    // home hot-path sub-call caches through this seam instead of the wide
    // LibraryApiClient, so a new sub-call cache is a network-module-only
    // change. The port's production adapter ([HomeSectionsCachePortAdapter])
    // is constructed ON the client impl — over its own fetcher — and
    // re-exposed here, so the port, the client, and the fetcher stay one
    // home stack.
    single<HomeSectionsCachePort> { get<LibraryApiClientImpl>().homeSectionsCachePort }
    single { PlaybackApiClientImpl(get(), get(), get()) }
    single<PlaybackApiClient> { get<PlaybackApiClientImpl>() }
    single { SyncPlayApiClientImpl(get()) }
    single<SyncPlayApiClient> { get<SyncPlayApiClientImpl>() }
    single { LiveTvApiClientImpl(get()) }
    single<LiveTvApiClient> { get<LiveTvApiClientImpl>() }
    single { AdminApiClientImpl(get()) }
    single<AdminApiClient> { get<AdminApiClientImpl>() }
    single { UserApiClientImpl(get()) }
    single<UserApiClient> { get<UserApiClientImpl>() }
    single { MetadataApiClientImpl(get()) }
    single<MetadataApiClient> { get<MetadataApiClientImpl>() }
    single { MediaInfoApiClientImpl(get(), get()) }
    single<MediaInfoApiClient> { get<MediaInfoApiClientImpl>() }
    single { JellyPlayPluginApiClientImpl(get()) }
    single<JellyPlayPluginApiClient> { get<JellyPlayPluginApiClientImpl>() }
    // The plugin roles (ADR 0010 §5, the roles split): the ONE impl instance
    // satisfies every contract-area role, so each binding just re-exposes the
    // same singleton under its role type — consumers depend on the single
    // role they read, never on the whole family.
    single<JellyPlayCapabilitiesRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlaySettingsSyncRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayDeviceRegistryRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayEventsRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlaySeerrRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayRatingsRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayRecommendationsRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayMarkersRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayRowsRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayUserDataRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayTranscodesRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayAnalyticsRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayArrRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlaySpoilerGuardRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayHiddenContentRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayVideoBookmarksRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlaySocialRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayMaintenanceRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlaySeerrAutomationsRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayMediaTagsRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayCatchUpRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayDtddRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayWikidataRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayReviewsRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayLeavingSoonRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single<JellyPlayOpsRoutes> { get<JellyPlayPluginApiClientImpl>() }
    single { PluginApiClientImpl(get()) }
    single<PluginApiClient> { get<PluginApiClientImpl>() }

    // Seerr bridge (ADR 0010): when the user's Seerr mode is "via JellyPlay
    // server", every Seerr request rewrites to the plugin proxy with the
    // JELLYFIN token (the Seerr API key never leaves the server). Reads are
    // sync StateFlow.value — safe inside an OkHttp interceptor.
    single {
        val engine = get<JellyfinApiEngine>()
        val seerrStore = get<com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore>()
        SeerrApiClientImpl(
            okHttpClient = get(),
            bridge = SeerrBridge(
                isActive = { seerrStore.preferences.value.useServerBridge },
                jellyfinBaseUrl = { engine.activeServerAddress ?: engine.session.value?.server?.address },
                jellyfinToken = { engine.session.value?.user?.accessToken },
            ),
        )
    }
    single<SeerrApiClient> { get<SeerrApiClientImpl>() }
    single { TmdbApiClientImpl(get()) }
    single<TmdbApiClient> { get<TmdbApiClientImpl>() }
    // *arr bridge: plugin-brokered servers rewrite to the plugin
    // proxy with the JELLYFIN token — the same session reads the Seerr bridge
    // above uses; direct servers are untouched.
    single {
        val engine = get<JellyfinApiEngine>()
        com.raulshma.jellyplay.core.network.arr.ArrBridge(
            jellyfinBaseUrl = { engine.activeServerAddress ?: engine.session.value?.server?.address },
            jellyfinToken = { engine.session.value?.user?.accessToken },
        )
    }
    single { RadarrApiClientImpl(get(), get()) }
    single<RadarrApiClient> { get<RadarrApiClientImpl>() }
    single { SonarrApiClientImpl(get(), get()) }
    single<SonarrApiClient> { get<SonarrApiClientImpl>() }

    single {
        GitHubReleasesApiImpl(
            okHttpClient = get(),
            latestReleaseUrl = GitHubReleasesApiImpl.LATEST_RELEASE_URL,
            releasesListUrl = GitHubReleasesApiImpl.RELEASES_LIST_URL,
        )
    }
    single<GitHubReleasesApi> { get<GitHubReleasesApiImpl>() }

    single { LrcLibApi(get()) }
    single { LyricsApi(get()) }
    single { JellyfinWebSocketClient(get()) }
    single { ServerDiscoveryService(get(), get()) }

    // ── Subtitle provider fan-out (C4 part 2: the @IntoMap Hilt
    // multibinding flipped to Koin). The raw impls bind straight into the
    // map — retry rides SubtitleHttp's execute funnel since the
    // ResilientSubtitleProvider wrapper was folded away. Adding a new
    // provider = a new enum value, one impl, and one entry here.
    single { WyzieSubtitleProvider(get()) }
    single { OpenSubtitlesSubtitleProvider(get(), get()) }
    single<Map<SubtitleProviderKind, SubtitleProvider>> {
        mapOf(
            SubtitleProviderKind.WYZIE to get<WyzieSubtitleProvider>(),
            SubtitleProviderKind.OPENSUBTITLES to get<OpenSubtitlesSubtitleProvider>(),
        )
    }

    single { ActivityLogRealtimeChannel(get(), get(), get(), get()) }
    single {
        ScheduledTasksRealtimeChannel(
            webSocketClient = get(),
            scope = get(DatastoreQualifiers.applicationScope),
        )
    }
    single {
        UserDataRealtimeChannel(
            webSocketClient = get(),
            engine = get(),
            scope = get(DatastoreQualifiers.applicationScope),
        )
    }
}

/**
 * Adapts a Koin resolution to [LazyProvider] for [JellyfinApiEngine]'s ctor
 * params, preserving the memoizing single-evaluation semantics the old
 * Hilt-era `dagger.Lazy` seam had: `lazy(...)` defaults to SYNCHRONIZED
 * (double-checked locking), so the value is computed at most once no matter
 * how many threads race the first `.get()`. (The dagger
 * artifact this wrapper used to return was replaced by the local
 * `api.LazyProvider` fun interface — same shape, no dead dependency.)
 */
internal fun <T> memoizingLazy(provider: () -> T): LazyProvider<T> {
    val memoized = lazy(provider)
    return LazyProvider { memoized.value }
}

/**
 * The session-aware transport satisfying [SeerrHomeSectionSources] for the
 * home fetcher's SEERR discover rows: resolves the Seerr connection the way
 * `SeerrRepositoryImpl`'s private `withSeerrSession` ladder does (server URL
 * + credentials from the datastore-layer stores, both visible to this
 * module's jvmShared) and backfills the mediaType the feature layer's
 * repository hop used to backfill — the cards key on it, so dropping the hop
 * must not drop the fill. Declared here — the Koin construction owner —
 * because it is pure wiring-shaped glue between two singles; the row policy
 * (params, TTL, last-known-good) stays in the fetcher.
 */
private class SeerrHomeSectionSourcesImpl(
    private val client: SeerrApiClient,
    private val preferences: SeerrPreferencesStore,
    private val credentials: SeerrSecureCredentialsStore,
) : SeerrHomeSectionSources {

    override val seerrAvailable: Boolean
        get() {
            val prefs = preferences.preferences.value
            if (!prefs.enabled || prefs.serverUrl.isBlank()) return false
            return when (prefs.authMethod) {
                SeerrAuthMethod.API_KEY -> credentials.getApiKey().isNotBlank()
                SeerrAuthMethod.JELLYFIN,
                SeerrAuthMethod.LOCAL,
                -> credentials.getSessionCookie().isNotBlank()
            }
        }

    override suspend fun getDiscoverMovies(params: SeerrDiscoverParams?): Result<List<SeerrSearchItem>> =
        withSession { url, creds ->
            client.getDiscoverMovies(url, creds, params = params).map { it.backfillMediaType("movie") }
        }

    override suspend fun getDiscoverTv(params: SeerrDiscoverParams?): Result<List<SeerrSearchItem>> =
        withSession { url, creds ->
            client.getDiscoverTv(url, creds, params = params).map { it.backfillMediaType("tv") }
        }

    /** The one canonical not-configured failure, same message the repository's session guard reports. */
    private inline fun <T> withSession(
        block: (url: String, credentials: SeerrCredentials) -> Result<T>,
    ): Result<T> {
        val prefs = preferences.preferences.value
        val url = prefs.serverUrl.ifBlank { return Result.failure(IllegalStateException("Seerr not configured")) }
        val creds = when (prefs.authMethod) {
            SeerrAuthMethod.API_KEY ->
                SeerrCredentials.ApiKey(credentials.getApiKey()).takeIf { it.apiKey.isNotBlank() }
            SeerrAuthMethod.JELLYFIN,
            SeerrAuthMethod.LOCAL,
            -> SeerrCredentials.SessionCookie(credentials.getSessionCookie()).takeIf { it.cookie.isNotBlank() }
        } ?: return Result.failure(IllegalStateException("Seerr not configured"))
        return block(url, creds)
    }
}

/** Ports `SeerrRepositoryImpl.backfillMediaType` (kept private there): blank mediaTypes become [mediaType]. */
private fun List<SeerrSearchItem>.backfillMediaType(mediaType: String): List<SeerrSearchItem> =
    map { item ->
        if (item.mediaType.isBlank()) item.copy(mediaType = mediaType) else item
    }

// Hoisted so the pattern compiles once at class load rather than on each
// OkHttp client construction (low impact since the provider is a singleton,
// but removes an unnecessary per-cold-start Regex allocation).
private val TOKEN_PARAM_PATTERN = Regex(
    "(?i)(\\?|&)(api_key|apikey|token|x-emby-token|accesstoken)=[^&\\s]+",
)

// Derived-client timeout constants. Hoisted as named constants so a
// tune of the base preset (or these derived values) only has to touch
// one place — the streaming/download clients previously re-declared
// 30/60/30 second literals independently of the base preset.
private const val STREAMING_MIN_READ_TIMEOUT_SEC = 30L
private const val DOWNLOAD_CONNECT_TIMEOUT_SEC = 30L
private const val DOWNLOAD_READ_TIMEOUT_SEC = 60L
private const val DOWNLOAD_WRITE_TIMEOUT_SEC = 30L

// Disk ceiling for the "Unlimited" cache-picker sentinel (0 MB). OkHttp's
// Cache only evicts least-recently-used entries once the stored bytes exceed
// the configured size, so an effectively-infinite size would let a long-lived
// install grow the HTTP cache without bound. 256 MiB keeps the picker's
// "Unlimited" semantics (no user-visible cap) while eviction stays effective.
private const val UNLIMITED_HTTP_CACHE_DISK_CAP_BYTES = 256L * 1024L * 1024L

// Dedicated image-fetch dispatcher sizing (installed by
// [toImageOkHttpClient]): a Jellyfin server is a single host, so the default
// maxRequestsPerHost = 5 would make concurrent poster-grid fetches queue
// behind in-flight API JSON. The base client keeps that conservative default
// for API traffic; only image loads run on the raised limits.
private const val IMAGE_MAX_REQUESTS = 64
private const val IMAGE_MAX_REQUESTS_PER_HOST = 16

/**
 * The effective per-request read timeout: the preset, floored at the
 * request's [LongReadTimeoutTag] when one is present. Pure — pinned by
 * `NetworkKoinModulesTest`.
 */
internal fun flooredReadTimeoutSec(presetReadSec: Int, longReadTagSec: Int?): Int =
    maxOf(presetReadSec, longReadTagSec ?: 0)

/**
 * Shared construction of the base `OkHttpClient`, replicated byte-for-byte
 * from the legacy Hilt `NetworkModule.provideOkHttpClient` (C4 zero-behavior-
 * change contract): timeouts, interceptor order (failover outermost, timeout
 * re-application + token-redacting logging, bandwidth, per-path Cache-Control
 * rewrite), connection pool, and protocols. Only the cache directory source
 * differs per platform (caller-supplied).
 *
 * The structure-write seam rides the same stack: [StructureWriteInterceptor]
 * flags every confirmed write for [structureWriteFeed] (inside failover, so
 * it sees the final URL), [BrowseCacheFreshnessInterceptor] sends cached
 * browse reads around the response cache while a write's poison window is
 * open, and the per-path max-age table lives in [HttpCachePolicy].
 */
internal fun baseOkHttpClient(
    cacheDir: File,
    okHttpConfigProvider: OkHttpConfigProvider,
    bandwidthInterceptor: BandwidthInterceptor,
    serverAddressRouter: ServerAddressRouter,
    structureWriteFeed: StructureWriteFeed,
    clientCertificateProvider: ClientCertificateProvider = ClientCertificateProvider.NONE,
): OkHttpClient {
    // Read config synchronously via StateFlow.value — no runBlocking.
    // On a cold start the Eagerly-shared StateFlow may still hold the
    // initialValue sentinel (maxCacheSizeMb = 0, read as "Unlimited" below).
    // The real preference lands in .value
    // within tens of ms (DataStore disk read) and is picked up on the
    // next process start; timeouts are re-applied per request by the
    // interceptor below, so only the (rarely-changed) cache size is
    // affected, and only on the very first launch.
    val initialConfig = okHttpConfigProvider.config.value
    cacheDir.mkdirs()
    // max_cache_size_mb semantics (mirrors the Coil side in
    // JellyPlayImageLoader): >0 sizes the cache in MB, 0 is the picker's
    // "Unlimited", and the -1 "Disabled" sentinel
    // (core:model CACHE_SIZE_DISABLED) installs no cache at all.
    val cacheMb = initialConfig.maxCacheSizeMb
    val initialTimeout = initialConfig.networkTimeoutPreset

    // Custom logger that strips Jellyfin access tokens from log lines.
    // OkHttp's HttpLoggingInterceptor has redactHeader(...) but no
    // equivalent for query params in 5.x, and the SDK embeds the access
    // token as ?ApiKey=... (legacy servers: ?api_key=...) on
    // stream/image/subtitle/WebSocket URLs.
    // The logger replaces the query string of any URL line containing a
    // token-bearing param with "[redacted]" so verbose network logging
    // can never leak credentials to logcat.
    val tokenParamPattern = TOKEN_PARAM_PATTERN
    val loggingInterceptor = HttpLoggingInterceptor { message ->
        val safe = if (tokenParamPattern.containsMatchIn(message)) {
            tokenParamPattern.replace(message) { mr ->
                val sep = mr.value.first()
                val key = mr.value.drop(1).substringBefore("=")
                "$sep$key=[redacted]"
            }
        } else {
            message
        }
        HttpLoggingInterceptor.Logger.DEFAULT.log(safe)
    }.apply {
        level = HttpLoggingInterceptor.Level.HEADERS
        // Never expose credentials in logcat, even when verbose network
        // logging is enabled.
        redactHeader("X-Emby-Token")
        redactHeader("X-Api-Key")
        redactHeader("Authorization")
        redactHeader("Cookie")
        redactHeader("Set-Cookie")
    }

    val builder = OkHttpClient.Builder()
        .connectTimeout(initialTimeout.connectSec, TimeUnit.SECONDS)
        .readTimeout(initialTimeout.readSec, TimeUnit.SECONDS)
        .writeTimeout(initialTimeout.writeSec, TimeUnit.SECONDS)
        .apply {
            when {
                cacheMb == CACHE_SIZE_DISABLED -> Unit // "Disabled" — no response cache installed.
                cacheMb == 0 -> cache(Cache(cacheDir, UNLIMITED_HTTP_CACHE_DISK_CAP_BYTES))
                else -> cache(Cache(cacheDir, cacheMb * 1024L * 1024L))
            }
        }
        // RANDOM-sorted /Items queries (dice re-roll, Random library sort) must
        // never be served from the response cache above: the query is
        // byte-identical every time and the shuffle happens server-side, so a
        // cache hit replays the previous shuffle — see the interceptor's KDoc.
        .addInterceptor(RandomSortCacheBusterInterceptor())
        .addInterceptor(BrowseCacheFreshnessInterceptor(structureWriteFeed))
        .connectionPool(ConnectionPool(16, 15, TimeUnit.MINUTES))
        .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
        .retryOnConnectionFailure(true)
        // TLS layer (self-signed grants + client certificate): the
        // SSLContext + hostname verifier read the granted set AND the client
        // certificate from the config StateFlow / provider AT HANDSHAKE TIME
        // (same dynamic-config contract as the timeout interceptor below), so
        // the base client — and every client derived from it via
        // newBuilder(), which shares this sslSocketFactory/hostnameVerifier —
        // honors grants, cert import/toggle/remove, and revokes without any
        // rebuild.
        .applyTls(
            ServerTrustConfig(
                grantedHosts = selfSignedTrustHostsReader(okHttpConfigProvider),
                clientCertificate = clientCertificateProvider,
            ),
        )
        // Outermost interceptor: every derived client (SDK, Coil,
        // streaming, downloads, WebSocket) inherits it, so requests
        // targeting an unreachable primary address are transparently
        // rerouted to the active alternate. Must sit outside the
        // timeout interceptor so logging sees the final URL.
        .addInterceptor(ServerFailoverInterceptor(serverAddressRouter))
        .addInterceptor(StructureWriteInterceptor(structureWriteFeed))
        .addInterceptor { chain ->
            val currentConfig = okHttpConfigProvider.config.value
            val timeoutPreset = currentConfig.networkTimeoutPreset

            // A LongReadTimeoutTag floors this request's read budget above
            // the preset (slow server-side fan-outs like *arr release
            // search outlast even Very Relaxed); connect/write stay preset.
            val readSec = flooredReadTimeoutSec(
                presetReadSec = timeoutPreset.readSec.toInt(),
                longReadTagSec = chain.request().tag(LongReadTimeoutTag::class.java)?.seconds,
            )
            val newChain = chain
                .withConnectTimeout(timeoutPreset.connectSec.toInt(), TimeUnit.SECONDS)
                .withReadTimeout(readSec, TimeUnit.SECONDS)
                .withWriteTimeout(timeoutPreset.writeSec.toInt(), TimeUnit.SECONDS)

            if (currentConfig.verboseNetworkLogging) {
                loggingInterceptor.intercept(newChain)
            } else {
                newChain.proceed(newChain.request())
            }
        }
    return builder
        .addNetworkInterceptor(bandwidthInterceptor)
        .addNetworkInterceptor { chain ->
            val request = chain.request()
            val response = chain.proceed(request)
            // The per-path max-age table lives in HttpCachePolicy (the same
            // table the structure-write seam's browse predicate derives from).
            val cacheMaxAge = HttpCachePolicy.responseMaxAgeSeconds(request.url)
            if (response.isSuccessful && cacheMaxAge != null) {
                response.newBuilder()
                    .header("Cache-Control", "max-age=$cacheMaxAge")
                    .build()
            } else {
                response
            }
        }
        .build()
}

/** Derived streaming client: read timeout floored at 30s (legacy `@Named("streaming")`). */
internal fun OkHttpClient.toStreamingOkHttpClient(): OkHttpClient {
    val baseReadSec = readTimeoutMillis.toLong() / 1000L
    val streamingReadSec = maxOf(baseReadSec, STREAMING_MIN_READ_TIMEOUT_SEC)
    return newBuilder()
        .readTimeout(streamingReadSec, TimeUnit.SECONDS)
        .build()
}

/**
 * Derived client for image fetches (Coil). Installs a dedicated
 * [Dispatcher]: a Jellyfin server is a single host, so the base client's
 * default `maxRequestsPerHost = 5` makes poster-grid fetches queue behind
 * in-flight API JSON on the same host budget. The raised per-host limit lives
 * only on this derived client — the base client keeps the conservative
 * default for API traffic. Callers layer their own divergences on top via
 * `newBuilder()` (the Android shell drops the inherited HTTP cache so Coil's
 * DiskCache stays the sole owner of image bytes).
 */
fun OkHttpClient.toImageOkHttpClient(): OkHttpClient = newBuilder()
    .dispatcher(
        Dispatcher().apply {
            maxRequests = IMAGE_MAX_REQUESTS
            maxRequestsPerHost = IMAGE_MAX_REQUESTS_PER_HOST
        },
    )
    .build()

/**
 * Derived client for download paths. Mirrors the per-run `newBuilder()`
 * previously invoked inside `DownloadWorker.doWork()` — same connect /
 * read / write timeouts, but hoisted to a single shared singleton so
 * concurrent `DownloadWorker` invocations (the limiter allows up to
 * `maxConcurrentDownloads`) no longer each pay a `build()` cost and
 * clone the interceptor list. The base `OkHttpClient` shares its
 * `ConnectionPool` and `Dispatcher` via `newBuilder()`, so behavior is
 * identical to the prior per-worker client.
 */
internal fun OkHttpClient.toDownloadOkHttpClient(): OkHttpClient = newBuilder()
    .connectTimeout(DOWNLOAD_CONNECT_TIMEOUT_SEC, TimeUnit.SECONDS)
    .readTimeout(DOWNLOAD_READ_TIMEOUT_SEC, TimeUnit.SECONDS)
    .writeTimeout(DOWNLOAD_WRITE_TIMEOUT_SEC, TimeUnit.SECONDS)
    .build()
