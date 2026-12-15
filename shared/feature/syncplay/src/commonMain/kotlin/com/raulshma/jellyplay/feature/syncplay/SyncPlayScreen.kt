package com.raulshma.jellyplay.feature.syncplay

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import com.raulshma.jellyplay.core.ui.components.clearFloatingNav
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.raulshma.jellyplay.core.model.SyncPlayGroup
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.adaptive.itemSpacing
import com.raulshma.jellyplay.core.ui.components.HeaderStatusIndicator
import com.raulshma.jellyplay.core.ui.message.asText
import com.raulshma.jellyplay.core.ui.components.ImeAlertDialog
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ConfirmState
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ConfirmTone
import com.raulshma.jellyplay.core.ui.components.rememberConfirmState
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.LocalNetworkStatus
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.TooltipIconButton
import com.raulshma.jellyplay.core.ui.components.resolveHeaderStatus
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.model.SyncPlayRepeatMode
import com.raulshma.jellyplay.core.model.SyncPlayShuffleMode
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.generated.resources.Res as CoreUiRes
import com.raulshma.jellyplay.core.ui.generated.resources.core_cancel
import com.raulshma.jellyplay.feature.syncplay.generated.resources.Res
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_cancel
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_connected
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_create
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_create_group
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_create_group_title
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_create_group_together
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_disconnected
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_group_name
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_group_settings
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_join
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_join_group_confirm
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_join_group_question
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_leave
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_leave_group
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_leave_group_confirm_message
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_leave_group_confirm_title
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_no_active_groups
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_participants
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_participants_count
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_pause
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_paused
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_play
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_playing
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_playing_item
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_retry
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_stop
import com.raulshma.jellyplay.feature.syncplay.generated.resources.syncplay_title
import com.raulshma.jellyplay.core.ui.message.UiMessage

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SyncPlayScreen(
    onBack: () -> Unit,
    viewModel: SyncPlayViewModel = koinViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val phase = uiState.loadPhase
    val groups = phase.effectiveGroups()
    val currentGroup = uiState.currentGroup
    // Header folds: in flight (Loading/Refreshing) vs failed — the former
    // isLoading/error fields read straight off the phase (resolveHeaderStatus
    // keeps error > loading precedence).
    val headerLoading = phase is SyncPlayGroupsPhase.Loading || phase is SyncPlayGroupsPhase.Refreshing
    val headerError = phase is SyncPlayGroupsPhase.Failed
    val isInGroup = uiState.isInGroup
    val showCreateDialog = uiState.showCreateDialog
    val networkStatus by LocalNetworkStatus.current.collectAsStateWithLifecycle()
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val contentPad = adaptiveInfo.contentPadding(isTv)
    val spacing = adaptiveInfo.itemSpacing(isTv)

    val snackbarHostState = remember { SnackbarHostState() }
    val leaveConfirm = rememberConfirmState()
    val headerStatus = resolveHeaderStatus(
        isLoading = headerLoading,
        hasError = headerError,
        networkStatus = networkStatus,
    )

    // TV focus-on-launch: focus the first group card or the create-group FAB once data arrives so
    // D-pad input lands on content, not the navigation drawer.
    val listFocusRequester = remember { FocusRequester() }
    val createGroupFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = if (headerError) 0 else groups.size.coerceAtLeast(1),
        tag = "syncplay_init",
    )

    // The initial group load is the ViewModel's init job — the screen's first
    // composition rides it; a LaunchedEffect fetch here would double the
    // request on every entry.

    // The group-list backoff poll lives in the ViewModel (the refresh cycle
    // module); the screen only binds it to visibility. Keyed on membership so
    // the binding restarts on a join/leave exactly like the composable loop
    // it replaced did: polling runs only while NOT in a group.
    LifecycleStartEffect(isInGroup) {
        if (!isInGroup) {
            viewModel.startGroupAutoRefresh()
        }
        onStopOrDispose { viewModel.stopGroupAutoRefresh() }
    }

    LaunchedEffect(Unit) {
        viewModel.notifications.collect { message ->
            snackbarHostState.showSnackbar(
                message = when (message) {
                    is UiMessage.Resource -> getString(message.res)
                    is UiMessage.Raw -> message.text
                },
                duration = SnackbarDuration.Short,
            )
        }
    }

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.syncplay_title),
        onBack = onBack,
        actions = {
            HeaderStatusIndicator(
                status = headerStatus,
                modifier = Modifier.padding(start = 12.dp),
            )
            if (isInGroup) {
                TooltipIconButton(
                    onClick = { leaveConfirm.request { viewModel.leaveGroup() } },
                    imageVector = Tabler.Outline.Logout,
                    contentDescription = stringResource(Res.string.syncplay_leave_group),
                    tooltipText = stringResource(Res.string.syncplay_leave_group),
                )
            }
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Rung precedence preserved byte-equivalent to the former boolean
            // ladder: the error face (Failed over an EMPTY retained list)
            // still outranks the in-group face, via the one when arm below;
            // every other phase flows through the SINGLE content call site
            // (the in-group face when inside a group, else the list over
            // [groups] — Loading carries none, the former initial-load empty
            // flash), so a verb refresh never remounts the list across the
            // Loaded → Refreshing → Loaded transitions.
            val failedOverEmpty = phase as? SyncPlayGroupsPhase.Failed
            FadeThroughAnimatedContent(
                targetState = if (failedOverEmpty != null && failedOverEmpty.staleGroups.isEmpty()) "error" else "content",
                label = "syncPlayScreen",
            ) { extracted ->
            if (failedOverEmpty != null && failedOverEmpty.staleGroups.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SyncPlayErrorFace(
                        message = failedOverEmpty.message,
                        onRetry = viewModel::loadGroups,
                    )
                }
            } else {
                SyncPlayGroupsFace(
                    groups = groups,
                    currentGroup = currentGroup,
                    isInGroup = isInGroup,
                    onTogglePlayback = viewModel::togglePlayback,
                    onStop = viewModel::stop,
                    onLeave = { leaveConfirm.request { viewModel.leaveGroup() } },
                    onSetRepeatMode = viewModel::setRepeatMode,
                    onSetShuffleMode = viewModel::setShuffleMode,
                    onSetIgnoreWait = viewModel::setIgnoreWait,
                    onJoin = viewModel::requestJoin,
                    listFocusRequester = listFocusRequester,
                    contentPad = contentPad,
                    spacing = spacing,
                )
            }
            }

            com.raulshma.jellyplay.core.ui.components.JellyPlaySnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 80.dp),
            )

            AnimatedVisibility(
                visible = !isInGroup,
                enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) + slideInVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(), initialOffsetY = { it }),
                exit = fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) + slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it }),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp)
                    .clearFloatingNav(),
            ) {
                ExtendedFloatingActionButton(
                    onClick = { viewModel.updateShowCreateDialog(true) },
                    shape = ShapeCache.smooth16,
                    modifier = Modifier
                        .then(createGroupFocusState.focusModifier)
                        .tvFocusIndicator(createGroupFocusState, ShapeCache.smooth16),
                    icon = { Icon(Tabler.Outline.Plus, contentDescription = stringResource(Res.string.syncplay_create_group)) },
                    text = { Text(stringResource(Res.string.syncplay_create_group)) },
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateGroupDialog(
            onDismiss = { viewModel.updateShowCreateDialog(false) },
            onCreate = { viewModel.createGroup(it) },
        )
    }

    if (leaveConfirm.isVisible) {
        leaveConfirm.ConfirmDialog(
            title = stringResource(Res.string.syncplay_leave_group_confirm_title),
            message = stringResource(Res.string.syncplay_leave_group_confirm_message),
            confirmText = stringResource(Res.string.syncplay_leave_group),
            dismissText = stringResource(CoreUiRes.string.core_cancel),
        )
    }

    uiState.pendingJoin?.let { pending ->
        ConfirmDialog(
            title = stringResource(Res.string.syncplay_join_group_question),
            message = stringResource(Res.string.syncplay_join_group_confirm, pending.groupName),
            confirmText = stringResource(Res.string.syncplay_join),
            onConfirm = { viewModel.confirmJoin() },
            onDismiss = { viewModel.cancelJoin() },
            dismissText = stringResource(Res.string.syncplay_cancel),
            tone = ConfirmTone.NEUTRAL,
        )
    }
}

/** The Failed-over-empty-list error face (the former first rung, verbatim). */
@Composable
private fun SyncPlayErrorFace(
    message: SyncPlayMessage,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(message.asText(), color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onRetry, modifier = Modifier.focusIndicator()) {
            Text(stringResource(Res.string.syncplay_retry))
        }
    }
}

/**
 * The non-error content face (the former in-group/list rungs, extracted
 * verbatim): the active-group view when inside a group with its header
 * loaded, else the empty state / group list over [groups] (the phase
 * payload for the arm rendering it).
 */
@Composable
private fun SyncPlayGroupsFace(
    groups: List<SyncPlayGroup>,
    currentGroup: com.raulshma.jellyplay.core.model.SyncPlayGroupInfo?,
    isInGroup: Boolean,
    onTogglePlayback: () -> Unit,
    onStop: () -> Unit,
    onLeave: () -> Unit,
    onSetRepeatMode: (SyncPlayRepeatMode) -> Unit,
    onSetShuffleMode: (SyncPlayShuffleMode) -> Unit,
    onSetIgnoreWait: (Boolean) -> Unit,
    onJoin: (SyncPlayGroup) -> Unit,
    listFocusRequester: FocusRequester,
    contentPad: androidx.compose.ui.unit.Dp,
    spacing: androidx.compose.ui.unit.Dp,
) {
    FadeThroughAnimatedContent(
        targetState = when {
            isInGroup && currentGroup != null -> "inGroup"
            groups.isEmpty() -> "empty"
            else -> "list"
        },
        label = "syncPlayGroups",
    ) { face ->
    when (face) {
        "inGroup" -> {
        val group = currentGroup ?: return@FadeThroughAnimatedContent
        val defaultEffectsSpec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
        val fastEffectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
        val fastSpatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
        AnimatedContent(
            targetState = group,
            // The transition keys on the GROUP identity, not the
            // state object: group-state copies (progress, members
            // updating) re-render the content in place instead of
            // re-running the slide transition.
            contentKey = { it.groupId },
            transitionSpec = {
                // Decision 10: a group switch has no spatial hierarchy —
                // fade through (same profile as UiStateAnimatedContent),
                // never slide.
                (fadeIn(defaultEffectsSpec) + scaleIn(initialScale = 0.98f, animationSpec = fastSpatialSpec))
                    .togetherWith(fadeOut(fastEffectsSpec))
            },
            label = "activeGroup",
        ) { group ->
            ActiveGroupView(
                groupInfo = group,
                onTogglePlayback = onTogglePlayback,
                onStop = onStop,
                onLeave = onLeave,
                onSetRepeatMode = onSetRepeatMode,
                onSetShuffleMode = onSetShuffleMode,
                onSetIgnoreWait = onSetIgnoreWait,
            )
        }
        }
        "empty" -> {
        ScreenEmptyState(
            icon = Tabler.Outline.Users,
            title = stringResource(Res.string.syncplay_no_active_groups),
            description = stringResource(Res.string.syncplay_create_group_together),
        )
        }
        else -> {
        // Shared entrance reveal for the whole list — ONE
        // Animatable driven once when the list mounts
        // (rememberDetailEntrance + Modifier.detailEntrance,
        // the DownloadsScreen idiom) replaces the per-row
        // `mutableStateOf + LaunchedEffect + AnimatedVisibility`
        // triple. Rows read the progress inside the
        // graphicsLayer lambda (draw phase), so rows composed
        // later during scroll render at the settled 1f
        // immediately.
        val entrance = rememberDetailEntrance()
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .tvFocusGroupRestorer()
                .focusRequester(listFocusRequester),
            contentPadding = PaddingValues(contentPad),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            itemsIndexed(groups, key = { _, it -> it.groupId }, contentType = { _, _ -> "syncPlayGroup" }) { index, group ->
                SyncPlayGroupCard(
                    group = group,
                    onJoin = { onJoin(group) },
                    modifier = Modifier.detailEntrance(
                        progress = { entrance.value },
                        slideDivisor = 10f,
                        itemIndex = index,
                    ),
                )
            }
        }
    }
    }
    }
}

@Composable
private fun SyncPlayGroupCard(
    group: SyncPlayGroup,
    onJoin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .focusIndicator(ShapeCache.smooth12)
            .clickable(onClick = onJoin),
        shape = ShapeCache.smooth12,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    group.groupName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Tabler.Outline.Users,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        pluralStringResource(Res.plurals.syncplay_participants_count, group.participantCount, group.participantCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                group.playingItemName?.let { name ->
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(Res.string.syncplay_playing_item, name),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            FilledTonalButton(onClick = onJoin, modifier = Modifier.focusIndicator()) {
                Text(stringResource(Res.string.syncplay_join))
            }
        }
    }
}

@Composable
private fun ActiveGroupView(
    groupInfo: com.raulshma.jellyplay.core.model.SyncPlayGroupInfo,
    onTogglePlayback: () -> Unit,
    onStop: () -> Unit,
    onLeave: () -> Unit,
    onSetRepeatMode: (SyncPlayRepeatMode) -> Unit,
    onSetShuffleMode: (SyncPlayShuffleMode) -> Unit,
    onSetIgnoreWait: (Boolean) -> Unit,
) {
    var ignoreWait by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .imePadding(),
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    groupInfo.groupName,
                    style = MaterialTheme.typography.headlineSmall,
                )
                Spacer(Modifier.height(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Tabler.Outline.Users,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        pluralStringResource(Res.plurals.syncplay_participants_count, groupInfo.participants.size, groupInfo.participants.size),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }

                Spacer(Modifier.height(16.dp))

                groupInfo.playingItemName?.let { name ->
                    Text(
                        name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Spacer(Modifier.height(4.dp))
                }

                Text(
                    stringResource(if (groupInfo.isPlaying) Res.string.syncplay_playing else Res.string.syncplay_paused),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (groupInfo.isPlaying) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outline,
                )

                Spacer(Modifier.height(16.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilledTonalButton(onClick = onTogglePlayback, modifier = Modifier.focusIndicator()) {
                        Icon(
                            if (groupInfo.isPlaying) Tabler.Outline.PlayerPause else Tabler.Outline.PlayerPlay,
                            contentDescription = stringResource(if (groupInfo.isPlaying) Res.string.syncplay_pause else Res.string.syncplay_play),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(if (groupInfo.isPlaying) Res.string.syncplay_pause else Res.string.syncplay_play))
                    }
                    FilledTonalButton(onClick = onStop, modifier = Modifier.focusIndicator()) {
                        Icon(Tabler.Outline.PlayerStop, contentDescription = stringResource(Res.string.syncplay_stop))
                    }
                    OutlinedButton(onClick = onLeave, modifier = Modifier.focusIndicator()) {
                        Icon(Tabler.Outline.Logout, contentDescription = stringResource(Res.string.syncplay_leave))
                        Spacer(Modifier.width(4.dp))
                        Text(stringResource(Res.string.syncplay_leave))
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            stringResource(Res.string.syncplay_group_settings),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            var repeatExpanded by remember { mutableStateOf(false) }
            Box {
                FilledTonalButton(onClick = { repeatExpanded = true }, modifier = Modifier.focusIndicator()) {
                    Icon(Tabler.Outline.Repeat, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(groupInfo.repeatMode.name, style = MaterialTheme.typography.labelSmall)
                }
                DropdownMenu(
                    expanded = repeatExpanded,
                    onDismissRequest = { repeatExpanded = false },
                ) {
                    SyncPlayRepeatMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.name) },
                            onClick = {
                                onSetRepeatMode(mode)
                                repeatExpanded = false
                            },
                        )
                    }
                }
            }

            var shuffleExpanded by remember { mutableStateOf(false) }
            Box {
                FilledTonalButton(onClick = { shuffleExpanded = true }, modifier = Modifier.focusIndicator()) {
                    Icon(Tabler.Outline.ArrowsShuffle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(groupInfo.shuffleMode.name, style = MaterialTheme.typography.labelSmall)
                }
                DropdownMenu(
                    expanded = shuffleExpanded,
                    onDismissRequest = { shuffleExpanded = false },
                ) {
                    SyncPlayShuffleMode.entries.forEach { mode ->
                        DropdownMenuItem(
                            text = { Text(mode.name) },
                            onClick = {
                                onSetShuffleMode(mode)
                                shuffleExpanded = false
                            },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        Text(
            stringResource(Res.string.syncplay_participants),
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(groupInfo.participants, key = { it.userId }, contentType = { "participant" }) { participant ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .padding(4.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                participant.userName.take(1).uppercase(),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                participant.userName,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        Text(
                            stringResource(if (participant.isConnected) Res.string.syncplay_connected else Res.string.syncplay_disconnected),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (participant.isConnected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreateGroupDialog(
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit,
) {
    var groupName by remember { mutableStateOf("") }

    ImeAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.syncplay_create_group_title)) },
        text = {
            OutlinedTextField(
                value = groupName,
                onValueChange = { groupName = it },
                label = { Text(stringResource(Res.string.syncplay_group_name)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            FilledTonalButton(
                onClick = { if (groupName.isNotBlank()) onCreate(groupName) },
                enabled = groupName.isNotBlank(),
                modifier = Modifier.focusIndicator(),
            ) {
                Text(stringResource(Res.string.syncplay_create))
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.focusIndicator()) {
                Text(stringResource(Res.string.syncplay_cancel))
            }
        },
    )
}
