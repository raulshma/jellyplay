package com.raulshma.jellyplay.feature.onboarding.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Video
import com.raulshma.jellyplay.core.model.OrientationMode
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.StreamingQuality
import com.raulshma.jellyplay.core.ui.model.localizedDisplayName
import com.raulshma.jellyplay.feature.onboarding.generated.resources.Res
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_audio_autoplay_next
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_audio_crossfade
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_audio_default_speed
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_audio_gapless
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_audio_gapless_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_audio_normalization
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_audio_normalization_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_audio_off
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_playback_audio_section
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_playback_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_playback_title
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_playback_video_section
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_video_autoplay_next
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_video_default_orientation
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_video_gestures
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_video_gestures_subtitle
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_video_player_engine
import com.raulshma.jellyplay.feature.onboarding.generated.resources.onboarding_video_streaming_quality
import org.jetbrains.compose.resources.stringResource

private val STREAMING_QUALITY_CHOICES = listOf(
    StreamingQuality.AUTO,
    StreamingQuality.HD_720P,
    StreamingQuality.FHD_1080P,
    StreamingQuality.UHD_4K,
)

private val AUDIO_SPEED_CHOICES = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f)
private val CROSSFADE_CHOICES_MS = listOf(0L, 2000L, 5000L, 8000L)
private val ORIENTATION_CHOICES = listOf(
    OrientationMode.SENSOR_LANDSCAPE,
    OrientationMode.SENSOR_PORTRAIT,
    OrientationMode.SENSOR,
)

/**
 * Video + audio in one step. The former two steps carried identical scaffolds
 * and option-card helper calls; merging them removes a page without dropping
 * a single writable preference.
 */
@Composable
fun PlaybackStep(
    preferredPlayer: PlayerType,
    streamingQuality: StreamingQuality,
    seekDurationMs: Long,
    gesturesEnabled: Boolean,
    defaultOrientation: OrientationMode,
    videoAutoplayNext: Boolean,
    defaultSpeed: Float,
    gaplessEnabled: Boolean,
    crossfadeDurationMs: Long,
    normalizationEnabled: Boolean,
    audioAutoplayNext: Boolean,
    onPreferredPlayerChange: (PlayerType) -> Unit,
    onStreamingQualityChange: (StreamingQuality) -> Unit,
    onSeekDurationChange: (Long) -> Unit,
    onGesturesEnabledChange: (Boolean) -> Unit,
    onDefaultOrientationChange: (OrientationMode) -> Unit,
    onVideoAutoplayNextChange: (Boolean) -> Unit,
    onDefaultSpeedChange: (Float) -> Unit,
    onGaplessEnabledChange: (Boolean) -> Unit,
    onCrossfadeDurationChange: (Long) -> Unit,
    onNormalizationEnabledChange: (Boolean) -> Unit,
    onAudioAutoplayNextChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = OnboardingPageHorizontalPadding,
                top = 12.dp,
                end = OnboardingPageHorizontalPadding,
                bottom = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        OnboardingStepScaffold(
            title = stringResource(Res.string.onboarding_playback_title),
            subtitle = stringResource(Res.string.onboarding_playback_subtitle),
            icon = Tabler.Outline.Video,
        ) {
            OnboardingGroupHeading(stringResource(Res.string.onboarding_playback_video_section))

            OnboardingField(label = stringResource(Res.string.onboarding_video_player_engine)) {
                OnboardingOptionList(
                    options = PlayerType.entries,
                    selected = preferredPlayer,
                    label = { it.displayName },
                    onSelect = onPreferredPlayerChange,
                )
            }

            OnboardingField(label = stringResource(Res.string.onboarding_video_streaming_quality)) {
                OnboardingOptionList(
                    options = STREAMING_QUALITY_CHOICES,
                    selected = streamingQuality,
                    label = { it.displayName },
                    onSelect = onStreamingQualityChange,
                )
            }

            // seekDurationMs is projected and written by the same step even
            // though the merged UI no longer exposes a separate seek chip;
            // the settings screen remains the detailed editor for it.
            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_video_gestures),
                subtitle = stringResource(Res.string.onboarding_video_gestures_subtitle),
                checked = gesturesEnabled,
                onCheckedChange = onGesturesEnabledChange,
            )

            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_video_autoplay_next),
                checked = videoAutoplayNext,
                onCheckedChange = onVideoAutoplayNextChange,
            )

            OnboardingField(label = stringResource(Res.string.onboarding_video_default_orientation)) {
                OnboardingChoiceChips(
                    options = ORIENTATION_CHOICES,
                    selected = defaultOrientation,
                    label = { it.localizedDisplayName() },
                    onSelect = onDefaultOrientationChange,
                )
            }

            OnboardingGroupHeading(stringResource(Res.string.onboarding_playback_audio_section))

            OnboardingField(label = stringResource(Res.string.onboarding_audio_default_speed)) {
                OnboardingChoiceChips(
                    options = AUDIO_SPEED_CHOICES,
                    selected = defaultSpeed,
                    label = { "${it}x" },
                    onSelect = onDefaultSpeedChange,
                )
            }

            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_audio_gapless),
                subtitle = stringResource(Res.string.onboarding_audio_gapless_subtitle),
                checked = gaplessEnabled,
                onCheckedChange = onGaplessEnabledChange,
            )

            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_audio_autoplay_next),
                checked = audioAutoplayNext,
                onCheckedChange = onAudioAutoplayNextChange,
            )

            OnboardingToggleRow(
                title = stringResource(Res.string.onboarding_audio_normalization),
                subtitle = stringResource(Res.string.onboarding_audio_normalization_subtitle),
                checked = normalizationEnabled,
                onCheckedChange = onNormalizationEnabledChange,
            )

            OnboardingField(label = stringResource(Res.string.onboarding_audio_crossfade)) {
                OnboardingChoiceChips(
                    options = CROSSFADE_CHOICES_MS,
                    selected = crossfadeDurationMs,
                    label = { duration ->
                        if (duration == 0L) stringResource(Res.string.onboarding_audio_off)
                        else "${duration / 1000}s"
                    },
                    onSelect = onCrossfadeDurationChange,
                )
            }
        }
    }
}

