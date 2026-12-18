package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Heart
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Star
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.ActivityEntry
import com.raulshma.jellyplay.core.model.ActivityKind
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.composables.icons.tabler.outline.Clock
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.tv.CenteredBringIntoView
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import com.raulshma.jellyplay.feature.home.generated.resources.Res
import com.raulshma.jellyplay.feature.home.generated.resources.activity_day_earlier
import com.raulshma.jellyplay.feature.home.generated.resources.activity_day_today
import com.raulshma.jellyplay.feature.home.generated.resources.activity_day_yesterday
import com.raulshma.jellyplay.feature.home.generated.resources.activity_empty
import com.raulshma.jellyplay.feature.home.generated.resources.activity_empty_title
import com.raulshma.jellyplay.feature.home.generated.resources.activity_favorited_message
import com.raulshma.jellyplay.feature.home.generated.resources.activity_reviewed_message
import com.raulshma.jellyplay.feature.home.generated.resources.activity_title
import com.raulshma.jellyplay.feature.home.generated.resources.activity_watched_message

/**
 * Household Activity Feed (Route.ActivityFeed): recent watched / favorited /
 * reviewed sightings across the household, grouped Today / Yesterday /
 * Earlier. Tapping a row opens the item's detail. Kind icons are colored
 * per event type (play = primary, heart = pink, star = amber).
 */
@Composable
fun ActivityFeedScreen(
    onBack: () -> Unit,
    onOpenItem: (String) -> Unit = {},
    viewModel: ActivityFeedViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val isTv = LocalTvMode.current
    val adaptiveInfo = LocalAdaptiveInfo.current

    val focusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(focusRequester = focusRequester, itemCount = 1, tag = "activity_feed_init")
    val scrollState = rememberLazyListState()

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.activity_title),
        onBack = onBack,
        backgroundColorState = rememberScreenBackgroundColorState(),
    ) { innerPadding ->
        CenteredBringIntoView {
            LazyColumn(
                state = scrollState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .tvFocusGroupRestorer()
                    .focusRequester(focusRequester),
                contentPadding = PaddingValues(
                    start = adaptiveInfo.contentPadding(isTv),
                    end = adaptiveInfo.contentPadding(isTv),
                    top = 8.dp,
                    bottom = adaptiveInfo.bottomPadding(isTv),
                ),
            ) {
                if (state.sections.isEmpty() && !state.loading) {
                    item(key = "activity-empty") {
                        // Centered empty state (V-10): the former bare
                        // top-left line left a near-total void below it.
                        ScreenEmptyState(
                            icon = Tabler.Outline.Clock,
                            title = stringResource(Res.string.activity_empty_title),
                            description = stringResource(Res.string.activity_empty),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                        )
                    }
                }
                state.sections.forEach { section ->
                    item(key = "activity-day-${section.bucket}") {
                        Text(
                            text = stringResource(
                                when (section.bucket) {
                                    ActivityDayBucket.TODAY -> Res.string.activity_day_today
                                    ActivityDayBucket.YESTERDAY -> Res.string.activity_day_yesterday
                                    ActivityDayBucket.EARLIER -> Res.string.activity_day_earlier
                                },
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                        )
                    }
                    items(section.entries, key = { entry -> entry.id }, contentType = { "activityRow" }) { entry ->
                        ActivityRow(
                            entry = entry,
                            onClick = { onOpenItem(entry.itemId) },
                        )
                    }
                }
            }
        }
    }
}

/** One sighting row: colored kind icon, "Name watched Title" line, optional detail (review stars). */
@Composable
private fun ActivityRow(
    entry: ActivityEntry,
    onClick: () -> Unit,
) {
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
    val author = entry.userName.takeIf { it.isNotBlank() } ?: entry.userId
    val (icon, color) = when (entry.kind) {
        ActivityKind.WATCHED -> Tabler.Outline.PlayerPlay to MaterialTheme.colorScheme.primary
        ActivityKind.FAVORITED -> Tabler.Outline.Heart to Color(0xFFEC407A)
        ActivityKind.REVIEWED -> Tabler.Outline.Star to Color(0xFFFFB300)
    }
    val message = stringResource(
        when (entry.kind) {
            ActivityKind.WATCHED -> Res.string.activity_watched_message
            ActivityKind.FAVORITED -> Res.string.activity_favorited_message
            ActivityKind.REVIEWED -> Res.string.activity_reviewed_message
        },
        author,
        entry.itemName.ifBlank { entry.itemId },
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth12)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .tvFocusIndicator(tvFocusState, ShapeCache.smooth12)
            .then(tvFocusState.focusModifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            entry.detail?.takeIf { it.isNotBlank() }?.let { detail ->
                Text(
                    text = "★ $detail",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
