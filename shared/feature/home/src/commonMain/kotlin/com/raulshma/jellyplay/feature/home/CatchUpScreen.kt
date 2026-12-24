package com.raulshma.jellyplay.feature.home

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.data.util.ArtworkUrls
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.CatchUpDeckFilters
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.PosterCard
import com.raulshma.jellyplay.core.ui.components.posterSharedElementKey
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.tv.CenteredBringIntoView
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.feature.home.generated.resources.Res
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_details
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_dismiss
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_empty
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_filter_movies
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_filter_shows
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_filter_unwatched
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_reload
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_season_cancel
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_season_option
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_season_picker_title
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_title
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_undo
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_watched
import com.raulshma.jellyplay.feature.home.generated.resources.catchup_watchlist
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Catch Up deck: one unwatched card at a time — Right/swipe-right
 * (or the Watched button) marks watched, Left dismisses, Up watchlists,
 * Down opens details, Backspace undoes. Filter chips resample the batch.
 */
@Composable
fun CatchUpScreen(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit = {},
    viewModel: CatchUpViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val artwork: ArtworkUrls = koinInject()
    val isTv = LocalTvMode.current

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.catchup_title),
        onBack = onBack,
        backgroundColorState = rememberScreenBackgroundColorState(),
    ) { innerPadding ->
        CenteredBringIntoView {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                val deck = state as? CatchUpUiState.Deck
                val filters = deck?.filters ?: CatchUpDeckFilters()

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = filters.includeMovies,
                        onClick = { viewModel.setFilters(filters.copy(includeMovies = !filters.includeMovies)) },
                        label = { Text(stringResource(Res.string.catchup_filter_movies)) },
                    )
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = filters.includeShows,
                        onClick = { viewModel.setFilters(filters.copy(includeShows = !filters.includeShows)) },
                        label = { Text(stringResource(Res.string.catchup_filter_shows)) },
                    )
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = filters.unwatchedOnly,
                        onClick = { viewModel.setFilters(filters.copy(unwatchedOnly = !filters.unwatchedOnly)) },
                        label = { Text(stringResource(Res.string.catchup_filter_unwatched)) },
                    )
                }

                val currentState = state
                FadeThroughAnimatedContent(
                    targetState = currentState,
                    contentKey = { it::class },
                    label = "catchUp",
                ) { face ->
                when (face) {
                    CatchUpUiState.Loading -> Text(
                        text = stringResource(Res.string.catchup_reload),
                        style = MaterialTheme.typography.bodyMedium,
                    )

                    CatchUpUiState.Exhausted -> {
                        Text(
                            text = stringResource(Res.string.catchup_empty),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        OutlinedButton(onClick = { viewModel.reload() }) {
                            Text(stringResource(Res.string.catchup_reload))
                        }
                    }

                    is CatchUpUiState.Deck -> {
                        val item = face.current
                        if (item != null) {
                            var dragX by remember(item.id) { mutableFloatStateOf(0f) }
                            FadeThroughAnimatedContent(targetState = item, label = "catchUpCard") { animatedItem ->
                            Box(
                                modifier = Modifier
                                    .width(if (isTv) 320.dp else 280.dp)
                                    .onKeyEvent { event ->
                                        if (event.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) {
                                            return@onKeyEvent false
                                        }
                                        when (event.key) {
                                            Key.DirectionRight -> { viewModel.onWatched(); true }
                                            Key.DirectionLeft -> { viewModel.onDismissed(); true }
                                            Key.DirectionUp -> { viewModel.onWatchlisted(); true }
                                            Key.DirectionDown -> { onOpenItem(animatedItem.id); true }
                                            Key.Backspace -> { viewModel.onUndo(); true }
                                            else -> false
                                        }
                                    }
                                    .pointerInput(animatedItem.id) {
                                        detectHorizontalDragGestures(
                                            onDragEnd = {
                                                val threshold = 240.dp.toPx()
                                                when {
                                                    dragX > threshold -> viewModel.onWatched()
                                                    dragX < -threshold -> viewModel.onDismissed()
                                                }
                                                dragX = 0f
                                            },
                                            onDragCancel = { dragX = 0f },
                                        ) { change, amount ->
                                            dragX += amount
                                            change.consume()
                                        }
                                    },
                            ) {
                                PosterCard(
                                    item = animatedItem,
                                    sharedElementKey = posterSharedElementKey(animatedItem.id),
                                    imageUrl = artwork.poster(animatedItem),
                                    fallbackUrls = remember(animatedItem.id) { listOf(artwork.backdrop(animatedItem)) },
                                    onClick = { onOpenItem(animatedItem.id) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(onClick = { viewModel.onDismissed() }) {
                                    Text(stringResource(Res.string.catchup_dismiss))
                                }
                                OutlinedButton(onClick = { viewModel.onWatchlisted() }) {
                                    Text(stringResource(Res.string.catchup_watchlist))
                                }
                                OutlinedButton(onClick = { onOpenItem(item.id) }) {
                                    Text(stringResource(Res.string.catchup_details))
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { viewModel.onUndo() }) {
                                    Text(stringResource(Res.string.catchup_undo))
                                }
                                Button(colors = primaryButtonColors(), onClick = { viewModel.onWatched() }) {
                                    Text(stringResource(Res.string.catchup_watched))
                                }
                            }
                            Text(
                                text = "${face.items.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                }
            }
        }
    }

    val deck = state as? CatchUpUiState.Deck
    val pickerItem = deck?.seasonPickerFor
    if (pickerItem != null) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelSeasonPicker() },
            title = { Text(stringResource(Res.string.catchup_season_picker_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    deck.seasonOptions.forEach { season ->
                        val seasonNumber = season.seasonNumber ?: return@forEach
                        TextButton(onClick = { viewModel.onSeasonChosen(seasonNumber) }) {
                            Text(stringResource(Res.string.catchup_season_option, seasonNumber))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { viewModel.cancelSeasonPicker() }) {
                    Text(stringResource(Res.string.catchup_season_cancel))
                }
            },
        )
    }
}
