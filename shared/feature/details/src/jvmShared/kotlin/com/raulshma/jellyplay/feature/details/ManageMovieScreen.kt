package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.designsystem.theme.settingsSwitchColors
import com.raulshma.jellyplay.core.model.arr.ArrMinimumAvailability
import com.raulshma.jellyplay.core.model.arr.ArrMovieResolution
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.JellyPlayLoadingIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.LoadingScreen
import com.raulshma.jellyplay.core.ui.components.StatusPill
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.util.formatFileSize
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_min_announced
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_min_in_cinemas
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_min_pre_release
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_min_released
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_minimum_availability
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_monitored
import com.raulshma.jellyplay.feature.details.generated.resources.detail_arr_quality_profile
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_folder
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_no_file
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_not_tracked
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_refresh
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_search
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_movie_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_status_downloaded
import com.raulshma.jellyplay.feature.details.generated.resources.detail_manage_status_missing
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Full-screen Radarr movie management: file status, monitored
 * switch, quality-profile + minimum-availability pickers, and the
 * Search / Refresh & scan commands — the single-movie twin of
 * [ManageSeriesScreen].
 */
@Composable
fun ManageMovieScreen(
    itemId: String,
    onBack: () -> Unit,
    viewModel: ManageMovieViewModel = koinViewModel(),
) {
    LaunchedEffect(itemId) { viewModel.onEvent(ManageMovieUiEvent.Load(itemId)) }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val backgroundColorState = rememberScreenBackgroundColorState()
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current
    val contentPad = adaptiveInfo.contentPadding(isTv)
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.messages.collect { message ->
            when (message) {
                is ManageMovieMessage.Text -> snackbarHostState.showSnackbar(message.text)
            }
        }
    }

    val title = uiState.movie?.title?.takeIf { it.isNotBlank() }
        ?: stringResource(Res.string.detail_manage_movie_title)

    Box(Modifier.fillMaxSize()) {
        JellyPlayScreenScaffold(
            title = title,
            onBack = onBack,
            backgroundColorState = backgroundColorState,
            actions = {
                if (uiState.busyAction != null) {
                    JellyPlayLoadingIndicator(
                        modifier = Modifier.size(20.dp).padding(end = 8.dp),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
        ) { innerPadding ->
            FadeThroughAnimatedContent(
                targetState = when {
                    uiState.isLoading && uiState.movie == null -> "loading"
        uiState.error != null && uiState.movie == null -> "error"
        uiState.movie == null -> "missing"
        else -> "content"
            },
                label = "managemovie",
            ) { extracted ->
            when (extracted) {
                "loading" -> LoadingScreen()
                "error" -> ErrorScreen(
                    message = uiState.error.orEmpty(),
                    onRetry = { viewModel.onEvent(ManageMovieUiEvent.Load(itemId)) },
                )
                "missing" -> ErrorScreen(
                    message = stringResource(Res.string.detail_manage_movie_not_tracked),
                )
                else -> ManageMovieContent(
                    state = uiState,
                    contentPad = contentPad,
                    bottomPad = innerPadding.calculateBottomPadding(),
                    onToggleMonitored = { viewModel.onEvent(ManageMovieUiEvent.ToggleMonitored(it)) },
                    onSetQualityProfile = { viewModel.onEvent(ManageMovieUiEvent.SetQualityProfile(it)) },
                    onSetMinimumAvailability = {
                        viewModel.onEvent(ManageMovieUiEvent.SetMinimumAvailability(it))
                    },
                    onSearchMovie = { viewModel.onEvent(ManageMovieUiEvent.SearchMovie) },
                    onRefreshAndScan = { viewModel.onEvent(ManageMovieUiEvent.RefreshAndScan) },
                )
            }
            }
        }

        com.raulshma.jellyplay.core.ui.components.JellyPlaySnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 80.dp),
        )
    }
}

@Composable
private fun ManageMovieContent(
    state: ManageMovieUiState,
    contentPad: androidx.compose.ui.unit.Dp,
    bottomPad: androidx.compose.ui.unit.Dp,
    onToggleMonitored: (Boolean) -> Unit,
    onSetQualityProfile: (Int) -> Unit,
    onSetMinimumAvailability: (ArrMinimumAvailability) -> Unit,
    onSearchMovie: () -> Unit,
    onRefreshAndScan: () -> Unit,
) {
    val movie: ArrMovieResolution = state.movie ?: return
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = contentPad),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            top = 16.dp,
            bottom = bottomPad + 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Card(
                shape = ShapeCache.smooth12,
                colors = settingsGroupCardColors(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusPill(
                            text = stringResource(
                                if (movie.hasFile) {
                                    Res.string.detail_manage_status_downloaded
                                } else {
                                    Res.string.detail_manage_status_missing
                                },
                            ),
                            color = if (movie.hasFile) StatusColors.success else StatusColors.pending,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (movie.hasFile) {
                                listOfNotNull(movie.quality, movie.fileSizeBytes?.let { formatFileSize(it) })
                                    .joinToString(" · ")
                            } else {
                                stringResource(Res.string.detail_manage_movie_no_file)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    movie.path?.let { path ->
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(Res.string.detail_manage_movie_folder),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = path,
                            style = LocalThemeAppearance.current.monoStyleOr(
                                MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            ),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.detail_arr_monitored),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                Switch(colors = settingsSwitchColors(), checked = movie.monitored, onCheckedChange = onToggleMonitored)
            }
        }

        if (state.qualityProfiles.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ManageMovieFieldLabel(Res.string.detail_arr_quality_profile)
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        state.qualityProfiles.forEach { profile ->
                            FilterChip(
                                colors = houseFilterChipColors(),
                                selected = movie.qualityProfileId == profile.id,
                                onClick = { onSetQualityProfile(profile.id) },
                                label = { Text(profile.name) },
                            )
                        }
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ManageMovieFieldLabel(Res.string.detail_arr_minimum_availability)
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ArrMinimumAvailability.entries.forEach { availability ->
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = movie.minimumAvailability == availability,
                            onClick = { onSetMinimumAvailability(availability) },
                            label = { Text(stringResource(minimumAvailabilityLabel(availability))) },
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilledTonalButton(
                    onClick = onSearchMovie,
                    enabled = state.busyAction == null,
                    shape = ShapeCache.smooth12,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(Res.string.detail_manage_movie_search))
                }
                FilledTonalButton(
                    onClick = onRefreshAndScan,
                    enabled = state.busyAction == null,
                    shape = ShapeCache.smooth12,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(Res.string.detail_manage_movie_refresh))
                }
            }
        }
    }
}

@Composable
private fun ManageMovieFieldLabel(labelRes: StringResource) {
    Text(
        text = stringResource(labelRes),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun minimumAvailabilityLabel(availability: ArrMinimumAvailability): StringResource = when (availability) {
    ArrMinimumAvailability.ANNOUNCED -> Res.string.detail_arr_min_announced
    ArrMinimumAvailability.IN_CINEMAS -> Res.string.detail_arr_min_in_cinemas
    ArrMinimumAvailability.RELEASED -> Res.string.detail_arr_min_released
    ArrMinimumAvailability.PRE_RELEASE -> Res.string.detail_arr_min_pre_release
}
