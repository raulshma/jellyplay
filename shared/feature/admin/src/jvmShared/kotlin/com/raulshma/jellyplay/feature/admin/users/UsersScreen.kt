package com.raulshma.jellyplay.feature.admin.users

import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.raulshma.jellyplay.core.ui.components.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.unit.dp
import org.koin.compose.viewmodel.koinViewModel
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Refresh
import com.composables.icons.tabler.outline.UserPlus
import com.raulshma.jellyplay.feature.admin.generated.resources.Res
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_add_user_cd
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_cancel
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_delete
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_delete_user_body
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_delete_user_title
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_no_users
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_refresh
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_unknown_error
import com.raulshma.jellyplay.feature.admin.generated.resources.admin_users_title
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.bottomPadding
import com.raulshma.jellyplay.core.ui.components.ConfirmDialog
import com.raulshma.jellyplay.core.ui.components.ConfirmTone
import com.raulshma.jellyplay.core.ui.components.AddListRow
import com.raulshma.jellyplay.core.ui.components.ErrorScreen
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.ScreenLoadingState
import com.raulshma.jellyplay.core.ui.components.clearFloatingNav
import com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.core.model.ManagedUser
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.feature.admin.users.components.CreateUserDialog
import com.raulshma.jellyplay.feature.admin.users.components.UserRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsersScreen(
    onBack: () -> Unit,
    onUserDetail: (String) -> Unit,
    viewModel: UsersViewModel = koinViewModel(),
) {
    val state = viewModel.state
    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val backgroundColorState = rememberScreenBackgroundColorState()

    // TV focus-on-launch: focus the first user once the list arrives so D-pad input lands on
    // content, not the navigation drawer.
    val listFocusRequester = remember { FocusRequester() }
    TvGrabInitialFocus(
        focusRequester = listFocusRequester,
        itemCount = when (val phase = state.loadPhase) {
            is UsersLoadPhase.Loaded -> phase.users.size
            is UsersLoadPhase.Refreshing -> phase.staleUsers.size
            else -> 0
        },
        tag = "users_init",
    )

    var createName by remember { mutableStateOf("") }
    var createPassword by remember { mutableStateOf("") }

    if (state.showCreateDialog) {
        CreateUserDialog(
            name = createName,
            password = createPassword,
            onNameChange = { createName = it },
            onPasswordChange = { createPassword = it },
            onConfirm = {
                viewModel.createUser(createName.trim(), createPassword.ifBlank { null })
                createName = ""
                createPassword = ""
            },
            onDismiss = {
                viewModel.dismissCreateDialog()
                createName = ""
                createPassword = ""
            },
        )
    }

    if (viewModel.deleteConfirmation.isPending) {
        val target = viewModel.deleteConfirmation.item
        ConfirmDialog(
            title = stringResource(Res.string.admin_delete_user_title),
            message = stringResource(Res.string.admin_delete_user_body, target?.name ?: ""),
            confirmText = stringResource(Res.string.admin_delete),
            dismissText = stringResource(Res.string.admin_cancel),
            tone = ConfirmTone.DESTRUCTIVE,
            confirmLoading = state.isDeleting,
            onConfirm = { viewModel.deleteUser() },
            onDismiss = { viewModel.dismissDeleteDialog() },
        )
    }

    val refreshFocusState = rememberTvFocusState()
    JellyPlayScreenScaffold(
        title = stringResource(Res.string.admin_users_title),
        onBack = onBack,
        backgroundColorState = backgroundColorState,
        actions = {
            IconButton(
                onClick = { viewModel.refresh() },
                modifier = Modifier.then(refreshFocusState.focusModifier).tvFocusIndicator(refreshFocusState, CircleShape),
            ) { Icon(Tabler.Outline.Refresh, contentDescription = stringResource(Res.string.admin_refresh)) }
        },
    ) {
        // JellyPlayScreenScaffold has no floatingActionButton slot, so overlay the FAB inside a
        // fillMaxSize Box whose first child is the screen content and second child is the FAB
        // aligned bottom-end. Same visual result as a scaffold FAB slot.
        Box(modifier = Modifier.fillMaxSize()) {
            // ONE content call site: Loaded and Refreshing both flow through
            // the else arm (payload extracted once, indicator from the arm),
            // so a refresh never remounts the list across the
            // Loaded → Refreshing → Loaded transitions.
            FadeThroughAnimatedContent(
                targetState = state.loadPhase,
                contentKey = { it::class },
                label = "users",
            ) { phase ->
            when (phase) {
                UsersLoadPhase.Loading -> ScreenLoadingState(modifier = Modifier.fillMaxSize())
                is UsersLoadPhase.Failed -> {
                    ErrorScreen(
                        message = phase.message ?: stringResource(Res.string.admin_unknown_error),
                        onRetry = { viewModel.loadUsers() },
                    )
                }
                else -> {
                    // Loaded/Refreshing only reach here (Loading/Failed above).
                    val payload = phase.payloadOrEmpty()
                    UsersListContent(
                        users = payload.users,
                        currentUserId = payload.currentUserId,
                        isRefreshing = phase is UsersLoadPhase.Refreshing,
                        onRefresh = viewModel::refresh,
                        avatarUrlFor = viewModel::avatarUrl,
                        onUserDetail = onUserDetail,
                        onDelete = viewModel::showDeleteDialog,
                        onAddUser = viewModel::showCreateDialog,
                        listFocusRequester = listFocusRequester,
                        bottomPadding = adaptiveInfo.bottomPadding(isTv),
                        isTv = isTv,
                    )
                }
            }
            }
            // FAB clears the floating nav bar + the gesture-nav inset and rides
            // its hide/show animation via clearFloatingNav. Presence-aware: the
            // desktop shell paints no floating nav, so only margin + inset
            // remain there.
            if (!isTv) {
                val addUserFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
                FloatingActionButton(
                    onClick = { viewModel.showCreateDialog() },
                    shape = ShapeCache.smooth16,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .then(addUserFocusState.focusModifier)
                        .tvFocusIndicator(addUserFocusState, ShapeCache.smooth16)
                        .padding(end = 16.dp)
                        .clearFloatingNav(),
                ) {
                    Icon(Tabler.Outline.UserPlus, contentDescription = stringResource(Res.string.admin_add_user_cd))
                }
            }
        }
    }
}

/**
 * The Loaded/Refreshing content face: the user list over the phase payload
 * (fresh rows under Loaded, the stale rows a refresh carries under
 * Refreshing).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UsersListContent(
    users: List<ManagedUser>,
    currentUserId: String?,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    avatarUrlFor: (ManagedUser) -> String?,
    onUserDetail: (String) -> Unit,
    onDelete: (ManagedUser) -> Unit,
    onAddUser: () -> Unit,
    listFocusRequester: FocusRequester,
    bottomPadding: androidx.compose.ui.unit.Dp,
    isTv: Boolean,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
    ) {
        if (users.isEmpty()) {
            ScreenEmptyState(
                icon = Tabler.Outline.UserPlus,
                title = stringResource(Res.string.admin_no_users),
                actionLabel = stringResource(Res.string.admin_add_user_cd),
                onAction = onAddUser,
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .tvFocusGroupRestorer()
                    .focusRequester(listFocusRequester),
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp, top = 8.dp,
                    bottom = bottomPadding,
                ),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(items = users, key = { _, u -> u.id }, contentType = { _, _ -> "user" }) { _, user ->
                    // Pure URL assembly over (id, tag) — never changes mid-row.
                    val avatarUrl = remember(user.id, user.primaryImageTag) {
                        avatarUrlFor(user)
                    }
                    UserRow(
                        user = user,
                        isSelf = user.id == currentUserId,
                        avatarUrl = avatarUrl,
                        onClick = { onUserDetail(user.id) },
                        onDelete = { onDelete(user) },
                    )
                }

                // TV has no FAB, so the create action lives in the list.
                if (isTv) {
                    item(key = "create_user", contentType = "create_user") {
                        AddListRow(
                            label = stringResource(Res.string.admin_add_user_cd),
                            icon = Tabler.Outline.UserPlus,
                            onClick = onAddUser,
                        )
                    }
                }
            }
        }
    }
}
