package com.raulshma.jellyplay.core.ui.animation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.raulshma.jellyplay.core.designsystem.theme.InScreenTransitionTokens
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel

/**
 * Standardized animated swap between the house
 * [JellyPlayViewModel.LoadingState] branches: a crossfade with a barely
 * perceptible scale ([InScreenTransitionTokens.FADE_THROUGH_SCALE]). Specs
 * come from [MaterialTheme.motionScheme], so the swap snaps under
 * reduce-motion/performance-mode; [contentKey] keeps only the branch class,
 * so a new Success value does not replay the transition.
 *
 * Adopt this instead of hand-rolled `when (state)` branches at the
 * Loading ↔ Content ↔ Error seams of a screen.
 */
@Composable
fun <T : Any> UiStateAnimatedContent(
    state: JellyPlayViewModel.LoadingState<T>,
    modifier: Modifier = Modifier,
    loading: @Composable () -> Unit = { ScreenLoadingState() },
    error: @Composable (JellyPlayViewModel.LoadingState.Error) -> Unit = { branch ->
        ErrorScreen(message = branch.message)
    },
    idle: @Composable () -> Unit = loading,
    content: @Composable (T) -> Unit,
) {
    FadeThroughAnimatedContent(
        targetState = state,
        modifier = modifier,
        contentKey = { it::class },
        label = "uiStateContent",
    ) { branch ->
        when (branch) {
            JellyPlayViewModel.LoadingState.Idle -> idle()
            JellyPlayViewModel.LoadingState.Loading -> loading()
            is JellyPlayViewModel.LoadingState.Error -> error(branch)
            is JellyPlayViewModel.LoadingState.Success -> content(branch.value)
        }
    }
}

/**
 * The canonical in-screen state swap (ADR-0025 decision 10): fade-through
 * on the effects tokens (enter default effects + a barely-perceptible
 * [InScreenTransitionTokens.FADE_THROUGH_SCALE] scale-in on the fast spatial
 * spring, exit fast effects) — the same profile [UiStateAnimatedContent]
 * uses for its LoadingState branches. Specs come from
 * [MaterialTheme.motionScheme], so the swap snaps under
 * reduce-motion/performance-mode. [contentKey] decides when a new
 * [targetState] replays the transition (branch identity by default — a fresh
 * Success value of the same branch does not replay it).
 *
 * Adopt at every loading/empty/error/content seam and every non-hierarchical
 * segment/tab/filter switch whose branches currently cut with a bare
 * `when`/if — derive the face first (preserving the site's content-wins
 * guards), then wrap the branches in this.
 */
@Composable
fun <T> FadeThroughAnimatedContent(
    targetState: T,
    modifier: Modifier = Modifier,
    contentKey: (T) -> Any? = { it },
    label: String = "fadeThroughContent",
    content: @Composable (T) -> Unit,
) {
    // transitionSpec is not a composable scope — capture the specs here.
    val enterSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val exitSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val enterScaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    AnimatedContent(
        targetState = targetState,
        modifier = modifier,
        transitionSpec = {
            (
                fadeIn(animationSpec = enterSpec) +
                    scaleIn(
                        initialScale = InScreenTransitionTokens.FADE_THROUGH_SCALE,
                        animationSpec = enterScaleSpec,
                    )
                ).togetherWith(fadeOut(animationSpec = exitSpec))
        },
        contentKey = contentKey,
        label = label,
    ) { state ->
        content(state)
    }
}
