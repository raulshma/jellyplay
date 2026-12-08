package com.raulshma.jellyplay.feature.player.video

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.feature.player.video.components.SubtitleCueSearchSheet

/**
 * Player sheet module for the searchable "Sync to Heard Line" subtitle cue
 * sheet ([PlayerSheet.SubtitleCueSearch]). Collects
 * [com.raulshma.jellyplay.feature.player.video.session.SheetsSessionSlice.subtitlePreviewState]
 * sheet-locally (so the router root never recomposes on cue updates) and
 * captures `heardAtMs` + `wasPlayingOnOpen` once at sheet entry.
 */
internal object SubtitleCueSearchSheetModule : PlayerSheetModule {

    override val sheet: PlayerSheet = PlayerSheet.SubtitleCueSearch

    @Composable
    override fun Content(scope: PlayerSheetScope) {
        val sheets = scope.sheets
        val previewState by sheets.subtitlePreviewState.collectAsStateWithLifecycle()
        val heardAtMs = remember { scope.inputs.currentPositionFlow.value }
        val wasPlayingOnOpen = remember { scope.uiState.isPlaying }

        SubtitleCueSearchSheet(
            previewState = previewState,
            heardAtMs = heardAtMs,
            currentDelayMs = scope.uiState.subtitleStyle.offsetMs,
            wasPlayingOnOpen = wasPlayingOnOpen,
            onPause = { scope.viewModel.onEvent(VideoPlayerUiEvent.TransportPlay(false)) },
            onResume = { scope.viewModel.onEvent(VideoPlayerUiEvent.TransportPlay(true)) },
            onSheetVisibleChange = { sheets.setSubtitlePreviewSheetVisible(it) },
            onEnsureCuesLoaded = { sheets.refreshSubtitlePreview() },
            onApplyDelay = { delayMs ->
                scope.viewModel.onEvent(VideoPlayerUiEvent.SetSubtitleDelay(delayMs))
            },
            onJumpToCue = { cueStartMs -> scope.inputs.doSeekTo(cueStartMs) },
            onDismiss = scope.inputs.dismissSheet,
        )
    }
}
