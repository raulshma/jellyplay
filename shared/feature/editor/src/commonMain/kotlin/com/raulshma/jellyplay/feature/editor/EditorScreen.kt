package com.raulshma.jellyplay.feature.editor

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.ui.components.ConfirmAction
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ConfirmTone
import com.raulshma.jellyplay.core.ui.components.ErrorBanner
import com.raulshma.jellyplay.core.ui.components.JellyPlayBackHandler
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.downloads.RefreshMetadataSheet
import com.raulshma.jellyplay.core.ui.harness.harnessClickTarget
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.ui.tv.tvFocusRestorer
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.feature.editor.components.ImagesTab
import com.raulshma.jellyplay.feature.editor.components.MetadataTab
import com.raulshma.jellyplay.feature.editor.components.SubtitlesTab
import kotlinx.coroutines.launch
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import org.jetbrains.compose.resources.stringResource
import com.raulshma.jellyplay.feature.editor.generated.resources.Res
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_default_title
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_discard_action
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_discard_message
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_discard_title
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_dismiss
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_keep_editing
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_refresh_metadata
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_save
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_saving
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_tab_images
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_tab_metadata
import com.raulshma.jellyplay.feature.editor.generated.resources.editor_tab_subtitles
import org.koin.compose.viewmodel.koinViewModel

/**
 * The editor screen's ONE saveable dialog slot — replaces the former
 * `showDiscardDialog` + `showRefreshSheet` pair of `rememberSaveable`
 * booleans (both true stacked the discard dialog over the refresh sheet).
 * [None] is an arm (not a nullable slot) so the value round-trips through
 * [EditorScreenDialogSaver] as a plain ordinal: process-death restore
 * lands in the same three states the booleans could restore to, minus the
 * illegal fourth. Reset per item via the `rememberSaveable(itemId)` key,
 * exactly as the booleans reset.
 */
internal enum class EditorScreenDialog {
    None,
    Discard,
    RefreshMetadata,
}

/**
 * Ordinal saver for the [EditorScreenDialog] state holder (the
 * `rememberSaveable` saver type is over the `MutableState`, per the
 * NavigationState precedent); an out-of-range restored ordinal (a future
 * arm removed across a process-death boundary) degrades to
 * [EditorScreenDialog.None] rather than crashing the restore.
 */
internal val EditorScreenDialogSaver =
    androidx.compose.runtime.saveable.Saver<androidx.compose.runtime.MutableState<EditorScreenDialog>, Int>(
        save = { it.value.ordinal },
        restore = { ordinal ->
            mutableStateOf(EditorScreenDialog.entries.getOrElse(ordinal) { EditorScreenDialog.None })
        },
    )

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EditorScreen(
    itemId: String,
    onBack: () -> Unit,
    viewModel: EditorViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(itemId) {
        viewModel.onEvent(EditorUiEvent.LoadEditorData(itemId))
    }

    // Unsaved-changes guard: when the editor is dirty, intercept system back
    // (including the TV remote Back button) and confirm before discarding.
    // The ONE saveable slot (see EditorScreenDialog) survives config
    // changes and process death; reset whenever a different item is loaded.
    var editorDialog by rememberSaveable(itemId, saver = EditorScreenDialogSaver) {
        mutableStateOf(EditorScreenDialog.None)
    }
    // The save machine's one exhaustive fold: every save-phase read below
    // (the discard dialog's Save choice, the toolbar button's enabled/
    // spinner/label) draws from this single derivation, so an arm added to
    // EditorSavePhase must answer here before it compiles.
    val saving = when (uiState.savePhase) {
        EditorSavePhase.Saving -> true
        EditorSavePhase.Idle -> false
    }
    JellyPlayBackHandler(enabled = uiState.isDirty && editorDialog != EditorScreenDialog.Discard) {
        editorDialog = EditorScreenDialog.Discard
    }
    if (editorDialog == EditorScreenDialog.RefreshMetadata && uiState.mediaDetail != null) {
        RefreshMetadataSheet(
            itemName = uiState.mediaDetail?.item?.name.orEmpty(),
            onConfirm = { option ->
                editorDialog = EditorScreenDialog.None
                viewModel.onEvent(EditorUiEvent.RefreshMetadata(option))
            },
            onDismiss = { editorDialog = EditorScreenDialog.None },
        )
    }
    if (editorDialog == EditorScreenDialog.Discard) {
        ConfirmDialog(
            title = stringResource(Res.string.editor_discard_title),
            message = stringResource(Res.string.editor_discard_message),
            confirmText = stringResource(Res.string.editor_discard_action),
            onConfirm = { onBack() },
            onDismiss = { editorDialog = EditorScreenDialog.None },
            dismissText = stringResource(Res.string.editor_keep_editing),
            tone = ConfirmTone.DESTRUCTIVE,
            // The third "Save" choice only makes sense when the user can still
            // save (dirty + not mid-save); otherwise this collapses to a plain
            // Discard / Keep editing pair.
            secondaryAction = if (!saving) {
                ConfirmAction(
                    text = stringResource(Res.string.editor_save),
                    tone = ConfirmTone.PRIMARY,
                    onClick = {
                        // A dialog must never outlive the command it launched.
                        editorDialog = EditorScreenDialog.None
                        viewModel.onEvent(EditorUiEvent.SaveMetadata)
                    },
                )
            } else {
                null
            },
        )
    }

    // TV focus-on-launch: focus the tab row once data arrives so D-pad input lands on content,
    // not the navigation drawer.
    val contentFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = contentFocusRequester,
        itemCount = if (uiState.mediaDetail == null) 0 else 1,
        tag = "editor_init",
    )

    JellyPlayScreenScaffold(
        title = uiState.mediaDetail?.item?.name ?: stringResource(Res.string.editor_default_title),
        onBack = {
            // Route the toolbar back arrow through the same dirty-check as
            // system back so neither path silently discards unsaved edits.
            if (uiState.isDirty) editorDialog = EditorScreenDialog.Discard else onBack()
        },
        actions = {
            // Server-side metadata refresh (the shared core/ui mode sheet).
            // Admin-gated like Save — the server 403s non-admins anyway.
            if (uiState.isAdmin && uiState.mediaDetail != null) {
                val refreshFocusState = rememberTvFocusState()
                IconButton(
                    onClick = { editorDialog = EditorScreenDialog.RefreshMetadata },
                    modifier = Modifier
                        .then(refreshFocusState.focusModifier)
                        .tvFocusIndicator(refreshFocusState, ShapeCache.smooth12),
                ) {
                    Icon(
                        Tabler.Outline.Refresh,
                        contentDescription = stringResource(Res.string.editor_refresh_metadata),
                    )
                }
            }
            val saveFocusState = rememberTvFocusState()
            FilledTonalButton(
                onClick = { viewModel.onEvent(EditorUiEvent.SaveMetadata) },
                enabled = uiState.isAdmin && uiState.isDirty && !saving,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .then(saveFocusState.focusModifier)
                    .tvFocusIndicator(saveFocusState, ShapeCache.smooth12),
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                } else {
                    Icon(
                        Tabler.Outline.Check,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (saving) stringResource(Res.string.editor_saving) else stringResource(Res.string.editor_save))
            }
        },
    ) {
        val pagerState = rememberPagerState(pageCount = { 3 })
        val scope = rememberCoroutineScope()

        // First-load reveal (ADR-0025 decision 9): ONE entrance scalar
        // gated on the item landing, read in the draw phase over the
        // whole tab/pager column — no per-tab or per-field animation
        // state. Page-to-page motion stays the pager's own
        // finger-tracked swipe (functional, exempt from suppression);
        // wrapping the pager in AnimatedContent would fight it.
        val entrance = rememberDetailEntrance(start = uiState.mediaDetail != null)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .tvFocusRestorer()
                .focusGroup()
                .focusRequester(contentFocusRequester)
                .detailEntrance(progress = { entrance.value }),
        ) {
            // Every failure the editor can surface renders here: action
            // failures (upload / save / delete / refresh / provider-download
            // note) land in uiState.actionError and a failed load lands in
            // loadPhase's Failed arm — bannerError is the fold that preserves
            // the old single-error field's last-write-wins ordering. Rendered
            // inline + dismissible so the user sees the failure instead of a
            // silently re-enabled button. Matches the ErrorBanner convention
            // used by sibling admin screens.
            uiState.bannerError?.let { errorMessage ->
                ErrorBanner(
                    message = errorMessage,
                    onDismiss = { viewModel.onEvent(EditorUiEvent.ClearError) },
                    dismissLabel = stringResource(Res.string.editor_dismiss),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }

            PrimaryTabRow(
                selectedTabIndex = pagerState.currentPage,
            ) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { scope.launch { pagerState.animateScrollToPage(0) } },
                    text = { Text(stringResource(Res.string.editor_tab_metadata)) },
                    icon = { Icon(Tabler.Outline.Edit, contentDescription = null) },
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { scope.launch { pagerState.animateScrollToPage(1) } },
                    text = { Text(stringResource(Res.string.editor_tab_images)) },
                    icon = { Icon(Tabler.Outline.Photo, contentDescription = null) },
                    // e2e: click-reach target (harness-gated no-op) — see HarnessClickBridge.
                    modifier = Modifier.harnessClickTarget("editor-tab-images"),
                )
                Tab(
                    selected = pagerState.currentPage == 2,
                    onClick = { scope.launch { pagerState.animateScrollToPage(2) } },
                    text = { Text(stringResource(Res.string.editor_tab_subtitles)) },
                    icon = { Icon(Tabler.Outline.Subtitles, contentDescription = null) },
                    // e2e: click-reach target (harness-gated no-op) — see HarnessClickBridge.
                    modifier = Modifier.harnessClickTarget("editor-tab-subtitles"),
                )
            }

                HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                when (page) {
                    0 -> MetadataTab(viewModel = viewModel)
                    1 -> ImagesTab(viewModel = viewModel)
                    2 -> SubtitlesTab(viewModel = viewModel)
                }
            }
        }
    }
}

