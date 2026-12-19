package com.raulshma.jellyplay.feature.music.components

import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import coil3.size.Size
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.ui.animation.isMotionSuppressed
import com.raulshma.jellyplay.core.ui.components.CardArtwork
import com.raulshma.jellyplay.core.ui.components.SharedArtworkHandoff
import com.raulshma.jellyplay.core.ui.components.artworkTransitionsEnabled
import com.raulshma.jellyplay.core.ui.components.posterSharedElementKey
import com.raulshma.jellyplay.core.ui.components.rememberCardArtwork
import com.raulshma.jellyplay.core.ui.components.rememberSharedElementModifier

/**
 * A music card's shared-artwork source half (ADR-0025 decision 6) — ONE
 * assembly for every album, artist and recent-track card, which differ only
 * in the [overlayShape] their crossfade is clipped to. The poster key exists
 * only while artwork transitions are allowed and the URL is non-blank, the
 * tap-time handoff holder follows that key, and the shared-element modifier
 * follows the holder's active key.
 */
@Stable
class MusicCardArtwork(
    val artwork: CardArtwork,
    val sharedModifier: Modifier,
    /** True while this card registered a shared-element key (a tap can hand off). */
    val isShared: Boolean,
) {
    /** Records or clears the handoff, then forwards the tap exactly once. */
    fun onClick(size: Size, item: MediaItem? = null, click: () -> Unit) {
        artwork.onClick(size, item, target = SharedArtworkHandoff.Target.CROSSFADE_POSTER) { click() }
    }
}

@Composable
internal fun rememberMusicCardArtwork(
    itemId: String,
    imageUrl: String?,
    overlayShape: Shape,
): MusicCardArtwork {
    val transitionsEnabled = artworkTransitionsEnabled()
    val artworkKey = remember(itemId, imageUrl, transitionsEnabled) {
        if (transitionsEnabled && !imageUrl.isNullOrBlank()) posterSharedElementKey(itemId) else null
    }
    val artwork = rememberCardArtwork(itemId, artworkKey, imageUrl.orEmpty())
    val sharedModifier = rememberSharedElementModifier(
        key = artwork.activeKey(),
        crossfade = true,
        overlayShape = overlayShape,
    )
    return remember(artwork, sharedModifier, artworkKey) {
        MusicCardArtwork(artwork, sharedModifier, artworkKey != null)
    }
}

/**
 * The platform indication that returns while motion is suppressed (the press
 * scale having flattened), so a tap is never invisible; null when the row's
 * own press feedback is live.
 */
@Composable
@ReadOnlyComposable
internal fun suppressedPressIndication(): Indication? =
    if (isMotionSuppressed()) LocalIndication.current else null
