package com.raulshma.jellyplay.feature.details

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.app.NotificationManagerCompat
import com.raulshma.jellyplay.core.datastore.security.SecurityStore
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_alert_continue
import com.raulshma.jellyplay.feature.details.generated.resources.detail_alert_permission_reason
import com.raulshma.jellyplay.feature.details.generated.resources.detail_alert_settings
import com.raulshma.jellyplay.feature.details.generated.resources.detail_cancel
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.SurfaceTexture
import android.Manifest
import android.os.Build
import android.os.StatFs
import android.system.Os
import android.view.Surface
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.raulshma.jellyplay.core.data.playback.AmbientVideoPlayer
import com.raulshma.jellyplay.core.data.repository.DownloadStorageLayout
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.deeplink.DeepLinkGrammar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Android actual of the detail share seam: `Intent.createChooser(ACTION_SEND)`
 * (NEW_TASK included), with the chooser title pre-resolved in composition by
 * the caller.
 */
@Composable
internal actual fun rememberShareMediaAction(itemId: String, chooserTitle: String): () -> Unit {
    val context = LocalContext.current
    return remember(itemId, context) {
        {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, DeepLinkGrammar.mediaLink(itemId))
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
        }
    }
}

/**
 * Android storage probe: StatFs over the download destination the current
 * `downloadStorageLocation` pref selects (the same `DownloadStorageLayout`
 * rule `startDownload` writes through), behind the common seam.
 */
class AndroidDetailStorageProbe(
    private val downloadsStore: DownloadsStore,
    private val storageLayout: DownloadStorageLayout,
) : DetailStorageProbe {
    override suspend fun probeVolume(isAudio: Boolean): StorageVolumeReading = withContext(Dispatchers.IO) {
        // StatFs over the SELECTED destination dir (not the hardcoded primary
        // external volume): with an SD card chosen as the download location,
        // the sheet must report the card's free space.
        val pref = downloadsStore.downloads.first().downloadStorageLocation
        val mediaType = if (isAudio) MediaType.AUDIO.name else MediaType.MOVIE.name
        val dir = storageLayout.destinationBaseDir(mediaType, pref)
        val stat = StatFs(dir.absolutePath)
        val availableBytes = stat.availableBlocksLong * stat.blockSizeLong
        StorageVolumeReading(
            availableBytes = availableBytes,
            volumeId = resolveVolumeId(dir.absolutePath),
        )
    }

    private fun resolveVolumeId(path: String): String =
        runCatching { Os.stat(path).st_dev.toString() }
            .getOrElse { path }
}

/** Android platform pick for the details module (registered app-side). */
fun androidDetailsModule(context: Context): Module = module {
    single<DetailStorageProbe> { AndroidDetailStorageProbe(get(), get()) }
    // The jvm-only detail defs (dependency closure reaches the
    // jvmShared halves of core:data — AudioQueueFacade, DownloadIntake,
    // OfflineSyncManager, SyncPlayManager) moved here out of commonMain's
    // detailsModule. Android registers BOTH modules; these defs resolve exactly
    // as before (same Koin defs, different module home).
    single {
        DownloadLifecycleActions.Factory(
            downloadIntake = get(),
            downloadsStore = get(),
            adaptiveBitrateManager = get(),
            downloadRepository = get(),
            downloadWriter = get(),
            policyStore = get(),
            autoDownloadScheduler = get(),
        )
    }
    single { ResyncActions.Factory(get(), get()) }
    single { WatchPartyActions.Factory(get(), get()) }
    single { MetadataAdminActions.Factory(get(), get(), get()) }
    single { DetailActionFactories(get(), get(), get(), get(), get()) }
    viewModel {
        DetailViewModel(
            storageProbe = get(),
            strings = get(),
            detailFeed = get(),
            collectionOperations = get(),
            userDataChanges = get(),
            mediaCatalogueEnrichments = get(),
            libraryApiClient = get(),
            collectionApiClient = get(),
            userDataMutator = get(),
            mediaDetailProvider = get(),
            playbackRepository = get(),
            imageUrlProvider = get(),
            artworkUrls = get(),
            offlineRepository = get(),
            stores = get(),
            remoteDiscovery = get(),
            audioQueueFacade = get(),
            themeMusicPlayer = get(),
            actionFactories = get(),
            mediaDownloadActions = get(),
            bookArms = DetailBookArms(
                tocCacheRepository = get(),
                readerAnnotationsRepository = getOrNull(),
                tocProber = getOrNull(),
            ),
            // ADR 0010 companion-plugin seams — registered core:data /
            // core:network singles (DataSessionPlaybackKoinModule /
            // NetworkKoinModules); the bundle null-folds everything anyway.
            pluginArms = DetailPluginArms(
                statusStore = get(),
                featureGate = get(),
                ratingsApi = get(),
                dtddApi = get(),
                wikidataApi = get(),
                recommendationsApi = get(),
                markersApi = get(),
            ),
            // The direct-TMDB details fallback behind the externalRatings
            // enrichment (core:network single, NetworkKoinModules).
            tmdbApiClient = get(),
            // The awards-badge toggle read (the AppearanceStore single, the
            // datastore common graph) — the externalRatings OMDb leg's pref half.
            appearanceStore = get(),
            playlistEntriesReader = get(),
            offlinePlaylistEntries = get(),
            playlistRepository = get(),
            // Spoiler Guard state — the core:data single.
            spoilerGuardRepository = get(),
            // Hidden Content state — the core:data single.
            hiddenContentRepository = get(),
            // Arr progress/import pickup — the core:data single.
            arrProgressStore = get(),
        )
    }
    // #147 merge: Collection/Person VMs left commonMain when their closure
    // reached MediaDownloadActions (core:data jvmShared) — defs live here and
    // in desktopDetailsPlatformModule now, the DetailViewModel precedent.
    viewModel {
        CollectionDetailViewModel(
            detailFeed = get(),
            collectionOperations = get(),
            userDataChanges = get(),
            userDataMutator = get(),
            imageUrlProvider = get(),
            artworkUrls = get(),
            mediaDownloadActions = get(),
            discover = get(),
            requestSupport = get(),
            tmdbApiClient = get(),
        )
    }
    viewModel {
        PersonDetailViewModel(
            detailFeed = get(),
            userDataChanges = get(),
            libraryApiClient = get(),
            userDataMutator = get(),
            imageUrlProvider = get(),
            artworkUrls = get(),
            mediaDownloadActions = get(),
            projections = get(),
            discover = get(),
            requestSupport = get(),
            tmdbApiClient = get(),
            wikidataRoutes = get(),
        )
    }
}

/**
 * Android actual of the trailer-host seam: verbatim delegation to legacy
 * core:ui's WebView YouTube iframe player (the only consumer of it in the
 * repo; it stays legacy until a desktop embed story exists).
 */
@Composable
internal actual fun InlineTrailerPlayerHost(
    videoKey: String,
    modifier: Modifier,
    muted: Boolean,
    showControls: Boolean,
    autoplay: Boolean,
    focusable: Boolean,
    cropToFill: Boolean,
    onEmbedFailed: () -> Unit,
) {
    com.raulshma.jellyplay.core.ui.components.InlineTrailerPlayer(
        videoKey = videoKey,
        modifier = modifier,
        muted = muted,
        showControls = showControls,
        autoplay = autoplay,
        focusable = focusable,
        cropToFill = cropToFill,
        onEmbedFailed = onEmbedFailed,
    )
}

/**
 * Android actual of the ambient-clip seam: a `TextureView` whose
 * `SurfaceTexture` is bound to the process-wide AmbientVideoPlayer single
 * (feature/home's `AmbientHeroVideoSurface` twin — the same start/stop
 * driver shape, url-guarded so a superseded hero's dispose cannot kill the
 * mounted clip).
 */
@Composable
internal actual fun AmbientThemeVideoSurface(url: String, modifier: Modifier) {
    val player = koinInject<AmbientVideoPlayer>()
    val currentPlayer by rememberUpdatedState(player)
    var surfaceTexture by remember { mutableStateOf<SurfaceTexture?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            TextureView(context).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
                        surfaceTexture = texture
                    }

                    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit

                    override fun onSurfaceTextureDestroyed(destroyedTexture: SurfaceTexture): Boolean {
                        surfaceTexture = null
                        return true
                    }

                    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                }
            }
        },
    )

    LaunchedEffect(url, surfaceTexture) {
        val texture = surfaceTexture
        if (texture == null) {
            currentPlayer.stop(url)
            return@LaunchedEffect
        }
        val surface = Surface(texture)
        try {
            currentPlayer.start(url, surface)
            awaitCancellation()
        } finally {
            currentPlayer.stop(url)
            surface.release()
        }
    }
}

/**
 * Android/TV carries the full notification stack — the ⋮ menu's notify
 * entry and the upcoming rows' bell render here.
 */
internal actual val platformHasNotificationStack: Boolean = true

@Composable
internal actual fun rememberNotificationPermissionRequest(onAlertsGranted: () -> Unit): (NotificationAction) -> Unit {
    val context = LocalContext.current
    val activity = androidx.activity.compose.LocalActivity.current
    val security = koinInject<SecurityStore>()
    val scope = rememberCoroutineScope()
    val onGranted by rememberUpdatedState(onAlertsGranted)
    var pending by rememberSaveable { mutableStateOf<NotificationAction?>(null) }
    var dialog by rememberSaveable { mutableStateOf<NotificationStep?>(null) }
    val permission = Manifest.permission.POST_NOTIFICATIONS
    fun enabled() = NotificationManagerCompat.from(context).areNotificationsEnabled()
    fun finish(granted: Boolean) {
        val alerts = pending == NotificationAction.ENABLE_ALERTS
        pending = null
        if (alerts && granted) onGranted()
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        finish(granted && enabled())
    }
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        finish(enabled())
    }
    if (dialog != null) {
        val explain = dialog == NotificationStep.EXPLAIN
        val dismiss = { dialog = null; finish(false) }
        AlertDialog(
            onDismissRequest = dismiss,
            text = { Text(stringResource(Res.string.detail_alert_permission_reason)) },
            confirmButton = {
                TextButton(onClick = {
                    dialog = null
                    if (explain) launcher.launch(permission)
                    else settings.launch(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName))
                }) {
                    Text(stringResource(if (explain) Res.string.detail_alert_continue else Res.string.detail_alert_settings))
                }
            },
            dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(Res.string.detail_cancel)) } },
        )
    }
    return remember(context, activity, launcher, settings, security, scope) {
        request@{ action ->
            if (pending != null) return@request
            pending = action
            scope.launch {
                val missing = Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
                val step = notificationStep(
                    action, enabled() && !missing, missing,
                    requested = missing && security.notificationsRequested(),
                    showRationale = missing && activity?.shouldShowRequestPermissionRationale(permission) == true,
                )
                when (step) {
                    NotificationStep.PROCEED -> finish(true)
                    NotificationStep.SKIP -> finish(false)
                    NotificationStep.ASK -> {
                        security.markNotificationsRequested()
                        launcher.launch(permission)
                    }
                    NotificationStep.EXPLAIN, NotificationStep.SETTINGS -> dialog = step
                }
            }
        }
    }
}
