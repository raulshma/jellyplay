package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.UserDataWriteOperations
import com.raulshma.jellyplay.core.datastore.reader.AutoSpreadMode
import com.raulshma.jellyplay.core.datastore.reader.ColorFilterPreset
import com.raulshma.jellyplay.core.datastore.reader.ComicReadingMode
import com.raulshma.jellyplay.core.datastore.reader.OrientationLock
import com.raulshma.jellyplay.core.datastore.reader.ReaderBackground
import com.raulshma.jellyplay.core.datastore.reader.ReadingLayout
import com.raulshma.jellyplay.core.datastore.reader.SeriesReaderProfile
import com.raulshma.jellyplay.core.datastore.reader.TapZonePreset
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.LocalPageMetrics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Active scope tier the comic settings sheet writes through (ADR-0027 D12). */
internal enum class ProfileScope { CHAPTER, SERIES, GLOBAL }

/** One on-screen comic tile target used to protect its cached entry from trim eviction. */
internal data class VisibleComicTarget(
    val pageIndex: Int,
    val targetWidthPx: Int,
    val splitHalf: SplitHalf = SplitHalf.FULL,
)

private const val ASPECT_SAMPLE_PAGES = 5
private const val ASPECT_WEBTOON_THRESHOLD = 2.0
private const val PRELOAD_TRIGGER_FRACTION = 0.8f
private const val PRELOAD_TARGET_WIDTH_PX = 1080
private const val PRELOAD_FIRST_PAGES = 2
private const val CROP_SCAN_AHEAD = 2

/**
 * Fraction of a comic chapter represented by having [realPageIndex] on screen
 * (0-based, `pageCount` total): reaching page `p` counts `p + 1` viewed pages,
 * so the last page always reads `1f` and progress rises monotonically with
 * page turns and strip scroll alike.
 */
internal fun comicProgressFraction(realPageIndex: Int, pageCount: Int): Float {
    if (pageCount <= 0) return 0f
    return ((realPageIndex.coerceAtLeast(0) + 1).toFloat() / pageCount.toFloat()).coerceIn(0f, 1f)
}

/** Median height/width heuristic mirroring `PageDimensionProber.suggestsWebtoonAspect` for `commonMain`. */
internal fun suggestsWebtoonAspectFromMetrics(
    metrics: List<LocalPageMetrics>,
    sampleSize: Int = ASPECT_SAMPLE_PAGES,
    threshold: Double = ASPECT_WEBTOON_THRESHOLD,
): Boolean {
    if (sampleSize <= 0) return false
    val ratios = metrics.asSequence()
        .filter { it.pageIndex > 0 && it.widthPx > 0 && it.heightPx > 0 }
        .sortedBy { it.pageIndex }
        .take(sampleSize)
        .map { it.heightPx.toDouble() / it.widthPx.toDouble() }
        .sorted()
        .toList()
    if (ratios.isEmpty()) return false
    val median = if (ratios.size % 2 == 1) {
        ratios[ratios.size / 2]
    } else {
        (ratios[ratios.size / 2 - 1] + ratios[ratios.size / 2]) / 2.0
    }
    return median > threshold
}

/** Canvas background color for comic bodies; chrome stays on its own dark pill/scrim. */
internal fun readerBackgroundColor(background: ReaderBackground, themeBackground: Color): Color = when (background) {
    ReaderBackground.BLACK -> Color.Black
    ReaderBackground.DARK_GRAY -> Color.DarkGray
    ReaderBackground.WHITE -> Color.White
    ReaderBackground.AUTO -> themeBackground
}

/** Explicit Single/Double always pins `autoSpread = OFF` so rotation never clobbers it. */
internal fun SeriesReaderProfile.withExplicitLayout(layout: ReadingLayout): SeriesReaderProfile =
    copy(layout = layout, autoSpread = AutoSpreadMode.OFF)

/**
 * Auto-mark-read eligibility (ADR-0027 §6, D15): CBZ/CBR only — EPUB and PDF
 * never auto-complete, standalone Jellyfin books (`parentId == null`) never
 * auto-complete, `local:*` sources only write local chapter rows, and each
 * `bookKey` fires at most once per controller lifetime.
 */
internal fun shouldAutoMarkComicRead(
    source: BookSource,
    format: BookFormat,
    profile: EffectiveComicProfile,
    alreadyMarked: Boolean,
    isJellyfinSeriesBook: Boolean,
    isLastPage: Boolean,
    progressFraction: Float,
): Boolean {
    if (alreadyMarked || !profile.autoMarkRead) return false
    if (!format.isComic) return false
    when (source) {
        is BookSource.LocalChapter -> Unit
        is BookSource.Jellyfin -> if (!isJellyfinSeriesBook) return false
    }
    val thresholdFraction = profile.autoMarkReadThresholdPct / 100f
    return isLastPage || progressFraction >= thresholdFraction
}

/** Next-chapter preload trigger rule: >= 80% progress, pref on, next chapter exists, once per next book. */
internal fun shouldPreloadNextChapter(
    profile: EffectiveComicProfile,
    next: ChapterLink?,
    progressFraction: Float,
    alreadyPreloaded: Boolean,
): Boolean =
    profile.preloadNextChapter && next != null && !alreadyPreloaded &&
        progressFraction >= PRELOAD_TRIGGER_FRACTION

/**
 * Screen-lifetime comic collaborator owned by composition (`remember` +
 * `DisposableEffect` calling [close]) — zero members added to
 * [BookReaderViewModel]. Owns the open [ComicRenderSession], [ComicTileLoader]
 * over the shared byte-budgeted cache, metrics + border-crop refresh, profile
 * resolution, chapter sequence, next-chapter preloader and once-per-chapter
 * auto-mark-read. All public reads are read-only `StateFlow`s; all writes are
 * synchronous optimistic `ReaderPreferences` calls (scoped tiers via
 * `setChapterOverride` / `setSeriesProfile`, global axes via `preferences.setX`).
 */
internal class ComicReaderController(
    private val source: BookSource,
    private val format: BookFormat,
    private val preferences: ReaderPreferences,
    private val sessionOpener: ComicSessionOpener,
    private val chapterSequenceProvider: ChapterSequenceProvider,
    private val tileCacheRegistry: ComicTileCacheRegistry,
    private val metricsRepository: LocalPageMetricsRepository?,
    private val localLibraryRepository: LocalLibraryRepository?,
    private val detailFeed: DetailFeed?,
    private val userDataWriteOperations: UserDataWriteOperations?,
    dispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val controllerJob = SupervisorJob()
    private val controllerScope = CoroutineScope(controllerJob + dispatcher)
    private val tileLoader = ComicTileLoader(
        tileCache = tileCacheRegistry.tileCache,
        metricsRepository = metricsRepository,
        ioDispatcher = ioDispatcher,
    )

    private val _profile = MutableStateFlow(currentProfile(seriesKey = null, hint = null, aspect = false))
    val profile: StateFlow<EffectiveComicProfile> = _profile.asStateFlow()

    private val _metrics = MutableStateFlow<Map<Int, LocalPageMetrics>>(emptyMap())
    val metrics: StateFlow<Map<Int, LocalPageMetrics>> = _metrics.asStateFlow()

    private val _sequence = MutableStateFlow(EMPTY_CHAPTER_SEQUENCE)
    val sequence: StateFlow<ChapterSequence> = _sequence.asStateFlow()

    private val _preloadState = MutableStateFlow(ChapterPreloadState.IDLE)
    val preloadState: StateFlow<ChapterPreloadState> = _preloadState.asStateFlow()

    private val _seriesKey = MutableStateFlow<String?>(null)
    val seriesKey: StateFlow<String?> = _seriesKey.asStateFlow()

    private val _session = MutableStateFlow<ComicRenderSession?>(null)
    val session: StateFlow<ComicRenderSession?> = _session.asStateFlow()

    private val autoHint = MutableStateFlow<AutoDetectedComicHint?>(null)
    private val aspectSuggestsWebtoon = MutableStateFlow(false)
    private val markedBookKeys = mutableSetOf<String>()
    private val preloadedBookKeys = mutableSetOf<String>()
    private var cropScanJob: Job? = null
    private var preloadJob: Job? = null

    @Volatile
    private var closed = false
    private val sessionLock = Any()
    private val protectedViewportLock = Any()
    private var protectedTargets: List<VisibleComicTarget> = emptyList()

    init {
        controllerScope.launch {
            combine(preferences.snapshot, _seriesKey, autoHint, aspectSuggestsWebtoon) { snap, sKey, hint, aspect ->
                currentProfile(sKey, hint, aspect)
            }.collect { resolved ->
                _profile.value = resolved
                refreshProtectedKeys()
            }
        }
        controllerScope.launch {
            _sequence.value = runCatchingRethrowingCancellation {
                chapterSequenceProvider.resolve(source)
            }.getOrDefault(EMPTY_CHAPTER_SEQUENCE)
        }
        controllerScope.launch { resolveSeriesKey() }
        controllerScope.launch { openSessionAndMetadata() }
    }

    private fun currentProfile(
        seriesKey: String?,
        hint: AutoDetectedComicHint?,
        aspect: Boolean,
    ): EffectiveComicProfile {
        val snap = preferences.snapshot.value
        val global = snap.global
        val attachedHere = snap.itemId == source.bookKey
        val legacyDir = global.readingDirections[source.bookKey]?.let {
            if (attachedHere && snap.directionPinned) snap.direction else it
        }
        val legacyLayout = if (attachedHere) snap.layout else global.readingLayouts[source.bookKey]
        return resolveEffectiveComicProfile(
            global = global,
            seriesProfile = seriesKey?.let { global.seriesProfiles[it] },
            chapterOverride = global.chapterOverrides[source.bookKey],
            legacyDirection = legacyDir,
            legacyLayout = legacyLayout,
            autoHint = hint,
            aspectSuggestsWebtoon = aspect,
        )
    }

    private suspend fun resolveSeriesKey() {
        when (val s = source) {
            is BookSource.LocalChapter -> {
                val chapter = runCatchingRethrowingCancellation {
                    localLibraryRepository?.getChapter(s.chapterId)
                }.getOrNull()
                _seriesKey.value = chapter?.seriesId?.takeIf { it.isNotBlank() }
            }
            is BookSource.Jellyfin -> {
                val detail = runCatchingRethrowingCancellation {
                    detailFeed?.getMediaDetail(s.itemId, force = false)?.getOrNull()
                }.getOrNull()
                _seriesKey.value = detail?.item?.parentId?.takeIf { it.isNotBlank() }
            }
        }
    }

    /** Series-root `ComicInfo.xml` mode declaration as the scanner recorded it (local chapters only). */
    private suspend fun seriesRootHint(): AutoDetectedComicHint? {
        val repository = localLibraryRepository ?: return null
        val s = source as? BookSource.LocalChapter ?: return null
        val seriesId = runCatchingRethrowingCancellation { repository.getChapter(s.chapterId) }
            .getOrNull()?.seriesId?.takeIf { it.isNotBlank() } ?: return null
        val series = runCatchingRethrowingCancellation { repository.getSeries(seriesId) }.getOrNull() ?: return null
        return comicInfoAutoHint(manga = series.comicInfoManga, web = if (series.comicInfoWeb) "yes" else null)
    }

    private suspend fun openSessionAndMetadata() {
        if (!format.isComic || closed) return
        // Open and ownership handoff share one NonCancellable section so prompt
        // cancellation on withContext exit cannot strand an unattached handle:
        // either we store it under sessionLock (where close() will close it) or
        // we close it right here before returning.
        val opened = runCatchingRethrowingCancellation {
            withContext(ioDispatcher + NonCancellable) {
                val candidate = sessionOpener.open(source, format, onProgress = {})
                if (candidate == null) {
                    null
                } else {
                    val canAttach = synchronized(sessionLock) {
                        if (closed) {
                            false
                        } else {
                            _session.value = candidate
                            true
                        }
                    }
                    if (canAttach) {
                        candidate
                    } else {
                        closeSessionQuietly(candidate)
                        null
                    }
                }
            }
        }.getOrNull() ?: return
        if (closed) return
        refreshProtectedKeys()

        val cached = tileLoader.cachedMetrics(opened.bookKey, opened.fingerprint)
        if (cached.isNotEmpty()) {
            _metrics.value = cached
            aspectSuggestsWebtoon.value = suggestsWebtoonAspectFromMetrics(cached.values.toList())
            refreshProtectedKeys()
        }

        val info = runCatchingRethrowingCancellation {
            withContext(ioDispatcher) { opened.readComicInfo() }
        }.getOrNull()
        // The autoHint tier's value: the series-root ComicInfo.xml is the series-metadata
        // source (ADR-0027 §3.3 rule 6 — the scanner records <Manga>/<Web> on the series
        // row); the chapter's embedded file only names a mode when the root doesn't.
        autoHint.value = seriesRootHint() ?: comicInfoAutoHint(info)

        val probed = tileLoader.probeMetrics(opened)
        if (probed.isNotEmpty()) {
            _metrics.value = _metrics.value + probed
            aspectSuggestsWebtoon.value = suggestsWebtoonAspectFromMetrics(_metrics.value.values.toList())
            refreshProtectedKeys()
        }
        if (_profile.value.autoCropBorders) {
            scanBorderCropsNow(listOf(0, 1, 2))
        }
    }

    // -----------------------------------------------------------------
    // Render + prefetch delegating surface (UI never touches session directly)
    // -----------------------------------------------------------------

    suspend fun loadPageBitmap(
        pageIndex: Int,
        targetWidthPx: Int,
        splitHalf: SplitHalf = SplitHalf.FULL,
        metrics: LocalPageMetrics? = _metrics.value[pageIndex],
    ): ImageBitmap? {
        val backend = _session.value ?: return null
        return tileLoader.loadPageBitmap(
            backend = backend,
            pageIndex = pageIndex,
            targetWidthPx = targetWidthPx,
            metrics = metrics,
            autoCropBorders = _profile.value.autoCropBorders,
            splitHalf = splitHalf,
        )
    }

    suspend fun loadWebtoonTile(
        pageIndex: Int,
        span: TileSpan,
        cropLeftPx: Int,
        cropWidthPx: Int,
        targetWidthPx: Int,
        cropApplied: Boolean,
    ): ImageBitmap? {
        val backend = _session.value ?: return null
        return tileLoader.loadWebtoonTile(
            backend = backend,
            pageIndex = pageIndex,
            span = span,
            cropLeftPx = cropLeftPx,
            cropWidthPx = cropWidthPx,
            targetWidthPx = targetWidthPx,
            cropApplied = cropApplied,
        )
    }

    fun prefetchNeighbors(
        currentPage: Int,
        neighborPages: List<Int>,
        targetWidthPx: Int,
        webtoon: Boolean,
    ) {
        val backend = _session.value ?: return
        if (closed) return
        tileLoader.scheduleNeighborPrefetch(
            scope = controllerScope,
            backend = backend,
            currentPage = currentPage,
            neighborPages = neighborPages,
            metricsByPage = _metrics.value,
            targetWidthPx = targetWidthPx,
            webtoon = webtoon,
            autoCropBorders = _profile.value.autoCropBorders,
        )
    }

    // -----------------------------------------------------------------
    // Progress-driven triggers (auto-mark-read, preload, lazy border crop)
    // -----------------------------------------------------------------

    fun onPageChanged(realPageIndex: Int, pageCount: Int) {
        if (closed || pageCount <= 0) return
        val progress = comicProgressFraction(realPageIndex, pageCount)
        maybeAutoMarkRead(
            progressFraction = progress,
            isLastPage = realPageIndex >= pageCount - 1,
        )
        maybePreloadNextChapter(progress)
        if (_profile.value.autoCropBorders) {
            requestBorderCrops((0..CROP_SCAN_AHEAD).map { realPageIndex + it })
        }
    }

    /** Explicit transition-card Continue confirms finishing this chapter. */
    fun onChapterTransitionConfirmed() {
        if (closed || !_profile.value.autoMarkRead) return
        maybeAutoMarkRead(progressFraction = 1f, isLastPage = true)
    }

    private fun maybeAutoMarkRead(progressFraction: Float, isLastPage: Boolean) {
        val currentProfile = _profile.value
        val alreadyMarked = synchronized(markedBookKeys) { source.bookKey in markedBookKeys }
        val isJellyfinSeries = _seriesKey.value != null
        if (!shouldAutoMarkComicRead(
                source = source,
                format = format,
                profile = currentProfile,
                alreadyMarked = alreadyMarked,
                isJellyfinSeriesBook = isJellyfinSeries,
                isLastPage = isLastPage,
                progressFraction = progressFraction,
            )
        ) {
            return
        }
        synchronized(markedBookKeys) {
            if (!markedBookKeys.add(source.bookKey)) return
        }
        controllerScope.launch {
            when (val s = source) {
                is BookSource.LocalChapter -> {
                    runCatchingRethrowingCancellation {
                        localLibraryRepository?.setChaptersRead(listOf(s.chapterId), true)
                    }
                }
                is BookSource.Jellyfin -> {
                    runCatchingRethrowingCancellation {
                        userDataWriteOperations?.markPlayed(s.itemId)
                    }
                }
            }
        }
    }

    private fun maybePreloadNextChapter(progressFraction: Float) {
        val next = _sequence.value.next
        val alreadyPreloaded = synchronized(preloadedBookKeys) {
            next != null && next.source.bookKey in preloadedBookKeys
        }
        if (!shouldPreloadNextChapter(_profile.value, next, progressFraction, alreadyPreloaded)) return
        val nextLink = next ?: return
        synchronized(preloadedBookKeys) {
            if (!preloadedBookKeys.add(nextLink.source.bookKey)) return
        }
        preloadJob?.cancel()
        preloadJob = controllerScope.launch { preloadNextChapter(nextLink) }
    }

    private suspend fun preloadNextChapter(nextLink: ChapterLink) {
        _preloadState.value = ChapterPreloadState.PRELOADING
        val ready = runCatchingRethrowingCancellation {
            val nextFormat = resolveNextComicFormat(nextLink.source)
            if (nextFormat == null || !nextFormat.isComic) {
                false
            } else {
                val nextSession = openSessionCancellableIo(nextLink.source, nextFormat)
                if (nextSession == null) {
                    false
                } else {
                    try {
                        val nextMetrics = tileLoader.probeMetrics(nextSession)
                        val profileNow = _profile.value
                        val pageLimit = minOf(PRELOAD_FIRST_PAGES, nextSession.pageCount)
                        for (pageIndex in 0 until pageLimit) {
                            val m = nextMetrics[pageIndex]
                            if (profileNow.isWebtoon && m != null) {
                                val crop = if (profileNow.autoCropBorders) {
                                    m.effectiveCropRect()
                                } else {
                                    BorderCropRect(0, 0, m.widthPx, m.heightPx)
                                }
                                val spans = WebtoonTileMath.tileSpans(
                                    crop.top,
                                    crop.width,
                                    crop.height,
                                    PRELOAD_TARGET_WIDTH_PX,
                                )
                                for (span in spans.take(PRELOAD_FIRST_PAGES)) {
                                    tileLoader.loadWebtoonTile(
                                        backend = nextSession,
                                        pageIndex = pageIndex,
                                        span = span,
                                        cropLeftPx = crop.left,
                                        cropWidthPx = crop.width,
                                        targetWidthPx = PRELOAD_TARGET_WIDTH_PX,
                                        cropApplied = profileNow.autoCropBorders,
                                    )
                                }
                            } else {
                                tileLoader.loadPageBitmap(
                                    backend = nextSession,
                                    pageIndex = pageIndex,
                                    targetWidthPx = PRELOAD_TARGET_WIDTH_PX,
                                    metrics = m,
                                    autoCropBorders = profileNow.autoCropBorders,
                                )
                            }
                        }
                        true
                    } finally {
                        closeSessionQuietly(nextSession)
                    }
                }
            }
        }.getOrDefault(false)
        _preloadState.value = if (ready) ChapterPreloadState.READY else ChapterPreloadState.IDLE
    }

    private suspend fun resolveNextComicFormat(nextSource: BookSource): BookFormat? = when (nextSource) {
        is BookSource.LocalChapter -> runCatchingRethrowingCancellation {
            localLibraryRepository?.getChapter(nextSource.chapterId)?.format?.toBookFormatOrNull()
        }.getOrNull()
        is BookSource.Jellyfin -> runCatchingRethrowingCancellation {
            detailFeed?.getMediaDetail(nextSource.itemId, force = false)?.getOrNull()?.let { detail ->
                jellyfinContainerBookFormat(detail.item.container) ?: BookFormat.fromPath(detail.path)
            }
        }.getOrNull()
    }

    fun requestBorderCrops(pageIndices: List<Int>) {
        if (closed || !_profile.value.autoCropBorders) return
        cropScanJob?.cancel()
        cropScanJob = controllerScope.launch { scanBorderCropsNow(pageIndices) }
    }

    private suspend fun scanBorderCropsNow(pageIndices: List<Int>) {
        val backend = _session.value ?: return
        var changed = false
        for (pageIndex in pageIndices.distinct()) {
            if (closed) return
            val m = _metrics.value[pageIndex] ?: continue
            if (m.cropLeft != null) continue
            val rect = tileLoader.ensureBorderCrop(backend, m)
            if (rect != null) {
                _metrics.value = _metrics.value + (
                    pageIndex to m.copy(
                        cropLeft = rect.left,
                        cropTop = rect.top,
                        cropRight = rect.right,
                        cropBottom = rect.bottom,
                    )
                    )
                changed = true
            }
        }
        if (changed && metricsRepository != null) {
            val refreshed = tileLoader.cachedMetrics(backend.bookKey, backend.fingerprint)
            if (refreshed.isNotEmpty()) _metrics.value = _metrics.value + refreshed
        }
        if (changed) refreshProtectedKeys()
    }

    // -----------------------------------------------------------------
    // Visible-viewport tile protection across memory trims
    // -----------------------------------------------------------------

    /** Replaces the set of on-screen comic tiles protected from memory-trim eviction. */
    fun setProtectedViewport(targets: List<VisibleComicTarget>) {
        synchronized(protectedViewportLock) {
            if (closed) return
            protectedTargets = targets
        }
        refreshProtectedKeys()
    }

    private fun refreshProtectedKeys() {
        val keys = synchronized(protectedViewportLock) {
            val result = HashSet<ComicTileKey>()
            if (!closed) {
                val backend = _session.value
                val metrics = _metrics.value
                val cropEnabled = _profile.value.autoCropBorders
                if (backend != null) {
                    for (target in protectedTargets) {
                        val key = tileLoader.pageTileKey(
                            bookKey = backend.bookKey,
                            pageIndex = target.pageIndex,
                            targetWidthPx = target.targetWidthPx,
                            metrics = metrics[target.pageIndex],
                            autoCropBorders = cropEnabled,
                            splitHalf = target.splitHalf,
                            fingerprint = backend.fingerprint,
                        )
                        if (key != null) result.add(key)
                    }
                }
            }
            result
        }
        tileCacheRegistry.setProtectedKeys(keys)
    }

    // -----------------------------------------------------------------
    // Scoped profile write surface (synchronous optimistic preferences writes)
    // -----------------------------------------------------------------

    private fun updateScopedProfile(
        scope: ProfileScope,
        globalWrite: () -> Unit,
        edit: (SeriesReaderProfile) -> SeriesReaderProfile,
    ) {
        when (scope) {
            ProfileScope.GLOBAL -> globalWrite()
            ProfileScope.CHAPTER -> {
                val current = preferences.snapshot.value.global.chapterOverrides[source.bookKey]
                    ?: SeriesReaderProfile()
                preferences.setChapterOverride(source.bookKey, edit(current))
            }
            ProfileScope.SERIES -> {
                val sKey = _seriesKey.value ?: return
                val current = preferences.snapshot.value.global.seriesProfiles[sKey]
                    ?: SeriesReaderProfile()
                preferences.setSeriesProfile(sKey, edit(current))
            }
        }
    }

    fun setMode(scope: ProfileScope, mode: ComicReadingMode) {
        updateScopedProfile(
            scope = scope,
            globalWrite = { preferences.setComicMode(mode) },
            edit = { it.copy(mode = mode) },
        )
    }

    fun setLayout(scope: ProfileScope, layout: ReadingLayout) {
        updateScopedProfile(
            scope = scope,
            globalWrite = {
                preferences.setAutoSpread(if (layout == ReadingLayout.DOUBLE) AutoSpreadMode.ALWAYS else AutoSpreadMode.OFF)
            },
            edit = { it.withExplicitLayout(layout) },
        )
    }

    fun setAutoSpread(scope: ProfileScope, mode: AutoSpreadMode) {
        updateScopedProfile(scope, { preferences.setAutoSpread(mode) }) { it.copy(autoSpread = mode) }
    }

    fun setCoverOffset(scope: ProfileScope, enabled: Boolean) {
        updateScopedProfile(scope, { preferences.setCoverOffset(enabled) }) { it.copy(coverOffset = enabled) }
    }

    fun setGutterShadow(scope: ProfileScope, enabled: Boolean) {
        updateScopedProfile(scope, { preferences.setGutterShadow(enabled) }) { it.copy(gutterShadow = enabled) }
    }

    fun setSplitWidePages(scope: ProfileScope, enabled: Boolean) {
        updateScopedProfile(scope, { preferences.setSplitWidePages(enabled) }) { it.copy(splitWidePages = enabled) }
    }

    fun setAutoCropBorders(scope: ProfileScope, enabled: Boolean) {
        updateScopedProfile(scope, { preferences.setAutoCropBorders(enabled) }) { it.copy(autoCropBorders = enabled) }
        if (enabled) {
            requestBorderCrops(listOf(0, 1, 2))
        }
    }

    fun setBackground(scope: ProfileScope, background: ReaderBackground) {
        updateScopedProfile(scope, { preferences.setReaderBackground(background) }) { it.copy(background = background) }
    }

    fun setColorFilterPreset(scope: ProfileScope, preset: ColorFilterPreset) {
        updateScopedProfile(scope, { preferences.setColorFilterPreset(preset) }) { it.copy(colorFilterPreset = preset) }
    }

    fun setColorFilterWarmth(scope: ProfileScope, warmth: Int) {
        updateScopedProfile(scope, { preferences.setColorFilterWarmth(warmth) }) { it.copy(colorFilterWarmth = warmth) }
    }

    fun setColorFilterContrast(scope: ProfileScope, contrast: Int) {
        updateScopedProfile(scope, { preferences.setColorFilterContrast(contrast) }) { it.copy(colorFilterContrast = contrast) }
    }

    fun setTapZonePreset(scope: ProfileScope, preset: TapZonePreset) {
        updateScopedProfile(scope, { preferences.setTapZonePreset(preset) }) { it.copy(tapZonePreset = preset) }
    }

    fun setInvertTapZones(scope: ProfileScope, enabled: Boolean) {
        updateScopedProfile(scope, { preferences.setInvertTapZones(enabled) }) { it.copy(invertTapZones = enabled) }
    }

    fun setWebtoonSidePaddingPct(scope: ProfileScope, pct: Int) {
        updateScopedProfile(scope, { preferences.setWebtoonSidePaddingPct(pct) }) { it.copy(webtoonSidePaddingPct = pct) }
    }

    fun setWebtoonGapDp(scope: ProfileScope, gapDp: Int) {
        updateScopedProfile(scope, { preferences.setWebtoonGapDp(gapDp) }) { it.copy(webtoonGapDp = gapDp) }
    }

    fun setWebtoonDisableZoomOut(scope: ProfileScope, enabled: Boolean) {
        updateScopedProfile(scope, { preferences.setWebtoonDisableZoomOut(enabled) }) { it.copy(webtoonDisableZoomOut = enabled) }
    }

    fun setAutoMarkRead(scope: ProfileScope, enabled: Boolean) {
        updateScopedProfile(scope, { preferences.setAutoMarkRead(enabled) }) { it.copy(autoMarkRead = enabled) }
    }

    // Global-only axes (not carried on SeriesReaderProfile).

    fun setAutoMarkReadThresholdPct(pct: Int) = preferences.setAutoMarkReadThresholdPct(pct)

    fun setPanToTurnPage(enabled: Boolean) = preferences.setPanToTurnPage(enabled)

    fun setVolumeKeyPaging(enabled: Boolean) = preferences.setVolumeKeyPaging(enabled)

    fun setOrientationLock(lock: OrientationLock) = preferences.setOrientationLock(lock)

    fun setKeepScreenOn(enabled: Boolean) = preferences.setKeepScreenOn(enabled)

    fun setShowChapterTransition(enabled: Boolean) = preferences.setShowChapterTransition(enabled)

    fun setPreloadNextChapter(enabled: Boolean) = preferences.setPreloadNextChapter(enabled)

    fun setAnimatedPageTurns(enabled: Boolean) = preferences.setAnimatedPageTurns(enabled)

    /**
     * Idempotent, non-blocking teardown for `DisposableEffect.onDispose` (Main).
     * Detaches the session synchronously, then closes handles (and their
     * extraction-pin release / cache prune) on [ioDispatcher].
     */
    fun close() {
        val toClose: List<ComicRenderSession>
        synchronized(sessionLock) {
            if (closed) return
            closed = true
            toClose = listOfNotNull(_session.value)
            _session.value = null
        }
        synchronized(protectedViewportLock) { protectedTargets = emptyList() }
        tileCacheRegistry.setProtectedKeys(emptySet())
        controllerJob.cancel()
        tileLoader.cancelNeighborPrefetch()
        if (toClose.isNotEmpty()) {
            CoroutineScope(ioDispatcher + NonCancellable).launch {
                for (session in toClose) closeSessionQuietly(session)
            }
        }
    }

    /**
     * Runs blocking open on [ioDispatcher] and closes the returned handle if this
     * coroutine was cancelled while open was finishing (withContext prompt
     * cancellation discards its return value on exit, so capture in a local var).
     */
    private suspend fun openSessionCancellableIo(
        targetSource: BookSource,
        targetFormat: BookFormat,
    ): ComicRenderSession? {
        var handle: ComicRenderSession? = null
        try {
            withContext(ioDispatcher + NonCancellable) {
                handle = sessionOpener.open(targetSource, targetFormat, onProgress = {})
            }
        } catch (ce: CancellationException) {
            handle?.let { closeSessionQuietly(it) }
            throw ce
        }
        return handle
    }

    private suspend fun closeSessionQuietly(open: ComicRenderSession?) {
        if (open == null) return
        withContext(ioDispatcher + NonCancellable) {
            runCatchingRethrowingCancellation { open.close() }.getOrNull()
        }
    }
}
