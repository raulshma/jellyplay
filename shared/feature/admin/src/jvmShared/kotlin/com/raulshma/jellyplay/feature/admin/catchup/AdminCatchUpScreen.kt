package com.raulshma.jellyplay.feature.admin.catchup

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_counts
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_empty
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_feed
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_filter_all
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_filter_dismissed
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_filter_watched
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_filter_watchlisted
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_search_hint
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_summary
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_top_dismissed
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_top_watched
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_catchup_top_watchlisted
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * Admin Catch Up activity: the household feed with
 * user/action/search filters plus the per-user Summary fence (totals +
 * top-15 titles per action).
 */
@Composable
fun AdminCatchUpScreen(
    onBack: () -> Unit,
    viewModel: AdminCatchUpViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_catchup_title),
        onBack = onBack,
        backgroundColorState = rememberScreenBackgroundColorState(),
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "summary-title") {
                Text(
                    text = stringResource(Res.string.admin_catchup_summary),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            val summary = state.summary
            if (summary != null) {
                items(summary.users, key = { "cu-${it.userId}" }) { user ->
                    Text(
                        text = stringResource(
                            Res.string.admin_catchup_counts,
                            user.userName,
                            user.watched,
                            user.dismissed,
                            user.watchlisted,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                item(key = "top-watched-title") {
                    Text(
                        text = stringResource(Res.string.admin_catchup_top_watched),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(summary.topWatched, key = { "tw-${it.itemId}" }) { title ->
                    Text("${title.count} · ${title.title}", style = MaterialTheme.typography.bodySmall)
                }
                item(key = "top-dismissed-title") {
                    Text(
                        text = stringResource(Res.string.admin_catchup_top_dismissed),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(summary.topDismissed, key = { "td-${it.itemId}" }) { title ->
                    Text("${title.count} · ${title.title}", style = MaterialTheme.typography.bodySmall)
                }
                item(key = "top-watchlisted-title") {
                    Text(
                        text = stringResource(Res.string.admin_catchup_top_watchlisted),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(summary.topWatchlisted, key = { "tl-${it.itemId}" }) { title ->
                    Text("${title.count} · ${title.title}", style = MaterialTheme.typography.bodySmall)
                }
            }

            item(key = "feed-title") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(Res.string.admin_catchup_feed),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = state.actionFilter == null,
                            onClick = { viewModel.setActionFilter(null) },
                            label = { Text(stringResource(Res.string.admin_catchup_filter_all)) },
                        )
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = state.actionFilter == CatchUpAction.WATCHED,
                            onClick = { viewModel.setActionFilter(CatchUpAction.WATCHED) },
                            label = { Text(stringResource(Res.string.admin_catchup_filter_watched)) },
                        )
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = state.actionFilter == CatchUpAction.DISMISSED,
                            onClick = { viewModel.setActionFilter(CatchUpAction.DISMISSED) },
                            label = { Text(stringResource(Res.string.admin_catchup_filter_dismissed)) },
                        )
                        FilterChip(
                            colors = houseFilterChipColors(),
                            selected = state.actionFilter == CatchUpAction.WATCHLISTED,
                            onClick = { viewModel.setActionFilter(CatchUpAction.WATCHLISTED) },
                            label = { Text(stringResource(Res.string.admin_catchup_filter_watchlisted)) },
                        )
                    }
                    OutlinedTextField(
                        value = state.search,
                        onValueChange = { viewModel.setSearch(it) },
                        label = { Text(stringResource(Res.string.admin_catchup_search_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        colors = houseTextFieldColors(),
                    )
                }
            }
            if (state.entries.isEmpty()) {
                item(key = "cu-empty") {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
                        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
                    ) {
                        Text(
                            text = stringResource(Res.string.admin_catchup_empty),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            items(state.entries, key = { "ce-${it.id}" }) { entry ->
                Text(
                    text = "${entry.userName} · ${entry.action.wireKey} · ${entry.itemName}",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item(key = "cu-bottom-spacer") {
                Text(text = "")
            }
        }
    }
}
