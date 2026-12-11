package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.MetadataEditorRepository
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.model.IdentifyItemType
import com.raulshma.jellyplay.core.model.IdentifyQuery
import com.raulshma.jellyplay.core.model.IdentifyResult
import com.raulshma.jellyplay.core.model.LibraryFilters
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.MetadataRefreshOption
import com.raulshma.jellyplay.core.model.toRefreshParams
import com.raulshma.jellyplay.core.ui.viewmodel.runBusyAction
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_identify_applied
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_identify_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_merge_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_merge_started
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_refresh_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_refresh_started
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_split_failed
import com.raulshma.jellyplay.feature.details.generated.resources.detail_msg_split_started
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns the admin metadata-maintenance concerns for the detail screen (the ⋮
 * menu's "Refresh metadata" + "Identify" entries). One helper for both: they
 * share the collaborator set (editor repository, auth stream, session,
 * message channel) and the ownership ratchet keeps the VM at one seam for
 * the feature.
 *
 * A plain helper constructed by the VM via [Factory], after the
 * [WatchPartyActions] template — user-facing messages push through the shared
 * [messages] channel so the helper owns no channel of its own.
 *
 * The server enforces admin rights on these endpoints (403 for non-admins),
 * so the entry-point gate is [isAdmin] resolved off [AuthRepository.currentUser]
 * — the same seam the metadata editor uses — rather than a client capability.
 */
internal class MetadataAdminActions(
    private val scope: CoroutineScope,
    private val session: StateFlow<DetailSession?>,
    private val messages: MutableSharedFlow<DetailMessage>,
    private val strings: DetailStrings,
    private val editorRepository: MetadataEditorRepository,
    /** Same-name library search for the merge sheet's candidate rows. */
    private val libraryFeed: LibraryFeed,
    /** Invoked once after an accepted refresh so the screen re-fetches the
     * item snapshot and the new image tags reach the artwork (the refresh is
     * server-async — see [refreshScreenItem]). */
    private val onRefreshAccepted: () -> Unit,
    authRepository: AuthRepository,
) {
    /**
     * Bundles this helper's exclusive collaborators (the metadata-editor
     * repository, the library search and the auth stream) so they never
     * appear in the [DetailViewModel] constructor.
     */
    class Factory constructor(
        private val editorRepository: MetadataEditorRepository,
        private val libraryFeed: LibraryFeed,
        private val authRepository: AuthRepository,
    ) {
        fun create(
            scope: CoroutineScope,
            session: StateFlow<DetailSession?>,
            messages: MutableSharedFlow<DetailMessage>,
            strings: DetailStrings,
            onRefreshAccepted: () -> Unit,
        ): MetadataAdminActions = MetadataAdminActions(
            scope = scope,
            session = session,
            messages = messages,
            strings = strings,
            editorRepository = editorRepository,
            libraryFeed = libraryFeed,
            onRefreshAccepted = onRefreshAccepted,
            authRepository = authRepository,
        )
    }

    /**
     * Whether the signed-in user may run server-side metadata actions. A cold
     * flow — the VM folds it into the [DetailUiState] gate field in its init
     * collector; keeping a stateIn on the helper's scope would pin a
     * permanently-active sharing child to it.
     */
    val isAdmin: Flow<Boolean> = authRepository.currentUser
        .map { it?.isAdmin == true }
        .distinctUntilChanged()

    // ── Refresh metadata ─────────────────────────────────────────────────

    /**
     * Refreshes the session's current item with [option] on the server.
     * Fire-and-forget from the UI's standpoint — success/failure flow back as
     * one-shot messages. Refreshing a SERIES cascades to its episodes
     * server-side, which is the per-series bulk path.
     *
     * The refresh itself is server-async (the request is ACCEPTED, not
     * finished), so on acceptance one delayed [onRefreshAccepted] is scheduled
     * — late enough that a small item's refresh has landed, and the re-fetch
     * carries the new image tags. A newer refresh or scope cancellation
     * (leaving the screen) cancels the pending one.
     */
    fun refreshScreenItem(option: MetadataRefreshOption) {
        val itemId = session.value?.detail?.item?.id ?: return
        scope.launch {
            editorRepository.refreshItemMetadata(itemId, option.toRefreshParams()).onSuccess {
                messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_msg_refresh_started)))
                refreshReloadJob?.cancel()
                refreshReloadJob = scope.launch {
                    delay(MetadataEditorRepository.REFRESH_APPLY_DELAY_MS)
                    onRefreshAccepted()
                }
            }.onFailure {
                messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_msg_refresh_failed)))
            }
        }
    }

    private var refreshReloadJob: Job? = null

    // ── Identify (provider re-match, jellyfin-web parity) ────────────────

    private val _identifyState = MutableStateFlow(IdentifyUiState())

    /** Sheet-visible Identify state. `query == null` means the sheet is closed. */
    val identifyState: StateFlow<IdentifyUiState> = _identifyState.asStateFlow()

    /**
     * Opens the Identify sheet prefilled from the session's loaded item: name,
     * year, and the current provider ids (lowercase keys). Only Series and
     * Movie items can be identified in this version — other types no-op.
     */
    fun openIdentifyScreenItem() {
        val detail = session.value?.detail ?: return
        val item = detail.item
        val itemType = when (item.mediaType) {
            MediaType.SERIES -> IdentifyItemType.SERIES
            MediaType.MOVIE -> IdentifyItemType.MOVIE
            else -> return
        }
        _identifyState.value = IdentifyUiState(
            query = IdentifyQuery(
                itemId = item.id,
                itemType = itemType,
                name = item.name.orEmpty(),
                year = item.year,
                providerIds = detail.providerIds,
            ),
            // Monotonic across sheet opens: the screen's reload effect keys
            // on this counter, so resetting it here would mask the next
            // apply's bump whenever the previous value equaled it.
            appliedCount = _identifyState.value.appliedCount,
        )
    }

    /** Closes the Identify sheet and drops the search/apply ephemera. */
    fun dismissIdentify() {
        _identifyState.update { IdentifyUiState(appliedCount = it.appliedCount) }
    }

    /** Applies an edit to the Identify prefill (name / year / provider ids). */
    fun updateIdentifyQuery(update: (IdentifyQuery) -> IdentifyQuery) {
        _identifyState.update { current ->
            current.query?.let { current.copy(query = update(it)) } ?: current
        }
    }

    /** Runs the provider search with the current prefill. */
    fun searchIdentify() {
        val query = _identifyState.value.query ?: return
        if (_identifyState.value.isSearching) return
        scope.launch {
            runBusyAction(
                start = { _identifyState.update { it.copy(isSearching = true) } },
                action = { editorRepository.identifyRemoteSearch(query) },
                onSuccess = { results ->
                    _identifyState.update { it.copy(isSearching = false, results = results, hasSearched = true) }
                },
                onFailure = {
                    _identifyState.update { it.copy(isSearching = false, hasSearched = true) }
                    messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_msg_identify_failed)))
                },
                settle = { _identifyState.update { it.copy(isSearching = false) } },
            )
        }
    }

    /**
     * Applies [result] onto the item. On success the sheet closes, a
     * confirmation message is emitted and [IdentifyUiState.appliedCount]
     * increments so the screen reloads the item's (now server-refreshed)
     * metadata.
     */
    fun applyIdentify(result: IdentifyResult, replaceAllImages: Boolean) {
        val query = _identifyState.value.query ?: return
        if (_identifyState.value.isApplying) return
        scope.launch {
            runBusyAction(
                start = { _identifyState.update { it.copy(isApplying = true) } },
                action = { editorRepository.applyIdentifyResult(query.itemId, result, replaceAllImages) },
                onSuccess = {
                    messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_msg_identify_applied)))
                    _identifyState.update { it.copy(isApplying = false) }
                    dismissIdentify()
                    _identifyState.update { it.copy(appliedCount = it.appliedCount + 1) }
                },
                onFailure = {
                    _identifyState.update { it.copy(isApplying = false) }
                    messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_msg_identify_failed)))
                },
                settle = { _identifyState.update { it.copy(isApplying = false) } },
            )
        }
    }

    // ── Version group/split (jellyfin-web "Merge versions"/"Split versions") ──
    // Merge is driven from the CURRENT movie: the sheet lists the library's
    // other same-named movies (the split-apart versions) and every pick is
    // folded into the current item. Split tears the current merged item back
    // apart. Both mutate the library grid server-side, so each success bumps
    // [mutationCount] — the screen's reload trigger (the appliedCount
    // pattern) — alongside the one-shot confirmation message.

    private val _mergeState = MutableStateFlow(MergeVersionsUiState())

    /** Sheet-visible merge state. `candidates == null && !isLoading` means closed. */
    val mergeState: StateFlow<MergeVersionsUiState> = _mergeState.asStateFlow()

    /** Monotonic counter of successful merge/split mutations; the screen reloads the item on each bump. */
    private val _mutationCount = MutableStateFlow(0)
    val mutationCount: StateFlow<Int> = _mutationCount.asStateFlow()

    /**
     * Opens the merge sheet: searches the library for other MOVIES whose
     * name matches the current item (case/whitespace-insensitive — the shape
     * of split-apart versions) and hands them to the sheet as candidates.
     * The current item is the implicit merge target and is never listed.
     */
    fun openMergeVersions() {
        val detail = session.value?.detail ?: return
        val item = detail.item
        if (item.mediaType != MediaType.MOVIE) return
        _mergeState.value = MergeVersionsUiState(isLoading = true)
        scope.launch {
            runBusyAction(
                action = {
                    libraryFeed.search(
                        query = item.name,
                        filters = LibraryFilters(mediaTypes = listOf(MediaType.MOVIE)),
                        limit = 30,
                        startIndex = 0,
                    )
                },
                onSuccess = { page ->
                    val currentName = item.name.trim()
                    val candidates = page.items
                        .orEmpty()
                        .filter { it.id != item.id && it.name.trim().equals(currentName, ignoreCase = true) }
                    _mergeState.value = MergeVersionsUiState(candidates = candidates)
                },
                onFailure = {
                    _mergeState.value = MergeVersionsUiState(candidates = emptyList())
                },
                settle = {
                    if (_mergeState.value.isLoading) {
                        _mergeState.update { it.copy(isLoading = false) }
                    }
                },
            )
        }
    }

    /** Closes the merge sheet and drops its candidates/ephemera. */
    fun dismissMergeVersions() {
        _mergeState.value = MergeVersionsUiState()
    }

    /**
     * Merges [candidateIds] (plus the current item, the target) into one.
     * Fire-and-forget: the sheet closes immediately, the outcome flows back
     * as a message + the [mutationCount] reload bump.
     */
    fun mergeVersions(candidateIds: Set<String>) {
        val detail = session.value?.detail ?: return
        if (candidateIds.isEmpty()) return
        val ids = listOf(detail.item.id) + candidateIds
        _mergeState.update { it.copy(isMerging = true) }
        scope.launch {
            runBusyAction(
                action = { editorRepository.mergeVersions(ids) },
                onSuccess = {
                    messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_msg_merge_started)))
                    dismissMergeVersions()
                    _mutationCount.value += 1
                },
                onFailure = {
                    _mergeState.update { it.copy(isMerging = false) }
                    messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_msg_merge_failed)))
                },
                settle = { _mergeState.update { it.copy(isMerging = false) } },
            )
        }
    }

    /**
     * Splits the current version-merged item apart. Fire-and-forget like
     * [mergeVersions]; the item id changes server-side per former source, so
     * the reload lands the user back on the (new) primary entry.
     */
    fun splitScreenItem() {
        val itemId = session.value?.detail?.item?.id ?: return
        scope.launch {
            editorRepository.splitVersions(itemId)
                .onSuccess {
                    messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_msg_split_started)))
                    _mutationCount.value += 1
                }
                .onFailure {
                    messages.tryEmit(DetailMessage.Text(strings.get(Res.string.detail_msg_split_failed)))
                }
        }
    }
}

/** Identify-sheet visible state. `query == null` means the sheet is closed. */
@Immutable
internal data class IdentifyUiState(
    val query: IdentifyQuery? = null,
    val isSearching: Boolean = false,
    val hasSearched: Boolean = false,
    val results: List<IdentifyResult> = emptyList(),
    val isApplying: Boolean = false,
    /** Monotonic counter of successful applies; the screen reloads on each bump. */
    val appliedCount: Int = 0,
)

/**
 * Merge-versions sheet visible state. `candidates == null` means the sheet is
 * closed (never loaded); an empty list after loading renders the "no
 * candidates" empty state.
 */
@Immutable
internal data class MergeVersionsUiState(
    val isLoading: Boolean = false,
    val candidates: List<com.raulshma.jellyplay.core.model.MediaItem>? = null,
    val isMerging: Boolean = false,
)
