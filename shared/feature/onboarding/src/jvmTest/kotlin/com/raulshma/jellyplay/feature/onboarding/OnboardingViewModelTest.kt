package com.raulshma.jellyplay.feature.onboarding

import com.raulshma.jellyplay.core.datastore.PreferencesEditScope
import com.raulshma.jellyplay.core.datastore.PreferencesEditor
import com.raulshma.jellyplay.core.datastore.SeerrPreferencesStore
import com.raulshma.jellyplay.core.datastore.SeerrSecureCredentialsStore
import com.raulshma.jellyplay.core.datastore.UserPreferencesStore
import com.raulshma.jellyplay.core.datastore.appearance.AppearanceStore
import com.raulshma.jellyplay.core.datastore.audio.AudioStore
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsStore
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryStore
import com.raulshma.jellyplay.core.datastore.navigation.NavigationStore
import com.raulshma.jellyplay.core.datastore.playback.PlaybackStore
import com.raulshma.jellyplay.core.datastore.runtime.AppRuntimeStateStore
import com.raulshma.jellyplay.core.datastore.security.SecurityStore
import com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections
import com.raulshma.jellyplay.core.datastore.settings.PreferenceStores
import com.raulshma.jellyplay.core.datastore.subtitle.SubtitleLanguageStore
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerStore
import com.raulshma.jellyplay.core.model.ColorStyle
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.ContrastLevel
import com.raulshma.jellyplay.core.model.DownloadQuality
import com.raulshma.jellyplay.core.model.HomeMode
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.GestureMode
import com.raulshma.jellyplay.core.model.OnboardingPreferences
import com.raulshma.jellyplay.core.model.OrientationMode
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.StreamingQuality
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.model.ThemeMode
import com.raulshma.jellyplay.core.model.seerr.SeerrAuthMethod
import com.raulshma.jellyplay.core.model.seerr.SeerrPreferences
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import org.junit.Rule

/**
 * OnboardingViewModel coverage (requests/downloads conveyor test style — no
 * legacy suite existed): the wizard flow verbs — page-turn coercion into the
 * wizard bounds, flush-before-turn/exit through the real SeerrEditActions
 * debounce, exit semantics (skip / Start Watching complete + Complete, back
 * at page 0 abandons with no completion write, drag-settled turns ride the
 * same flush-and-set path) — the completion write through the real
 * PreferencesEditor (fire-and-forget edit over the owning
 * AppRuntimeStateStore), every store write the wizard's `edit { }` command
 * surfaces (appearance / home / navigation / playback / video / audio /
 * subtitle / downloads / security), and the Seerr credential fan-out (prefs store vs
 * secure-credentials store routing).
 *
 * The editor under test is REAL, built over a PreferencesEditScope of relaxed
 * store mocks on the test scheduler — that way `edit { appearance
 * .setThemeMode(DARK) }` is verified against appearance.setThemeMode(DARK)
 * through the actual edit{} launch, not against a mocked editor's shape.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OnboardingViewModelTest {

    // The ViewModel has no init-time coroutine work (both flows are plain
    // property assignments), but viewModelScope itself needs Main installed.
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var projections: PreferenceProjections
    private lateinit var seerrPreferencesStore: SeerrPreferencesStore
    private lateinit var seerrSecureCredentialsStore: SeerrSecureCredentialsStore

    // PreferencesEditScope stores behind the real editor (relaxed: the edit
    // block's Unit-returning suspend setters just need to be callable).
    private lateinit var playbackStore: PlaybackStore
    private lateinit var appearanceStore: AppearanceStore
    private lateinit var videoPlayerStore: VideoPlayerStore
    private lateinit var homeDiscoveryStore: HomeDiscoveryStore
    private lateinit var audioStore: AudioStore
    private lateinit var navigationStore: NavigationStore
    private lateinit var securityStore: SecurityStore
    private lateinit var subtitleStore: SubtitleLanguageStore
    private lateinit var downloadsStore: DownloadsStore
    private lateinit var appRuntimeStateStore: AppRuntimeStateStore

    private val onboardingPreferences = MutableStateFlow(OnboardingPreferences())
    private val seerrPreferences = MutableStateFlow(SeerrPreferences())

    @BeforeTest
    fun setUp() {
        projections = mockk()
        seerrPreferencesStore = mockk(relaxed = true)
        seerrSecureCredentialsStore = mockk(relaxed = true)
        playbackStore = mockk(relaxed = true)
        appearanceStore = mockk(relaxed = true)
        videoPlayerStore = mockk(relaxed = true)
        homeDiscoveryStore = mockk(relaxed = true)
        audioStore = mockk(relaxed = true)
        navigationStore = mockk(relaxed = true)
        securityStore = mockk(relaxed = true)
        subtitleStore = mockk(relaxed = true)
        downloadsStore = mockk(relaxed = true)
        appRuntimeStateStore = mockk(relaxed = true)

        every { projections.onboardingPreferences } returns onboardingPreferences
        every { seerrPreferencesStore.preferences } returns seerrPreferences
    }

    /**
     * Real editor over mocked stores. The editor's fire-and-forget scope is
     * the TestScope itself (NOT backgroundScope, whose tasks
     * advanceUntilIdle does not flush in this coroutines-test version) —
     * every edit{} launch is a scheduler task that advanceUntilIdle drains.
     */
    private fun TestScope.buildEditor() = PreferencesEditor(
        scope = this,
        editScope = PreferencesEditScope(
            stores = PreferenceStores(
                playback = playbackStore,
                videoPlayer = videoPlayerStore,
                // Stores the wizard never touches — relaxed filler for the
                // 20-store bundle.
                engine = mockk(relaxed = true),
                subtitle = subtitleStore,
                audio = audioStore,
                audioEffects = mockk(relaxed = true),
                audioCache = mockk(relaxed = true),
                appearance = appearanceStore,
                homeDiscovery = homeDiscoveryStore,
                library = mockk(relaxed = true),
                navigation = navigationStore,
                shortcuts = mockk(relaxed = true),
                downloads = downloadsStore,
                networkOffline = mockk(relaxed = true),
                notification = mockk(relaxed = true),
                syncPlayCast = mockk(relaxed = true),
                security = securityStore,
                experimental = mockk(relaxed = true),
                screensaver = mockk(relaxed = true),
                volumeProfile = mockk(relaxed = true),
            ),
            appRuntimeState = appRuntimeStateStore,
        ),
        store = mockk<UserPreferencesStore>(relaxed = true),
    )

    private fun TestScope.newViewModel() = OnboardingViewModel(
        projections = projections,
        seerrPreferencesStore = seerrPreferencesStore,
        seerrSecureCredentialsStore = seerrSecureCredentialsStore,
        editor = buildEditor(),
        seerrSecureWriteDispatcher = mainDispatcherRule.testDispatcher,
    )

    @Test
    fun `init exposes projected preferences and seerr flow`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        assertSame(onboardingPreferences, vm.preferences)
        assertSame(seerrPreferences, vm.seerrPreferences)
        assertEquals(0, vm.currentPage.value)
    }

    @Test
    fun `navigateToPage clamps targets into the wizard bounds`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.navigateToPage(-3)
        advanceUntilIdle()
        assertEquals(0, vm.currentPage.value)

        vm.navigateToPage(OnboardingStep.count + 5)
        advanceUntilIdle()
        assertEquals(OnboardingStep.count - 1, vm.currentPage.value)

        vm.navigateToPage(4)
        advanceUntilIdle()
        assertEquals(4, vm.currentPage.value)
    }

    @Test
    fun `startFresh rewinds the activity-scoped VM on a wizard re-entry`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        vm.navigateToPage(OnboardingStep.COMPLETION.index)
        advanceUntilIdle()
        assertEquals(OnboardingStep.COMPLETION.index, vm.currentPage.value)

        vm.startFresh()

        assertEquals(0, vm.currentPage.value)
    }

    @Test
    fun `exitWizard rewinds page truth for the next wizard visit`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        vm.navigateToPage(OnboardingStep.SEERR.index)
        advanceUntilIdle()

        vm.exitWizard(markComplete = true)
        advanceUntilIdle()

        assertEquals(0, vm.currentPage.value)
    }

    @Test
    fun `skip flushes a pending field write, completes, and signals Complete`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        // Typing on the Seerr step leaves a debounced write pending.
        vm.seerrEditActions.setApiKey("api-key")

        vm.exitWizard(markComplete = true)
        advanceUntilIdle()

        // The flush landed the pending write before the exit, and the
        // completion flag rode along.
        verify(exactly = 1) { seerrSecureCredentialsStore.setApiKey("api-key") }
        coVerify(exactly = 1) { appRuntimeStateStore.setOnboardingCompleted(true) }
        assertEquals(WizardExit.Complete, vm.exits.first())
    }

    @Test
    fun `exitWizard lands the pending field write BEFORE the completion write`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        val eventLog = mutableListOf<String>()
        coEvery { seerrSecureCredentialsStore.setApiKey(any()) } coAnswers {
            eventLog += "seerr"
            Unit
        }
        coEvery { appRuntimeStateStore.setOnboardingCompleted(any()) } coAnswers {
            eventLog += "completion"
            Unit
        }

        // Typing leaves a debounced write pending (300 ms out); the exit must
        // JOIN it before the completion write rides the same scheduler — a
        // regression that dropped the flush would land "completion" first
        // (the editor's write has no debounce delay to wait out).
        vm.seerrEditActions.setApiKey("api-key")
        vm.exitWizard(markComplete = true)
        advanceUntilIdle()

        assertEquals(listOf("seerr", "completion"), eventLog)
    }

    @Test
    fun `start watching from the completion page runs the same complete-and-exit choreography`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        vm.navigateToPage(OnboardingStep.COMPLETION.index)
        advanceUntilIdle()
        assertEquals(OnboardingStep.count - 1, vm.currentPage.value)
        vm.seerrEditActions.setPassword("pw")

        vm.exitWizard(markComplete = true)
        advanceUntilIdle()

        verify(exactly = 1) { seerrSecureCredentialsStore.setPassword("pw") }
        coVerify(exactly = 1) { appRuntimeStateStore.setOnboardingCompleted(true) }
        assertEquals(WizardExit.Complete, vm.exits.first())
    }

    @Test
    fun `back on a later page steps one page up without exiting`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        vm.navigateToPage(3)
        advanceUntilIdle()

        vm.onBack()
        advanceUntilIdle()

        assertEquals(2, vm.currentPage.value)
        coVerify(exactly = 0) { appRuntimeStateStore.setOnboardingCompleted(any()) }
    }

    @Test
    fun `back on the first page abandons — flush runs, completion never fires, Abandon exit`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        vm.seerrEditActions.setServerUrl("http://seerr.local")

        vm.onBack()
        advanceUntilIdle()

        // The flush landed the pending write; the completion flag was NOT
        // written — the wizard re-runs on the next gate pass.
        coVerify(exactly = 1) { seerrPreferencesStore.setServerUrl("http://seerr.local") }
        coVerify(exactly = 0) { appRuntimeStateStore.setOnboardingCompleted(any()) }
        assertEquals(WizardExit.Abandon, vm.exits.first())
    }

    @Test
    fun `drag-settled page turns ride the same flush-and-set path`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        vm.seerrEditActions.setEmail("user@example.com")

        vm.onPageSettled(OnboardingStep.SECURITY.index)
        advanceUntilIdle()

        assertEquals(OnboardingStep.SECURITY.index, vm.currentPage.value)
        coVerify(exactly = 1) { seerrPreferencesStore.setEmail("user@example.com") }
        coVerify(exactly = 0) { appRuntimeStateStore.setOnboardingCompleted(any()) }
    }

    @Test
    fun `a settled page the ViewModel already knows about is a no-op ack`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        vm.navigateToPage(2)
        advanceUntilIdle()

        vm.onPageSettled(2)
        advanceUntilIdle()

        // Same-page acks must not move state — this is the guard that keeps
        // the screen's settle collector and the turn collector from feeding
        // each other a loop.
        assertEquals(2, vm.currentPage.value)
        coVerify(exactly = 0) { appRuntimeStateStore.setOnboardingCompleted(any()) }
    }

    @Test
    fun `completeOnboarding persists the completion flag through the editor`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.completeOnboarding()
        advanceUntilIdle()

        coVerify(exactly = 1) { appRuntimeStateStore.setOnboardingCompleted(true) }
    }

    @Test
    fun `appearance delegations reach the appearance store`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.edit { it.appearance.setThemeMode(ThemeMode.DARK) }
        vm.edit { it.appearance.setDynamicTheming(true) }
        vm.edit { it.appearance.setOledMode(true) }
        vm.edit { it.appearance.setContrastLevel(ContrastLevel.HIGH) }
        vm.edit { it.appearance.setAccentColorSwatch("sunset") }
        vm.edit { it.appearance.setColorStyle(ColorStyle.VIBRANT) }
        vm.edit { it.appearance.setPerformanceMode(true) }
        advanceUntilIdle()

        coVerify(exactly = 1) { appearanceStore.setThemeMode(ThemeMode.DARK) }
        coVerify(exactly = 1) { appearanceStore.setDynamicTheming(true) }
        coVerify(exactly = 1) { appearanceStore.setOledMode(true) }
        coVerify(exactly = 1) { appearanceStore.setContrastLevel(ContrastLevel.HIGH) }
        coVerify(exactly = 1) { appearanceStore.setAccentColorSwatch("sunset") }
        coVerify(exactly = 1) { appearanceStore.setColorStyle(ColorStyle.VIBRANT) }
        coVerify(exactly = 1) { appearanceStore.setPerformanceMode(true) }
    }

    @Test
    fun `home and navigation delegations reach their owning stores`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        val sections = setOf(HomeSectionType.CONFIGURABLE.first())

        vm.edit { it.homeDiscovery.setHomeHeroEnabled(false) }
        vm.edit { it.homeDiscovery.setHomeMode(HomeMode.MUSIC) }
        vm.edit { it.homeDiscovery.setEnabledHomeSectionTypes(sections) }
        vm.edit { it.navigation.setNavBarShowLabels(false) }
        advanceUntilIdle()

        coVerify(exactly = 1) { homeDiscoveryStore.setHomeHeroEnabled(false) }
        coVerify(exactly = 1) { homeDiscoveryStore.setHomeMode(HomeMode.MUSIC) }
        coVerify(exactly = 1) { homeDiscoveryStore.setEnabledHomeSectionTypes(sections) }
        coVerify(exactly = 1) { navigationStore.setNavBarShowLabels(false) }
    }

    @Test
    fun `playback and video player delegations reach their owning stores`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.edit { it.playback.setPreferredPlayer(PlayerType.MPV) }
        vm.edit { it.playback.setStreamingQuality(StreamingQuality.FHD_1080P) }
        vm.edit { it.videoPlayer.setVideoSeekDurationMs(30_000L) }
        vm.edit { it.videoPlayer.setVideoGestureMode(GestureMode.NONE) }
        vm.edit { it.videoPlayer.setVideoDefaultOrientation(OrientationMode.SENSOR) }
        vm.edit { it.videoPlayer.setVideoAutoplayNext(false) }
        advanceUntilIdle()

        coVerify(exactly = 1) { playbackStore.setPreferredPlayer(PlayerType.MPV) }
        coVerify(exactly = 1) { playbackStore.setStreamingQuality(StreamingQuality.FHD_1080P) }
        coVerify(exactly = 1) { videoPlayerStore.setVideoSeekDurationMs(30_000L) }
        coVerify(exactly = 1) { videoPlayerStore.setVideoGestureMode(GestureMode.NONE) }
        coVerify(exactly = 1) { videoPlayerStore.setVideoDefaultOrientation(OrientationMode.SENSOR) }
        coVerify(exactly = 1) { videoPlayerStore.setVideoAutoplayNext(false) }
    }

    @Test
    fun `audio delegations reach the audio store`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.edit { it.audio.setAudioDefaultSpeed(1.5f) }
        vm.edit { it.audio.setAudioGaplessEnabled(false) }
        vm.edit { it.audio.setAudioCrossfadeDurationMs(5_000L) }
        vm.edit { it.audio.setAudioNormalizationEnabled(true) }
        vm.edit { it.audio.setAudioAutoplayNext(false) }
        advanceUntilIdle()

        coVerify(exactly = 1) { audioStore.setAudioDefaultSpeed(1.5f) }
        coVerify(exactly = 1) { audioStore.setAudioGaplessEnabled(false) }
        coVerify(exactly = 1) { audioStore.setAudioCrossfadeDurationMs(5_000L) }
        coVerify(exactly = 1) { audioStore.setAudioNormalizationEnabled(true) }
        coVerify(exactly = 1) { audioStore.setAudioAutoplayNext(false) }
    }

    @Test
    fun `subtitle delegations reach the subtitle store`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        val style = SubtitleStyle(fontSize = 32)

        vm.edit { it.subtitle.setSubtitleStyle(style) }
        vm.edit { it.subtitle.setPreferredSubtitleLanguage("de") }
        advanceUntilIdle()

        coVerify(exactly = 1) { subtitleStore.setSubtitleStyle(style) }
        coVerify(exactly = 1) { subtitleStore.setPreferredSubtitleLanguage("de") }
    }

    @Test
    fun `download delegations reach the downloads store`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.edit { it.downloads.setWifiOnlyDownloads(false) }
        vm.edit { it.downloads.setDownloadQuality(DownloadQuality.HIGH_1080P) }
        vm.edit { it.downloads.setSmartDownloadsEnabled(true) }
        vm.edit { it.downloads.setAutoDownloadMode(AutoDownloadMode.INSTANT) }
        advanceUntilIdle()

        coVerify(exactly = 1) { downloadsStore.setWifiOnlyDownloads(false) }
        coVerify(exactly = 1) { downloadsStore.setDownloadQuality(DownloadQuality.HIGH_1080P) }
        coVerify(exactly = 1) { downloadsStore.setSmartDownloadsEnabled(true) }
        coVerify(exactly = 1) { downloadsStore.setAutoDownloadMode(AutoDownloadMode.INSTANT) }
    }

    @Test
    fun `security delegations reach the security store and hashPin passes through`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()
        every { securityStore.hashPin("1234") } returns "hashed-1234"

        vm.edit { it.security.setPinLockEnabled(true) }
        vm.edit { it.security.setPinHash("hashed-1234") }
        vm.edit { it.security.setBiometricLockEnabled(true) }
        vm.edit { it.security.setAutoLockTimerMs(60_000L) }
        assertEquals("hashed-1234", vm.hashPin("1234"))
        advanceUntilIdle()

        coVerify(exactly = 1) { securityStore.setPinLockEnabled(true) }
        coVerify(exactly = 1) { securityStore.setPinHash("hashed-1234") }
        coVerify(exactly = 1) { securityStore.setBiometricLockEnabled(true) }
        coVerify(exactly = 1) { securityStore.setAutoLockTimerMs(60_000L) }
    }

    @Test
    fun `seerr preference setters fan out to the prefs store`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.seerrEditActions.setServerUrl("http://seerr.local")
        vm.seerrEditActions.setAuthMethod(SeerrAuthMethod.JELLYFIN)
        vm.seerrEditActions.setUsername("user")
        vm.seerrEditActions.setEmail("user@example.com")
        vm.seerrEditActions.setEnabled(true)
        vm.seerrEditActions.setSearchEnabled(true)
        vm.seerrEditActions.setRecommendationsEnabled(true)
        vm.seerrEditActions.setDiscoverEnabled(true)
        vm.seerrEditActions.setStreamingRegion("DE")
        vm.seerrEditActions.setDiscoverRegion("FR")
        // The per-keystroke field writes are debounced — run the typing pause
        // out on the virtual clock BEFORE disconnect, which cancels any write
        // still pending so it cannot resurrect cleared state.
        advanceUntilIdle()
        vm.seerrEditActions.disconnect()
        advanceUntilIdle()

        coVerify(exactly = 1) { seerrPreferencesStore.setServerUrl("http://seerr.local") }
        coVerify(exactly = 1) { seerrPreferencesStore.setAuthMethod(SeerrAuthMethod.JELLYFIN) }
        coVerify(exactly = 1) { seerrPreferencesStore.setUsername("user") }
        coVerify(exactly = 1) { seerrPreferencesStore.setEmail("user@example.com") }
        coVerify(exactly = 1) { seerrPreferencesStore.setEnabled(true) }
        coVerify(exactly = 1) { seerrPreferencesStore.setSearchEnabled(true) }
        coVerify(exactly = 1) { seerrPreferencesStore.setRecommendationsEnabled(true) }
        coVerify(exactly = 1) { seerrPreferencesStore.setDiscoverEnabled(true) }
        coVerify(exactly = 1) { seerrPreferencesStore.setStreamingRegion("DE") }
        coVerify(exactly = 1) { seerrPreferencesStore.setDiscoverRegion("FR") }
        coVerify(exactly = 1) { seerrPreferencesStore.disconnect() }
    }

    @Test
    fun `seerr credentials route to the secure credentials store`() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = newViewModel()

        vm.seerrEditActions.setApiKey("api-key")
        vm.seerrEditActions.setPassword("pw")
        advanceUntilIdle()

        verify(exactly = 1) { seerrSecureCredentialsStore.setApiKey("api-key") }
        verify(exactly = 1) { seerrSecureCredentialsStore.setPassword("pw") }
        assertTrue(vm.seerrPreferences.value.serverUrl.isEmpty())
    }
}
