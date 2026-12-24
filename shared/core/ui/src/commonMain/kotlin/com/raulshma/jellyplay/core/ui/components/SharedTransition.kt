package com.raulshma.jellyplay.core.ui.components

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.sharedArtworkBoundsSpec
import com.raulshma.jellyplay.core.designsystem.theme.sharedArtworkExitSpec
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Reads the `AnimatedContentScope` NavDisplay provides for the entry currently
 * composing — the bridge nav-entry content needs to feed
 * [LocalAnimatedVisibilityScope] for shared-element transitions.
 *
 * expect/actual because androidx.navigation3:navigation3-ui 1.1.5's *metadata*
 * klib ships an empty `androidx.navigation3.ui` package: every platform
 * artifact (android, the desktop jvmstubs) declares
 * `LocalNavAnimatedContentScope`, but referencing it from
 * commonMain fails the metadata compilation of any consumer module. Same
 * shape as the core:database sqlite shims.
 */
@Composable
expect fun currentNavAnimatedContentScope(): AnimatedContentScope

/** Scope a home source to its stable lazy section, including on a restored back stack. */
fun homeArtworkKey(sectionId: String, itemId: String): String = "home_${sectionId.length}_${sectionId}_$itemId"

/**
 * The one poster key convention shared by cards, library grids, photos and
 * poster destinations. Centralized here (ADR-0025) so a source and its
 * destination cannot drift apart via duplicated string literals.
 */
fun posterSharedElementKey(itemId: String): String = "poster_$itemId"

/** The one backdrop key convention shared by wide cards and backdrop destinations. */
fun backdropSharedElementKey(itemId: String): String = "backdrop_$itemId"

/**
 * Scoped key for artwork inside a parent detail surface (franchise rows,
 * collection/related/similar strips). The parent id keeps repeated child ids
 * distinct across stacked detail routes.
 */
fun detailScopedSharedElementKey(
    parentId: String,
    scope: String,
    childId: String,
): String = "detail_${parentId}_${scope}_$childId"

/** Episode thumbnail → player/episode destination shared-element key. */
fun episodeThumbSharedElementKey(episodeId: String): String = "episode_thumb_$episodeId"

/** Mini-player ↔ audio-player shared-element keys (one owner for both ends). */
object AudioPlayerSharedElementKeys {
    const val CONTAINER = "audio_player_container"
    const val ALBUM_ART = "audio_player_album_art"
    const val PLAY_PAUSE = "audio_player_play_pause"
    const val SKIP_NEXT = "audio_player_skip_next"
}

/**
 * Shared-element / [SharedArtworkHandoff] key for Seerr poster → [SeerrDetailScreen]
 * transitions. When [scope] is supplied (e.g. a Home discover row index), cards
 * that share the same TMDB id across rows receive distinct source keys while
 * resolving under the unscoped key in [SharedArtworkHandoff].
 */
fun seerrPosterSharedElementKey(
    tmdbId: Int,
    mediaType: String,
    scope: String? = null,
): String {
    val kind = when (SeerrMediaKind.fromWire(mediaType)) {
        SeerrMediaKind.MOVIE -> "movie"
        SeerrMediaKind.TV -> "tv"
        SeerrMediaKind.UNKNOWN -> mediaType.trim().lowercase()
    }
    return if (scope.isNullOrBlank()) {
        "seerr_poster_${kind}_$tmdbId"
    } else {
        "seerr_poster_${scope}_${kind}_$tmdbId"
    }
}

/** Suppression, TV and data-saver gate for call sites that own their visibility scope. */
@Composable
fun artworkTransitionsAllowed(): Boolean =
    !LocalTvMode.current && !isMotionSuppressed() && !rememberImagesDataSaverActive()

@Composable
fun artworkTransitionsEnabled(): Boolean =
    LocalSharedTransitionScope.current != null && LocalAnimatedVisibilityScope.current != null &&
        artworkTransitionsAllowed()

/**
 * A direct artwork match paints just the incoming image. When a card and its
 * destination use different art, share the bounds and dissolve the two images
 * instead. Remeasuring the image alone keeps ContentScale.Crop centered at
 * every aspect ratio without resizing the card, its badges or the detail text.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun rememberSharedElementModifier(
    key: String?,
    crossfade: Boolean = false,
    overlayShape: Shape = RectangleShape,
    renderInOverlay: Boolean = true,
): Modifier {
    if (key == null || isMotionSuppressed() || rememberImagesDataSaverActive()) return Modifier
    val scope = LocalSharedTransitionScope.current ?: return Modifier
    val visibility = LocalAnimatedVisibilityScope.current ?: return Modifier
    val level = LocalThemeAppearance.current.motion.level
    return with(scope) {
        val state = rememberSharedContentState(key)
        val clip = remember(scope, overlayShape) { OverlayClip(overlayShape) }
        if (crossfade) {
            val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
            Modifier.sharedBounds(
                state,
                animatedVisibilityScope = visibility,
                boundsTransform = { _, _ -> sharedArtworkBoundsSpec(level) },
                resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                enter = if (renderInOverlay) fadeIn(animationSpec = effects) else EnterTransition.None,
                exit = if (renderInOverlay) fadeOut(animationSpec = sharedArtworkExitSpec(level)) else ExitTransition.None,
                renderInOverlayDuringTransition = renderInOverlay,
                clipInOverlayDuringTransition = clip,
            )
        } else {
            Modifier.sharedElement(
                state,
                animatedVisibilityScope = visibility,
                boundsTransform = { _, _ -> sharedArtworkBoundsSpec(level) },
                clipInOverlayDuringTransition = clip,
            )
        }
    }
}
