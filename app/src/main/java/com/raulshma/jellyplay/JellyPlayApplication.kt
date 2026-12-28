package com.raulshma.jellyplay

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.os.Trace
import android.util.Log
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import com.raulshma.jellyplay.core.data.di.CoreDataWorkerFactory
import com.raulshma.jellyplay.core.data.image.jellyPlayImageLoader
// Aliased: this file already binds `Log` to android.util.Log for the perf
// mark below; SharedLog is core:data's gated facade.
import com.raulshma.jellyplay.core.data.log.Log as SharedLog
import com.raulshma.jellyplay.core.data.log.RotatingFileLogSink
import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogRegistry
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore
import com.raulshma.jellyplay.core.datastore.playback.PlaybackStore
import com.raulshma.jellyplay.core.datastore.security.SecurityStore
import com.raulshma.jellyplay.core.model.ImageCache
import com.raulshma.jellyplay.core.notification.di.NotificationWorkerFactory
import com.raulshma.jellyplay.core.network.di.toImageOkHttpClient
import com.raulshma.jellyplay.deeplink.AndroidDeepLinkComponentController
import com.raulshma.jellyplay.distribution.DistributionPlatform
import com.raulshma.jellyplay.di.androidKoinModules
import com.raulshma.jellyplay.feature.book.ComicTileCacheRegistry
import com.raulshma.jellyplay.feature.player.video.engine.AndroidPlayerEngineFactory
import com.raulshma.jellyplay.startup.AppStartupPrewarms
import com.raulshma.jellyplay.startup.observeVlcFontWarmup
import kotlinx.coroutines.flow.map
import androidx.work.Configuration
import androidx.work.DelegatingWorkerFactory
import com.raulshma.jellyplay.widget.AppWidgetWorkerFactory
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import kotlinx.coroutines.CoroutineScope
import org.koin.core.context.startKoin
import org.koin.mp.KoinPlatform

private const val TAG = "JellyPlay"

class JellyPlayApplication : Application(), SingletonImageLoader.Factory, Configuration.Provider {

    // Memoized: the getter would otherwise re-run the Builder + three
    // addFactory calls per access — WorkManager can read the property more
    // than once during initialization/retry paths. Same lazy idiom the file
    // already uses below.
    override val workManagerConfiguration: Configuration by lazy {
        Configuration.Builder()
            .setWorkerFactory(
                DelegatingWorkerFactory().apply {
                    // App widget recommendation workers (plain CoroutineWorker
                    // ctors — see AppWidgetWorkerFactory).
                    addFactory(AppWidgetWorkerFactory())
                    // Core-data legacy workers (plain CoroutineWorker ctors —
                    // see CoreDataWorkerFactory/NotificationWorkerFactory).
                    addFactory(CoreDataWorkerFactory())
                    addFactory(NotificationWorkerFactory())
                },
            )
            .build()
    }

    // Deferred single access: `by lazy` over the Koin container keeps
    // construction off the cold-start path (definitions are lazy, and each
    // resolved single is the same memoized instance the rest of the graph
    // sees).
    private val okHttpClient: OkHttpClient by lazyFromKoin()
    // Read by the image loader's lazily-sized DiskCache below
    // (maxCacheSizeMb); the cold-start prewarm of the same slice lives in
    // AppStartupPrewarms, which owns the t=0 ordering.
    private val networkOfflineStore: NetworkOfflineStore by lazyFromKoin()
    // Read by the image loader's memory-cache sizing below
    // (imageMemoryCachePercent); same prewarm/lazy-read story as the
    // NetworkOfflineStore above.
    private val appearanceStore: com.raulshma.jellyplay.core.datastore.appearance.AppearanceStore by lazyFromKoin()
    private val securityStore: SecurityStore by lazyFromKoin()
    private val playbackStore: PlaybackStore by lazyFromKoin()
    private val playerEngineFactory: AndroidPlayerEngineFactory by lazyFromKoin()
    private val deepLinkComponentController: AndroidDeepLinkComponentController by lazyFromKoin()
    // The cold-start prewarm choreography — critical DataStore/cache prewarms,
    // the 2 s-deferred audio/widget and background-scheduler groups, download
    // recovery + the self-update APK sweep — is composed in
    // startup/AppStartupPrewarms (the CacheMaintenanceInitializer/
    // DownloadRecoveryInitializer idiom), over the same memoizing lazy
    // collaborator access.
    private val appStartupPrewarms: AppStartupPrewarms by lazyFromKoin()

    private val applicationScope: CoroutineScope
        by lazy { KoinPlatform.getKoin()!!.get(DatastoreQualifiers.applicationScope) }

    /**
     * Memoizing deferred access into the Koin container — the lazy memoizes,
     * so every access resolves the same singleton instance the rest of the
     * graph sees.
     */
    private inline fun <reified T : Any> lazyFromKoin() =
        lazy { KoinPlatform.getKoin()!!.get<T>() }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Earliest hook in app startup — before ContentProviders and onCreate,
        // so debug StrictMode sees the whole init path. The debug source set
        // backs installDebugStrictMode with real policies; the release source
        // set ships a no-op, so release builds compile none of it.
        installDebugStrictMode()
        // LeakCanary self-installs via its own startup ContentProvider — this
        // call is the debug-only seam for future config tweaks (twin-file
        // idiom, no-op in release).
        installLeakCanary()
    }

    override fun onCreate() {
        // Install the persistent rotating file logger and uncaught-exception
        // handler before anything else can log or crash.
        val logsDir = java.io.File(filesDir, "logs")
        AppLogRegistry.install(RotatingFileLogSink(logsDir))
        AndroidCrashHandler(logsDir).install()
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val versionName = runCatching {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "unknown"
        AppLogRegistry.record(
            AppLogLevel.INFO,
            TAG,
            "Starting JellyPlay $versionName (${if (isDebuggable) "Debug" else "Release"}, Android ${android.os.Build.VERSION.RELEASE} API ${android.os.Build.VERSION.SDK_INT})",
        )
        // Gate the shared Log facade before anything can log: debuggable
        // builds (studio runs) keep verbose d/i output, release defaults to
        // WARN so d/i stop at the facade. R8 additionally strips d/i call
        // sites (arguments included) from minified builds, so this is the
        // runtime seam for the non-minified debuggable release ones. This
        // module has buildConfig = false — no BuildConfig class — so runtime
        // debuggability is the source of truth.
        SharedLog.setVerboseLoggingEnabled(isDebuggable)
        // fdroid theme fonts must be installed BEFORE the first composition:
        // ThemeFontRegistry is volatile install-once and the family getters
        // read the override at composition time — anything composed before
        // install keeps the GMS-provider fallback (or, GMS-free on fdroid,
        // nothing). Store: a no-op (theming rides the GMS downloadable-fonts
        // provider).
        DistributionPlatform.installBundledFonts()
        // Koin owns construction for every module.
        // MUST run before anything resolves a
        // dependency: the lazy fields and every Activity/Service/widget entry
        // point reach into this container, and definitions are lazy, so this
        // adds no cold-start construction cost.
        // The module list itself is AndroidKoinModules.kt (the fold): the
        // shared core graph, this shell's platform actuals, and the ONE
        // spread of sharedFeatureModules both JVM shells consume — plus the
        // distribution flavor's own module (store: the GMS cast/book family;
        // fdroid: none).
        // Boot mark around the startKoin segment (module registration +
        // definition classloading): elapsed-realtime delta surfaced as the
        // same always-on "[JellyPlay][perf]" one-liner the desktop shell's
        // DesktopStartupPerf marks emit (logcat filters identically), plus a
        // Trace section so the segment is visible in captured startup traces.
        val koinStartT0 = SystemClock.elapsedRealtime()
        Trace.beginSection("JellyPlay.startKoin")
        try {
            startKoin {
                modules(androidKoinModules(this@JellyPlayApplication) + DistributionPlatform.koinModules(this@JellyPlayApplication))
            }
        } finally {
            Trace.endSection()
        }
        Log.i(TAG, "[JellyPlay][perf] koinStartMs=${SystemClock.elapsedRealtime() - koinStartT0}")
        super.onCreate()
        // The cold-start choreography — (a) the critical-path prewarms
        // (network-offline DataStore slice before the Coil DiskCache sizing
        // reads it, identity slice, security slice, font/stream cache
        // prewarms), (b) the 2 s-deferred audio + widget updaters, (c) the
        // 2 s-deferred background schedulers (all KEEP-idempotent enqueues),
        // (d) best-effort download recovery + the self-update APK sweep —
        // is owned by [AppStartupPrewarms] beside the other startup
        // initializers. start() fires the applicationScope launches, in
        // the same order, at the same point of onCreate; the per-group
        // rationale lives there.
        appStartupPrewarms.start()
        deepLinkComponentController.observe(securityStore.security, applicationScope)
        observeVlcFontWarmup(
            preferredPlayer = playbackStore.playback.map { it.preferredPlayer },
            scope = applicationScope,
            warm = { playerEngineFactory.warmVlcFonts() },
            nowMs = SystemClock::elapsedRealtime,
        )
    }

    private val imageClient by lazy {
        // toImageOkHttpClient() swaps in the dedicated image Dispatcher
        // (raised per-host limit — a Jellyfin server is a single host, so the
        // base client's default 5 would serialize poster grids behind
        // in-flight API JSON). The rest of this chain keeps this shell's
        // divergences:
        okHttpClient.toImageOkHttpClient()
            .newBuilder()
            // Drop the inherited OkHttp http_cache so image bytes aren't written
            // to disk twice. The base client's cache (`cacheDir/http_cache`,
            // sized for API JSON) is shared via newBuilder(); without this Coil
            // would also write every fetched image to its own `image_cache`
            // DiskCache (256 MB default), doubling disk writes for every poster
            // and bloating http_cache with binary data competing with the small
            // JSON responses it was sized for. `.cache(null)` leaves Coil's
            // DiskCache as the sole owner of image bytes.
            .cache(null)
            .connectTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS)
            .build()
    }

    private val imageLoader by lazy {
        // Tier the memory-cache budget on device RAM class, mirroring the
        // EngineDeviceProfile.isLowRamDevice gate already used for trickplay.
        // On a 1 GB TV stick the default 20% would over-reserve a small heap
        // competing with MPV/ExoPlayer native buffers.
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRamDevice = am?.let { it.isLowRamDevice || it.memoryClass <= 256 } ?: false
        val ramTieredPercent = if (isLowRamDevice) 0.12 else 0.20
        // The appearance row's explicit override (image_memory_cache_percent):
        // 0 = the AUTO sentinel → keep the RAM-tiered fold above; 5..35 = the
        // user's explicit percent of the heap (the setter clamps). The read is
        // the same `.value` snapshot idiom as maxCacheSizeMb's NetworkOfflineStore
        // read below: the loader builds lazily on the FIRST image load, and if
        // the appearance prewarm hasn't landed by then the flow still holds its
        // seed (0 = AUTO) — the RAM-tiered default applies for the session, the
        // same benign lost-race JellyPlayImageLoader's KDoc documents (an
        // explicit value read at construction can't track later writes either;
        // the cache size is fixed for the process either way).
        val configuredPercent = appearanceStore.appearance.value.imageMemoryCachePercent
        val memoryCachePercent = if (configuredPercent == 0) ramTieredPercent else configuredPercent / 100.0

        // Shared JVM builder policy (OkHttp fetcher with ServiceLoader
        // structurally off, crossfade, and the lazily-sized ImageCache.DIR
        // disk cache over NetworkOfflineStore.maxCacheSizeMb — the sizing
        // subtlety documented in JellyPlayImageLoader's KDoc) lives in
        // core:data's jvmShared; this shell supplies only its divergences:
        // the RAM-tiered memory cache above and the image client below.
        jellyPlayImageLoader(
            platformContext = this,
            imageClient = { imageClient },
            diskCacheDirectory = {
                cacheDir.resolve(ImageCache.DIR).absolutePath.toPath()
            },
            maxCacheSizeMb = { networkOfflineStore.networkOffline.value.maxCacheSizeMb },
            configureMemoryCache = {
                memoryCache {
                    MemoryCache.Builder()
                        .maxSizePercent(this@JellyPlayApplication, memoryCachePercent)
                        .build()
                }
            },
        )
    }

    override fun newImageLoader(context: Context): ImageLoader = imageLoader

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        KoinPlatform.getKoin()?.getOrNull<ComicTileCacheRegistry>()?.onTrimMemory(level)
    }
}
