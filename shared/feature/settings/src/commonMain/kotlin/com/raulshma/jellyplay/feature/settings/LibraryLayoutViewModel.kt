package com.raulshma.jellyplay.feature.settings

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.concurrency.RefreshEpoch
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.data.repository.PlaylistRepository
import com.raulshma.jellyplay.core.data.repository.toHomeLayoutConfig
import com.raulshma.jellyplay.core.datastore.PreferencesEditor
import com.raulshma.jellyplay.core.datastore.PreferencesJson
import com.raulshma.jellyplay.core.model.HomeLayoutConfig
import com.raulshma.jellyplay.core.model.HomeLayoutPreset
import com.raulshma.jellyplay.core.model.HomeSectionType
import com.raulshma.jellyplay.core.model.LibraryFolder
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.PinnedHomeSection
import com.raulshma.jellyplay.core.model.PinnedSectionType
import com.raulshma.jellyplay.core.model.SearchResult
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** A browseable, pinnable option surfaced in the "Add pinned section" picker. */
@Immutable
data class PinnableOption(
    val sourceId: String,
    val title: String,
    val subtitle: String? = null,
)

class LibraryLayoutViewModel(
    private val homeDiscoveryStore: com.raulshma.jellyplay.core.datastore.home.HomeDiscoveryStore,
    private val editor: PreferencesEditor,
    private val libraryFeed: LibraryFeed,
    /** The SearchResult-shaped reads (the layout preview's items query — off the union). */
    private val libraryApiClient: LibraryApiClient,
    private val playlistRepository: PlaylistRepository,
) : JellyPlayViewModel() {

    /**
     * Narrow slice of just the pinned home-sections list. Collecting this (rather
     * than the whole home-discovery slice) means the pinned-sections screen
     * recomposes only when the pinned list changes.
     */
    val pinnedHomeSectionsFlow: StateFlow<List<PinnedHomeSection>> =
        homeDiscoveryStore.homeDiscovery
            .map { it.pinnedHomeSections }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Slice of the per-library disabled-section map. The configure-libraries
     * screen recomposes only when the map changes.
     */
    val libraryHomeSectionOverridesFlow: StateFlow<Map<String, Set<HomeSectionType>>> =
        homeDiscoveryStore.homeDiscovery
            .map { it.libraryHomeSectionOverrides }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _libraryFolders = MutableStateFlow<List<LibraryFolder>>(emptyList())
    val libraryFolders: StateFlow<List<LibraryFolder>> = _libraryFolders.asStateFlow()

    var libraryError by composeState<String?>(null)
        private set

    init {
        loadLibraryFolders()
    }

    private fun loadLibraryFolders() {
        launch {
            libraryError = null
            libraryFeed.getLibraryFolders(force = false)
                .onSuccess { folders ->
                    _libraryFolders.value = folders.filter { it.collectionType != "music" }
                }
                .onFailure { error -> libraryError = error.message ?: error::class.simpleName }
        }
    }

    /**
     * Enables or disables a home sub-section ([type]) for a single library
     * ([libraryId]). Delegates to the store's section-prefs command — the
     * shared toggle/override algebra home's inline sheet also routes through.
     */
    fun setLibrarySectionEnabled(libraryId: String, type: HomeSectionType, enabled: Boolean) {
        launch { homeDiscoveryStore.setLibrarySectionVisible(libraryId, type, enabled) }
    }

    // ----- Pinned home sections -------------------------------------------

    var pinnedBrowseOptions by composeState<List<PinnableOption>>(emptyList())
        private set

    var pinnedBrowseLoading by composeState(false)
        private set

    var pinnedBrowseError by composeState<String?>(null)
        private set

    /**
     * The pinned-browse poke's epoch ([RefreshEpoch]): every
     * [loadPinnableOptions] (and [clearPinnedBrowse]) bumps it
     * synchronously, so a slower earlier type's landing cannot overwrite
     * the showing type's options/loading/error — the tracked-job cancel
     * alone does not cover a fetch that swallows cancellation.
     */
    private val pinnedBrowseEpoch = RefreshEpoch()

    private var pinnedBrowseJob: Job? = null

    val pinnedHomeSections: List<PinnedHomeSection>
        get() = homeDiscoveryStore.homeDiscovery.value.pinnedHomeSections

    fun addPinnedHomeSection(section: PinnedHomeSection) {
        editor.edit { homeDiscovery.addPinnedHomeSection(section) }
    }

    fun removePinnedHomeSection(sectionId: String) {
        editor.edit { homeDiscovery.removePinnedHomeSection(sectionId) }
    }

    fun setPinnedHomeSections(sections: List<PinnedHomeSection>) {
        editor.edit { homeDiscovery.setPinnedHomeSections(sections) }
    }

    /** Moves a pinned section from [from] to [to], clamped to valid bounds. */
    fun movePinnedHomeSection(from: Int, to: Int) {
        val current = homeDiscoveryStore.homeDiscovery.value.pinnedHomeSections.toMutableList()
        if (from !in current.indices || to !in current.indices) return
        val moved = current.removeAt(from)
        current.add(to, moved)
        setPinnedHomeSections(current)
    }

    /**
     * Loads the browseable list of pinnable sources for the given [type]. For
     * FAVORITES the list is a single sentinel option (favorites is a server-side
     * filter, not a discrete item) so the picker can confirm in one tap.
     */
    fun loadPinnableOptions(type: PinnedSectionType) {
        val epoch = pinnedBrowseEpoch.bump()
        pinnedBrowseJob?.cancel()
        pinnedBrowseJob = launch {
            if (pinnedBrowseEpoch.isCurrent(epoch)) {
                pinnedBrowseLoading = true
                pinnedBrowseError = null
            }
            val result = runCatchingRethrowingCancellation {
                when (type) {
                    PinnedSectionType.COLLECTION ->
                        libraryApiClient.getMediaItems(
                            filters = com.raulshma.jellyplay.core.model.LibraryFilters(
                                mediaTypes = listOf(MediaType.COLLECTION),
                            ),
                            limit = 100,
                        ).getOrDefault(SearchResult(emptyList(), 0, 0))
                            .items.map { PinnableOption(it.id, it.name) }

                    PinnedSectionType.PLAYLIST ->
                        playlistRepository.getPlaylists(limit = 100).getOrDefault(emptyList())
                            .map { PinnableOption(it.id, it.name, "${it.itemCount} items") }

                    PinnedSectionType.GENRE ->
                        libraryFeed.getGenres(parentId = null, force = false).getOrDefault(emptyList())
                            .map { PinnableOption(it.id, it.name) }

                    PinnedSectionType.STUDIO ->
                        libraryFeed.getStudios(parentId = null).getOrDefault(emptyList())
                            .map { PinnableOption(it.id, it.name) }

                    PinnedSectionType.FAVORITES ->
                        listOf(PinnableOption(
                            PinnedHomeSection.FAVORITES_SOURCE_ID,
                            "Favorites",
                            "All your favorited items",
                        ))
                }
            }
            result.onSuccess {
                if (pinnedBrowseEpoch.isCurrent(epoch)) {
                    pinnedBrowseOptions = it
                    pinnedBrowseLoading = false
                }
            }.onFailure { throwable ->
                if (pinnedBrowseEpoch.isCurrent(epoch)) {
                    pinnedBrowseOptions = emptyList()
                    pinnedBrowseError = throwable.message ?: throwable::class.simpleName
                    pinnedBrowseLoading = false
                }
            }
        }
    }

    fun clearPinnedBrowse() {
        // Bump first (synchronously): an in-flight fetch that later lands
        // must find itself stale against the cleared state below.
        pinnedBrowseEpoch.bump()
        pinnedBrowseJob?.cancel()
        pinnedBrowseOptions = emptyList()
        pinnedBrowseLoading = false
        pinnedBrowseError = null
    }

    // ----- Home layout presets (save / load / import / export / reset) ----

    /**
     * Slice of the saved layout presets — collected (not read via `.value`)
     * so save/delete/apply recompose the presets screen without an unrelated
     * recomposition trigger.
     */
    val homeLayoutPresetsFlow: StateFlow<List<HomeLayoutPreset>> =
        homeDiscoveryStore.homeDiscovery
            .map { it.homeLayoutPresets }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Whether the current layout mirrors to the Jellyfin server (the
     * autopush pref) — the presets screen's cheap "also on server" note; the
     * full server-state fetch lives on the sync controller.
     */
    val homeLayoutAutopushFlow: StateFlow<Boolean> =
        homeDiscoveryStore.homeDiscovery
            .map { it.homeLayoutAutopush }
            .distinctUntilChanged()
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    var presetImportError by composeState<String?>(null)
        private set

    /** Snapshots the current home-screen layout into a named preset and saves it. */
    @OptIn(kotlin.uuid.ExperimentalUuidApi::class)
    fun saveCurrentLayoutAsPreset(name: String, idOverride: String? = null) {
        val config = currentLayoutConfig()
        val preset = HomeLayoutPreset(
            id = idOverride ?: kotlin.uuid.Uuid.random().toString(),
            name = name.trim().ifBlank { "Preset" },
            config = config,
        )
        editor.edit { homeDiscovery.saveHomeLayoutPreset(preset) }
    }

    /**
     * Applies a preset's layout to the current preferences. ONE command:
     * the store's [applyLayout] — the same setter sequence the server-restore
     * action runs, so the two can never drift.
     */
    fun applyPreset(config: HomeLayoutConfig) {
        editor.edit { homeDiscovery.applyLayout(config) }
    }

    fun deleteHomeLayoutPreset(presetId: String) {
        editor.edit { homeDiscovery.deleteHomeLayoutPreset(presetId) }
    }

    /** Serializes a preset to a shareable pretty-printed JSON string. */
    fun exportPresetJson(preset: HomeLayoutPreset): String =
        PreferencesJson.export.encodeToString(HomeLayoutPreset.serializer(), preset)

    /** Serializes the *current* layout (without saving) for quick sharing. */
    fun exportCurrentLayoutJson(): String {
        val config = currentLayoutConfig()
        return PreferencesJson.export.encodeToString(HomeLayoutConfig.serializer(), config)
    }

    /**
     * Parses pasted/imported JSON. Accepts either a full [HomeLayoutPreset] or
     * a bare [HomeLayoutConfig]. Returns the parsed config (and optional name
     * when a full preset was supplied).
     */
    fun importPresetFromJson(
        raw: String,
        onResult: (Result<Pair<HomeLayoutConfig, String?>>) -> Unit,
    ) {
        launch {
            val result = runCatching {
                val text = raw.trim()
                val parser = PreferencesJson.import
                if (text.contains("\"config\"")) {
                    val preset = parser.decodeFromString<HomeLayoutPreset>(text)
                    preset.config to preset.name
                } else {
                    val config = parser.decodeFromString<HomeLayoutConfig>(text)
                    config to null
                }
            }
            presetImportError = result.exceptionOrNull()?.message
            onResult(result)
        }
    }

    fun clearPresetImportError() {
        presetImportError = null
    }

    /** Resets the home layout to factory defaults. */
    fun resetHomeLayout() {
        applyPreset(HomeLayoutConfig.DEFAULT)
    }

    /**
     * The slice→[HomeLayoutConfig] projection — the shared
     * [toHomeLayoutConfig] extension (the sync controller serializes the
     * exact same mapping, so an autopushed layout equals a shared preset).
     */
    private fun currentLayoutConfig(): HomeLayoutConfig =
        homeDiscoveryStore.homeDiscovery.value.toHomeLayoutConfig()
}
