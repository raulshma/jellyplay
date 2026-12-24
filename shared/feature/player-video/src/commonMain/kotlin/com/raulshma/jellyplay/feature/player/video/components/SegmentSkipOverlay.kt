package com.raulshma.jellyplay.feature.player.video.components

import com.raulshma.jellyplay.core.designsystem.theme.PlayerOverlayTokens
import androidx.compose.animation.AnimatedVisibility
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.ifElse
import com.raulshma.jellyplay.core.ui.tv.tryRequestFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.playerOnScrim
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.model.MediaSegmentType
import com.raulshma.jellyplay.core.ui.model.localizedSkipLabel
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_skip_intro


@Composable
fun SegmentSkipOverlay(
    isVisible: Boolean,
    segmentType: MediaSegmentType,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    initialPromptProgress: State<Float>? = null,
) {
    SkipButtonOverlay(
        isVisible = isVisible,
        text = segmentType.localizedSkipLabel(),
        onSkip = onSkip,
        modifier = modifier,
        focusRequester = focusRequester,
        initialPromptProgress = initialPromptProgress,
    )
}

@Composable
fun IntroSkipOverlay(
    isVisible: Boolean,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    initialPromptProgress: State<Float>? = null,
) {
    SkipButtonOverlay(
        isVisible = isVisible,
        text = stringResource(Res.string.player_video_skip_intro),
        onSkip = onSkip,
        modifier = modifier,
        focusRequester = focusRequester,
        initialPromptProgress = initialPromptProgress,
    )
}

@Composable
private fun SkipButtonOverlay(
    isVisible: Boolean,
    text: String,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    initialPromptProgress: State<Float>? = null,
) {
    val isTv = LocalTvMode.current
    val skipFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleOverlayButton)
    val localFocusRequester = remember { FocusRequester() }
    val tvFocusRequester = focusRequester ?: localFocusRequester

    LaunchedEffect(isVisible, isTv) {
        if (isVisible && isTv) {
            kotlinx.coroutines.delay(300)
            tvFocusRequester.tryRequestFocus("tv_skip_segment")
        }
    }

    AnimatedVisibility(
        visible = isVisible,
        enter = fadeIn(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleIn(initialScale = PlayerOverlayTokens.SEGMENT_SKIP_SCALE, animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) + slideInHorizontally(animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(), initialOffsetX = { it / 3 }),
        exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + scaleOut(targetScale = PlayerOverlayTokens.SEGMENT_SKIP_SCALE, animationSpec = MaterialTheme.motionScheme.fastSpatialSpec()) + slideOutHorizontally(animationSpec = MaterialTheme.motionScheme.slowSpatialSpec(), targetOffsetX = { it / 3 }),
        modifier = modifier,
    ) {
        Column(modifier = Modifier.width(IntrinsicSize.Max)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .tvFocusIndicator(skipFocusState, ShapeCache.smoothPill)
                    .clip(ShapeCache.smoothPill)
                    .background(playerOnScrim().copy(alpha = 0.12f))
                    .appearanceBorder(LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))), ShapeCache.smoothPill)
                    .ifElse(isTv, Modifier.focusRequester(tvFocusRequester))
                    .then(skipFocusState.focusModifier)
                    .clickable(onClick = onSkip)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Icon(
                    imageVector = Tabler.Outline.PlayerTrackNext,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .size(16.dp),
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.3.sp,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            if (initialPromptProgress != null) {
                val progressColor = MaterialTheme.colorScheme.primary
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .height(3.dp)
                        .testTag("skip-prompt-progress")
                        .semantics {
                            progressBarRangeInfo = ProgressBarRangeInfo(initialPromptProgress.value, 0f..1f)
                        },
                ) {
                    val radius = CornerRadius(size.height / 2)
                    drawRoundRect(color = progressColor.copy(alpha = 0.2f), cornerRadius = radius)
                    drawRoundRect(
                        color = progressColor,
                        size = Size(size.width * initialPromptProgress.value.coerceIn(0f, 1f), size.height),
                        cornerRadius = radius,
                    )
                }
            }
        }
    }
}
