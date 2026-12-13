package com.raulshma.jellyplay.feature.auth

import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.bundleBorder
import com.raulshma.jellyplay.core.designsystem.theme.appearanceBorder
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.model.PublicUser
import com.raulshma.jellyplay.core.model.buildUserImageUrl
import com.raulshma.jellyplay.core.ui.components.UserAvatar
import com.raulshma.jellyplay.core.ui.components.avatarColorPair
import com.raulshma.jellyplay.core.ui.components.avatarColorsFor
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator

/** Decode cap for the login avatars: the 48 dp strip circles and the 72 dp header circle. */
private const val PUBLIC_AVATAR_MAX_WIDTH = 192

/** A strip entry's column width: the 48 dp avatar plus breathing room for the name under it. */
private val ENTRY_WIDTH = 76.dp

/**
 * The bearer-less `/Users/{id}/Images/Primary` URL for a public user, or null
 * when there is no picture to load: the directory carries
 * [PublicUser.primaryImageTag] only for users who have one (so a tag-less
 * user never costs a doomed 404 round-trip), and the builder's "" refusals
 * (no address / non-GUID id) collapse to null too. Null → the initials
 * circle, or on the header the generic icon.
 */
internal fun publicUserAvatarUrl(serverAddress: String, user: PublicUser): String? {
    val tag = user.primaryImageTag ?: return null
    return buildUserImageUrl(
        baseUrl = serverAddress,
        userId = user.id,
        imageType = "Primary",
        maxWidth = PUBLIC_AVATAR_MAX_WIDTH,
        tag = tag,
    ).ifEmpty { null }
}

/**
 * The public user the typed [username] names, or null: an exact match that
 * ignores surrounding whitespace and letter case, so the avatar follows the
 * name being typed instead of hiding behind a capitalization difference. A
 * blank username matches nothing.
 */
internal fun matchedPublicUser(username: String, users: List<PublicUser>): PublicUser? {
    val typed = username.trim()
    if (typed.isEmpty()) return null
    return users.firstOrNull { it.name.equals(typed, ignoreCase = true) }
}

/**
 * The login screen's public-user avatar strip: one tappable avatar per entry
 * of the server's public directory, in server order. A tap names that user on
 * the form ([onSelect]); the entry the typed username currently matches
 * ([selectedUser]) wears the selection ring.
 *
 * A plain scrolling row, not a lazy one — the directory is a handful of
 * entries, and keeping every item composed keeps D-pad focus order trivial.
 */
@Composable
internal fun PublicUserStrip(
    serverAddress: String,
    users: List<PublicUser>,
    selectedUser: PublicUser?,
    onSelect: (PublicUser) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val (containerTriplet, onContainerTriplet) = remember(colorScheme) { avatarColorPair(colorScheme) }
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        for (user in users) {
            key(user.id) {
                val (avatarColor, onAvatarColor) = remember(user.name, containerTriplet, onContainerTriplet) {
                    avatarColorsFor(user.name, containerTriplet, onContainerTriplet)
                }
                val imageUrl = remember(serverAddress, user.id, user.primaryImageTag) {
                    publicUserAvatarUrl(serverAddress, user)
                }
                PublicUserAvatarItem(
                    name = user.name,
                    imageUrl = imageUrl,
                    avatarColor = avatarColor,
                    onAvatarColor = onAvatarColor,
                    selected = user.id == selectedUser?.id,
                    onClick = { onSelect(user) },
                )
            }
        }
    }
}

/**
 * One strip entry: the avatar circle with the user's name under it. The
 * clickable surface is the rounded rect around BOTH — a circle clipped to the
 * 72 dp column would shear the name's ends at its bottom corners.
 */
@Composable
private fun PublicUserAvatarItem(
    name: String,
    imageUrl: String?,
    avatarColor: Color,
    onAvatarColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val focusState = rememberTvFocusState()
    val selectionColor = MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = ShapeCache.smooth16,
        color = Color.Transparent,
        modifier = Modifier
            .padding(top = 4.dp)
            .width(ENTRY_WIDTH)
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, ShapeCache.smooth16),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            // The initial glyph is the picture's loading fallback, not a label
            // — the name under the circle is what accessibility should read.
            UserAvatar(
                name = name,
                size = 48.dp,
                avatarColor = avatarColor,
                onAvatarColor = onAvatarColor,
                imageUrl = imageUrl,
                textStyle = MaterialTheme.typography.headlineSmall,
                modifier = Modifier
                    .clearAndSetSemantics { }
                    .then(
                        if (selected) Modifier.appearanceBorder(LocalThemeAppearance.current.bundleBorder(androidx.compose.foundation.BorderStroke(2.dp, selectionColor)), CircleShape) else Modifier,
                    ),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) selectionColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}
