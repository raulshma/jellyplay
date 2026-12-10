package com.raulshma.jellyplay.feature.music

import com.raulshma.jellyplay.core.data.playback.InstantMixOutcome
import com.raulshma.jellyplay.core.data.playback.InstantMixState
import com.raulshma.jellyplay.core.data.playback.InstantMixStateHolder
import com.raulshma.jellyplay.core.model.UserDataChange
import com.raulshma.jellyplay.core.ui.message.UiMessage
import com.raulshma.jellyplay.core.ui.viewmodel.DeferredFetchCoordinator
import com.raulshma.jellyplay.core.ui.viewmodel.DeferredUserDataRefresher
import com.raulshma.jellyplay.core.ui.viewmodel.MutableComposeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The shared chassis of the album and artist detail screens: the whole
 * load lifecycle around one all-or-nothing content aggregate `C`, plus the
 * instant-mix choreography over it. The two hosts used to hand-copy this
 * mirror — a [DeferredFetchCoordinator] mirrored into Compose-state getters
 * (spinner, content, load error), an [InstantMixStateHolder] folded into the
 * same one `error` field — so the host owns it once here and each ViewModel
 * supplies only its genuine divergences as adapters:
 *
 *  - [fetch] — the whole-aggregate fetch (album: detail+tracks; artist:
 *    name+albums), throwing on any failed half so the coordinator's
 *    all-or-nothing publish policy holds identically (see
 *    [DeferredFetchCoordinator]).
 *  - [loadErrorLabel] — the fallback text for a load failure whose cause
 *    carried no message ("Failed to load album" / "Failed to load artist").
 *  - [startMix] — the holder's mix-start seam, adapted per host exactly as
 *    before (the album passes its fallback name through to the facade; the
 *    artist calls the facade with no fallback).
 *  - [mixFallbackName] — resolves the fallback name handed to [startMix]
 *    from the currently shown [content] at mix-start time (the album reads
 *    its detail item's name; the artist stays null — the former
 *    `track.album` fallback was a no-op, see the artist host).
 *
 * The music home is deliberately NOT on this chassis: its `Unit` content,
 * loud partial-section publish, quiet offline gate and past-the-gate error
 * reset stay hand-rolled in `MusicHomeViewModel` (see the coordinator's
 * class doc).
 *
 * User-data changes while another screen is up only mark the host stale;
 * the single silent forced reload fires when the screen is next entered
 * (see [DeferredUserDataRefresher]) — never mid-scroll. The back-stack
 * re-entry guard and its reload-after-failure re-arm live in
 * [DeferredFetchCoordinator.load], unchanged.
 */
internal class MusicDetailHost<C>(
    scope: CoroutineScope,
    userDataChanges: Flow<UserDataChange>,
    fetch: suspend (id: String, force: Boolean) -> C,
    loadErrorLabel: String,
    startMix: suspend (seedItemId: String, fallbackName: String?) -> InstantMixOutcome,
    private val mixFallbackName: (C?) -> String?,
) {

    private val fetchCoordinator = DeferredFetchCoordinator<String, C>(
        userDataChanges = userDataChanges,
        scope = scope,
        fetch = fetch,
    )

    val deferredRefresher: DeferredUserDataRefresher get() = fetchCoordinator.deferredRefresher

    // Compose state (not StateFlow) so the plain getters the screens read
    // during composition are snapshot-observed — the same split the two
    // hosts hand-rolled before this extraction (see GeneratedPlaylistState).
    private val _content = MutableComposeState<C?>(null)

    /** The last published content aggregate: null until the first successful load. */
    val content: C? get() = _content.value

    // StateFlow twin of [content], written in the same collector iteration
    // as the Compose state below so flow observers (the album's tracks
    // projection) flip on exactly the dispatch the on-screen content does —
    // no earlier, no later than the hand-rolled `_tracks.set(...)` did.
    private val _contentFlow = MutableStateFlow<C?>(null)
    val contentFlow: StateFlow<C?> = _contentFlow.asStateFlow()

    private val _isLoading = MutableComposeState(true)
    val isLoading: Boolean get() = _isLoading.value

    // The load half of the screen's one error field, projected from the
    // coordinator state. The mix half lives beside it: a mix error can only
    // land over successfully loaded content (the mix button is unreachable
    // from the error screen), and a load error never coexists with a mix
    // error — so the fold never has to choose.
    private val _loadError = MutableComposeState<MixErrorMessage?>(null)
    private val _mixError = MutableComposeState<MixErrorMessage?>(null)
    val error: MixErrorMessage? get() = _mixError.value ?: _loadError.value

    // Instant-mix choreography (isStarting flag + first-track one-shot +
    // outcome → error mapping) lives in the shared holder; the host only
    // adapts the per-screen [startMix] seam and folds holder errors into
    // the screen's one `error` field (load and mix errors share it).
    private val instantMix = InstantMixStateHolder(
        scope = scope,
        startMix = startMix,
    )

    val mixState: StateFlow<InstantMixState> = instantMix.state

    val isStartingMix: Boolean get() = instantMix.state.value.isStarting
    val mixFirstTrackId: String? get() = instantMix.state.value.firstTrackId

    init {
        // The load-state projection: the screens read plain getters backed
        // by Compose state, so the coordinator's state flow is mirrored into
        // them (spinner, content, load error) — mechanically, with no
        // per-host publish decisions left in the ViewModels.
        scope.launch {
            fetchCoordinator.state.collect { st ->
                _content.value = st.value
                _contentFlow.value = st.value
                _isLoading.value = st.isLoading
                _loadError.value = st.error?.let { UiMessage.Raw(it.message ?: loadErrorLabel) }
            }
        }
        scope.launch {
            instantMix.errorFlow.collect { mixError -> _mixError.value = mixError.toMixErrorMessage() }
        }
    }

    /**
     * The loud entry — the screen's `LaunchedEffect`, the error screen's
     * retry. The back-stack re-entry guard (already-loaded content with no
     * failed loud load behind it no-ops; a failed one re-arms) lives in
     * [DeferredFetchCoordinator.load]; [force] is pull-to-refresh.
     */
    fun load(id: String, force: Boolean = false) {
        fetchCoordinator.load(id, force)
    }

    fun refresh(id: String) {
        load(id, force = true)
    }

    /**
     * Starts an instant mix seeded off [seedItemId], resolving the fallback
     * name from the currently shown [content] via [mixFallbackName] — read
     * at call time, exactly as the album host read its detail item's name.
     */
    fun startInstantMix(seedItemId: String) {
        instantMix.start(seedItemId, mixFallbackName(_content.value))
    }

    fun consumeMixEvent() {
        instantMix.consumeStartedEvent()
    }
}
