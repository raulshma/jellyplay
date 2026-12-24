package com.raulshma.jellyplay.screensaver

import android.service.dreams.DreamService
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.data.util.ImageUrlProvider
import com.raulshma.jellyplay.core.designsystem.theme.appearance
import com.raulshma.jellyplay.core.designsystem.theme.applyCustomization
import com.raulshma.jellyplay.core.datastore.screensaver.ScreensaverSlice
import com.raulshma.jellyplay.core.datastore.screensaver.ScreensaverStore
import com.raulshma.jellyplay.core.model.DreamImage
import com.raulshma.jellyplay.core.model.performanceOverrides
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private class DreamLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    fun dispatchEvent(event: Lifecycle.Event) {
        lifecycleRegistry.handleLifecycleEvent(event)
    }

    fun performRestore() {
        savedStateController.performRestore(null)
    }
}

class JellyPlayDreamService : DreamService() {

    // Koin singles (Hilt removal): resolved lazily straight from
    // the application container, same deferred timing the EntryPoint-backed
    // fields had.
    private val koin by lazy { org.koin.mp.KoinPlatform.getKoin()!! }
    private val authRepository: AuthRepository by lazy { koin.get() }
    private val libraryApiClient: LibraryApiClient by lazy { koin.get() }
    private val imageUrlProvider: ImageUrlProvider by lazy { koin.get() }
    private val preferencesStore: ScreensaverStore by lazy { koin.get() }
    // The resolved performance posture's source (the dream provision seam
    // below folds it — see the setContent comment).
    private val appearanceStore: com.raulshma.jellyplay.core.datastore.appearance.AppearanceStore by lazy { koin.get() }
    private val imageProvider by lazy {
        DreamImageProvider(libraryApiClient, imageUrlProvider, applicationContext)
    }

    private val dreamLifecycle = DreamLifecycleOwner()

    // A fresh scope per dreaming window (created in onAttachedToWindow,
    // cancelled in onDetachedFromWindow AND onDestroy — the
    // JellyPlayTileService idiom): the scope lives exactly as long as the
    // dream's window is attached, so no SupervisorJob + main-dispatcher
    // association survives an attach cycle, and a re-attach never lands its
    // fetch on a cancelled scope. DECLARED FIX: the scope used to be a
    // construction-time field cancelled in onDetachedFromWindow with nothing
    // re-creating it — on instance reuse (detach → re-attach without
    // destroy) every subsequent fetchImages launch was a silent no-op on the
    // dead scope (blank/stale screensaver).
    private var dreamScope: CoroutineScope? = null
    private var images by mutableStateOf<List<DreamImage>>(emptyList())
    private var fetchJob: Job? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        dreamScope = scope
        isInteractive = false
        isFullscreen = true

        dreamLifecycle.performRestore()
        dreamLifecycle.dispatchEvent(Lifecycle.Event.ON_CREATE)
        dreamLifecycle.dispatchEvent(Lifecycle.Event.ON_START)
        dreamLifecycle.dispatchEvent(Lifecycle.Event.ON_RESUME)

        val composeView = ComposeView(this)
        composeView.setViewTreeLifecycleOwner(dreamLifecycle)
        composeView.setViewTreeSavedStateRegistryOwner(dreamLifecycle)
        setContentView(composeView)

        composeView.setContent {
            MaterialTheme {
                val prefs by preferencesStore.screensaver.collectAsState(
                    initial = com.raulshma.jellyplay.core.datastore.screensaver.ScreensaverSlice(),
                )
                // The dream's motion locals provider: a DreamService composes
                // OUTSIDE the activities' JellyPlayPreferenceTheme, so until the
                // resolved posture was provisioned here the motion-local gates
                // silently read their defaults (the screensaver honored neither
                // performance mode nor reduce motion). Fold the same posture the
                // provision seam folds (the ONE PerformanceConfigResolver call,
                // over the appearance slice's PerformancePosture) and publish the
                // resolved posture + its compat boolean projections, exactly like
                // the theme wrapper does — so the slideshow/Ken Burns gates
                // (screensaverMotion, reducedMotion) read the user's real posture.
                val appearance by appearanceStore.appearance.collectAsState(
                    initial = com.raulshma.jellyplay.core.datastore.appearance.AppearanceSlice(),
                )
                val perfConfig = androidx.compose.runtime.remember(
                    appearance.performanceLevel,
                    appearance.perfAnimations,
                    appearance.perfSharedElements,
                    appearance.perfNavTransitions,
                    appearance.perfImageDecodeCap,
                    appearance.perfImageCrossfade,
                    appearance.perfBlurhash,
                    appearance.perfQualityBadges,
                    appearance.perfAmbientHeroVideo,
                    appearance.perfBackdropBlur,
                    appearance.perfScreensaverMotion,
                    appearance.reduceMotionEnabled,
                ) {
                    com.raulshma.jellyplay.core.model.PerformanceConfigResolver.resolve(
                        level = appearance.performanceLevel,
                        reduceMotionEnabled = appearance.reduceMotionEnabled,
                        overrides = appearance.performanceOverrides(),
                    )
                }
                val themeAppearance = androidx.compose.runtime.remember(
                    appearance.themeVariant,
                    appearance.appearanceCornerRadius,
                    appearance.appearanceBorderStyle,
                    appearance.appearancePanelStyle,
                    appearance.appearanceSpacingScale,
                    appearance.appearanceElevation,
                    appearance.appearanceChipSelection,
                    appearance.appearanceMotionStyle,
                    appearance.appearanceMonoValues,
                    appearance.appearanceTitleWeight,
                    appearance.appearancePrimaryFill,
                ) {
                    com.raulshma.jellyplay.core.designsystem.theme.ThemeVariant
                        .fromId(appearance.themeVariant)
                        .appearance
                        .applyCustomization(
                            com.raulshma.jellyplay.core.model.AppearanceCustomization(
                                cornerRadius = appearance.appearanceCornerRadius,
                                borderStyle = appearance.appearanceBorderStyle,
                                panelStyle = appearance.appearancePanelStyle,
                                spacingScale = appearance.appearanceSpacingScale,
                                elevation = appearance.appearanceElevation,
                                chipSelection = appearance.appearanceChipSelection,
                                motionStyle = appearance.appearanceMotionStyle,
                                monoValues = appearance.appearanceMonoValues,
                                titleWeight = appearance.appearanceTitleWeight,
                                primaryFill = appearance.appearancePrimaryFill,
                            ),
                        )
                }
                androidx.compose.runtime.CompositionLocalProvider(
                    com.raulshma.jellyplay.core.designsystem.theme.LocalPerformanceConfig provides perfConfig,
                    com.raulshma.jellyplay.core.designsystem.theme.LocalPerformanceMode provides perfConfig.suppressAnimations,
                    com.raulshma.jellyplay.core.designsystem.theme.LocalReduceMotionEnabled provides appearance.reduceMotionEnabled,
                    com.raulshma.jellyplay.core.designsystem.theme.LocalReducedMotion provides perfConfig.reducedMotion,
                    com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance provides themeAppearance,
                ) {
                    DreamSlideshow(
                        images = images,
                        intervalMs = prefs.dreamSlideshowIntervalMs,
                        kenBurnsEnabled = prefs.dreamKenBurnsEnabled,
                        transitionStyle = prefs.dreamTransitionStyle,
                        showTitle = prefs.dreamShowTitle,
                        dimAfterMs = prefs.dreamDimAfterMs,
                        dimPercent = prefs.dreamDimPercent,
                    )
                }
            }
        }

        fetchImages()
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        if (images.size < 10) fetchImages()
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        fetchJob?.cancel()
    }

    override fun onDetachedFromWindow() {
        dreamLifecycle.dispatchEvent(Lifecycle.Event.ON_PAUSE)
        dreamLifecycle.dispatchEvent(Lifecycle.Event.ON_STOP)
        dreamLifecycle.dispatchEvent(Lifecycle.Event.ON_DESTROY)
        fetchJob?.cancel()
        fetchJob = null
        dreamScope?.cancel()
        dreamScope = null
        super.onDetachedFromWindow()
    }

    override fun onDestroy() {
        super.onDestroy()
        // DreamService instances are created/destroyed by the system; destroy
        // can land without a final onDetachedFromWindow, so the per-window
        // scope is cancelled here too (the JellyPlayTileService.onDestroy
        // idiom). A no-op after a full detach — both fields are already null.
        fetchJob?.cancel()
        fetchJob = null
        dreamScope?.cancel()
        dreamScope = null
    }

    private fun fetchImages() {
        fetchJob?.cancel()
        fetchJob = dreamScope?.launch {
            try {
                authRepository.restoreSession()
                val prefs = preferencesStore.screensaver.first()
                val fetched = imageProvider.fetchImages(
                    categories = prefs.dreamImageCategories,
                    count = 25,
                    maxParentalRating = prefs.dreamMaxParentalRating,
                )
                images = fetched
                if (fetched.size > 3) {
                    imageProvider.prefetchImages(fetched.take(3).map { it.imageUrl })
                }
            } catch (_: Exception) {
                images = emptyList()
            }
        }
    }
}
