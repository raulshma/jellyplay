package com.raulshma.jellyplay.feature.onboarding.components

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.ArrowLeft
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.ui.components.LocalReducedMotion
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_back
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.onboarding.OnboardingChapter
import com.raulshma.jellyplay.feature.onboarding.OnboardingStep
import com.raulshma.jellyplay.feature.onboarding.generated.resources.Res
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_chapter_finish
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_chapter_intro
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_chapter_look
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_chapter_play
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_chapter_safety
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_skip
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_step_progress
import org.jetbrains.compose.resources.stringResource

/**
 * Persistent wizard chrome. A chapter eyebrow says WHAT this part of the setup
 * is for, "Step N of 10" gives sighted and TalkBack users the exact position,
 * and the segmented rail shows both progress and phase boundaries at a glance.
 * Back and skip stay one tap away on every page (back is absent on page 0).
 *
 * [pageCount] is the total number of wizard pages, not a zero-based index.
 */
@Composable
fun OnboardingProgressHeader(
    currentPage: Int,
    pageCount: Int,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canGoBack = currentPage > 0
    val reducedMotion = LocalReducedMotion.current
    val chapter = OnboardingStep.chapterAt(currentPage)
    val backFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)
    val skipFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleCard)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AnimatedVisibility(
                visible = canGoBack,
                enter = fadeIn(animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = fadeOut(animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .then(backFocusState.focusModifier)
                        .tvFocusIndicator(backFocusState, CircleShape),
                ) {
                    Icon(
                        imageVector = Tabler.Outline.ArrowLeft,
                        contentDescription = stringResource(CoreUiRes.string.core_ui_back),
                        tint = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chapter.label(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(Res.string.onboarding_step_progress, currentPage + 1, pageCount),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // On the last page "Start Watching" is the one way out — a Skip
            // here would be a second exit control doing the same thing.
            AnimatedVisibility(
                visible = currentPage < pageCount - 1,
                enter = fadeIn(animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec()),
                exit = fadeOut(animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.fastEffectsSpec()),
            ) {
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier
                        .then(skipFocusState.focusModifier)
                        .tvFocusIndicator(skipFocusState, ShapeCache.smooth12),
                ) {
                    Text(
                        text = stringResource(Res.string.onboarding_skip),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            repeat(pageCount) { page ->
                val reached = page <= currentPage
                val segmentColor by animateColorAsState(
                    targetValue = if (reached) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.surfaceContainerHighest,
                    animationSpec = if (reducedMotion) snap() else MaterialTheme.motionScheme.defaultEffectsSpec(),
                    label = "wizardSegment$page",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(ShapeCache.smoothPill)
                        .background(segmentColor),
                )
                if (page < pageCount - 1 && OnboardingStep.startsChapter(page + 1)) {
                    Spacer(Modifier.width(6.dp))
                }
            }
        }

        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun OnboardingChapter.label(): String = when (this) {
    OnboardingChapter.INTRO -> stringResource(Res.string.onboarding_chapter_intro)
    OnboardingChapter.LOOK -> stringResource(Res.string.onboarding_chapter_look)
    OnboardingChapter.PLAY -> stringResource(Res.string.onboarding_chapter_play)
    OnboardingChapter.SAFETY -> stringResource(Res.string.onboarding_chapter_safety)
    OnboardingChapter.FINISH -> stringResource(Res.string.onboarding_chapter_finish)
}
