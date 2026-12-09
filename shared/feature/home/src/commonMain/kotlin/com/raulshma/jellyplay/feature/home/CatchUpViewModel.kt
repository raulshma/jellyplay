package com.raulshma.jellyplay.feature.home

import androidx.compose.runtime.Immutable
import com.raulshma.jellyplay.core.data.repository.CatchUpRepository
import com.raulshma.jellyplay.core.data.repository.UserDataMutator
import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.model.CatchUpDeckFilters
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.catchUpNeedsSeasonPicker
import com.raulshma.jellyplay.core.model.catchUpSeasonSelection
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Catch Up deck phases (sealed — no parked flags/messages per the state ratchet). */
@Immutable
sealed interface CatchUpUiState {
    @Immutable
    data object Loading : CatchUpUiState

    @Immutable
    data class Deck(
        val items: List<MediaItem>,
        val filters: CatchUpDeckFilters = CatchUpDeckFilters(),
        val seasonPickerFor: MediaItem? = null,
        val seasonOptions: List<MediaItem> = emptyList(),
        val lastAction: CatchUpAction? = null,
    ) : CatchUpUiState {
        val current: MediaItem? get() = items.firstOrNull()
    }

    /** The batch ran dry (all sampled items handled/dismissed) — reload samples again. */
    @Immutable
    data object Exhausted : CatchUpUiState
}

/** One undoable deck action (item + what was done + season ids for the picker path). */
private data class DeckHistoryEntry(
    val item: MediaItem,
    val action: CatchUpAction,
    val seasonIds: List<String> = emptyList(),
)

/**
 * Catch Up triage deck (Wave 4.3): samples unwatched batches (40) through
 * the repository, applies watched (with the ≥2-season picker)/dismissed/
 * watchlist actions against both Jellyfin user data and the plugin log,
 * and supports one-step-per-press undo stacks.
 */
class CatchUpViewModel(
    private val catchUpRepository: CatchUpRepository,
    private val userDataMutator: UserDataMutator,
) : JellyPlayViewModel() {

    private val _state = MutableStateFlow<CatchUpUiState>(CatchUpUiState.Loading)
    val state: StateFlow<CatchUpUiState> = _state.asStateFlow()

    private val history = mutableListOf<DeckHistoryEntry>()
    private var filters = CatchUpDeckFilters()

    init {
        scope.launch { loadDeck() }
    }

    fun setFilters(next: CatchUpDeckFilters) {
        filters = next
        scope.launch { loadDeck() }
    }

    fun reload() {
        scope.launch { loadDeck() }
    }

    fun onWatched() {
        val deck = _state.value as? CatchUpUiState.Deck ?: return
        val item = deck.current ?: return
        if (item.mediaType == MediaType.SERIES) {
            scope.launch {
                val seasons = catchUpRepository.seasonsOf(item.id).getOrDefault(emptyList())
                    .filter { (it.seasonNumber ?: 0) > 0 }
                    .sortedBy { it.seasonNumber ?: 0 }
                val current = _state.value as? CatchUpUiState.Deck ?: return@launch
                if (catchUpNeedsSeasonPicker(item, seasons.size)) {
                    _state.value = current.copy(seasonPickerFor = item, seasonOptions = seasons)
                } else {
                    markWatched(item, emptyList())
                }
            }
        } else {
            scope.launch { markWatched(item, emptyList()) }
        }
    }

    /** Season picker choice: mark seasons 1..upTo watched, record once, advance. */
    fun onSeasonChosen(upToSeason: Int) {
        val deck = _state.value as? CatchUpUiState.Deck ?: return
        val item = deck.seasonPickerFor ?: return
        val chosen = deck.seasonOptions
            .filter { (it.seasonNumber ?: 0) in catchUpSeasonSelection(upToSeason) }
            .sortedBy { it.seasonNumber ?: 0 }
        scope.launch {
            chosen.forEach { season ->
                userDataMutator.setSeasonPlayed(item.id, season.id, played = true)
            }
            catchUpRepository.record(item.id, CatchUpAction.WATCHED, item.name)
            history += DeckHistoryEntry(item, CatchUpAction.WATCHED, chosen.map { it.id })
            advance(CatchUpAction.WATCHED)
        }
    }

    fun cancelSeasonPicker() {
        val deck = _state.value as? CatchUpUiState.Deck ?: return
        _state.value = deck.copy(seasonPickerFor = null, seasonOptions = emptyList())
    }

    fun onDismissed() {
        val deck = _state.value as? CatchUpUiState.Deck ?: return
        val item = deck.current ?: return
        scope.launch {
            catchUpRepository.record(item.id, CatchUpAction.DISMISSED, item.name)
            history += DeckHistoryEntry(item, CatchUpAction.DISMISSED)
            advance(CatchUpAction.DISMISSED)
        }
    }

    fun onWatchlisted() {
        val deck = _state.value as? CatchUpUiState.Deck ?: return
        val item = deck.current ?: return
        scope.launch {
            userDataMutator.setFavorite(item.id)
            catchUpRepository.record(item.id, CatchUpAction.WATCHLISTED, item.name)
            history += DeckHistoryEntry(item, CatchUpAction.WATCHLISTED)
            advance(CatchUpAction.WATCHLISTED)
        }
    }

    fun onUndo() {
        val entry = history.removeLastOrNull() ?: return
        scope.launch {
            when (entry.action) {
                CatchUpAction.WATCHED -> {
                    if (entry.seasonIds.isEmpty()) {
                        userDataMutator.setPlayed(entry.item.id, played = false)
                    } else {
                        entry.seasonIds.forEach { seasonId ->
                            userDataMutator.setSeasonPlayed(entry.item.id, seasonId, played = false)
                        }
                    }
                }
                CatchUpAction.WATCHLISTED -> userDataMutator.setFavorite(entry.item.id)
                CatchUpAction.DISMISSED -> Unit
            }
            catchUpRepository.undo()
            val deck = _state.value as? CatchUpUiState.Deck
            val items = listOf(entry.item) + (deck?.items.orEmpty().filter { it.id != entry.item.id })
            _state.value = CatchUpUiState.Deck(
                items = items,
                filters = filters,
                lastAction = entry.action,
            )
        }
    }

    private suspend fun markWatched(item: MediaItem, seasonIds: List<String>) {
        userDataMutator.setPlayed(item.id, played = true)
        catchUpRepository.record(item.id, CatchUpAction.WATCHED, item.name)
        history += DeckHistoryEntry(item, CatchUpAction.WATCHED, seasonIds)
        advance(CatchUpAction.WATCHED)
    }

    private fun advance(action: CatchUpAction) {
        val deck = _state.value as? CatchUpUiState.Deck ?: return
        val remaining = deck.items.drop(1)
        _state.value = if (remaining.isEmpty()) {
            CatchUpUiState.Exhausted
        } else {
            deck.copy(items = remaining, seasonPickerFor = null, seasonOptions = emptyList(), lastAction = action)
        }
    }

    private suspend fun loadDeck() {
        _state.value = CatchUpUiState.Loading
        val items = catchUpRepository.sampleDeck(filters).getOrDefault(emptyList())
        _state.value = if (items.isEmpty()) {
            CatchUpUiState.Exhausted
        } else {
            CatchUpUiState.Deck(items = items, filters = filters)
        }
    }
}
