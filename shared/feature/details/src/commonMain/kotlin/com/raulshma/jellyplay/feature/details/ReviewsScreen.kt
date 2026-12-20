package com.raulshma.jellyplay.feature.details

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Pencil
import com.composables.icons.tabler.outline.Trash
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.houseFilterChipColors
import com.raulshma.jellyplay.core.designsystem.theme.houseTextFieldColors
import com.raulshma.jellyplay.core.designsystem.theme.primaryButtonColors
import com.raulshma.jellyplay.core.model.USER_REVIEW_RATING_STEPS
import com.raulshma.jellyplay.core.model.UserReview
import com.raulshma.jellyplay.core.model.formatFixed
import com.raulshma.jellyplay.core.model.seerr.TmdbImageUrls
import com.raulshma.jellyplay.core.model.seerr.TmdbReview
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.DelayedLoadingScreen
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.TopBarStyle
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.details.generated.resources.Res
import com.raulshma.jellyplay.feature.details.generated.resources.detail_anilist_reviews_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_household_average
import com.raulshma.jellyplay.feature.details.generated.resources.detail_household_body_hint
import com.raulshma.jellyplay.feature.details.generated.resources.detail_household_cancel
import com.raulshma.jellyplay.feature.details.generated.resources.detail_household_delete_cd
import com.raulshma.jellyplay.feature.details.generated.resources.detail_household_edit_review
import com.raulshma.jellyplay.feature.details.generated.resources.detail_household_rating
import com.raulshma.jellyplay.feature.details.generated.resources.detail_household_save
import com.raulshma.jellyplay.feature.details.generated.resources.detail_household_title
import com.raulshma.jellyplay.feature.details.generated.resources.detail_household_write_review
import com.raulshma.jellyplay.feature.details.generated.resources.detail_review_rating
import com.raulshma.jellyplay.feature.details.generated.resources.detail_reviews_show_original
import com.raulshma.jellyplay.feature.details.generated.resources.detail_reviews_translate
import com.raulshma.jellyplay.feature.details.generated.resources.detail_section_reviews
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * The full TMDB reviews screen — the "All reviews (N)" destination of the
 * detail screen's preview section. The [CastAndCrewScreen] shape: a lightweight
 * scaffold whose VM rides the cached detail + TMDB seams (see
 * [ReviewsViewModel]), rendering the same review-card vocabulary the detail
 * body previews, uncapped.
 */
@Composable
fun ReviewsScreen(
    itemId: String,
    onBack: () -> Unit,
    viewModel: ReviewsViewModel = koinViewModel(),
) {
    LaunchedEffect(itemId) { viewModel.load(itemId) }

    val state = viewModel.uiState.collectAsStateWithLifecycle()
    var writeDialogOpen by remember { mutableStateOf(false) }

    // TV focus-on-launch: the cards are the screen's only content, so grab the
    // list once reviews land. On TV the cards are focus targets too — without
    // one the list cannot be D-pad-scrolled and the screen strands focus.
    val reviews = (state.value as? ReviewsUiState.Success)?.reviews.orEmpty()
    val listFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = reviews.size,
        tag = "reviews_init",
    )

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.detail_section_reviews),
        onBack = onBack,
        topBarStyle = TopBarStyle.Collapsing,
    ) { padding ->
        FadeThroughAnimatedContent(
            targetState = state.value,
            contentKey = { it::class },
            label = "reviews",
        ) { current ->
        when (current) {
            ReviewsUiState.Loading -> DelayedLoadingScreen(modifier = Modifier.padding(padding))
            is ReviewsUiState.Error -> ErrorScreen(
                message = current.message,
                onRetry = { viewModel.load(itemId) },
                modifier = Modifier.padding(padding),
            )
            is ReviewsUiState.Success -> {
                val translationTarget = viewModel.translationTarget()
                val adaptiveInfo = com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo.current
                val isTv = LocalTvMode.current
                val contentPad = adaptiveInfo.contentPadding(isTv)
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .tvFocusGroupRestorer()
                        .focusRequester(listFocusRequester),
                    contentPadding = PaddingValues(
                        start = contentPad,
                        end = contentPad,
                        top = padding.calculateTopPadding() + 8.dp,
                        bottom = padding.calculateBottomPadding() + adaptiveInfo.bottomPadding(isTv),
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Household reviews ahead of the TMDB list.
                    current.household?.let { household ->
                        item(key = "household-header") {
                            Column {
                                Text(
                                    text = stringResource(Res.string.detail_household_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                household.householdAverage?.let { average ->
                                    Text(
                                        text = stringResource(
                                            Res.string.detail_household_average,
                                            formatFixed(average, 1),
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 4.dp),
                                    )
                                }
                                val mine = household.reviews.firstOrNull { it.mine }
                                TextButton(onClick = { writeDialogOpen = true }) {
                                    Icon(Tabler.Outline.Pencil, contentDescription = null)
                                    Text(
                                        text = stringResource(
                                            if (mine != null) {
                                                Res.string.detail_household_edit_review
                                            } else {
                                                Res.string.detail_household_write_review
                                            },
                                        ),
                                        modifier = Modifier.padding(start = 8.dp),
                                    )
                                }
                            }
                        }
                        items(
                            items = household.reviews,
                            key = { review -> "household-${review.id}" },
                            contentType = { "householdReview" },
                        ) { review ->
                            HouseholdReviewCard(
                                review = review,
                                onDelete = if (review.mine) {
                                    { viewModel.deleteHouseholdReview(review.id) }
                                } else {
                                    null
                                },
                            )
                        }
                    }
                    // AniList reviews between household and TMDB.
                    current.anilist?.let { anilist ->
                        item(key = "anilist-header") {
                            Text(
                                text = stringResource(Res.string.detail_anilist_reviews_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        items(
                            items = anilist.reviews,
                            key = { review -> "anilist-${review.url}-${review.author}" },
                            contentType = { "anilistReview" },
                        ) { review ->
                            val key = "anilist-${review.url}-${review.author}"
                            val translated = current.translatedBodies[key]
                            AniListReviewCard(
                                review = review,
                                displayContent = translated,
                                translationToggle = translationTarget?.let { target ->
                                    {
                                        TextButton(onClick = { viewModel.toggleTranslation(key, review.body, target) }) {
                                            Text(
                                                stringResource(
                                                    if (translated != null) {
                                                        Res.string.detail_reviews_show_original
                                                    } else {
                                                        Res.string.detail_reviews_translate
                                                    },
                                                ),
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                    items(
                        count = current.reviews.size,
                        key = { index -> current.reviews[index].id.ifEmpty { "review_$index" } },
                        contentType = { "review" },
                    ) { index ->
                        // Informational cards are still focus targets on TV:
                        // the focus ring lets a long review list be scrolled
                        // to the end with the D-pad.
                        val reviewFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleRow)
                        val review = current.reviews[index]
                        val key = "tmdb-${review.id.ifEmpty { index.toString() }}"
                        val translated = current.translatedBodies[key]
                        TmdbReviewCard(
                            review = review,
                            displayContent = translated,
                            translationToggle = translationTarget?.let { target ->
                                {
                                    TextButton(onClick = { viewModel.toggleTranslation(key, review.content, target) }) {
                                        Text(
                                            stringResource(
                                                if (translated != null) {
                                                    Res.string.detail_reviews_show_original
                                                } else {
                                                    Res.string.detail_reviews_translate
                                                },
                                            ),
                                        )
                                    }
                                }
                            },
                            modifier = if (isTv) {
                                Modifier
                                    .then(reviewFocusState.focusModifier)
                                    .tvFocusIndicator(reviewFocusState, ShapeCache.smooth16)
                                    .focusable()
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }
        }
    }

    // Household write/edit dialog — prefilled from the caller's
    // existing review when one is visible.
    val householdState = (state.value as? ReviewsUiState.Success)?.household
    if (writeDialogOpen && householdState != null) {
        HouseholdReviewWriteDialog(
            mine = householdState.reviews.firstOrNull { it.mine },
            onDismiss = { writeDialogOpen = false },
            onSave = { rating, body ->
                viewModel.saveHouseholdReview(rating, body)
                writeDialogOpen = false
            },
        )
    }
}

/** One household review card — the TMDB card's vocabulary with a star rating and own-delete. */
@Composable
private fun HouseholdReviewCard(
    review: UserReview,
    onDelete: (() -> Unit)?,
) {
    val authorName = review.userName.takeIf { it.isNotBlank() } ?: review.userId
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth16)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = authorName.take(1).uppercase().ifBlank { "?" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = authorName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                review.rating?.let { rating ->
                    Text(
                        text = stringResource(Res.string.detail_household_rating, formatFixed(rating, 1)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (onDelete != null) {
                IconButton(onClick = onDelete) {
                    Icon(
                        Tabler.Outline.Trash,
                        contentDescription = stringResource(Res.string.detail_household_delete_cd),
                    )
                }
            }
        }
        if (review.body.isNotBlank()) {
            Text(
                text = review.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            )
        }
    }
}

/** Write/edit dialog: rating chips (1.0–5.0 by 0.5) + body; at least one present saves. */
@Composable
private fun HouseholdReviewWriteDialog(
    mine: UserReview?,
    onDismiss: () -> Unit,
    onSave: (rating: Double?, body: String) -> Unit,
) {
    var rating by remember(mine?.id) { mutableStateOf(mine?.rating) }
    var body by remember(mine?.id) { mutableStateOf(mine?.body.orEmpty()) }
    var invalid by remember(mine?.id) { mutableStateOf(false) }
    Dialog(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = stringResource(Res.string.detail_household_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            LazyRow(modifier = Modifier.padding(top = 12.dp)) {
                items(USER_REVIEW_RATING_STEPS) { step ->
                    FilterChip(
                        colors = houseFilterChipColors(),
                        selected = rating == step,
                        onClick = { rating = if (rating == step) null else step; invalid = false },
                        label = { Text(formatFixed(step, 1)) },
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }
            }
            OutlinedTextField(
                value = body,
                onValueChange = { body = it; invalid = false },
                placeholder = { Text(stringResource(Res.string.detail_household_body_hint)) },
                isError = invalid,
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                colors = houseTextFieldColors(),
            )
            Row(modifier = Modifier.padding(top = 16.dp)) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(Res.string.detail_household_cancel))
                }
                Button(
                    colors = primaryButtonColors(),
                    onClick = {
                        if (rating == null && body.isBlank()) {
                            invalid = true
                        } else {
                            onSave(rating, body.trim())
                        }
                    },
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(stringResource(Res.string.detail_household_save))
                }
            }
        }
    }
}

/** TMDB avatar URL for the 40dp review circle (w90 covers it at 2x density). */
private fun tmdbAvatarUrl(avatarPath: String?): String? =
    avatarPath?.takeIf { it.isNotBlank() }?.let { path ->
        // Gravatar-linked accounts ship "/https://…" — the path is already an
        // absolute URL, so it must not get the image.tmdb.org prefix.
        if (path.startsWith("/http")) path.drop(1) else "${TmdbImageUrls.BASE}/w90$path"
    }

/**
 * One TMDB review card — the shared vocabulary of the detail body's preview
 * section and this screen (the split; the card body moved here verbatim from
 * the former detail-local `ReviewsSection` so the two surfaces cannot drift).
 * Informational only: no click. [modifier] lets the full screen add a TV
 * focus target so long lists stay D-pad scrollable. [contentMaxLines] caps the
 * review body — the detail preview passes the former 6-line cap; the full
 * screen renders whole.
 */
@Composable
internal fun TmdbReviewCard(
    review: TmdbReview,
    contentMaxLines: Int = Int.MAX_VALUE,
    modifier: Modifier = Modifier,
    /** Translated body override; null renders the original content. */
    displayContent: String? = null,
    /** Translation toggle rendered under the body; null hides it. */
    translationToggle: (@Composable () -> Unit)? = null,
) {
    // Display name falls back username-first: TMDB often ships an
    // empty author_details.name for casual reviewers.
    val authorName = review.authorDetails.name.takeIf { it.isNotBlank() }
        ?: review.authorDetails.username.takeIf { it.isNotBlank() }
        ?: review.author
    val avatarUrl = remember(review.id) { tmdbAvatarUrl(review.authorDetails.avatarPath) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth16)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (avatarUrl != null) {
                    MediaImage(
                        url = avatarUrl,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        size = rememberDpDecodeSize(40.dp),
                    )
                } else {
                    Text(
                        text = authorName.take(1).uppercase().ifBlank { "?" },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column {
                Text(
                    text = authorName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                review.authorDetails.rating?.let { rating ->
                    Text(
                        text = stringResource(Res.string.detail_review_rating, formatFixed(rating, 1)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Text(
            text = displayContent ?: review.content,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
            maxLines = contentMaxLines,
            overflow = TextOverflow.Ellipsis,
        )
        translationToggle?.invoke()
    }
}

/** AniList review card — same shell vocabulary as [TmdbReviewCard]. */
@Composable
internal fun AniListReviewCard(
    review: com.raulshma.jellyplay.core.model.AniListReview,
    modifier: Modifier = Modifier,
    displayContent: String? = null,
    translationToggle: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(ShapeCache.smooth16)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = review.author?.take(1)?.uppercase().orEmpty().ifBlank { "?" },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column {
                Text(
                    text = review.author.orEmpty(),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                review.score?.let { score ->
                    Text(
                        text = stringResource(Res.string.detail_review_rating, formatFixed(score.toDouble(), 1)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        review.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            Text(
                text = summary,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        Text(
            text = displayContent ?: review.body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
        )
        translationToggle?.invoke()
    }
}
