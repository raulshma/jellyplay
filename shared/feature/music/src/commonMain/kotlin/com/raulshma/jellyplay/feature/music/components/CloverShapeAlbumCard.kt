package com.raulshma.jellyplay.feature.music.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.PlayerPlay
import com.raulshma.jellyplay.core.designsystem.theme.AnimationTokens
import com.raulshma.jellyplay.core.designsystem.theme.AppearanceShape
import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.pinnedOrSchemeOnPrimary
import com.raulshma.jellyplay.core.designsystem.theme.pinnedOrSchemePrimary
import com.raulshma.jellyplay.core.designsystem.theme.shape
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.animation.pressScale
import com.raulshma.jellyplay.core.ui.animation.pressScaleProgressValue
import com.raulshma.jellyplay.core.ui.animation.rememberHoverScale
import com.raulshma.jellyplay.core.ui.animation.rememberPressProgress
import com.raulshma.jellyplay.core.ui.image.MediaImage
import com.raulshma.jellyplay.core.ui.image.rememberDpDecodeSize
import com.raulshma.jellyplay.core.ui.image.rememberMediaImageMemoryCacheKey
import com.raulshma.jellyplay.core.ui.tv.rememberTvFocusState
import com.raulshma.jellyplay.core.ui.tv.tvFocusIndicator
import com.raulshma.jellyplay.feature.music.generated.resources.Res
import com.raulshma.jellyplay.feature.music.generated.resources.music_play
import com.raulshma.jellyplay.feature.music.generated.resources.music_unknown_artist
import org.jetbrains.compose.resources.stringResource

@Composable
fun CloverShapeAlbumCard(
    album: MediaItem,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    imageUrl: String,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalThemeAppearance.current
    val artworkShape = appearance.shape(AppearanceShape.MEDIUM, cachedCloverShape)
    val focusState = rememberTvFocusState()
    val interactionSource = remember { MutableInteractionSource() }
    val playInteractionSource = remember { MutableInteractionSource() }
    val pressProgress = rememberPressProgress(interactionSource)
    val hoverScale = rememberHoverScale(interactionSource)
    val decodeSize = rememberDpDecodeSize(140.dp)
    val sharedArtwork = rememberMusicCardArtwork(album.id, imageUrl, artworkShape)
    val clickIndication = suppressedPressIndication()

    Column(
        modifier = modifier
            .width(160.dp)
            .graphicsLayer {
                val scale = pressScaleProgressValue(
                    pressProgress.value,
                    AnimationTokens.CardPressScale,
                ) * hoverScale.value
                scaleX = scale
                scaleY = scale
            }
            .then(focusState.focusModifier)
            .tvFocusIndicator(focusState, appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smooth20))
            .clip(appearance.shape(AppearanceShape.MEDIUM, ShapeCache.smooth20))
            .clickable(
                interactionSource = interactionSource,
                indication = clickIndication,
                onClick = {
                    sharedArtwork.handOff(decodeSize, album)
                    onClick()
                }
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(140.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(140.dp)
                    .clip(artworkShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (imageUrl.isNotBlank()) {
                    MediaImage(
                        url = imageUrl,
                        contentDescription = album.name,
                        blurHash = album.blurHashes.primary,
                        placeholderMemoryCacheKey = rememberMediaImageMemoryCacheKey(sharedArtwork.artwork.returningUrl),
                        onDisplayedUrlChanged = if (sharedArtwork.isShared) sharedArtwork.artwork.onDisplayedUrlChanged else null,
                        crossfade = false,
                        size = decodeSize,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(140.dp)
                            .clip(artworkShape)
                            .then(sharedArtwork.sharedModifier),
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .size(36.dp)
                    .pressScale(
                        interactionSource = playInteractionSource,
                        defaultScale = AnimationTokens.IconPressScale,
                    )
                    .clip(appearance.shape(AppearanceShape.EXTRA_SMALL, CircleShape))
                    .background(appearance.pinnedOrSchemePrimary())
                    .clickable(
                        interactionSource = playInteractionSource,
                        indication = clickIndication,
                        onClick = onPlayClick
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Tabler.Outline.PlayerPlay,
                    contentDescription = stringResource(Res.string.music_play),
                    tint = appearance.pinnedOrSchemeOnPrimary(),
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = album.name,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(140.dp),
        )

        Spacer(modifier = Modifier.height(2.dp))

        Text(
            text = album.albumArtist ?: stringResource(Res.string.music_unknown_artist),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(140.dp),
        )
    }
}
