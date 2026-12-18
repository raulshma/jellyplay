package com.raulshma.jellyplay.core.ui.components.seerr

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ChevronDown
import com.composables.icons.tabler.outline.ChevronUp
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromFeed
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromRowKind
import com.raulshma.jellyplay.core.model.seerr.SeerrMoreFromState
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_see_all
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_discover_movies
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_discover_tv
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_more_from_collection
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_seerr_more_from_name
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import org.jetbrains.compose.resources.stringResource

/** Fixed poster width for strip cards (the home rows size theirs from the layout). */
private val StripCardWidth = 132.dp

/**
 * The "More from…" strip: the categorized-discover rows a host
 * page (genre/tag studio, person, collection) binds via
 * `SeerrMoreFromStrip` (core:data). Renders nothing while hidden/loading —
 * the strip is garnish on the page, never a layout obligation. A tap opens
 * the Seerr detail (the host navigates); "See all" folds the state's preset
 * into the discover hub route.
 *
 * [initiallyCollapsed] folds the strip into a single heading badge (the
 * Library genre/tag sections, where the fixed full row crowded out the
 * actual items): the poster rows mount only on expand — animated in/out —
 * and the badge gives the way back. A feed change re-collapses.
 */
@Composable
fun SeerrMoreFromStrip(
    state: SeerrMoreFromState,
    onItemClick: (tmdbId: Int, mediaType: String) -> Unit,
    onSeeAll: (Route.SeerrDiscover) -> Unit = {},
    modifier: Modifier = Modifier,
    initiallyCollapsed: Boolean = false,
) {
    val ready = state as? SeerrMoreFromState.Ready ?: return
    var expanded by remember(ready.feed, initiallyCollapsed) {
        mutableStateOf(!initiallyCollapsed)
    }
    val rowsContent: @Composable () -> Unit = {
        Column {
            ready.rows.forEach { row ->
                if (ready.rows.size > 1) {
                    val label = when (row.kind) {
                        SeerrMoreFromRowKind.MOVIES -> stringResource(Res.string.core_ui_seerr_discover_movies)
                        SeerrMoreFromRowKind.TV -> stringResource(Res.string.core_ui_seerr_discover_tv)
                        SeerrMoreFromRowKind.PERSON,
                        SeerrMoreFromRowKind.COLLECTION,
                        -> null
                    }
                    if (label != null) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                        )
                    }
                }
                val rowState = rememberLazyListState()
                LazyRow(
                    state = rowState,
                    modifier = Modifier.fillMaxWidth().tvFocusGroupRestorer(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                ) {
                    items(row.items, key = { "more_${it.mediaType}_${it.id}" }, contentType = { "seerrCard" }) { item ->
                        SeerrMediaCard(
                            item = item,
                            imageUrl = item.posterUrl,
                            sharedElementKey = if (!item.posterUrl.isNullOrBlank()) {
                                com.raulshma.jellyplay.core.ui.components.seerrPosterSharedElementKey(
                                    tmdbId = item.id,
                                    mediaType = item.mediaType,
                                    scope = "more_${row.kind.name}",
                                )
                            } else {
                                null
                            },
                            onClick = {
                                val kind = SeerrMediaKind.fromWire(item.mediaType)
                                val wire = when (kind) {
                                    SeerrMediaKind.MOVIE -> "movie"
                                    SeerrMediaKind.TV -> "tv"
                                    SeerrMediaKind.UNKNOWN -> item.mediaType
                                }
                                onItemClick(item.id, wire)
                            },
                            modifier = Modifier.width(StripCardWidth),
                        )
                    }
                }
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (initiallyCollapsed && !expanded) {
            // Collapsed badge: the heading alone, in the title-badge chip
            // shape, tapping expands the full rows below the header. The
            // rows' AnimatedVisibility below still owns the exit, so a
            // collapse shrinks them away under the badge instead of cutting.
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { expanded = true },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = ready.heading(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Icon(
                            imageVector = Tabler.Outline.ChevronDown,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ready.heading(),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (initiallyCollapsed) {
                    IconButton(onClick = { expanded = false }) {
                        Icon(
                            imageVector = Tabler.Outline.ChevronUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (ready.seeAllCategory != null) {
                    TextButton(
                        onClick = {
                            onSeeAll(
                                Route.SeerrDiscover(
                                    mediaType = ready.seeAllMediaType,
                                    category = ready.seeAllCategory,
                                    categoryId = ready.seeAllCategoryId,
                                    title = ready.seeAllTitle,
                                ),
                            )
                        },
                    ) {
                        Text(stringResource(Res.string.core_ui_see_all))
                    }
                }
            }
        }
        if (initiallyCollapsed) {
            AnimatedVisibility(
                visible = expanded,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + shrinkVertically(MaterialTheme.motionScheme.fastSpatialSpec()),
            ) {
                rowsContent()
            }
        } else {
            rowsContent()
        }
    }
}

/** The strip heading: "More from {name}" for named feeds; the collection feed has no name. */
@Composable
private fun SeerrMoreFromState.Ready.heading(): String =
    when (val boundFeed = feed) {
        is SeerrMoreFromFeed.Genre -> stringResource(Res.string.core_ui_seerr_more_from_name, boundFeed.name)
        is SeerrMoreFromFeed.Studio -> stringResource(Res.string.core_ui_seerr_more_from_name, boundFeed.name)
        is SeerrMoreFromFeed.Tag -> stringResource(Res.string.core_ui_seerr_more_from_name, boundFeed.name)
        is SeerrMoreFromFeed.Person -> stringResource(Res.string.core_ui_seerr_more_from_name, boundFeed.name)
        is SeerrMoreFromFeed.Collection -> stringResource(Res.string.core_ui_seerr_more_from_collection)
    }
