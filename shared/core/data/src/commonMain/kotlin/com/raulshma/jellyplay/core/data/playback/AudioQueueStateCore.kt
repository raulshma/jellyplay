package com.raulshma.jellyplay.core.data.playback

import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.database.entity.AudioQueueStateEntity
import com.raulshma.jellyplay.core.model.PlaybackStartInfo
import kotlin.random.Random
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Deep module for the audio QUEUE-STATE CHASSIS — the ONE owner of the
 * state machine the desktop `DesktopAudioQueueManager` (core:data jvmMain)
 * previously inlined: the twelve playback [MutableStateFlow]s with their
 * Android-identical initial values, the [QueueUndoStack] wiring +
 * [QueueUndoEvent] publication, the advance/retreat/wrap/shuffle/restart
 * selection through [AudioQueuePolicy], and the item-transition
 * choreography (cursor write → [NowPlayingTracker] queue-item publish →
 * stop(prev) report → lyrics fetch → start(next) report → engine prepare
 * through [EngineDispatch]). The manager keeps what is genuinely
 * platform-side: engine lifecycle + observers (feeding [onEnginePlayingChanged]/
 * [onEngineError]/[onEngineEnded]), per-item resolution + next-item
 * prefetch (behind [EngineDispatch.prepare]), the effects push seam, the
 * A-B loop markers, the position ticker, queue persistence and teardown.
 *
 * This is the same fold shape the effects half already has
 * ([AudioEffectsStateCore]: state machine in commonMain, platform halves
 * carrying only their DSP/engine pushes) — COMPOSITION over the
 * [EngineDispatch] port rather than inheritance, because the queue
 * chassis's writes interleave with adapter-owned machinery (prefetch
 * invalidation, focus edges, effects context) that must stay
 * behind lambdas, not template hooks.
 *
 * ## Android adoption (second adapter)
 *
 * `AudioPlaybackManager` (androidMain) now adopts the core as well. The
 * structural difference from the desktop fold is playlist ownership: the
 * media3 PLAYER owns the playlist there (the queue list mirrors it), so
 * every adapter mutation is `state.<mutation>()` PLUS its per-mutation
 * player write (`addMediaItem(s)`, `removeMediaItem`, `moveMediaItem`,
 * `clearMediaItems` via [dispatch.stop], the rebuild in shuffle/undo) and
 * the pre-warm `queueLoadingJob` bail-outs stay adapter-side (the core
 * stays guard-free). The ONE chassis hook the adoption needed is
 * [reportsRideEngineTransition]: media3 reports every row change (seek-
 * driven skips, remove-current, rebuilds, natural auto-advance) through a
 * single `onMediaItemTransition` listener which is the adapter's transition
 * choreographer — so the chassis's built-in publish/report block must not
 * also run, or every core-driven transition double-reports.
 *
 * ## Desktop divergences encoded here (manager-KDoc table still applies)
 *
 *  - No `queueLoadingJob` guards — desktop's declared "pre-warm is
 *    next-item-only" divergence retired them; mutations are never blocked
 *    by a queue build.
 *  - [onQueueShapeInvalidated] fires where the desktop cleared its
 *    next-item prefetch; Android has no equivalent (no-op there).
 *  - The play session id is the stdlib multiplatform [Uuid] v4 string —
 *    the exact swap [AudioProgressReporter] made when it promoted to
 *    commonMain (identical session-id shape).
 *
 * Main-thread confined by contract (the [AudioQueueManager] thread
 * contract — same as [QueueUndoStack]); the adapter asserts its platform
 * main thread at every public entry and calls these bodies only from
 * there. Not thread-safe, by the same contract.
 */
@OptIn(ExperimentalUuidApi::class)
class AudioQueueStateCore(
    /** Launch target for the transition choreography's reporting block. */
    private val scope: CoroutineScope,
    /** start(next) reports ride it directly (stop(prev) rides [progressReporter]). */
    private val playbackRepository: PlaybackRepository,
    /** Transition-time lyrics fetch ([fetchLyrics] owns the mapping). */
    private val lyricsManager: AudioLyricsManager,
    /** stop(prev) reporting + synchronous session-id rotation on transitions. */
    private val progressReporter: AudioProgressReporter,
    /** The engine-command port — this core's only engine touch. */
    private val dispatch: EngineDispatch,
    /**
     * Live engine position, or null with no engine — the undo-snapshot and
     * skip-previous-restart reads (`engine?.currentPositionMs ?: published`).
     */
    private val enginePositionMs: () -> Long? = { null },
    /**
     * A queue SHAPE change landed (playQueue / append / remove / clear /
     * move / repeat flip / shuffle / undo restore): the desktop adapter
     * cancels its next-item prefetch here. Android-shaped adapters leave
     * the default.
     */
    private val onQueueShapeInvalidated: () -> Unit = {},
    /**
     * End of queue under repeat OFF — the adapter's end-of-episode hook
     * (desktop: sleep timer; Android: the same hook plus widget pushes).
     */
    private val onQueueExhausted: () -> Unit = {},
    /**
     * The shuffle FLAG flipped (after the write, before the reorder gate) —
     * the desktop adapter re-applies the current track's ReplayGain context
     * under the new order; Android passes fresh context at its apply sites
     * instead and leaves the default.
     */
    private val onShuffleModeChanged: () -> Unit = {},
    /**
     * playQueue reached its start item — the adapter's full user-play path
     * (resolve, detail publish, ticker/reporter start). Split out because
     * the play path is the most platform-divergent surface (desktop's
     * resolver + prefetch vs Android's browser + pre-warm).
     */
    private val onPlayRequested: (itemId: String) -> Unit = {},
    /**
     * Android-shaped adapters: media3 reports EVERY row change (seek-driven
     * skips, remove-current, playlist rebuilds, natural auto-advance) to one
     * Player.Listener `onMediaItemTransition`, which is the adapter's
     * transition choreographer (publish + stop/start reports + lyrics +
     * ReplayGain + auto-EQ, captured with the true previous item). When
     * true, [transitionTo] therefore runs ONLY the cursor write + [dispatch.prepare]
     * — the built-in publish/report block below is skipped so core-driven
     * transitions are choreographed exactly once, by the engine's own
     * transition event. The item claim ([currentItemId]) also stays
     * adapter-owned here: rotating it eagerly would corrupt the listener's
     * previous-item capture. Desktop keeps the default (false — built-in
     * block, byte-identical to the pre-hook fold).
     */
    private val reportsRideEngineTransition: Boolean = false,
) {

    // ── State cells: initial values identical to both twins' managers ──────
    // internal: same-module adopters (the jvmMain manager + jvmTest suites)
    // read the cells and — only where a choreography STAYS adapter-side —
    // write through the narrow commands below (restore / tick publish /
    // load-error / load-flag / park / crossfade duration), so every WRITE to
    // these cells has one core-side home; everyone else reads the read-only
    // flows below. The ONE declared exception is the Android adapter's
    // `_currentIndex` transition writes (the media3 transition-echo
    // reconciliation [reportsRideEngineTransition] declares), and the
    // jvmTest/androidHostTest seeds, which write the cells directly by the
    // same internal visibility.

    internal val _queue = MutableStateFlow<List<AudioQueueItem>>(emptyList())
    val queue: StateFlow<List<AudioQueueItem>> = _queue.asStateFlow()

    internal val _currentIndex = MutableStateFlow(-1)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    internal val _shuffleMode = MutableStateFlow(false)
    val shuffleMode: StateFlow<Boolean> = _shuffleMode.asStateFlow()

    /**
     * The `kotlin.random.Random` seed behind the CURRENT shuffle order
     * (the finamp pattern): written when a shuffle applies, cleared when
     * shuffle is undone, restored with [restorePersisted]. The persisted
     * queue rows already ARE the shuffled order — the seed's job is
     * reproducibility: re-applying it through [shuffleWithSeed] over the same
     * input order yields the exact same arrangement.
     */
    internal val _shuffleSeed = MutableStateFlow<Long?>(null)
    val shuffleSeed: StateFlow<Long?> = _shuffleSeed.asStateFlow()

    internal val _repeatMode = MutableStateFlow(AudioRepeatMode.OFF)
    val repeatMode: StateFlow<AudioRepeatMode> = _repeatMode.asStateFlow()

    internal val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    internal val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    internal val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    internal val _speed = MutableStateFlow(1.0f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    internal val _playbackError = MutableStateFlow<String?>(null)
    val playbackError: StateFlow<String?> = _playbackError.asStateFlow()

    internal val _isLoadingItem = MutableStateFlow(false)
    val isLoadingItem: StateFlow<Boolean> = _isLoadingItem.asStateFlow()

    internal val _crossfadeDurationMs = MutableStateFlow(0L)
    val crossfadeDurationMs: StateFlow<Long> = _crossfadeDurationMs.asStateFlow()

    private val _undoEvents = MutableSharedFlow<QueueUndoEvent>(extraBufferCapacity = 4)
    val undoEvents: SharedFlow<QueueUndoEvent> = _undoEvents.asSharedFlow()

    /**
     * Sole writer of the now-playing metadata — re-exposed (by reference,
     * through the adapter) exactly as both managers always did. The
     * transition path publishes via [NowPlayingTracker.publishQueueItem];
     * the adapter's play() detail path owns the one all-six-fields
     * [NowPlayingTracker.publishDetail] site.
     */
    internal val nowPlayingTracker = NowPlayingTracker()

    // ── Session cells (adapter reads/writes through these) ────────────────

    /**
     * The item the session is logically on (null = nothing claimed). Written
     * by the transition choreography and the adapter's play() path; read by
     * the adapter's lyrics apply + the progress reporter's providers.
     */
    internal var currentItemId: String? = null

    /**
     * Jellyfin play session id — rotated SYNCHRONOUSLY by the reporter's
     * stop paths, exactly like both managers' hand-rolled tails did.
     */
    internal var playSessionId: String = Uuid.random().toString()

    /** Skip-previous restart threshold (injectable; [AudioQueuePolicy] default). */
    internal var skipPreviousThresholdMs: Long = AudioQueuePolicy.SKIP_PREVIOUS_RESTART_THRESHOLD_MS

    // ── Private chassis cells ───────────────────────────────────────────────

    private val queueUndoStack = QueueUndoStack()

    private var unshuffledQueue: List<AudioQueueItem> = emptyList()

    // ── Narrow write commands (adapter-owned choreography, core-side writes) ─

    /**
     * Cold-start persistence restore — the ONE bulk write of the persisted
     * queue + state snapshot both managers' `start()`/restore paths used to
     * hand-roll cell-by-cell. An EMPTY [queue] writes nothing (the restored
     * queue only replaces the default when rows exist); a NULL [savedState]
     * leaves the five state cells untouched — both the historical guards.
     * Repeat mode decodes through [AudioRepeatMode.fromPersistedCode] here
     * (the persistence edge: corrupt values clamp into 0..2, the only
     * translation the sites performed). NOT a queue mutation: no undo
     * snapshot, no shape invalidation, no transition — a restore rehydrates
     * the last session, it does not change the current one.
     */
    internal fun restorePersisted(queue: List<AudioQueueItem>, savedState: AudioQueueStateEntity?) {
        if (queue.isNotEmpty()) {
            _queue.value = queue
        }
        savedState?.let { saved ->
            _currentIndex.value = saved.currentIndex
            _currentPosition.value = saved.currentPositionMs
            _repeatMode.value = AudioRepeatMode.fromPersistedCode(saved.repeatMode)
            _shuffleMode.value = saved.shuffleEnabled
            // Seed/flag consistency at the restore boundary: a seed only
            // means anything while shuffle is on (a legacy row — or a
            // shuffle flipped with no live engine, where the order never
            // changed — persists a null seed and stays null here).
            _shuffleSeed.value = saved.shuffleSeed.takeIf { saved.shuffleEnabled }
            _speed.value = saved.playbackSpeed
        }
    }

    /**
     * The position ticker's display write — applies a [AudioQueuePolicy
     * .positionTickPlan]'s position/duration publishes (null fields leave
     * their cell untouched, the plan's dedup contract). The adapters'
     * [AudioPositionTickLedger] keeps the `lastPublished*` dedup inputs in
     * sync from the same plan — this command writes only the chassis cells.
     */
    internal fun publishTick(plan: AudioQueuePolicy.PositionTickPlan) {
        plan.publishPositionMs?.let { _currentPosition.value = it }
        plan.publishDurationMs?.let { _duration.value = it }
    }

    /**
     * Load-path error publish (the play-path skeleton's failure/clear arms
     * and the per-item resolve failures). Null CLEARS — the successful-load
     * arm. Runtime engine errors keep their own fed mirror
     * ([onEngineError]); this is the loader's surface.
     */
    internal fun setLoadError(message: String?) {
        _playbackError.value = message
    }

    /**
     * Arms the play-path load: claims the session's item id and raises the
     * loading flag ([AudioPlayPath]'s synchronous prefix). The item claim
     * rides WITH the flag deliberately — every hand-written play() made the
     * two writes adjacent, and the claim must land before the async resolve
     * so the same-item fast path sees it.
     */
    internal fun beginItemLoad(itemId: String) {
        currentItemId = itemId
        _isLoadingItem.value = true
    }

    /** Disarms the play-path load (the skeleton's body tail — mirror order: adapter flag first). */
    internal fun endItemLoad() {
        _isLoadingItem.value = false
    }

    /**
     * Parks playback (isPlaying off, cursor/display untouched). The shared
     * "session is no longer producing audio" write behind the chassis's own
     * empty-park arms and the adapter's unresolvable-load park.
     */
    internal fun parkPlayback() {
        _isPlaying.value = false
    }

    /**
     * The crossfade-duration setting write (both managers' `setCrossfadeDurationMs`
     * body), returning the adapters' `cancelCrossfade` verdict: true arms the
     * cancel (the historical non-positive arm — `ms <= 0`, the adapters'
     * original `else` branch), false leaves any armed crossfade alone. The
     * Android adapter acts on the verdict with its crossfader; the desktop
     * adapter ignores it (no crossfader — its declared divergence). There is
     * deliberately NO gapless cell beside the crossfade cell: gapless-on is
     * exactly the crossfade-0 arm (see [setGaplessEnabled]) and the settings
     * preference (`audioGaplessEnabled`) stays the one gapless store.
     */
    internal fun setCrossfadeDurationMs(ms: Long): Boolean {
        _crossfadeDurationMs.value = ms
        return ms <= 0L
    }

    /**
     * The gapless setting write (both managers' `setGaplessEnabled` bodies).
     * Gapless ON folds into the crossfade cell's 0 arm and returns the
     * `cancelCrossfade` verdict true; gapless OFF writes nothing and returns
     * false (neither adapter has ever acted on the off arm beyond the now
     * deleted dead flag). The verdict is what the Android adapter cancels
     * its crossfade on; the desktop adapter ignores the return.
     */
    internal fun setGaplessEnabled(enabled: Boolean): Boolean {
        if (enabled) {
            _crossfadeDurationMs.value = 0L
        }
        return enabled
    }

    // ── Queue mutations (the AudioQueueManager choreography) ───────────────

    fun playQueue(items: List<AudioQueueItem>, startIndex: Int) {
        // A fresh queue invalidates any undo history from the previous queue.
        queueUndoStack.clear()
        onQueueShapeInvalidated()
        _queue.value = items
        _currentIndex.value = startIndex
        val item = items.getOrNull(startIndex) ?: return
        onPlayRequested(item.id)
    }

    fun addToQueue(item: AudioQueueItem) {
        onQueueShapeInvalidated()
        _queue.value = _queue.value + item
        // The engine append is playlist plumbing on Android; on desktop the
        // queue list is the single truth, so there is nothing else to do.
    }

    fun addToQueueAll(items: List<AudioQueueItem>) {
        if (items.isEmpty()) return
        onQueueShapeInvalidated()
        _queue.value = _queue.value + items
    }

    fun removeFromQueue(index: Int) {
        val q = _queue.value
        if (index < 0 || index >= q.size) return
        val removed = q[index]
        pushUndoSnapshot(QueueUndoEvent.ItemRemoved(removed))
        onQueueShapeInvalidated()
        val wasPlaying = index == _currentIndex.value
        _queue.value = q.toMutableList().apply { removeAt(index) }
        if (wasPlaying) {
            if (_queue.value.isNotEmpty()) {
                _currentIndex.value = _currentIndex.value.coerceAtMost(_queue.value.lastIndex)
                // Android: removeMediaItem(current) makes the shifted-in item
                // play (player transition reconciles); the desktop loads it.
                transitionTo(_currentIndex.value, startPositionMs = 0L)
            } else {
                _currentIndex.value = -1
                // Android: playlist emptied → player idle, metadata kept.
                dispatch.stop()
                parkPlayback()
            }
        } else if (index < _currentIndex.value) {
            _currentIndex.value -= 1
        }
    }

    fun clearQueue() {
        if (_queue.value.isEmpty()) return
        onQueueShapeInvalidated()
        pushUndoSnapshot(QueueUndoEvent.QueueCleared)
        _queue.value = emptyList()
        _currentIndex.value = -1
        // Android: clearMediaItems parks the player idle; metadata is kept.
        dispatch.stop()
        parkPlayback()
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        // Pure policy: bounds/no-op rejection, the reorder and the cursor
        // remap in one decision (never changes what is playing — pure state).
        val plan = AudioQueuePolicy.planMove(_queue.value, _currentIndex.value, fromIndex, toIndex) ?: return
        pushUndoSnapshot(QueueUndoEvent.ItemMoved(plan.movedItem))
        onQueueShapeInvalidated()
        _queue.value = plan.queue
        _currentIndex.value = plan.currentIndex
    }

    fun skipToNext() {
        val q = _queue.value
        if (q.isEmpty()) return
        // The advance/wrap rule (null = blocked: no undo snapshot, no
        // transition).
        val next = AudioQueuePolicy.nextIndex(_currentIndex.value, q.size, _repeatMode.value) ?: return
        pushUndoSnapshot(QueueUndoEvent.SkippedToNext)
        _currentIndex.value = next
        // Android: seekTo(next, 0) → transition reconciles + plays.
        transitionTo(next, startPositionMs = 0L)
    }

    fun skipToPrevious() {
        val q = _queue.value
        if (q.isEmpty()) return
        if (!dispatch.isLive) return
        // Shared restart threshold (strictly >): seek the CURRENT item to
        // zero, no cursor move, no undo snapshot.
        if (AudioQueuePolicy.skipsPreviousRestart(enginePositionMs() ?: 0L, skipPreviousThresholdMs)) {
            seekTo(0L)
            return
        }
        val prev = AudioQueuePolicy.previousIndex(_currentIndex.value, q.size, _repeatMode.value) ?: return
        pushUndoSnapshot(QueueUndoEvent.SkippedToPrevious)
        _currentIndex.value = prev
        transitionTo(prev, startPositionMs = 0L)
    }

    fun toggleShuffle() {
        val wasShuffled = _shuffleMode.value
        _shuffleMode.value = !wasShuffled
        // The ReplayGain ALBUM rule reads the shuffle flag — the adapter
        // re-applies the current track's context so the mode's zeroing
        // tracks the new order (Android passes isShuffled fresh into
        // applyReplayGain at every apply site instead).
        onShuffleModeChanged()
        // Android parity: `val player = exoPlayer ?: return` right after the
        // flag flip — without a live player only the FLAG changes; the queue
        // order and index are untouched until an engine exists.
        if (!dispatch.isLive) return
        onQueueShapeInvalidated()

        if (_shuffleMode.value) {
            // A fresh seed every enable: persisted alongside
            // shuffleEnabled so the exact arrangement is reproducible later.
            applySeededShuffle(seed = Random.nextLong())
        } else {
            val currentId = nowPlayingTracker.currentPlayingItemId.value
            val original = unshuffledQueue
            if (original.isNotEmpty()) {
                _queue.value = original
                val restoreIndex = original.indexOfFirst { it.id == currentId }.coerceAtLeast(0)
                // Known micro-divergence from Android: when the CURRENT item
                // was appended while shuffled (currentId absent from the
                // original order), legacy rebuilds the player playlist and
                // audibly switches to row 0 of the restored order, while this
                // chassis keeps the appended item playing under a cursor that
                // points at index 0. Index/data parity holds either way.
                _currentIndex.value = restoreIndex
                unshuffledQueue = emptyList()
            }
            // The seed's meaning dies with the shuffle (a null seed on a
            // restored row is the documented "not reproducible" state).
            _shuffleSeed.value = null
        }
    }

    /**
     * The deterministic re-shuffle: the exact enable-shuffle
     * choreography of [toggleShuffle] — flag on, context hook, gate, shape
     * invalidation, current-row-to-head reorder — driven by the caller's
     * [seed] instead of a fresh random one, and publishing it through
     * [shuffleSeed]. `Random(seed)` over the same input order reproduces the
     * exact arrangement, so a persisted seed can re-derive the order it was
     * saved with (a later re-shuffle cycle, or a restore on another host).
     */
    fun shuffleWithSeed(seed: Long) {
        if (!_shuffleMode.value) {
            _shuffleMode.value = true
            onShuffleModeChanged()
        }
        if (!dispatch.isLive) return
        onQueueShapeInvalidated()
        applySeededShuffle(seed)
    }

    /**
     * The enable-shuffle reorder body, shared byte-for-byte by
     * [toggleShuffle] (fresh random seed) and [shuffleWithSeed] (caller's
     * seed): backs up the unshuffled order, keeps the current row at the
     * head, shuffles the rest under `Random(seed)`, parks the cursor at 0.
     * Android rebuilds the player playlist at the current position; the
     * desktop keeps the same item playing — state-only.
     */
    private fun applySeededShuffle(seed: Long) {
        _shuffleSeed.value = seed
        val q = _queue.value
        val curIdx = _currentIndex.value
        unshuffledQueue = q
        if (q.size <= 1) return
        val current = q.getOrNull(curIdx)
        val others = q.filterIndexed { i, _ -> i != curIdx }.toMutableList()
        others.shuffle(Random(seed))
        _queue.value = if (current != null) listOf(current) + others else others
        _currentIndex.value = 0
    }

    fun cycleRepeatMode() {
        setRepeatMode(_repeatMode.value.next())
    }

    fun setRepeatMode(mode: AudioRepeatMode) {
        _repeatMode.value = mode
        // Repeat mode decides which row auto-advance plays next.
        onQueueShapeInvalidated()
    }

    fun setShuffleMode(enabled: Boolean) {
        if (_shuffleMode.value == enabled) return
        toggleShuffle()
    }

    fun playFromQueue(index: Int) {
        val q = _queue.value
        if (index < 0 || index >= q.size) return
        if (index == _currentIndex.value && dispatch.isLive) {
            // Android: seekTo(current, 0) restarts the same item, no reload.
            seekTo(0L)
            dispatch.play()
            return
        }
        _currentIndex.value = index
        transitionTo(index, startPositionMs = 0L)
    }

    // ── Transport chassis ───────────────────────────────────────────────────

    fun seekTo(positionMs: Long) {
        // Optimistic publish — same rationale as Android (the poll loop would
        // otherwise echo the position back up to 250 ms later).
        val clamped = positionMs.coerceAtLeast(0L)
        _currentPosition.value = clamped
        dispatch.seekTo(clamped)
    }

    fun changePlaybackSpeed(value: Float) {
        _speed.value = value
        dispatch.setPlaybackSpeed(value)
        // No crossfader to inform (desktop declared divergence; Android's
        // twin informs its crossfader adapter-side).
    }

    // ── Undo (QueueSnapshot publication) ───────────────────────────────────

    fun undoLastQueueOperation(): Boolean {
        val snapshot = queueUndoStack.pop() ?: return false
        applyQueueSnapshot(snapshot)
        return true
    }

    private fun pushUndoSnapshot(event: QueueUndoEvent) {
        queueUndoStack.push(
            QueueSnapshot(
                queue = _queue.value,
                currentIndex = _currentIndex.value,
                positionMs = enginePositionMs() ?: _currentPosition.value,
            ),
        )
        _undoEvents.tryEmit(event)
    }

    private fun applyQueueSnapshot(snapshot: QueueSnapshot) {
        onQueueShapeInvalidated()
        _queue.value = snapshot.queue
        _currentIndex.value = snapshot.currentIndex
        // Android: `if (player == null || snapshot.queue.isEmpty()) return` —
        // without a live engine there is NO seek/reconcile pass at all (the IO
        // media-item rebuild never runs either), so the flows land on the
        // snapshot verbatim rather than coercing a snapshotless cursor onto 0.
        if (!dispatch.isLive || snapshot.queue.isEmpty()) return
        // Android: setMediaItems(snapshot.queue, index, positionMs) — the
        // player jumps to the snapshot's item AT the snapshot's position, and
        // the resulting transition reconciles metadata + server reporting.
        val index = snapshot.currentIndex.coerceIn(0, snapshot.queue.lastIndex)
        transitionTo(index, startPositionMs = snapshot.positionMs)
    }

    // ── Engine event callbacks (adapter's observers feed these) ────────────

    /** The engine's isPlaying edge — the chassis mirrors it onto the flow. */
    fun onEnginePlayingChanged(playing: Boolean) {
        _isPlaying.value = playing
    }

    /** The engine's error surface (load + runtime errors share the flow). */
    fun onEngineError(message: String?) {
        _playbackError.value = message
    }

    /**
     * The engine's repeat-mode edge (the Android player listener's
     * `onRepeatModeChanged` — media3 is the source of truth when the user
     * changes repeat from a notification/controller and the player informs
     * us). Guarded by the caller: only a CHANGED value is forwarded.
     */
    fun onEngineRepeatModeChanged(mode: AudioRepeatMode) {
        _repeatMode.value = mode
    }

    /**
     * Track end. Android: under repeat ALL/ONE the player never reaches ENDED
     * (ALL wraps, ONE replays); mid-queue advances are ordinary transitions.
     * Desktop: the same outcomes, driven from the single-item engine's ENDED.
     * The advance/wrap decision is [AudioQueuePolicy.nextIndex].
     */
    fun onEngineEnded() {
        val q = _queue.value
        if (_repeatMode.value == AudioRepeatMode.ONE) {
            // RepeatOne: replay the same item — play() from ENDED seeks back
            // to 0 and unpauses (the keep-open replay path).
            dispatch.play()
            return
        }
        val next = AudioQueuePolicy.nextIndex(_currentIndex.value, q.size, _repeatMode.value)
        if (next != null) {
            transitionTo(next, startPositionMs = 0L)
        } else {
            // End of queue under repeat OFF — Android's STATE_ENDED path:
            // isPlaying off, index stays on the ended item, metadata kept.
            parkPlayback()
            onQueueExhausted()
        }
    }

    // ── Item-transition choreography ───────────────────────────────────────

    /**
     * The `onTrackTransitioned` mirror: reconcile index + metadata from the
     * queue item, report stop(prev) + start(next) to the server, fetch
     * lyrics, then hand the item to the adapter's [EngineDispatch.prepare].
     *
     * With no live engine this only updates the index — the exact Android
     * shape, where a null player means the seek never happens, so no player
     * transition (and therefore no metadata reconciliation) fires either.
     *
     * Under [reportsRideEngineTransition] (the Android adapter) the
     * choreography block is skipped entirely: the engine's own transition
     * event choreographs, so this is only cursor write + the player write.
     */
    private fun transitionTo(index: Int, startPositionMs: Long) {
        val item = _queue.value.getOrNull(index) ?: return
        _currentIndex.value = index
        if (!dispatch.isLive) return
        if (reportsRideEngineTransition) {
            dispatch.prepare(item, startPositionMs)
            return
        }

        val prevItemId = currentItemId
        val prevSessionId = playSessionId
        val prevPosTicks =
            AudioQueuePolicy.finalStopPositionTicks(
                positionMs = _currentPosition.value,
                durationMs = _duration.value,
            )

        currentItemId = item.id
        // Queue-item publish shape: five fields from the queue item, artistId
        // deliberately untouched (AudioQueueItem carries none — the tracker's
        // recorded divergence).
        nowPlayingTracker.publishQueueItem(item)

        scope.launch {
            progressReporter.reportStopped(prevItemId, prevSessionId, prevPosTicks)
            fetchLyrics(item)
            playbackRepository.reportPlaybackStart(
                PlaybackStartInfo(
                    itemId = item.id,
                    sessionId = playSessionId,
                    mediaSourceId = item.mediaSourceId,
                )
            )
        }
        dispatch.prepare(item, startPositionMs)
    }

    // ── Adapter-facing helpers (same-module choreography stays adapter-side) ─

    /** The row under the cursor, or null (nothing playing / cursor parked). */
    internal fun currentItemOrNull(): AudioQueueItem? = _queue.value.getOrNull(_currentIndex.value)

    /**
     * The out-of-queue play() append: the freshly-played item joins the tail
     * and the cursor jumps to it (the adapter's detail path builds the row).
     */
    internal fun appendPlayedItem(queueItem: AudioQueueItem) {
        _queue.value = _queue.value + queueItem
        _currentIndex.value = _queue.value.lastIndex
    }

    /**
     * Lyrics fetch for a queue item (the adapter's play() path passes the
     * resolved-track duration override; transitions pass none and fall back
     * to the row's duration).
     */
    internal fun fetchLyrics(
        item: AudioQueueItem,
        durationSecOverride: Double? = null,
    ) {
        lyricsManager.fetchLyrics(
            itemId = item.id,
            artistName = item.artist.takeIf { it.isNotBlank() },
            trackName = item.name,
            durationSec = durationSecOverride
                ?: item.durationMs.takeIf { it > 0 }?.let { it / 1000.0 },
        )
    }

    /**
     * Teardown display reset (the adapter calls it after releasing the
     * engine, before its lyrics reset): clears the session's item claim and
     * the five tracker display fields — artistId deliberately survives (the
     * tracker's recorded divergence — Android's stop behaves identically)
     * — then parks the playback display flows.
     */
    internal fun onEngineReleased() {
        currentItemId = null
        nowPlayingTracker.clear()
        _isPlaying.value = false
        _currentPosition.value = 0L
        _duration.value = 0L
    }
}
