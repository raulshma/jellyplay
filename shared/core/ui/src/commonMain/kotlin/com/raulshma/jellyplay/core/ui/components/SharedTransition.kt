package com.raulshma.jellyplay.core.ui.components

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import com.raulshma.jellyplay.core.designsystem.theme.LocalReducedMotion
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.MotionLevel
import com.raulshma.jellyplay.core.designsystem.theme.sharedElementBoundsSpec
import com.raulshma.jellyplay.core.model.seerr.SeerrMediaKind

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

/**
 * [SharedArtworkHandoff] key for wide-card → detail-backdrop cache handoffs
 * (`"backdrop_<itemId>"`), distinct from `"poster_<itemId>"` and the bare
 * `itemId` poster handoff key so the two slots never collide.
 */
fun backdropSharedElementKey(itemId: String): String = "backdrop_$itemId"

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

@Composable
private fun rememberSharedBoundsLevel(): MotionLevel =
    if (LocalReducedMotion.current) {
        MotionLevel.INSTANT
    } else {
        LocalThemeAppearance.current.motion.level
    }

/**
 * Builds the shared-element modifier for a card image when both transition
 * scopes are present in the composition, otherwise returns [Modifier] so the
 * caller composes unchanged (e.g. under Performance Mode, where
 * [LocalSharedTransitionScope] is null). Centralises the opt-in so callers
 * don't each need [ExperimentalSharedTransitionApi].
 *
 * Pass the same [key] to the source and destination of a transition
 * (e.g. `"poster_${item.id}"`) so the bounds morph between them.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun rememberSharedElementModifier(key: String?): Modifier {
    if (key == null) return Modifier
    val sharedTransitionScope = LocalSharedTransitionScope.current ?: return Modifier
    val animatedVisibilityScope = LocalAnimatedVisibilityScope.current ?: return Modifier
    // Bounds token (ADR-0025 decision 6): the morph rides the dial's
    // shared-element bounds spec, collapsing to snap under suppression.
    val boundsLevel = rememberSharedBoundsLevel()
    return with(sharedTransitionScope) {
        Modifier.sharedElement(
            rememberSharedContentState(key = key),
            animatedVisibilityScope = animatedVisibilityScope,
            boundsTransform = { _, _ -> sharedElementBoundsSpec(boundsLevel) },
        )
    }
}
