package com.raulshma.jellyplay.feature.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.detailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.flatPanelElevation
import com.raulshma.jellyplay.core.designsystem.theme.rememberDetailEntrance
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.ui.adaptive.LocalAdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.contentPadding
import com.raulshma.jellyplay.core.ui.adaptive.itemSpacing
import com.raulshma.jellyplay.core.ui.animation.FadeThroughAnimatedContent
import com.raulshma.jellyplay.core.ui.components.AddListRow
import com.raulshma.jellyplay.core.ui.components.HeaderStatusIndicator
import com.raulshma.jellyplay.core.ui.components.JellyPlayScreenScaffold
import com.raulshma.jellyplay.core.ui.components.LocalNetworkStatus
import com.raulshma.jellyplay.core.ui.components.ScreenEmptyState
import com.raulshma.jellyplay.core.ui.components.clearFloatingNav
import com.raulshma.jellyplay.core.ui.components.floatingNavClearanceDp
import com.raulshma.jellyplay.core.ui.components.focusIndicator
import com.raulshma.jellyplay.core.ui.components.resolveHeaderStatus
import com.raulshma.jellyplay.core.ui.tv.LocalTvMode
import com.raulshma.jellyplay.core.ui.tv.TvGrabInitialFocus
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusGroupRestorer
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.settings.generated.resources.Res
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_add_user
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_current_user_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_no_users
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_no_users_description
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_remove_user_cd
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_signed_in
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_switch_user
import com.raulshma.jellyplay.feature.settings.generated.resources.settings_user_fallback
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UserManagementScreen(
    onBack: () -> Unit,
    onAddUser: () -> Unit,
    highlightSettingId: String? = null,
    viewModel: ServerSettingsViewModel = koinViewModel(),
) {
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()
    val serverUsers by viewModel.currentServerUsers.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoadingUsers.collectAsStateWithLifecycle()
    val networkStatus by LocalNetworkStatus.current
        .collectAsStateWithLifecycle()
    val headerStatus = resolveHeaderStatus(
        isLoading = isLoading,
        hasError = false,
        networkStatus = networkStatus,
    )

    val adaptiveInfo = LocalAdaptiveInfo.current
    val isTv = LocalTvMode.current
    val contentPad = adaptiveInfo.contentPadding(isTv)
    val spacing = adaptiveInfo.itemSpacing(isTv)
    val backgroundColorState = com.raulshma.jellyplay.core.ui.components.rememberScreenBackgroundColorState()

    val focusRequester = remember { FocusRequester() }
    val addUserFocusState = rememberTvFocusState(focusedScale = AnimationTokens.TvFocusScaleButton)
    TvGrabInitialFocus(
        focusRequester = focusRequester,
        itemCount = if (!isLoading) serverUsers.size else 0,
        tag = "user_management_init",
    )

    JellyPlayScreenScaffold(
        title = stringResource(Res.string.settings_switch_user),
        onBack = onBack,
        backgroundColorState = backgroundColorState,
        actions = {
            HeaderStatusIndicator(
                status = headerStatus,
                modifier = Modifier.padding(start = 12.dp),
            )
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
FadeThroughAnimatedContent(
    targetState = when {
        isLoading && serverUsers.isEmpty() -> "loading"
        serverUsers.isEmpty() -> "empty"
        else -> "content"
    },
    label = "userManagement",
) { extracted ->
when (extracted) {
                "loading" -> {
                    com.raulshma.jellyplay.core.ui.components.LoadingScreen()
                }
                "empty" -> {
                    ScreenEmptyState(
                        icon = Tabler.Outline.User,
                        title = stringResource(Res.string.settings_no_users),
                        description = stringResource(Res.string.settings_no_users_description),
                        actionLabel = stringResource(Res.string.settings_add_user),
                        onAction = onAddUser,
                    )
                }
                else -> {
                    val entrance = rememberDetailEntrance()
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .tvFocusGroupRestorer()
                            .focusRequester(focusRequester),
                        contentPadding = PaddingValues(
                            start = contentPad,
                            end = contentPad,
                            top = contentPad,
                            bottom = contentPad + floatingNavClearanceDp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                    ) {
                        itemsIndexed(serverUsers, key = { _, it -> it.id }, contentType = { _, _ -> "user" }) { index, user ->
                            val isCurrentUser = currentUser?.id == user.id
                            Box(modifier = Modifier.detailEntrance(progress = { entrance.value }, itemIndex = index)) {
                                UserManagementCard(
                                    user = user,
                                    isCurrentUser = isCurrentUser,
                                    onClick = {
                                        if (!isCurrentUser) {
                                            viewModel.switchUser(user.id) {
                                                onBack()
                                            }
                                        }
                                    },
                                    onRemove = {
                                        viewModel.removeUser(user.id)
                                    },
                                )
                            }
                        }

                        // TV has no FAB, so the add action lives in the list.
                        if (isTv) {
                            item(key = "add_user", contentType = "add_user") {
                                AddListRow(
                                    label = stringResource(Res.string.settings_add_user),
                                    onClick = onAddUser,
                                )
                            }
                        }
                    }
                }
            }
}

            if (!isTv) {
                AnimatedVisibility(
                    visible = serverUsers.isNotEmpty(),
                    enter = fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()) +
                            slideInVertically(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(), initialOffsetY = { it }),
                    exit = androidx.compose.animation.fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()) +
                            androidx.compose.animation.slideOutVertically(animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(), targetOffsetY = { it }),
                    modifier = Modifier.align(Alignment.BottomEnd),
                ) {
                    ExtendedFloatingActionButton(
                        onClick = onAddUser,
                        modifier = Modifier
                            .then(addUserFocusState.focusModifier)
                            .tvFocusIndicator(addUserFocusState, ShapeCache.smooth16)
                            // Presence-aware nav clearance + hide-on-scroll
                            // ride-up: collapses to margin + inset where no
                            // floating nav is painted.
                            .clearFloatingNav(),
                        icon = { Icon(Tabler.Outline.Plus, contentDescription = null) },
                        text = { Text(stringResource(Res.string.settings_add_user)) },
                    )
                }
            }
        }
    }
}

@Composable
private fun UserManagementCard(
    user: UserInfo,
    isCurrentUser: Boolean,
    onClick: () -> Unit,
    onRemove: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .focusIndicator()
            .clickable(onClick = onClick),
        colors = settingsGroupCardColors(),
        elevation = CardDefaults.cardElevation(
            defaultElevation = flatPanelElevation(1.dp),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Icon(
                    Tabler.Outline.User,
                    contentDescription = null,
                    modifier = Modifier
                        .size(40.dp)
                        .padding(end = 12.dp),
                    tint = if (isCurrentUser) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column {
                    Text(
                        text = user.name.ifBlank { stringResource(Res.string.settings_user_fallback) },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (isCurrentUser) {
                        Text(
                            text = stringResource(Res.string.settings_signed_in),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            if (isCurrentUser) {
                Icon(
                    Tabler.Outline.Check,
                        contentDescription = stringResource(Res.string.settings_current_user_cd),
                    tint = MaterialTheme.colorScheme.primary,
                )
            } else {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.focusIndicator(CircleShape),
                ) {
                    Icon(
                        Tabler.Outline.Trash,
                        contentDescription = stringResource(Res.string.settings_remove_user_cd),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}
