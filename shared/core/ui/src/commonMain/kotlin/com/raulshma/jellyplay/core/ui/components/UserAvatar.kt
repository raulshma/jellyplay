package com.raulshma.jellyplay.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import com.raulshma.jellyplay.core.ui.image.rememberArtworkRequest

/**
 * Renders the user avatar — a colored circle with the first initial — shared
 * by every initials-avatar surface (home's quick user-switcher chip and rows,
 * the login screen's public-user strip). When [imageUrl] is usable it is drawn
 * over the circle (Coil fetches the bearer-less `/Users/{id}/Images/Primary`
 * URL); the initials stay composed underneath as the loading state and
 * reappear whenever the URL is null or the fetch errors, matching the
 * initials-avatar convention from `ActiveSessionsSection` / `ActiveDevicesRow`.
 *
 * [textStyle] sizes the initial for the circle: the default is the chip/row
 * size (20–28 dp); a larger circle (the 72 dp login header) passes a bigger
 * style so the glyph keeps its proportion.
 */
@Composable
fun UserAvatar(
    name: String,
    size: Dp,
    avatarColor: Color,
    onAvatarColor: Color,
    modifier: Modifier = Modifier,
    imageUrl: String? = null,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
) {
    val initial = name.firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    var imageFailed by remember(imageUrl) { mutableStateOf(false) }
    val showImage = imageUrl != null && !imageFailed
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(avatarColor),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initial,
            style = textStyle,
            fontWeight = FontWeight.Bold,
            color = onAvatarColor,
        )
        val avatarRequest = rememberArtworkRequest(imageUrl)
        if (showImage) {
            AsyncImage(
                model = avatarRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
                onState = { state ->
                    if (state is AsyncImagePainter.State.Error) imageFailed = true
                },
            )
        }
    }
}

/**
 * THE avatar palette helpers — the single home of this logic (born in
 * feature:home's quick user-switcher, moved here when the login public-user
 * strip became the second feature to need it). Every initials-avatar surface
 * shares this one implementation; a caller hashing a name to a container
 * color of its own is the defect.
 */

/** Picks the container/on-container pair for [name]'s initials avatar. */
fun avatarColorsFor(
    name: String,
    containerTriplet: List<Color>,
    onContainerTriplet: List<Color>,
): Pair<Color, Color> {
    val index = name.hashCode().mod(containerTriplet.size)
    return containerTriplet[index] to onContainerTriplet[index]
}

/** Reads the M3 container color triplet + matching "on" colors once. */
fun avatarColorPair(cs: ColorScheme): Pair<List<Color>, List<Color>> {
    val containers = listOf(
        cs.primaryContainer,
        cs.secondaryContainer,
        cs.tertiaryContainer,
    )
    val onContainers = listOf(
        cs.onPrimaryContainer,
        cs.onSecondaryContainer,
        cs.onTertiaryContainer,
    )
    return containers to onContainers
}
