package com.raulshma.jellyplay.core.ui.image
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_image_placeholder

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.SingletonImageLoader
import coil3.compose.LocalPlatformContext
import coil3.compose.asPainter
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.isOriginal
import coil3.size.pxOrElse
import com.raulshma.jellyplay.core.designsystem.theme.imageCrossfadeMillis
import com.raulshma.jellyplay.core.model.DECODE_FULL_BLEED_TIER_PX
import com.raulshma.jellyplay.core.model.DECODE_FULL_BLEED_THRESHOLD_PX
import com.raulshma.jellyplay.core.model.ResolvedPerformanceConfig
import com.raulshma.jellyplay.core.ui.adaptive.AdaptiveInfo
import com.raulshma.jellyplay.core.ui.adaptive.rowCardWidth
import kotlinx.coroutines.delay
import coil3.size.Size as CoilSize
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.*
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

/**
 * [MediaImage]'s default decode size (384²), hoisted as a single val: a
 * `CoilSize(384, 384)` default expression allocates a fresh Size on every
 * invocation otherwise. Lowered from 512² originally — visually
 * indistinguishable for posters and ~30% less decode memory. At lower
 * densities / TV (where isTv() is true and grids are denser) 512² was
 * roughly 2× over-sampling, doubling decode time and memory for each card
 * visible in a horizontal row of 8.
 */
private val DefaultDecodeSize = CoilSize(384, 384)

/**
 * The decode size a [MediaImage] request actually runs at, under the resolved
 * performance posture [config]. Branch structure (byte-compatible with the
 * legacy `performanceMode` boolean clamp):
 *
 *  - [CoilSize.isOriginal] is never clamped (the full-screen photo viewer
 *    needs the unmodified resolution).
 *  - [performanceModeAware] = false opts the request out entirely — the
 *    full-bleed hero/backdrop call sites rely on it (capping a single
 *    full-screen image to thumbnail resolution looks badly blurry, and there
 *    is only ever one such image on screen so the memory saving is
 *    negligible).
 *  - No resolved tiers (both decode fields null — the STANDARD/BALANCED AUTO
 *    fold, today's performance-mode-OFF, or the explicit
 *    `ImageDecodeCap.UNLIMITED` pick): the requested size passes through
 *    unchanged at any level.
 *  - The tiered pair (the PERFORMANCE-AUTO fold — the historical
 *    performance-mode-ON clamp): ≥1080 requests decode at the cap tier so a
 *    full-bleed hero stays crisp, everything smaller collapses to the
 *    small-request tier.
 *  - A cap without a floor (an explicit `ImageDecodeCap` row): the chosen
 *    pixel height caps EVERY non-original request — flat, by design (the
 *    explicit rows have no small/large tiering).
 *
 * Public because three consumers must reproduce the DISPLAY request's decode
 * size exactly: the home-hero rotation prefetch (a preload computed at a
 * different size produces a separate memory-cache key, so the display path
 * would re-fetch and re-decode), the list→detail placeholder handoff
 * ([rememberMediaImageMemoryCacheKey] — Coil embeds the size string in the
 * auto-derived memory-cache key, so a handoff key built at the wrong size
 * never hits), and the display path itself. Keep this the single definition
 * of the clamp.
 */
fun mediaImageDecodeSize(
    size: CoilSize,
    config: ResolvedPerformanceConfig,
    performanceModeAware: Boolean = true,
): CoilSize {
    if (size.isOriginal) return size
    if (!performanceModeAware) return size
    // (Local copies: a public-API property from another module never
    // smart-casts.)
    val capPx = config.imageDecodeCapPx
    val floorPx = config.decodeSmallRequestFloorPx
    // Both tiers null — the STANDARD/BALANCED AUTO posture (today's
    // performance-OFF: requested bounds pass through) or the explicit
    // UNLIMITED pick: no clamp at any level.
    if (capPx == null && floorPx == null) return size
    // The resolved tiered pair (the PERFORMANCE-AUTO fold — the historical
    // performance-mode clamp): ≥1080 requests decode at the cap tier so
    // full-bleed callers stay sharp-enough instead of being crushed to
    // poster-thumbnail resolution, everything smaller collapses to the small
    // tier. By construction the pair always carries both tiers; the elvis is
    // a defensive read against hand-built configs.
    if (floorPx != null) {
        val capTier = capPx ?: DECODE_FULL_BLEED_TIER_PX
        val largest = maxOf(
            size.width.pxOrElse { 0 },
            size.height.pxOrElse { 0 },
        )
        return if (largest >= DECODE_FULL_BLEED_THRESHOLD_PX) {
            CoilSize(capTier, capTier)
        } else {
            CoilSize(floorPx, floorPx)
        }
    }
    // A cap without a floor is the explicit ImageDecodeCap pick: the user's
    // chosen pixel height caps EVERY non-original request — flat by design.
    val flatCap = capPx ?: return size
    return CoilSize(flatCap, flatCap)
}

/**
 * The decode bounds for row cards (PosterCard / WideMediaCard / SeerrMediaCard)
 * — the ONE home for the policy each card shell used to repeat (or skip).
 * [width] is the decode-bounds width in px, ~2× the on-screen dp width (the
 * density PosterCard's 360 constant was tuned for: typical grid card widths
 * ≤180 dp); the height derives from the card's [aspectRatio], clamped so
 * extreme ratios can't request huge decodes. Feeds [MediaImage]'s `size`
 * parameter — the perf-mode clamp ([mediaImageDecodeSize]) still applies on
 * top of it. Card shells without an aspect-correct size fall to
 * [DefaultDecodeSize]'s 384² square, which under-decodes the width on ≥2×
 * density phones.
 */
fun rowCardDecodeSize(width: Int, aspectRatio: Float): CoilSize =
    CoilSize(width, (width / aspectRatio).toInt().coerceIn(240, 810))

/**
 * Wide-card width multiplier and minimum width shared between Home's wide rows
 * and [wideCardDecodeSize] so list decode bounds and detail backdrop handoff
 * keys derive from one source of truth.
 */
const val WIDE_CARD_WIDTH_SCALE = 1.6f
val WIDE_CARD_MIN_WIDTH: Dp = 260.dp

/**
 * Wide (16:9) home-row card decode bounds — shared by `WideMediaCard` and
 * `DetailBackdrop`'s `placeholderMemoryCacheKey` handoff so Coil's `coil#size`
 * extra matches identically across the list→detail transition (independent of
 * `homeCardScale`, matching `PosterCard`'s fixed-tier handoff posture).
 */
fun wideCardDecodeSize(adaptiveInfo: AdaptiveInfo, isTv: Boolean): CoilSize {
    val baseWidthDp = (adaptiveInfo.rowCardWidth(isTv).value * WIDE_CARD_WIDTH_SCALE)
        .coerceAtLeast(WIDE_CARD_MIN_WIDTH.value)
    return rowCardDecodeSize(
        width = (baseWidthDp * 2f).roundToInt(),
        aspectRatio = 16f / 9f,
    )
}

/**
 * Pure density-to-pixel sizing for small fixed-dp thumbnails (track rows,
 * channel icons, download rows, adaptive square tiles). Kept pure so it is
 * directly JVM/common-testable; composables call [rememberDpDecodeSize].
 */
fun dpDecodeSize(
    density: Density,
    width: Dp,
    height: Dp = width,
    maxPx: Int = Int.MAX_VALUE,
): CoilSize = with(density) {
    CoilSize(
        width.roundToPx().coerceIn(1, maxPx),
        height.roundToPx().coerceIn(1, maxPx),
    )
}

/**
 * Density-derived [CoilSize] for a fixed-dp [MediaImage] box so small
 * thumbnails decode to their rendered pixel box instead of [DefaultDecodeSize]'s
 * 384² (~5–16× oversampling in Coil's RAM cache for 48–64 dp views).
 */
@Composable
fun rememberDpDecodeSize(
    width: Dp,
    height: Dp = width,
    maxPx: Int = Int.MAX_VALUE,
): CoilSize {
    val density = LocalDensity.current
    return remember(density, width, height, maxPx) {
        dpDecodeSize(density = density, width = width, height = height, maxPx = maxPx)
    }
}

/**
 * The `coil#size` extra key Coil's MemoryCacheService appends to a request's
 * auto-derived memory-cache key (transformation-free requests carry the
 * resolved size string under this extra; [MediaImage] requests never set
 * transformations). Byte-identical to Coil's own constant, hoisted so the
 * handoff helper below reproduces the derivation without drift.
 */
private const val COIL_SIZE_EXTRA_KEY = "coil#size"

/** Pure key derivation behind [rememberMediaImageMemoryCacheKey]; testable without a composition. */
internal fun mediaImageMemoryCacheKey(
    url: String?,
    size: CoilSize,
    perfConfig: ResolvedPerformanceConfig,
    qualityCap: Int?,
): MemoryCache.Key? {
    val effectiveUrl = if (url.isNullOrEmpty()) null else mediaImageUrl(url, qualityCap)
    return if (effectiveUrl.isNullOrEmpty()) {
        null
    } else {
        MemoryCache.Key(
            key = effectiveUrl,
            extras = mapOf(
                COIL_SIZE_EXTRA_KEY to mediaImageDecodeSize(size, perfConfig).toString(),
            ),
        )
    }
}

/**
 * The exact memory-cache key a [MediaImage] request for [url] at [size]
 * auto-derives (Coil keys transformation-free requests as
 * `MemoryCache.Key(url, extras)` with the resolved size string under the
 * `coil#size` extra), with the same performance-mode clamp [MediaImage]
 * applies. Feeding this into a LARGER request's `placeholderMemoryCacheKey`
 * makes Coil paint the cached list bitmap as that request's placeholder while
 * the larger decode runs — the list→detail handoff: the grid tile's image
 * stays on screen across the navigation instead of dropping to the blurHash.
 * (Coil looks the placeholder key up raw against the memory cache — no size
 * re-validation — so the whole Key, extras included, must match.)
 *
 * [size] is the LIST call site's decode size (e.g. a poster grid tile's
 * 360×540), NOT the consuming request's. Null for a null/blank url — nothing
 * to hand off.
 */
@Composable
fun rememberMediaImageMemoryCacheKey(url: String?, size: CoilSize): MemoryCache.Key? {
    // The SAME resolved posture the display path clamps with — the handoff
    // key must embed the display request's exact decode-size string or the
    // placeholder lookup misses (the ONE-definition contract on
    // [mediaImageDecodeSize]).
    val perfConfig = com.raulshma.jellyplay.core.ui.components.LocalPerformanceConfig.current
    val qualityCap = com.raulshma.jellyplay.core.ui.components.LocalImageQualityCap.current
    return remember(url, size, perfConfig, qualityCap) {
        mediaImageMemoryCacheKey(
            url = url,
            size = size,
            perfConfig = perfConfig,
            qualityCap = qualityCap,
        )
    }
}

/**
 * The request URL with the image-quality cap applied (the appearance row's
 * [com.raulshma.jellyplay.core.model.ImageQualityPreset]): a null cap keeps
 * the URL verbatim (the shipped original-quality request); otherwise
 * Jellyfin's `quality` query parameter is appended — `&` on an existing
 * query string, `?` otherwise. The SAME transform runs in the request path
 * and in [rememberMediaImageMemoryCacheKey]'s handoff-key derivation, so the
 * list→detail placeholder handoff keeps matching when a cap is active.
 * Pure; JVM-testable.
 */
fun mediaImageUrl(url: String, qualityCap: Int?): String {
    if (qualityCap == null) return url
    val separator = if (url.contains('?')) '&' else '?'
    return "${url}${separator}quality=$qualityCap"
}

/**
 * Per-request artwork model for the direct `AsyncImage` sites that cannot
 * route through [MediaImage] (they observe load state/error themselves):
 * the request carries the level-folded crossfade duration (decision 10)
 * gated on the resolved posture's image-crossfade row, instead of the
 * loader's process-fixed default. Null [url] yields a null model (renders
 * nothing); callers keep their own blank/failed guards around the call.
 */
@Composable
fun rememberArtworkRequest(url: String?): ImageRequest? {
    val perfConfig = com.raulshma.jellyplay.core.ui.components.LocalPerformanceConfig.current
    val crossfadeMillis = if (perfConfig.imageCrossfade) imageCrossfadeMillis() else 0
    val context = LocalPlatformContext.current
    return remember(url, crossfadeMillis) {
        url?.let {
            ImageRequest.Builder(context)
                .data(it)
                .crossfade(crossfadeMillis)
                .build()
        }
    }
}

@Composable
fun MediaImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    fallbackUrls: List<String> = emptyList(),
    blurHash: String? = null,
    // The blurHash placeholder normally inherits the image's contentScale, but
    // callers that fit the image (e.g. the photo viewer) want the blur to fill
    // the whole surface as a background rather than letterboxing with the photo.
    blurHashContentScale: ContentScale = contentScale,
    crossfade: Boolean = true,
    // The default decode size is hoisted to [DefaultDecodeSize] so the default
    // expression doesn't allocate a fresh Size on every invocation.
    size: CoilSize = DefaultDecodeSize,
    colorFilter: ColorFilter? = null,
    placeholderIcon: ImageVector = Tabler.Outline.Photo,
    // The resolved performance posture lowers decode size to save memory (see
    // [mediaImageDecodeSize]). Full-screen images (hero, detail backdrop) opt
    // out via performanceModeAware = false — capping a single full-bleed image
    // to thumbnail resolution looks badly blurry, and there is only ever one
    // such image on screen so the memory saving is negligible.
    performanceModeAware: Boolean = true,
    /**
     * Coil's placeholder-memory-cache handoff for the list→detail transition:
     * the memory-cache key of the SMALLER list request that already decoded
     * this artwork (build it with [rememberMediaImageMemoryCacheKey] from the
     * LIST call site's URL and decode size). While this request runs, Coil
     * paints that cached bitmap as the placeholder, so the grid tile's image
     * stays on screen across the navigation instead of dropping to the
     * blurHash. Null (default) keeps today's behavior.
     *
     * The full `MemoryCache.Key` (not a bare URL string) is required because
     * Coil's auto-derived keys carry the `coil#size` extra and the placeholder
     * lookup matches the whole key. Applied to the PRIMARY request only — the
     * fallback chain's requests are different URLs with no handoff semantics.
     */
    placeholderMemoryCacheKey: MemoryCache.Key? = null,
) {
    val perfConfig = com.raulshma.jellyplay.core.ui.components.LocalPerformanceConfig.current
    val qualityCap = com.raulshma.jellyplay.core.ui.components.LocalImageQualityCap.current
    // Data-saver (the network-domain master + the shell's metered signal)
    // holds back EVERY media image — the blurHash keeps showing; the request
    // re-runs on its own when the connection stops being metered.
    val dataSaverActive = com.raulshma.jellyplay.core.ui.components.rememberImagesDataSaverActive()
    // The resolved posture lowers decode size to save memory, but callers that
    // explicitly request [Size.ORIGINAL] (e.g. the full-screen photo viewer)
    // need the unmodified resolution — capping them produces blurry photos.
    // Clamp only the fixed-pixel defaults, never ORIGINAL (see
    // [mediaImageDecodeSize] for the full policy).
    val effectiveSize = mediaImageDecodeSize(size, perfConfig, performanceModeAware)
    // BlurHash placeholders are a memory/CPU optimization gated on the
    // resolved placeholders row (was: performance mode alone).
    val effectiveBlurHash = if (perfConfig.blurHashPlaceholders) blurHash else null
    // Crossfade is a motion effect, so it needs BOTH the resolved crossfade
    // row AND a not-reduced motion posture (the config's reducedMotion fold =
    // suppressAnimations || reduce-motion, preserving the legacy "off when
    // performance mode OR reduce motion" behavior). The blurHash gate above
    // stays a pure memory/quality optimization and ignores the motion fold.
    val effectiveCrossfade = if (perfConfig.imageCrossfade && !perfConfig.reducedMotion) crossfade else false
    // Level-folded duration (decision 10): fast-effects token per dial,
    // 0 when the gate above disables crossfade or posture suppresses it.
    val crossfadeMillis = if (effectiveCrossfade) imageCrossfadeMillis() else 0
    val effectiveUrl = remember(url, qualityCap) { mediaImageUrl(url, qualityCap) }
    // Nothing to request at all: an empty primary URL with no fallback is a
    // slot whose artwork is known to be absent (an untagged person's portrait,
    // an item without that image type). Requesting it is a failure the chain
    // would spend its whole retry budget on before parking on the placeholder
    // anyway — the placeholder is the right answer from the first frame.
    // Decided on the raw [url]: a quality cap alone turns "" into
    // "?quality=N", which is just as unfetchable.
    val hasUrl = remember(url, fallbackUrls) { url.isNotEmpty() || fallbackUrls.any { it.isNotEmpty() } }
    val context = LocalPlatformContext.current
    val imageRequest = remember(effectiveUrl, effectiveSize, crossfadeMillis, placeholderMemoryCacheKey) {
        val builder = ImageRequest.Builder(context)
            .data(effectiveUrl)
            .crossfade(crossfadeMillis)
            .size(effectiveSize)
        if (placeholderMemoryCacheKey != null) {
            builder.placeholderMemoryCacheKey(placeholderMemoryCacheKey)
        }
        builder.build()
    }

    val syncPlaceholderPainter = remember(placeholderMemoryCacheKey, context) {
        placeholderMemoryCacheKey?.let { key ->
            SingletonImageLoader.get(context)
                .memoryCache
                ?.get(key)
                ?.image
                ?.asPainter(context)
        }
    }
    val showBlurHash = !effectiveBlurHash.isNullOrEmpty() && syncPlaceholderPainter == null

    Box(modifier = modifier) {
        if (showBlurHash) {
            BlurHashImage(
                blurHash = effectiveBlurHash,
                modifier = Modifier.fillMaxSize(),
                contentScale = blurHashContentScale,
            )
        }

        if (dataSaverActive) {
            // Data saver: stay on the blurHash (or the plain surface — the
            // same look as a load in flight); the request re-runs on its own
            // when the connection stops being metered or the mode flips off.
            if (effectiveBlurHash.isNullOrEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        } else if (!hasUrl) {
            // With a blurHash the blur keeps showing, exactly as a parked
            // chain would leave it.
            if (effectiveBlurHash.isNullOrEmpty()) {
                ImagePlaceholder(placeholderIcon)
            }
        } else {
            // The fallback chain lives in a dedicated child composable so a state
            // change (advance to the next URL after an Error) only recomposes this
            // subtree instead of the whole Box (including the BlurHash layer). The
            // parent [MediaImage] is now stateless wrt the fallback index. The
            // chain also resets (and re-issues the request) when the host screen
            // bumps [LocalImageReloadEpoch] — the manual escape from a chain that
            // exhausted its auto-retries on a persistent failure, since the URL
            // itself never changes. Transient failures no longer strand the image
            // on its blurHash: the chain schedules bounded automatic retries on
            // its own (see [FallbackAsyncImage]).
            FallbackAsyncImage(
                primaryRequest = imageRequest,
                fallbackUrls = fallbackUrls,
                effectiveSize = effectiveSize,
                crossfadeMillis = crossfadeMillis,
                contentDescription = contentDescription,
                contentScale = contentScale,
                colorFilter = colorFilter,
                showPlaceholder = !showBlurHash,
                placeholderIcon = placeholderIcon,
                syncPlaceholderPainter = syncPlaceholderPainter,
            )
        }
    }
}

/**
 * Backoff schedule (ms) for [FallbackAsyncImage]'s automatic retries of a
 * chain that exhausted every URL on a transient failure (server restart,
 * network blip, momentary offline). Three attempts spread over ~55 s ride out
 * a restarting Jellyfin server, which is usually accepting requests again
 * inside that window; the growing gaps keep a slow server from eating the
 * whole budget in the first seconds. Once the budget is spent the chain parks
 * dead exactly as before the retries existed — the blurHash (or the icon
 * placeholder when no hash) — until a manual escape hatch: the host screen
 * bumping [LocalImageReloadEpoch] (pull-to-refresh), or the composable
 * leaving and re-entering composition (hero rotation, back-stack return).
 */
private val AUTO_RETRY_BACKOFF_MS = longArrayOf(5_000L, 15_000L, 35_000L)

/**
 * The backoff to wait before the next automatic retry, or null when the
 * budget is spent and the chain must park dead. `retriesLeft` counts DOWN
 * from [AUTO_RETRY_BACKOFF_MS]'s size, so a full budget walks the ladder in
 * order (5 s, 15 s, 35 s). Out-of-range budgets fail safe to null rather than
 * indexing the schedule. Pure so the composable's retry posture is
 * unit-testable without a composition.
 */
internal fun autoRetryBackoffMs(retriesLeft: Int): Long? =
    AUTO_RETRY_BACKOFF_MS.getOrNull(AUTO_RETRY_BACKOFF_MS.size - retriesLeft)

/**
 * All mutable chain + retry state for one [FallbackAsyncImage] lifetime, held
 * in a single `remember`ed holder so every writer and reader — the onState
 * callback, the backoff ladder, the lifecycle observer — captures the SAME
 * snapshot-state fields for the holder's whole lifetime. This is the stale-
 * delegate trap the file documents, closed by construction: the lifetime
 * boundary is the holder identity (URL set + reload epoch), not per-field
 * `remember` keys, so no closure can outlive the delegates it writes to.
 * A retry deliberately does NOT recreate the holder — [FallbackAsyncImage]
 * remounts [AsyncImage] via `key(retryEpoch)` instead, which re-issues the
 * request while every closure keeps observing live state.
 */
private class FallbackImageState {
    /** Index into the URL chain; advances on a mid-chain Error. */
    var currentIndex by mutableIntStateOf(0)

    /** True once every URL in the chain has errored (the parked state). */
    var isError by mutableStateOf(false)

    /** Bumped per auto-retry / reload-epoch-driven refresh; remounts AsyncImage. */
    var retryEpoch by mutableIntStateOf(0)

    /** True once AsyncImage emits any non-null painter (Loading placeholder or Success). */
    var hasResolvedPainter by mutableStateOf(false)

    /** Remaining auto-retry attempts; counts down the [AUTO_RETRY_BACKOFF_MS] ladder. */
    var retriesLeft by mutableIntStateOf(AUTO_RETRY_BACKOFF_MS.size)

    /**
     * Re-enters the request after a terminal error. The keyed [AsyncImage]
     * composes only OUTSIDE the error state, so a retry that bumps the epoch
     * while leaving `isError` raised has no listener — the request never
     * re-issues, and the chain waits out a budget it is not spending. Both
     * retry sites (the backoff ladder, the foreground-return observer) come
     * through here for exactly that reason.
     */
    fun rearm() {
        retryEpoch++
        hasResolvedPainter = false
        isError = false
    }
}

@Composable
private fun FallbackAsyncImage(
    primaryRequest: ImageRequest,
    fallbackUrls: List<String>,
    effectiveSize: CoilSize,
    crossfadeMillis: Int,
    contentDescription: String?,
    contentScale: ContentScale,
    colorFilter: ColorFilter?,
    showPlaceholder: Boolean,
    placeholderIcon: ImageVector = Tabler.Outline.Photo,
    syncPlaceholderPainter: Painter? = null,
) {
    val context = LocalPlatformContext.current
    val fallbackKey = remember(fallbackUrls) {
        when (fallbackUrls.size) {
            0 -> ""
            1 -> fallbackUrls[0]
            else -> fallbackUrls.joinToString("|")
        }
    }
    val allUrls = remember(primaryRequest.data, fallbackKey) {
        if (fallbackUrls.isEmpty()) {
            listOf(primaryRequest.data.toString())
        } else {
            ArrayList<String>(fallbackUrls.size + 1).apply {
                add(primaryRequest.data.toString())
                addAll(fallbackUrls)
            }
        }
    }
    // The reload epoch keys the holder: bumping it discards the chain state
    // (error flag cleared, index back to the primary URL, retry budget
    // restored) and re-enters AsyncImage, which issues a fresh request. A
    // succeeded image keeps the same Coil model, so it is unaffected.
    val reloadEpoch = LocalImageReloadEpoch.current
    val imageState = remember(primaryRequest.data, fallbackKey, reloadEpoch) { FallbackImageState() }

    // Hoist the onState lambda out of the AsyncImage call so a fresh closure
    // isn't allocated on every recomposition of this (very common) subtree.
    // The lambda writes through the stable [imageState] holder, so it can
    // never write to discarded delegates.
    val onState = remember(allUrls.size, primaryRequest.data, reloadEpoch) { { state: AsyncImagePainter.State ->
        if (state.painter != null) {
            imageState.hasResolvedPainter = true
        }
        if (state is AsyncImagePainter.State.Error) {
            if (imageState.currentIndex < allUrls.size - 1) {
                imageState.currentIndex++
            } else {
                imageState.isError = true
            }
        }
    } }

    // Terminal-error auto-retry: gated on imageState.isError so healthy images
    // (99%+ of cards) launch zero retry coroutines.
    if (imageState.isError) {
        LaunchedEffect(imageState) {
            val backoff = autoRetryBackoffMs(imageState.retriesLeft) ?: return@LaunchedEffect
            delay(backoff)
            imageState.retriesLeft--
            imageState.rearm()
        }
    }

    // Foreground-return refresh: gated on an error or spent retry budget so
    // healthy images attach zero LifecycleEventObservers and park zero coroutines.
    if (imageState.isError || imageState.retriesLeft < AUTO_RETRY_BACKOFF_MS.size) {
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, imageState) {
            val observer = LifecycleEventObserver { _, event ->
                if (event != Lifecycle.Event.ON_RESUME) return@LifecycleEventObserver
                if (imageState.retriesLeft == AUTO_RETRY_BACKOFF_MS.size) return@LifecycleEventObserver
                imageState.retriesLeft = AUTO_RETRY_BACKOFF_MS.size
                if (imageState.isError) imageState.rearm()
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
    }

    if (!imageState.isError && imageState.currentIndex < allUrls.size) {
        val currentRequest = if (imageState.currentIndex == 0) {
            primaryRequest
        } else {
            remember(allUrls[imageState.currentIndex], effectiveSize, crossfadeMillis) {
                ImageRequest.Builder(context)
                    .data(allUrls[imageState.currentIndex])
                    .crossfade(crossfadeMillis)
                    .size(effectiveSize)
                    .build()
            }
        }
        if (syncPlaceholderPainter != null && imageState.currentIndex == 0 && !imageState.hasResolvedPainter) {
            // Paint the cached handoff bitmap synchronously on frame 0 before
            // AsyncImagePainter.onRemembered() resolves its memory-cache job;
            // unmounts immediately once AsyncImage emits its first painter.
            Image(
                painter = syncPlaceholderPainter,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
                colorFilter = colorFilter,
            )
        }
        // key(retryEpoch): a retry keeps the same (successful or failed)
        // Coil model, and an equal model alone would be a no-op for a still-
        // composed AsyncImage — the key forces a remount so the re-issued
        // request actually runs. Mid-chain fallback advances keep the same
        // key and restart through the model change instead.
        key(imageState.retryEpoch) {
            AsyncImage(
                model = currentRequest,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale,
                colorFilter = colorFilter,
                onState = onState,
            )
        }
    } else if (showPlaceholder && imageState.retriesLeft <= 0) {
        // Only park on the placeholder once the retry budget is spent; while
        // retries remain, render nothing so the blurHash beneath (or the
        // surrounding surface when there is none — the same look as a load
        // in flight) keeps showing through the pending retry.
        ImagePlaceholder(placeholderIcon)
    }
}

/** What a chain shows with nothing to render: the icon over the plain surface. */
@Composable
private fun ImagePlaceholder(placeholderIcon: ImageVector) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = placeholderIcon,
            contentDescription = stringResource(Res.string.core_ui_image_placeholder),
            modifier = Modifier.size(48.dp),
            // onSurface@0.6, not onSurfaceVariant (V-40): the variant-on-
            // variant pairing rendered the missing-art glyph near-invisible
            // — a flat grey void that read as perpetual loading.
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    }
}
