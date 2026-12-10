package com.raulshma.jellyplay.feature.player.video.state

import kotlin.math.abs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Bounded, per-item seek-undo stack backing the `JUMP_LAST_POSITION` (`Z`)
 * action and the optional "Jump Back" player control button.
 *
 * Records the pre-seek position before any meaningful user-initiated jump
 * (delta >= [minJumpDeltaMs]), collapsing rapid consecutive jumps from nearly
 * the same origin ([dedupeWindowMs]), and clears automatically whenever the
 * active [itemId] changes. Popping walks backwards through prior positions
 * without re-pushing so repeated presses step back through history cleanly.
 */
internal class SeekHistoryStack(
    private val minJumpDeltaMs: Long = DEFAULT_MIN_JUMP_DELTA_MS,
    private val dedupeWindowMs: Long = DEFAULT_DEDUPE_WINDOW_MS,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    private data class StackState(
        val itemId: String? = null,
        val entries: List<Long> = emptyList(),
    )

    private val state = MutableStateFlow(StackState())
    private val _lastPositionMs = MutableStateFlow<Long?>(null)

    /** Most recent recorded pre-seek position, or null when the stack is empty. */
    val lastPositionMs: StateFlow<Long?> = _lastPositionMs.asStateFlow()

    /**
     * Records [fromMs] before seeking to [toMs] for [itemId]. Small adjustments
     * (e.g. frame steps) below [minJumpDeltaMs] are ignored.
     */
    fun recordSeek(itemId: String?, fromMs: Long, toMs: Long) {
        if (fromMs < 0L || toMs < 0L) return
        if (abs(toMs - fromMs) < minJumpDeltaMs) return
        var latest: Long? = null
        state.update { current ->
            val baseEntries = if (itemId != null && current.itemId != null && itemId != current.itemId) {
                emptyList()
            } else {
                current.entries
            }
            val nextItemId = itemId ?: current.itemId
            val last = baseEntries.lastOrNull()
            val nextEntries = if (last != null && abs(last - fromMs) < dedupeWindowMs) {
                baseEntries
            } else {
                val appended = baseEntries + fromMs
                if (appended.size > maxEntries) appended.drop(appended.size - maxEntries) else appended
            }
            latest = nextEntries.lastOrNull()
            StackState(itemId = nextItemId, entries = nextEntries)
        }
        _lastPositionMs.value = latest
    }

    /**
     * Pops and returns the most recent pre-seek position for [itemId], or null
     * when the stack is empty (or belongs to a different item).
     */
    fun pop(itemId: String?): Long? {
        var popped: Long? = null
        var remainingLast: Long? = null
        state.update { current ->
            if (itemId != null && current.itemId != null && itemId != current.itemId) {
                popped = null
                remainingLast = null
                StackState(itemId = itemId, entries = emptyList())
            } else if (current.entries.isEmpty()) {
                popped = null
                remainingLast = null
                current
            } else {
                popped = current.entries.last()
                val nextEntries = current.entries.dropLast(1)
                remainingLast = nextEntries.lastOrNull()
                current.copy(entries = nextEntries)
            }
        }
        _lastPositionMs.value = remainingLast
        return popped
    }

    /** Empties the stack (e.g. on item change or session reset). */
    fun clear() {
        state.value = StackState()
        _lastPositionMs.value = null
    }

    companion object {
        const val DEFAULT_MIN_JUMP_DELTA_MS: Long = 2_000L
        const val DEFAULT_DEDUPE_WINDOW_MS: Long = 1_500L
        const val DEFAULT_MAX_ENTRIES: Int = 20
    }
}
