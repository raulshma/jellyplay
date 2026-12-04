package com.raulshma.jellyplay.feature.player.video.components

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.model.ChapterInfo
import com.raulshma.jellyplay.core.model.StreamingQuality
import com.raulshma.jellyplay.core.ui.harness.harnessClickTarget
import com.raulshma.jellyplay.core.ui.player.PlayerIconButton
import com.raulshma.jellyplay.feature.player.video.PlayerSheet
import com.raulshma.jellyplay.feature.player.video.engine.AspectRatio
import com.raulshma.jellyplay.feature.player.video.generated.resources.Res
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_aspect_ratio_label
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_audio
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_chapters
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_episodes
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_info
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_queue_open
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_subtitles
import com.raulshma.jellyplay.feature.player.video.generated.resources.player_video_syncplay
import org.jetbrains.compose.resources.stringResource

// ── Section split: the bottom bar's transport row ─────────────────────────
// The primary control cluster shared by the portrait (single scrolling row)
// and landscape/TV (scrolling left + fixed right) layouts. Moved verbatim
// from PlayerControls.kt as a composition-only section split (the
// VideoPlayerScreenOverlays.kt precedent): the declaration is unchanged
// except `private` → `internal` where the root file calls the symbol. See
// the section-host map on PlayerControls.kt.

/**
 * The primary media controls that appear in the bottom control bar: quality,
 * speed, audio, subtitles, chapters, episodes, the up-next queue, SyncPlay,
 * aspect ratio and info.
 * Extracted so the portrait (single scrolling row) and landscape/TV (scrolling
 * left + fixed right) layouts can host the same set without duplicating it.
 */
@Composable
internal fun PrimaryMediaControls(
    supportsLiveQualitySwitch: Boolean,
    streamingQuality: StreamingQuality,
    playbackSpeed: Float,
    // Pure sheet openers funnel through this (see PlayerControls' KDoc);
    // onSubtitleClick stays separate because it flags the hub's tab state.
    openSheet: (PlayerSheet) -> Unit,
    onSubtitleClick: () -> Unit,
    // subtitle-visibility toggle (the Subtitles button's LONG-press): off
    // remembers the last non-Off track in-session, on silently restores it.
    // Short-press keeps opening the hub.
    onSubtitleToggle: () -> Unit = {},
    chapters: List<ChapterInfo>,
    hasEpisodes: Boolean,
    episodeBrowserEnabled: Boolean,
    // The queue button is the ⋮ menu's "Up next queue" entry without the menu:
    // the caller hands over the shared gate's verdict
    // (SheetControls.queueAvailable — never re-derived here), the count for
    // the label and the same sheet opener.
    queueAvailable: Boolean,
    queueItemCount: Int,
    onQueueClick: () -> Unit,
    isInSyncPlaySession: Boolean,
    currentAspectRatio: AspectRatio,
) {
    if (supportsLiveQualitySwitch) {
        PlayerQualityButton(
            quality = streamingQuality,
            onClick = { openSheet(PlayerSheet.Quality) },
        )
    }
    PlayerSpeedButton(speed = playbackSpeed, onClick = { openSheet(PlayerSheet.Speed) })
    PlayerIconButton(
        icon = Tabler.Outline.Music,
        contentDescription = stringResource(Res.string.player_video_audio),
        onClick = { openSheet(PlayerSheet.Audio) },
    )
    // The CC button: tap = the subtitle hub, LONG-press = the subtitle
    // visibility toggle. PlayerIconButton's internal clickable and the
    // long-press detector below run on separate pointer-input nodes, so a
    // long-press would still synthesize a click on release — the
    // subtitleLongPressed flag swallows exactly that one click (it is reset
    // at every press start, and the semantics/a11y click path never passes
    // through the detector, so TalkBack / D-pad clicks are unaffected).
    var subtitleLongPressed by remember { mutableStateOf(false) }
    PlayerIconButton(
        icon = Tabler.Outline.Subtitles,
        contentDescription = stringResource(Res.string.player_video_subtitles),
        onClick = {
            if (!subtitleLongPressed) onSubtitleClick()
            subtitleLongPressed = false
        },
        // e2e: click-reach target (harness-gated no-op) — see HarnessClickBridge.
        modifier = Modifier
            .harnessClickTarget("player-subtitles-trigger")
            .pointerInput(onSubtitleToggle) {
                detectTapGestures(
                    onPress = { subtitleLongPressed = false },
                    onLongPress = {
                        subtitleLongPressed = true
                        onSubtitleToggle()
                    },
                )
            },
    )
    if (chapters.isNotEmpty()) {
        PlayerIconButton(
            icon = Tabler.Outline.List,
            contentDescription = stringResource(Res.string.player_video_chapters),
            onClick = { openSheet(PlayerSheet.Chapter) },
        )
    }
    if (hasEpisodes && episodeBrowserEnabled) {
        PlayerIconButton(
            icon = Tabler.Outline.ListNumbers,
            contentDescription = stringResource(Res.string.player_video_episodes),
            onClick = { openSheet(PlayerSheet.Episodes) },
        )
    }
    if (queueAvailable) {
        PlayerIconButton(
            icon = Tabler.Outline.Playlist,
            // The count rides the description (the ⋮ row's label), not a badge.
            contentDescription = stringResource(Res.string.player_video_queue_open, queueItemCount),
            onClick = onQueueClick,
        )
    }
    if (isInSyncPlaySession) {
        PlayerIconButton(
            icon = Tabler.Outline.Users,
            contentDescription = stringResource(Res.string.player_video_syncplay),
            onClick = { openSheet(PlayerSheet.SyncPlay) },
            tint = MaterialTheme.colorScheme.primary,
        )
    }
    PlayerIconButton(
        icon = Tabler.Outline.AspectRatio,
        contentDescription = stringResource(Res.string.player_video_aspect_ratio_label),
        onClick = { openSheet(PlayerSheet.AspectRatio) },
        tint = if (currentAspectRatio != AspectRatio.FIT) MaterialTheme.colorScheme.primary else Color.Unspecified,
    )
    PlayerIconButton(
        icon = Tabler.Outline.InfoCircle,
        contentDescription = stringResource(Res.string.player_video_info),
        onClick = { openSheet(PlayerSheet.PlaybackInfo) },
    )
}
