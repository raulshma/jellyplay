package com.raulshma.jellyplay.feature.details

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.model.PlaylistEntry

/**
 * One playlist occurrence selected for an edit, pinned to the snapshot it was
 * chosen from. Jellyfin edit tokens are not unique across duplicate rows, so
 * dispatch validates the occurrence's position, entry, and snapshot revision
 * instead of searching the list by token.
 */
@Immutable
data class PlaylistEditSelection(
    val entry: PlaylistEntry,
    val index: Int,
    val snapshotRevision: Long,
)

internal enum class PlaylistEditBlockReason {
    SnapshotPending,
    FilteredSnapshot,
    Busy,
    MissingToken,
    SharedToken,
    StaleSelection,
}

internal sealed interface PlaylistEditPlan {
    val selection: PlaylistEditSelection
    val entryId: String

    data class Move(
        override val selection: PlaylistEditSelection,
        override val entryId: String,
        val destinationIndex: Int,
        val entries: List<PlaylistEntry>,
        val interruptedSweep: Boolean,
    ) : PlaylistEditPlan

    data class Remove(
        override val selection: PlaylistEditSelection,
        override val entryId: String,
        val entries: List<PlaylistEntry>,
        val totalCount: Int,
        val interruptedSweep: Boolean,
    ) : PlaylistEditPlan
}

internal fun PlaylistEntriesState.editSelection(index: Int): PlaylistEditSelection? {
    val entry = entries.getOrNull(index) ?: return null
    return PlaylistEditSelection(entry = entry, index = index, snapshotRevision = snapshotRevision)
}

internal val PlaylistEntriesState.snapshotEditBlock: PlaylistEditBlockReason?
    get() = when {
        isMutating -> PlaylistEditBlockReason.Busy
        isCompleteSnapshot -> null
        phase is PlaylistEntriesPhase.Loaded -> PlaylistEditBlockReason.FilteredSnapshot
        else -> PlaylistEditBlockReason.SnapshotPending
    }

internal fun PlaylistEntriesState.editBlock(index: Int): PlaylistEditBlockReason? {
    snapshotEditBlock?.let { return it }
    val entry = entries.getOrNull(index) ?: return PlaylistEditBlockReason.StaleSelection
    val token = entry.playlistItemId?.takeIf { it.isNotBlank() }
        ?: return PlaylistEditBlockReason.MissingToken
    val occurrences = entries.count { it.playlistItemId == token }
    return if (occurrences > 1) PlaylistEditBlockReason.SharedToken else null
}

internal fun PlaylistEntriesState.planMove(
    selection: PlaylistEditSelection,
    newIndex: Int,
): PlaylistEditPlan.Move? {
    val token = selection.validTokenFor(this) ?: return null
    if (newIndex !in entries.indices || newIndex == selection.index) return null
    val reordered = entries.toMutableList().apply {
        add(newIndex, removeAt(selection.index))
    }
    return PlaylistEditPlan.Move(
        selection = selection,
        entryId = token,
        destinationIndex = newIndex,
        entries = reordered,
        interruptedSweep = phase is PlaylistEntriesPhase.Loading,
    )
}

internal fun PlaylistEntriesState.planRemove(
    selection: PlaylistEditSelection,
): PlaylistEditPlan.Remove? {
    val token = selection.validTokenFor(this) ?: return null
    val remaining = entries.toMutableList().apply { removeAt(selection.index) }
    return PlaylistEditPlan.Remove(
        selection = selection,
        entryId = token,
        entries = remaining,
        totalCount = (totalCount - 1).coerceAtLeast(remaining.size),
        interruptedSweep = phase is PlaylistEntriesPhase.Loading,
    )
}

private fun PlaylistEditSelection.validTokenFor(state: PlaylistEntriesState): String? {
    if (snapshotRevision != state.snapshotRevision) return null
    if (index !in state.entries.indices) return null
    if (state.entries[index] != entry) return null
    if (state.editBlock(index) != null) return null
    return entry.playlistItemId?.takeIf { it.isNotBlank() }
}

internal fun PlaylistEntriesState.applyMove(plan: PlaylistEditPlan.Move): PlaylistEntriesState =
    copy(
        entries = plan.entries,
        snapshotRevision = snapshotRevision + 1,
        isMutating = true,
    ).supersedeSweep()

internal fun PlaylistEntriesState.applyRemove(plan: PlaylistEditPlan.Remove): PlaylistEntriesState =
    copy(
        entries = plan.entries,
        totalCount = plan.totalCount,
        snapshotRevision = snapshotRevision + 1,
        isMutating = true,
    ).supersedeSweep()

internal fun PlaylistEntriesState.patchEntries(
    transform: (List<PlaylistEntry>) -> List<PlaylistEntry>,
): PlaylistEntriesState {
    val updated = transform(entries)
    return if (updated == entries) {
        this
    } else {
        copy(entries = updated, snapshotRevision = snapshotRevision + 1)
    }
}

internal fun List<PlaylistEntry>.destinationIndexFor(
    selection: PlaylistEditSelection,
): Int? {
    val matches = withIndex().filter { it.value == selection.entry }
    return matches.singleOrNull()?.index
}
