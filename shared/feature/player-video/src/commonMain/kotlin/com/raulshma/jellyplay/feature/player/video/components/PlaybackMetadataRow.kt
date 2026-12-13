package com.raulshma.jellyplay.feature.player.video.components

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Clock
import com.composables.icons.tabler.outline.Subtitles
import com.composables.icons.tabler.outline.Wifi
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.ExpressiveColors
import com.raulshma.jellyplay.core.designsystem.theme.DirectPlayBadgeKind
import com.raulshma.jellyplay.core.designsystem.theme.HdrColors
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.monoStyleOr
import com.raulshma.jellyplay.core.designsystem.theme.playerOnScrim
import com.raulshma.jellyplay.core.designsystem.theme.playerScrimColor
import com.raulshma.jellyplay.core.model.MediaStream
import com.raulshma.jellyplay.core.model.StreamType
import com.raulshma.jellyplay.core.model.resolutionLabelFor
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.player.video.TrackOption
import com.raulshma.jellyplay.feature.player.video.engine.EngineVideoStats
import com.raulshma.jellyplay.feature.player.video.engine.HdrContentInfo
import com.raulshma.jellyplay.feature.player.video.engine.PlaybackMetadataSnapshot
import com.raulshma.jellyplay.feature.player.video.engine.hdrFamilyOf
import com.raulshma.jellyplay.feature.player.video.engine.hdrLabelFor
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_mpv_config_chip
import kotlinx.coroutines.flow.StateFlow
import org.jetbrains.compose.resources.stringResource

/**
 * The play-method / resolution / codec / HDR / audio / channels chip row shown
 * above the seekbar in [PlayerControls] (e.g. pill chips for "Direct Play", "4K",
 * "HEVC", "Dolby Vision", "TrueHD Atmos", "7.1").
 *
 * Each metadata item is rendered as a refined glassmorphic pill chip with a
 * category-tuned translucent backdrop, delicate hairline border, and crisp
 * typography. The play-method chip is clickable (when [onPlayMethodClick] is
 * provided) and opens the playback-mode picker; the HDR chip is clickable
 * (when [onHdrClick] is provided) and opens the HDR options sheet; the
 * subtitle delay chip is clickable and triggers the subtitle delay overlay.
 *
 * When [mpvConfigNoticeActive] (the engine's custom-mpv-config subtitle
 * ownership snapshot reports user-owned `sub-*` keys), a warning-tinted chip
 * joins the row so the interaction is visible without opening the subtitle
 * sheet — the sheet's style tab carries the full case-by-case notice, and the
 * chip is the shortcut there.
 *
 * Pure function of its arguments: all state is hoisted to the caller.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlaybackMetadataRow(
    playMethod: String,
    isDirectPlayForced: Boolean,
    hdrType: String?,
    mediaStreams: List<MediaStream>,
    videoStatsFlow: StateFlow<EngineVideoStats>,
    audioTracks: List<TrackOption>,
    isConnectionMetered: Boolean = false,
    subtitleDelayMs: Long = 0L,
    onSubtitleDelayClick: () -> Unit = {},
    onPlayMethodClick: (() -> Unit)? = null,
    onHdrClick: (() -> Unit)? = null,
    mpvConfigNoticeActive: Boolean = false,
    onMpvConfigNoticeClick: (() -> Unit)? = null,
    /** TV: focuses the first actionable chip (the play-method pill). */
    tvFocusRequester: FocusRequester? = null,
    /** TV: Up from any actionable chip. */
    tvUpFocusRequester: FocusRequester? = null,
    /** TV: Down from any actionable chip (the seek bar). */
    tvDownFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    // Leaf collection (the currentPositionFlow pass-down rule): the stats
    // flow is subscribed HERE, not in PlayerControls' root — while "stats for
    // nerds" is on, every deduped publication used to re-execute the whole
    // ~1000-line controls body just to feed this row. The projection below
    // keeps the row's own recomposition confined to the low-churn
    // codec/HDR/channels slice it actually renders; the high-churn tick fields
    // (droppedFrames, bufferedPositionMs, bitrates) never reach composition.
    val videoStatsFull by videoStatsFlow.collectAsStateWithLifecycle()
    val videoStats = remember {
        derivedStateOf {
            PlaybackMetadataSnapshot(
                videoCodec = videoStatsFull.videoCodec,
                videoResolution = videoStatsFull.videoResolution,
                videoHdrType = videoStatsFull.videoHdrType,
                audioCodec = videoStatsFull.audioCodec,
                audioChannels = videoStatsFull.audioChannels,
            )
        }
    }.value
    val videoStream = mediaStreams.firstOrNull { it.type == StreamType.VIDEO }
    val resolutionLabel = deriveResolutionLabel(videoStream, videoStats.videoResolution)
    val videoCodec = formatVideoCodec(videoStream?.codec ?: videoStats.videoCodec)

    // The HDR chip folds through the engine policy's ONE family parser
    // (hdrFamilyOf) — the same vocabulary the HDR sheet and the config
    // builder's hdrContentFromStreams consume; the row keeps only the
    // presentation choices: the DV badge (the DoVi title alone also arms
    // it) and the label fallback chain (claim label → raw stats text).
    val hdrFamily = hdrFamilyOf(
        hdrType,
        videoStats.videoHdrType,
        videoStream?.videoRange,
        videoStream?.videoRangeType,
    )
    val isDolbyVision = hdrFamily == HdrContentInfo.DOLBY_VISION ||
        (videoStream?.videoDoViTitle?.isNotBlank() == true)

    val hdrLabel = when {
        isDolbyVision -> HdrContentInfo.DOLBY_VISION.displayName
        hdrType != null -> hdrLabelFor(hdrType) ?: hdrType.uppercase()
        videoStats.videoHdrType != null -> videoStats.videoHdrType
        else -> null
    }

    val activeAudioTrack = audioTracks.find { it.isSelected }
    val audioCodecFromStats = videoStats.audioCodec
    val audioStream = mediaStreams.firstOrNull { it.type == StreamType.AUDIO }
    val rawAudioCodec = formatAudioCodec(audioCodecFromStats ?: audioStream?.codec)

    val matchText = ((activeAudioTrack?.label ?: "") + " " + (audioStream?.title ?: "") + " " + (audioStream?.displayTitle ?: "") + " " + (audioCodecFromStats ?: "")).lowercase()
    val isAtmos = matchText.contains("atmos")
    val isDtsX = matchText.contains("dts:x") || matchText.contains("dtsx")

    val audioLabel = buildString {
        if (rawAudioCodec != null) {
            append(rawAudioCodec)
            if (isAtmos && !rawAudioCodec.contains("ATMOS", ignoreCase = true)) append(" Atmos")
            else if (isDtsX && !rawAudioCodec.contains("X", ignoreCase = true)) append(" DTS:X")
        } else if (isAtmos) {
            append("Dolby Atmos")
        } else if (isDtsX) {
            append("DTS:X")
        }
    }

    val channels = videoStats.audioChannels ?: audioStream?.channels
    val channelsLabel = channels?.let { ch ->
        when (ch) {
            1 -> "Mono"
            2 -> "Stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> "${ch}ch"
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val warningColor = MaterialTheme.colorScheme.tertiary
    val hdrGold = HdrColors.hdr10Gold
    val dolbyVisionGold = HdrColors.dolbyVisionGold
    val onScrim = playerOnScrim()
    // 0.65 (V-36): at 0.55 the translucent fill picked up the video's hue
    // (olive over yellow-green fields) and the spec chips stopped matching
    // the row's other pills.
    val defaultBackground = playerScrimColor().copy(alpha = 0.65f)
    val defaultBorder = onScrim.copy(alpha = 0.16f)

    val isDirectPlay = !isDirectPlayForced && playMethod.equals("Direct Play", ignoreCase = true)
    val isTranscode = isDirectPlayForced || playMethod.lowercase().contains("transcod")

    // The Direct Play badge kind is a player token: Expressive paints the
    // plum admin badge; flat-panel rows take T3's accent-on-surface hairline
    // badge; everyone else the primary wash.
    val directPlayBadgeKind = LocalThemeAppearance.current.player.directPlayBadgeKind
    val (playMethodTextColor, playMethodContainerColor, playMethodBorderColor, playMethodHasDot) = when {
        isDirectPlay && directPlayBadgeKind == DirectPlayBadgeKind.ADMIN -> Quadruple(
            ExpressiveColors.onBadgeAdmin,
            ExpressiveColors.badgeAdmin,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
            true,
        )
        isDirectPlay && directPlayBadgeKind == DirectPlayBadgeKind.HAIRLINE_ACCENT -> Quadruple(
            MaterialTheme.colorScheme.primary,
            MaterialTheme.colorScheme.surfaceContainerHigh,
            MaterialTheme.colorScheme.outline,
            true,
        )
        isDirectPlay -> Quadruple(
            primaryColor,
            primaryColor.copy(alpha = 0.14f),
            primaryColor.copy(alpha = 0.32f),
            true,
        )
        isTranscode -> Quadruple(
            warningColor,
            warningColor.copy(alpha = 0.14f),
            warningColor.copy(alpha = 0.35f),
            true,
        )
        else -> Quadruple(
            onScrim,
            defaultBackground,
            defaultBorder,
            false,
        )
    }
    val playMethodLabel = if (isDirectPlayForced) "Direct Play \u26A0" else playMethod

    val mpvConfigChipLabel = stringResource(Res.string.player_video_mpv_config_chip)

    val items = remember(
        playMethodLabel,
        resolutionLabel,
        videoCodec,
        hdrLabel,
        audioLabel,
        channelsLabel,
        playMethodTextColor,
        playMethodContainerColor,
        playMethodBorderColor,
        playMethodHasDot,
        isConnectionMetered,
        subtitleDelayMs,
        onPlayMethodClick,
        onHdrClick,
        onSubtitleDelayClick,
        mpvConfigNoticeActive,
        mpvConfigChipLabel,
        onMpvConfigNoticeClick,
    ) {
        listOfNotNull(
            MetadataItem(
                text = playMethodLabel,
                textColor = playMethodTextColor,
                containerColor = playMethodContainerColor,
                borderColor = playMethodBorderColor,
                hasIndicatorDot = playMethodHasDot,
                dotColor = playMethodTextColor,
                onClick = onPlayMethodClick,
            ),
            resolutionLabel?.let {
                MetadataItem(
                    text = it,
                    textColor = onScrim,
                    containerColor = defaultBackground,
                    borderColor = defaultBorder,
                    mono = true,
                )
            },
            videoCodec?.let {
                MetadataItem(
                    text = it,
                    textColor = onScrim,
                    containerColor = defaultBackground,
                    borderColor = defaultBorder,
                    mono = true,
                )
            },
            hdrLabel?.let {
                if (isDolbyVision) {
                    MetadataItem(
                        text = it,
                        textColor = dolbyVisionGold,
                        containerColor = dolbyVisionGold.copy(alpha = 0.12f),
                        borderColor = hdrGold.copy(alpha = 0.50f),
                        onClick = onHdrClick,
                    )
                } else {
                    MetadataItem(
                        text = it,
                        textColor = hdrGold,
                        containerColor = hdrGold.copy(alpha = 0.12f),
                        borderColor = hdrGold.copy(alpha = 0.40f),
                        onClick = onHdrClick,
                    )
                }
            },
            if (audioLabel.isNotBlank()) {
                if (isAtmos || isDtsX) {
                    MetadataItem(
                        text = audioLabel,
                        textColor = dolbyVisionGold,
                        containerColor = dolbyVisionGold.copy(alpha = 0.10f),
                        borderColor = hdrGold.copy(alpha = 0.38f),
                    )
                } else {
                    MetadataItem(
                        text = audioLabel,
                        textColor = onScrim.copy(alpha = 0.95f),
                        containerColor = defaultBackground,
                        borderColor = defaultBorder,
                        mono = true,
                    )
                }
            } else null,
            channelsLabel?.let {
                MetadataItem(
                    text = it,
                    textColor = onScrim.copy(alpha = 0.90f),
                    containerColor = defaultBackground,
                    borderColor = defaultBorder,
                    mono = true,
                )
            },
            if (subtitleDelayMs != 0L) {
                MetadataItem(
                    text = "Sub Delay ${formatDelayLabel(subtitleDelayMs)}",
                    textColor = primaryColor,
                    containerColor = primaryColor.copy(alpha = 0.16f),
                    borderColor = primaryColor.copy(alpha = 0.40f),
                    icon = Tabler.Outline.Clock,
                    onClick = onSubtitleDelayClick,
                )
            } else null,
            // Metered link explains a silent quality cap (AUTO caps at
            // MAX_BITRATE_METERED on cellular/metered Wi-Fi). Rendered as a
            // warning badge so the user understands why high-bitrate media transcodes.
            if (isConnectionMetered) {
                MetadataItem(
                    text = "Metered",
                    textColor = warningColor,
                    containerColor = warningColor.copy(alpha = 0.14f),
                    borderColor = warningColor.copy(alpha = 0.35f),
                    icon = Tabler.Outline.Wifi,
                )
            } else null,
            // Custom mpv config owns sub-* styling keys this session: in-app
            // subtitle-style controls for those keys are no-ops. The chip
            // surfaces that here — where the playback mode already lives —
            // and clicks through to the subtitle hub, whose style tab spells
            // out the full case-by-case notice (owned keys, the ASS force
            // requirement, the mpv.conf quoting trap).
            if (mpvConfigNoticeActive) {
                MetadataItem(
                    text = mpvConfigChipLabel,
                    textColor = warningColor,
                    containerColor = warningColor.copy(alpha = 0.14f),
                    borderColor = warningColor.copy(alpha = 0.35f),
                    icon = Tabler.Outline.Subtitles,
                    onClick = onMpvConfigNoticeClick,
                )
            } else null,
        )
    }

    if (items.isEmpty()) return

    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 2.dp, bottom = 1.dp)
            // Requesting this focuses the first focusable chip; only the
            // actionable chips (play method / HDR / sub delay / mpv notice)
            // carry a focus target, so passive info pills never trap the D-pad.
            .then(
                if (tvFocusRequester != null) {
                    Modifier.focusRequester(tvFocusRequester)
                } else {
                    Modifier
                }
            ),
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.Start),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        items.forEach { item ->
            MetadataChip(
                item = item,
                onClick = item.onClick,
                tvUpFocusRequester = tvUpFocusRequester,
                tvDownFocusRequester = tvDownFocusRequester,
            )
        }
    }
}

@Composable
private fun MetadataChip(
    item: MetadataItem,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    tvUpFocusRequester: FocusRequester? = null,
    tvDownFocusRequester: FocusRequester? = null,
) {
    val isTv = LocalTvMode.current
    val tvFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)

    Box(
        modifier = modifier
            // Focus chrome first: the glow's elevation shadow has to sit
            // behind the opaque pill fill and outside its clip, or it reads as
            // an inset blob painted over the chip.
            .then(
                if (onClick != null) {
                    Modifier
                        .then(if (isTv) tvFocusState.focusModifier else Modifier)
                        .then(if (isTv) Modifier.tvFocusIndicator(tvFocusState, ShapeCache.smoothPill) else Modifier)
                } else Modifier
            )
            .clip(ShapeCache.smoothPill)
            .background(item.containerColor)
            .appearanceBorder(LocalThemeAppearance.current.bundleBorder(BorderStroke(1.dp, item.borderColor)), ShapeCache.smoothPill)
            .then(
                if (onClick != null) {
                    Modifier
                        .then(
                            if (isTv && (tvUpFocusRequester != null || tvDownFocusRequester != null)) {
                                Modifier.focusProperties {
                                    tvUpFocusRequester?.let { up = it }
                                    tvDownFocusRequester?.let { down = it }
                                }
                            } else Modifier
                        )
                        .clickable(role = Role.Button, onClick = onClick)
                        .semantics { role = Role.Button }
                } else Modifier
            )
            .padding(horizontal = 11.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.5.dp),
        ) {
            if (item.hasIndicatorDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(item.dotColor),
                )
            }
            if (item.icon != null) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = item.textColor,
                    modifier = Modifier.size(14.dp),
                )
            }
            Text(
                text = item.text,
                color = item.textColor,
                // Spec chips (480p / H.264 / AAC / Stereo) render in the
                // row's mono token where the variant declares one.
                style = if (item.mono) {
                    LocalThemeAppearance.current.monoStyleOr(legacySpecChipStyle())
                } else {
                    legacySpecChipStyle()
                },
            )
        }
    }
}

/** Legacy spec-chip fallback style (Bold tracked labelSmall) when the row declares no mono. */
@Composable
private fun legacySpecChipStyle() = MaterialTheme.typography.labelSmall.copy(
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.5.sp,
    fontSize = 12.sp,
)

private fun deriveResolutionLabel(
    videoStream: MediaStream?,
    videoResolutionFromStats: String?,
): String? {
    val height = videoStream?.height
    val width = videoStream?.width
    if (height != null || width != null) {
        return resolutionLabelFor(width, height)
    }
    if (!videoResolutionFromStats.isNullOrBlank()) {
        val parts = videoResolutionFromStats.lowercase().split("x")
        if (parts.size == 2) {
            val statWidth = parts[0].trim().toIntOrNull()
            val statHeight = parts[1].trim().toIntOrNull()
            if (statHeight != null || statWidth != null) {
                return resolutionLabelFor(statWidth, statHeight)
            }
        }
    }
    return null
}

private fun formatVideoCodec(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val upper = raw.trim().uppercase()
    return when {
        upper == "H264" || upper == "AVC" -> "H.264"
        upper == "H265" || upper == "HEVC" -> "HEVC"
        upper == "AV1" -> "AV1"
        upper == "VP9" -> "VP9"
        upper == "VP8" -> "VP8"
        upper.contains("MPEG4") || upper.contains("MP4V") -> "MPEG-4"
        upper.contains("MPEG2") -> "MPEG-2"
        else -> upper
    }
}

private fun formatAudioCodec(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val upper = raw.trim().uppercase()
    return when {
        upper == "EAC3" || upper == "E-AC3" || upper == "EC-3" -> "E-AC-3"
        upper == "AC3" || upper == "AC-3" -> "AC-3"
        upper == "TRUEHD" -> "TrueHD"
        upper == "DTSHD" || upper == "DTS-HD" -> "DTS-HD"
        upper == "DTSHD_MA" || upper == "DTS-HD MA" -> "DTS-HD MA"
        upper == "DCA" || upper == "DTS" -> "DTS"
        upper == "FLAC" -> "FLAC"
        upper == "AAC" -> "AAC"
        upper == "OPUS" -> "Opus"
        upper == "VORBIS" -> "Vorbis"
        upper == "MP3" -> "MP3"
        upper == "ALAC" -> "ALAC"
        upper == "PCM" || upper.contains("PCM") -> "PCM"
        else -> upper
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)

private data class MetadataItem(
    val text: String,
    val textColor: Color,
    val containerColor: Color,
    val borderColor: Color,
    val icon: ImageVector? = null,
    val hasIndicatorDot: Boolean = false,
    val dotColor: Color = Color.Unspecified,
    val onClick: (() -> Unit)? = null,
    /** Technical spec chips (480p, H.264, AAC…): mono face under Expressive. */
    val mono: Boolean = false,
)

