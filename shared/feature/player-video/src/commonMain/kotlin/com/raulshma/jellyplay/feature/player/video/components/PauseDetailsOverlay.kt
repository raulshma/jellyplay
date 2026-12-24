package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.PlayerPlay
import com.composables.icons.tabler.outline.Star
import com.raulshma.jellyplay.core.designsystem.theme.RatingColors
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.StatusColors
import com.raulshma.jellyplay.core.designsystem.theme.playerOnScrim
import com.raulshma.jellyplay.core.model.PersonInfo
import com.raulshma.jellyplay.core.ui.components.ParentalRatingPill
import com.raulshma.jellyplay.core.ui.components.formatOneDecimal
import com.raulshma.jellyplay.core.ui.image.rememberArtworkRequest
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.pause_details_starring
import com.raulshma.jellyplay.feature.player.video.generated.resources.pause_details_tap_to_resume
import com.raulshma.jellyplay.feature.player.video.generated.resources.pause_details_watched_percent
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource

/** How many top-billed cast names the ribbon carries (only data already in state). */
private const val PAUSE_DETAILS_CAST_LIMIT = 5
private const val PAUSE_DETAILS_GENRE_LIMIT = 3

// Constant inputs, so the scrim isn't re-allocated on every uiState recomposition.
private val PauseDetailsScrimBrush = Brush.verticalGradient(
    0f to Color.Black.copy(alpha = 0.28f),
    0.40f to Color.Black.copy(alpha = 0.42f),
    1f to Color.Black.copy(alpha = 0.86f),
)

private val CriticAccentColor = StatusColors.error

/**
 * The pause-details overlay (#13 parity): a quiet bottom-start
 * panel over the paused frame with ClearLogo / title fallback, optional disc
 * artwork, production year, board-aware colored parental rating pill, ratings,
 * genres, synopsis, top-billed cast ribbon, the live progress footer
 * (`%` watched + **Ends at**, reusing [EndsAtLabel] — suppressed while the
 * player chrome is up, where the real seekbar already shows both), and
 * optional tap-to-resume.
 *
 * [currentPositionFlow] is leaf-collected inside the progress row so position
 * ticks never invalidate the player root.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PauseDetailsOverlay(
    title: String,
    metadataLine: String,
    synopsis: String,
    cast: List<PersonInfo>,
    productionYear: Int? = null,
    officialRating: String? = null,
    logoImageUrl: String? = null,
    discImageUrl: String? = null,
    communityRating: Float? = null,
    criticRating: Float? = null,
    genres: List<String> = emptyList(),
    currentPositionFlow: StateFlow<Long> = MutableStateFlow(0L),
    durationMs: Long = 0L,
    playbackSpeed: Float = 1f,
    /** False while the player chrome/seekbar is up (no duplicate progress read). */
    showProgressFooter: Boolean = true,
    tapToResume: Boolean = false,
    onResume: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tapInteractionSource = remember { MutableInteractionSource() }
    val tapModifier = if (tapToResume) {
        Modifier.clickable(
            interactionSource = tapInteractionSource,
            indication = null,
            onClick = onResume,
        )
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .then(tapModifier),
    ) {
        // Surface scrim: bottom-heavy, soft — the paused frame stays visible.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(PauseDetailsScrimBrush),
        )
        val castNames = remember(cast) {
            cast.take(PAUSE_DETAILS_CAST_LIMIT).map { it.name }.filter { it.isNotBlank() }
        }
        val visibleGenres = remember(genres) { genres.take(PAUSE_DETAILS_GENRE_LIMIT) }
        var logoFailed by remember(logoImageUrl) { mutableStateOf(false) }
        var discFailed by remember(discImageUrl) { mutableStateOf(false) }

        // Full-player cover: the details column spans the whole frame width
        // (bottom-anchored, clear of the seek cluster below) instead of the
        // former bottom-start panel capped at 76% / 620dp, so the paused
        // frame reads as a full details screen. Height WRAPS the content
        // (bottom-anchored): a fillMaxSize column clipped the cast line and
        // progress footer on short landscape frames, where logo + badges +
        // synopsis + cast + footer exceed the padded height (device pass).
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                // Bottom clearance must clear the controls' metadata pill row
                // + seek cluster (~160dp on device): at 112dp the progress
                // footer slid behind the pills, leaving only specks of its
                // text visible in the gaps between them (device pass).
                .padding(start = 48.dp, end = 48.dp, bottom = 168.dp),
        ) {
            val discRequest = rememberArtworkRequest(discImageUrl)
            val logoRequest = rememberArtworkRequest(logoImageUrl)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!discImageUrl.isNullOrBlank() && !discFailed) {
                    AsyncImage(
                        model = discRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        onError = { discFailed = true },
                        modifier = Modifier
                            .size(56.dp)
                            .clip(CircleShape),
                    )
                }
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    if (!logoImageUrl.isNullOrBlank() && !logoFailed) {
                        AsyncImage(
                            model = logoRequest,
                            contentDescription = title,
                            contentScale = ContentScale.Fit,
                            alignment = Alignment.CenterStart,
                            onError = { logoFailed = true },
                            modifier = Modifier
                                .heightIn(max = 44.dp)
                                .widthIn(max = 300.dp),
                        )
                    } else if (title.isNotBlank()) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = playerOnScrim(),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (metadataLine.isNotBlank()) {
                        Text(
                            text = metadataLine,
                            style = MaterialTheme.typography.labelLarge,
                            color = playerOnScrim().copy(alpha = 0.78f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            val hasBadges = productionYear != null ||
                !officialRating.isNullOrBlank() ||
                communityRating != null ||
                criticRating != null ||
                visibleGenres.isNotEmpty()
            if (hasBadges) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 10.dp),
                ) {
                    if (!officialRating.isNullOrBlank()) {
                        ParentalRatingPill(rating = officialRating)
                    }
                    if (productionYear != null && productionYear > 0) {
                        Text(
                            text = productionYear.toString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Medium,
                            color = playerOnScrim().copy(alpha = 0.85f),
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                    if (communityRating != null && communityRating > 0f) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.align(Alignment.CenterVertically),
                        ) {
                            Icon(
                                imageVector = Tabler.Outline.Star,
                                contentDescription = null,
                                tint = RatingColors.starOnMedia,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = remember(communityRating) { formatOneDecimal(communityRating.toDouble()) },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = playerOnScrim(),
                            )
                        }
                    }
                    if (criticRating != null && criticRating > 0f) {
                        Text(
                            text = "${criticRating.roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = CriticAccentColor,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                    if (visibleGenres.isNotEmpty()) {
                        Text(
                            text = visibleGenres.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = playerOnScrim().copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                }
            }

            if (synopsis.isNotBlank()) {
                Text(
                    text = synopsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = playerOnScrim().copy(alpha = 0.84f),
                    // 3 lines: at 4+ the stack (logo+badges+synopsis+cast+
                    // footer ≈296dp) plus the 168dp bottom clearance exceeds
                    // a short landscape frame (443dp) and the measured column
                    // CLIPS its last children — the progress footer vanished
                    // entirely (device pass).
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (castNames.isNotEmpty()) {
                Text(
                    text = stringResource(Res.string.pause_details_starring) + " " +
                        castNames.joinToString(separator = " · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = playerOnScrim().copy(alpha = 0.68f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            if (durationMs > 0L && showProgressFooter) {
                Spacer(Modifier.height(10.dp))
                PauseDetailsProgressFooter(
                    currentPositionFlow = currentPositionFlow,
                    durationMs = durationMs,
                    playbackSpeed = playbackSpeed,
                )
            }

            if (tapToResume) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    Icon(
                        imageVector = Tabler.Outline.PlayerPlay,
                        contentDescription = null,
                        tint = playerOnScrim().copy(alpha = 0.62f),
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = stringResource(Res.string.pause_details_tap_to_resume),
                        style = MaterialTheme.typography.labelSmall,
                        color = playerOnScrim().copy(alpha = 0.62f),
                    )
                }
            }
        }
    }
}

/**
 * Leaf collector for playback progress inside [PauseDetailsOverlay]: renders
 * the slim progress bar, integer watched percentage, and wall-clock **Ends at**
 * readout reusing [EndsAtLabel].
 */
@Composable
private fun PauseDetailsProgressFooter(
    currentPositionFlow: StateFlow<Long>,
    durationMs: Long,
    playbackSpeed: Float,
) {
    val currentPositionMs by currentPositionFlow.collectAsStateWithLifecycle()
    val fraction = if (durationMs > 0L) {
        (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val percent = (fraction * 100f).roundToInt().coerceIn(0, 100)

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        // Deliberately NOT seekbar-shaped: hairline height + scrim-muted
        // fill (never the primary/accent the real seekbar uses) so the
        // footer reads as a caption, not a second slider.
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .clip(ShapeCache.smooth2),
            color = playerOnScrim().copy(alpha = 0.72f),
            trackColor = playerOnScrim().copy(alpha = 0.16f),
            strokeCap = StrokeCap.Round,
            drawStopIndicator = {},
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                // The percent sign rides a %2$s arg, not a literal %% in the
                // template: CMP's replaceWithArgs only substitutes %N$d/%N$s,
                // so %% rendered literally ("42%% watched").
                text = stringResource(Res.string.pause_details_watched_percent, percent, "%"),
                style = MaterialTheme.typography.labelSmall,
                color = playerOnScrim().copy(alpha = 0.78f),
            )
            EndsAtLabel(
                currentPositionFlow = currentPositionFlow,
                duration = durationMs,
                playbackSpeed = playbackSpeed,
                controlsVisible = true,
            )
        }
    }
}
