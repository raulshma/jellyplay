package com.raulshma.jellyplay.feature.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Check
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.disabledContentColor
import com.raulshma.jellyplay.core.model.UserInfo
import com.raulshma.jellyplay.core.model.buildUserImageUrl
import com.raulshma.jellyplay.core.ui.components.UserAvatar
import com.raulshma.jellyplay.core.ui.components.avatarColorPair
import com.raulshma.jellyplay.core.ui.components.avatarColorsFor
import com.raulshma.jellyplay.core.ui.components.focusIndicator

/** Decode cap for the tiny avatar circle (20–28 dp; 96 px covers ~3.4x density). */
internal const val AVATAR_MAX_WIDTH = 96

/**
 * A single user-switcher entry, shared by the touch [DropdownMenuItem] and the
 * TV sheet renderer so the two menus can never drift apart — mirrors
 * `rememberMediaOptions` in feature/details.
 */
internal data class UserSwitchOption(
    val user: UserInfo,
    val avatarColor: Color,
    val onAvatarColor: Color,
    /** Bearer-less `/Users/{id}/Images/Primary` URL, or null when unusable. */
    val avatarUrl: String?,
    val isCurrent: Boolean,
    val onClick: () -> Unit,
)

/**
 * The avatar URL for a persisted [UserInfo]: the server's user-image endpoint
 * with the stored [UserInfo.primaryImageTag] as cache-buster (the tag is
 * optional — a tag-less URL is valid, it just won't notice avatar changes
 * until restart). "" (no address, non-GUID id) collapses to null so the
 * initials avatar renders.
 */
internal fun userAvatarUrl(user: UserInfo, maxWidth: Int = AVATAR_MAX_WIDTH): String? =
    buildUserImageUrl(
        baseUrl = user.serverAddress,
        userId = user.id,
        imageType = "Primary",
        maxWidth = maxWidth,
        tag = user.primaryImageTag,
    ).ifEmpty { null }

/**
 * Builds the ordered list of user options for the quick user switcher.
 * Both renderers iterate this list. The current user is kept in the list (so
 * the user sees who's active) but flagged [UserSwitchOption.isCurrent] and
 * rendered non-clickable.
 */
@Composable
internal fun rememberUserSwitchOptions(
    users: List<UserInfo>,
    currentUserId: String?,
    onClose: () -> Unit,
    onUserSwitch: (String) -> Unit,
): List<UserSwitchOption> {
    val (containerTriplet, onContainerTriplet) = avatarColorPair(MaterialTheme.colorScheme)
    return remember(users, currentUserId, containerTriplet, onContainerTriplet, onUserSwitch) {
        users.map { user ->
            val (bg, fg) = avatarColorsFor(
                name = user.name,
                containerTriplet = containerTriplet,
                onContainerTriplet = onContainerTriplet,
            )
            UserSwitchOption(
                user = user,
                avatarColor = bg,
                onAvatarColor = fg,
                avatarUrl = userAvatarUrl(user),
                isCurrent = user.id == currentUserId,
                onClick = {
                    onClose()
                    onUserSwitch(user.id)
                },
            )
        }
    }
}

/**
 * A touch-mode [DropdownMenuItem] row for a user. The current user shows a
 * trailing check and is disabled.
 */
@Composable
internal fun UserSwitchDropdownItem(option: UserSwitchOption) {
    DropdownMenuItem(
        text = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                UserAvatar(
                    name = option.user.name,
                    size = 24.dp,
                    avatarColor = option.avatarColor,
                    onAvatarColor = option.onAvatarColor,
                    imageUrl = option.avatarUrl,
                )
                Text(
                    text = option.user.name.ifBlank { "?" },
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
        },
        onClick = option.onClick,
        enabled = !option.isCurrent,
        trailingIcon = if (option.isCurrent) {
            { Icon(Tabler.Outline.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else null,
    )
}

/**
 * A TV (D-pad focusable) row for a user, mirroring the `TvOptionItem` shape
 * from `DetailTopBar`. The current user shows a trailing check and is disabled.
 */
@Composable
internal fun UserSwitchTvRow(option: UserSwitchOption) {
    Surface(
        onClick = option.onClick,
        enabled = !option.isCurrent,
        shape = ShapeCache.smooth12,
        color = Color.Transparent,
        contentColor = if (option.isCurrent) disabledContentColor()
        else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.focusIndicator().fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            UserAvatar(
                name = option.user.name,
                size = 28.dp,
                avatarColor = option.avatarColor,
                onAvatarColor = option.onAvatarColor,
                imageUrl = option.avatarUrl,
            )
            Text(
                text = option.user.name.ifBlank { "?" },
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (option.isCurrent) {
                Icon(
                    Tabler.Outline.Check,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}