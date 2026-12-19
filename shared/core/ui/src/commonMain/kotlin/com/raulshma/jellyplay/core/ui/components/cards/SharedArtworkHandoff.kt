package com.raulshma.jellyplay.core.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.remember
import coil3.size.Size as CoilSize
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType

/**
 * Small main-thread tap handoff. A destination looks up the logical id once
 * and keeps the exact source key through loading and back navigation. Only
 * metadata lives here, never a bitmap or a painter. One entry per media id
 * means a wide tap always supersedes a poster tap and vice versa.
 */
object SharedArtworkHandoff {
    enum class Target {
        POSTER, CROSSFADE_POSTER, BACKDROP;

        val crossfade: Boolean get() = this != POSTER
    }

    data class Entry(
        val url: String,
        val decodeSize: CoilSize,
        val sharedElementKey: String? = null,
        val target: Target = Target.POSTER,
        /** Only matching backdrops may double as the hero's placeholder. */
        val matchesBackdrop: Boolean = false,
        // Resolve the correct hero, parent series and poster bounds before the detail arrives.
        val mediaType: MediaType? = null,
        val seriesId: String? = null,
        val titleLength: Int? = null,
    )

    private const val MAX_ENTRIES = 4

    // Insertion-ordered; re-put removes first so the map stays LRU by tap recency.
    private val entries = LinkedHashMap<String, Entry>(MAX_ENTRIES)

    fun put(itemId: String, entry: Entry) {
        if (itemId.isBlank() || entry.url.isBlank()) return
        entries.remove(itemId)
        entries[itemId] = entry
        while (entries.size > MAX_ENTRIES) {
            entries.remove(entries.keys.first())
        }
    }

    fun peek(itemId: String): Entry? = entries[itemId]

    /** Drop stale artwork when a tap cannot provide a source. */
    fun clear(itemId: String) {
        entries.remove(itemId)
    }

    /** Drops every entry — tests only; production taps simply overwrite. */
    internal fun clearAll() {
        entries.clear()
    }

    internal val size: Int get() = entries.size
}

/**
 * Capture the actual successful candidate without recomposing the row on image
 * load. On pop, only the tapped tile needs a synchronous cache lookup. Validate
 * the URL against the current candidates so a refreshed row can't show old art.
 */
class CardArtwork(
    private val itemId: String,
    private val key: String?,
    private val initialUrl: String,
    val returningUrl: String? = null,
) {
    // During a return, only the matching tile needs an overlay node on the
    // first layout. Arm the rest once visible, before a future tap can exit.
    @Composable
    fun activeKey(): String? {
        if (key == null || returningUrl != null) return key
        val visibility = LocalAnimatedVisibilityScope.current
        return key.takeUnless { visibility?.transition?.currentState == EnterExitState.PreEnter }
    }

    // A URL (even a previous return placeholder) does not guarantee a decoded
    // image. Keep return registration independent of readiness for the next tap.
    private var displayedUrl: String? = null

    val onDisplayedUrlChanged: (String?) -> Unit = { displayedUrl = it }

    val isShared: Boolean get() = key != null

    /** Records or clears this card's handoff, then forwards the tap exactly once. */
    fun onClick(
        size: CoilSize,
        item: MediaItem? = null,
        target: SharedArtworkHandoff.Target = SharedArtworkHandoff.Target.POSTER,
        matchesBackdrop: Boolean = false,
        click: () -> Unit,
    ) {
        handOff(size, item, target, matchesBackdrop)
        click()
    }

    private fun handOff(
        size: CoilSize,
        item: MediaItem?,
        target: SharedArtworkHandoff.Target,
        matchesBackdrop: Boolean,
    ) {
        val url = displayedUrl
        if (key == null || url.isNullOrBlank()) {
            SharedArtworkHandoff.clear(itemId)
            return
        }
        SharedArtworkHandoff.put(
            itemId,
            SharedArtworkHandoff.Entry(
                url = url,
                decodeSize = size,
                sharedElementKey = key,
                target = target,
                matchesBackdrop = matchesBackdrop && url == initialUrl,
                mediaType = item?.mediaType,
                seriesId = item?.seriesId,
                titleLength = item?.name?.length,
            ),
        )
    }
}

/**
 * Public facade for feature modules with their own card layouts (music album
 * and artist cards) so they share the ONE tap handoff/return-placeholder
 * implementation with [PosterCard] and [SeerrMediaCard].
 */
@Composable
fun rememberCardArtwork(
    itemId: String,
    key: String?,
    url: String,
    fallbackUrls: List<String> = emptyList(),
): CardArtwork {
    val eligibleKey = key?.takeIf { artworkTransitionsEnabled() }
    return remember(itemId, eligibleKey, url, fallbackUrls) {
        val previous = if (eligibleKey == null) null else SharedArtworkHandoff.peek(itemId)
        val returningUrl = previous?.takeIf {
            it.sharedElementKey == eligibleKey && (it.url == url || it.url in fallbackUrls)
        }?.url
        CardArtwork(itemId, eligibleKey, url, returningUrl)
    }
}
