package com.raulshma.jellyplay.core.data.local

import com.raulshma.jellyplay.core.concurrency.mapConcurrentCatching
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.model.SelectedCoverFingerprint
import com.raulshma.jellyplay.core.model.ComicInfo
import com.raulshma.jellyplay.core.model.EpochMillisSource
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalChapterNameParser
import com.raulshma.jellyplay.core.model.LocalEntryFormat
import com.raulshma.jellyplay.core.model.LocalLibraryRoot
import com.raulshma.jellyplay.core.model.LocalRootStatus
import com.raulshma.jellyplay.core.model.LocalSeries
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.model.stableLocalId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock

/** Scanner lifecycle phase (ADR-0027 §3.3): idle, scanning with live counts, or error. */
sealed interface LocalScanState {
    data object Idle : LocalScanState

    data class Scanning(
        val rootId: String,
        val rootDisplayName: String,
        val processedSeries: Int,
        val totalSeries: Int,
    ) : LocalScanState

    data class Error(val rootId: String?, val message: String) : LocalScanState
}

/**
 * Pure-KMP local library scanner orchestration (ADR-0027 §3.3).
 *
 * Platform seams ([treeEnumerator], [fileOpener]) and the `player-book`
 * archive seam ([archiveMetadataReader]) are nullable so desktop graphs that
 * do not bind them still construct this class cleanly; a missing
 * [LocalTreeEnumerator] simply makes scans no-ops.
 *
 * Ordering guarantees:
 *  - rows are published to Room BEFORE cover extraction starts;
 *  - [coverScope] non-null runs covers on that scope (app scope in production)
 *    after `scanRoot` publishes rows; `null` runs covers inline (deterministic tests);
 *  - unseen rows are marked `missing = 1`, never deleted;
 *  - unchanged `(sizeBytes, lastModifiedMs)` chapters skip `inspect`, XML parse and cover work.
 */
class LocalLibraryScanner(
    private val repository: LocalLibraryRepository,
    private val treeEnumerator: LocalTreeEnumerator? = null,
    private val fileOpener: LocalFileOpener? = null,
    private val archiveMetadataReader: LocalArchiveMetadataReader? = null,
    private val coverCache: LocalCoverCache? = null,
    private val comicInfoParser: (ByteArray) -> ComicInfo? = { null },
    private val timeSource: EpochMillisSource,
    private val coverScope: CoroutineScope? = null,
) {
    private val _scanState = MutableStateFlow<LocalScanState>(LocalScanState.Idle)
    val scanState: StateFlow<LocalScanState> = _scanState.asStateFlow()

    private val scanMutex = Mutex()

    /** Per-instance series-root `ComicInfo.xml` memoization keyed by `(size, mtime)` fingerprint. */
    private val seriesXmlCache = mutableMapOf<String, Pair<String, ComicInfo?>>()

    suspend fun scanAllRoots() {
        scanMutex.withLock {
            val enumerator = treeEnumerator ?: return@withLock
            val roots = repository.getActiveRoots()
            var lastError: LocalScanState.Error? = null
            for (root in roots) {
                val error = scanRootSafely(enumerator, root)
                if (error != null) lastError = error
            }
            _scanState.value = lastError ?: LocalScanState.Idle
        }
    }

    suspend fun scanRoot(rootId: String) {
        scanMutex.withLock {
            val enumerator = treeEnumerator ?: return@withLock
            val root = repository.getRoot(rootId) ?: return@withLock
            _scanState.value = LocalScanState.Scanning(root.id, root.displayName, 0, 0)
            val error = scanRootSafely(enumerator, root)
            _scanState.value = error ?: LocalScanState.Idle
        }
    }

    private suspend fun scanRootSafely(
        enumerator: LocalTreeEnumerator,
        root: LocalLibraryRoot,
    ): LocalScanState.Error? = try {
        val error = runScanOnRoot(enumerator, root)
        error?.let { LocalScanState.Error(root.id, it) }
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        LocalScanState.Error(root.id, t.message ?: "Local scan failed")
    }

    private suspend fun runScanOnRoot(
        enumerator: LocalTreeEnumerator,
        root: LocalLibraryRoot,
    ): String? {
        _scanState.value = LocalScanState.Scanning(root.id, root.displayName, 0, 0)

        val status = runCatchingRethrowingCancellation {
            enumerator.isAccessible(root.treeUri)
        }.getOrDefault(LocalRootStatus.UNAVAILABLE)
        if (status != LocalRootStatus.AVAILABLE) {
            repository.markRootUnavailable(root.id, status)
            return null
        }

        val listingCache = mutableMapOf<String, List<LocalTreeEntry>?>()
        suspend fun listVisible(parentUri: String): List<LocalTreeEntry>? {
            if (listingCache.containsKey(parentUri)) return listingCache[parentUri]
            val listed = runCatchingRethrowingCancellation {
                enumerator.listChildren(root.treeUri, parentUri)
            }.getOrNull()
            val filtered = listed?.asSequence()
                ?.filterNot(::isGloballySkipped)
                ?.sortedBy { it.name }
                ?.toList()
            listingCache[parentUri] = filtered
            return filtered
        }

        val rootChildren = listVisible(root.treeUri)
        if (rootChildren == null) {
            repository.markRootUnavailable(root.id, LocalRootStatus.UNAVAILABLE)
            return null
        }

        val layout = if (root.layoutMode != RootLayoutMode.AUTO) {
            root.layoutMode
        } else {
            detectLayout(root, rootChildren) { uri -> listVisible(uri).orEmpty() }
        }
        val detectedLayout = if (root.layoutMode == RootLayoutMode.AUTO) layout else null
        val stripHash = layout == RootLayoutMode.DOWNLOADS_BY_SOURCE

        val candidates = collectCandidates(root, layout, rootChildren) { uri -> listVisible(uri) }
        val existingSeries = repository.getExistingSeries(root.id)
        val existingSeriesByRel = existingSeries.associateBy { it.relativePath }
        val existingChapters = repository.getExistingChapters(root.id)
        val existingChaptersByKey = existingChapters.associateBy { it.seriesId to it.relativePath }

        val totalSeries = candidates.size
        var processedSeries = 0
        val allPresentSeriesIds = mutableListOf<String>()
        val allSeenChapterIdsBySeries = mutableMapOf<String, List<String>>()
        val pendingSeriesBatch = mutableListOf<LocalSeries>()
        val pendingChaptersBatch = mutableListOf<LocalChapter>()
        val coverTasks = mutableListOf<CoverTask>()

        for (candidate in candidates.sortedBy { it.relativePath }) {
            val existingS = existingSeriesByRel[candidate.relativePath]
            val seriesId = existingS?.id ?: stableLocalId(root.id, candidate.relativePath)

            val seriesRootCi = candidate.comicInfoEntry?.let { xmlEntry ->
                readSeriesRootComicInfo(seriesId, xmlEntry)
            }

            val drafts = candidate.units.map { unit ->
                val chapterRel = joinRelative(candidate.relativePath, unit.entry.name)
                val existingC = existingChaptersByKey[seriesId to chapterRel]
                val unchanged = existingC != null &&
                    existingC.format == unit.format &&
                    existingC.sizeBytes == unit.sizeBytes &&
                    existingC.lastModifiedMs == unit.lastModifiedMs
                if (unchanged) {
                    ChapterDraft(
                        unit = unit,
                        relativePath = chapterRel,
                        existing = existingC,
                        incrementalHit = true,
                        comicInfo = null,
                        pageCount = existingC.pageCount,
                        firstPageBytes = null,
                        volumeNumber = existingC.volumeNumber,
                        chapterNumber = existingC.chapterNumber,
                    )
                } else {
                    val meta = if (unit.format != LocalEntryFormat.RAW_DIR && archiveMetadataReader != null) {
                        runCatchingRethrowingCancellation {
                            archiveMetadataReader.inspect(unit.entry.documentUri, unit.format)
                        }.getOrNull()
                    } else {
                        null
                    }
                    val ci = if (unit.format == LocalEntryFormat.RAW_DIR) {
                        readRawDirComicInfo(unit.rawComicInfoEntry)
                    } else {
                        meta?.comicInfoXml?.let(::parseComicInfoSafely)
                    }
                    val parsed = LocalChapterNameParser.parseChapterMetadata(
                        rawFileName = unit.entry.name,
                        stripHash = stripHash,
                        comicInfo = ci,
                        seriesTitle = null,
                    )
                    ChapterDraft(
                        unit = unit,
                        relativePath = chapterRel,
                        existing = existingC,
                        incrementalHit = false,
                        comicInfo = ci,
                        pageCount = meta?.pageCount?.takeIf { it > 0 }
                            ?: unit.rawPageCount
                            ?: existingC?.pageCount
                            ?: 0,
                        firstPageBytes = meta?.firstPageBytes,
                        volumeNumber = parsed.volumeNumber ?: candidate.folderVolume,
                        chapterNumber = parsed.chapterNumber,
                    )
                }
            }

            val ordered = drafts.sortedWith { a, b ->
                LocalChapterNameParser.compareChapterOrder(
                    a.volumeNumber, a.chapterNumber, a.unit.entry.name,
                    b.volumeNumber, b.chapterNumber, b.unit.entry.name,
                )
            }
            // First chapter ComicInfo that actually carries series metadata. A
            // valid but empty ComicInfo.xml parses to a non-null blank object;
            // stopping there would shadow later chapters' real Series/Title and
            // fall back to the previous series row (or folder hint) instead.
            // Incremental drafts carry no ComicInfo at all, so they are skipped
            // the same way. The Web flag resolves separately (first chapter CI
            // that declares one) so a Web-only chapter 0 is not lost.
            val chapterCis = ordered.mapNotNull { it.comicInfo }
            val chapter0Ci = chapterCis.firstOrNull { ci ->
                !ci.series.isNullOrBlank() || !ci.title.isNullOrBlank()
            }
            val firstWebCi = chapterCis.firstOrNull { it.web != null }
            val seriesTitle = firstNonBlank(
                seriesRootCi?.series,
                seriesRootCi?.title,
                chapter0Ci?.series,
                chapter0Ci?.title,
                existingS?.title,
            ) ?: candidate.titleHint

            val chapterModels = ordered.mapIndexed { index, draft ->
                val displayTitle = if (draft.incrementalHit && draft.existing != null) {
                    draft.existing.displayTitle
                } else {
                    LocalChapterNameParser.parseChapterMetadata(
                        rawFileName = draft.unit.entry.name,
                        stripHash = stripHash,
                        comicInfo = draft.comicInfo,
                        seriesTitle = seriesTitle,
                    ).displayTitle
                }
                LocalChapter(
                    id = draft.existing?.id ?: stableLocalId(seriesId, draft.relativePath),
                    seriesId = seriesId,
                    relativePath = draft.relativePath,
                    documentUri = draft.unit.entry.documentUri,
                    format = draft.unit.format,
                    rawFileName = draft.unit.entry.name,
                    displayTitle = displayTitle,
                    volumeNumber = draft.volumeNumber,
                    chapterNumber = draft.chapterNumber,
                    sortOrder = index,
                    sizeBytes = draft.unit.sizeBytes,
                    lastModifiedMs = draft.unit.lastModifiedMs,
                    pageCount = draft.pageCount,
                    positionTicks = draft.existing?.positionTicks ?: 0L,
                    isRead = draft.existing?.isRead ?: false,
                    lastReadAtMs = draft.existing?.lastReadAtMs,
                    readAtMs = draft.existing?.readAtMs,
                    missing = false,
                )
            }

            val seriesModel = LocalSeries(
                id = seriesId,
                rootId = root.id,
                relativePath = candidate.relativePath,
                sourceName = candidate.sourceName,
                title = seriesTitle,
                summary = firstNonBlank(seriesRootCi?.summary, chapter0Ci?.summary, existingS?.summary),
                authors = seriesRootCi?.authorsText() ?: chapter0Ci?.authorsText() ?: existingS?.authors,
                genres = firstNonBlank(seriesRootCi?.genre, chapter0Ci?.genre, existingS?.genres),
                tags = firstNonBlank(seriesRootCi?.tags, chapter0Ci?.tags, existingS?.tags),
                statusText = existingS?.statusText,
                languageIso = firstNonBlank(seriesRootCi?.languageIso, chapter0Ci?.languageIso, existingS?.languageIso),
                comicInfoManga = firstNonBlank(seriesRootCi?.manga, chapter0Ci?.manga, existingS?.comicInfoManga),
                comicInfoWeb = when {
                    seriesRootCi?.web != null -> seriesRootCi.isWebYes
                    firstWebCi != null -> firstWebCi.isWebYes
                    else -> existingS?.comicInfoWeb ?: false
                },
                coverCacheKey = existingS?.coverCacheKey,
                coverFingerprint = existingS?.coverFingerprint,
                sortDescending = existingS?.sortDescending ?: false,
                lastReadAtMs = existingS?.lastReadAtMs,
                lastReadChapterId = existingS?.lastReadChapterId,
                missing = false,
            )

            pendingSeriesBatch += seriesModel
            pendingChaptersBatch += chapterModels
            allPresentSeriesIds += seriesId
            allSeenChapterIdsBySeries[seriesId] = chapterModels.map { it.id }

            if (coverCache != null && (candidate.coverEntry != null || ordered.firstOrNull() != null)) {
                buildCoverTask(candidate, existingS, seriesId, ordered.firstOrNull())?.let {
                    coverTasks += it
                }
            }

            processedSeries++
            _scanState.value = LocalScanState.Scanning(root.id, root.displayName, processedSeries, totalSeries)

            if (pendingSeriesBatch.size >= DB_FLUSH_SERIES_BATCH) {
                repository.upsertScannedRows(root.id, pendingSeriesBatch.toList(), pendingChaptersBatch.toList())
                pendingSeriesBatch.clear()
                pendingChaptersBatch.clear()
            }
        }

        if (pendingSeriesBatch.isNotEmpty() || pendingChaptersBatch.isNotEmpty()) {
            repository.upsertScannedRows(root.id, pendingSeriesBatch, pendingChaptersBatch)
            pendingSeriesBatch.clear()
            pendingChaptersBatch.clear()
        }

        repository.finishRootScan(
            rootId = root.id,
            presentSeriesIds = allPresentSeriesIds,
            seenChapterIdsBySeries = allSeenChapterIdsBySeries,
            status = LocalRootStatus.AVAILABLE,
            indexedAtMs = timeSource.nowEpochMillis(),
            detectedLayout = detectedLayout,
        )

        if (coverTasks.isNotEmpty()) {
            val coverCacheRef = coverCache!!
            if (coverScope != null) {
                coverScope.launch {
                    runCatchingRethrowingCancellation { runCoverQueue(coverCacheRef, coverTasks) }
                }
            } else {
                runCoverQueue(coverCacheRef, coverTasks)
            }
        }
        return null
    }

    private suspend fun buildCoverTask(
        candidate: SeriesCandidate,
        existingS: LocalSeries?,
        seriesId: String,
        firstDraft: ChapterDraft?,
    ): CoverTask? {
        val coverEntry = candidate.coverEntry
        val sourceFp = when {
            coverEntry != null -> "cover:${coverEntry.sizeBytes}:${coverEntry.lastModifiedMs}"
            firstDraft != null -> "ch0:${firstDraft.unit.sizeBytes}:${firstDraft.unit.lastModifiedMs}"
            else -> return null
        }
        // Reuse page-0 bytes already read during this scan's `inspect` call so
        // fresh chapters never pay a second archive open for their cover.
        val prefetchedBytes = firstDraft?.firstPageBytes
        if (existingS != null) {
            val existingKey = existingS.coverCacheKey
            if (existingKey != null && (existingS.coverFingerprint == sourceFp || SelectedCoverFingerprint.matches(existingS.coverFingerprint))) {
                val cache = coverCache
                if (cache == null || cache.coverExists(existingKey)) return null
            }
        }
        return CoverTask(
            seriesId = seriesId,
            sourceFingerprint = sourceFp,
            coverEntry = coverEntry,
            rawFirstImage = firstDraft?.unit?.rawFirstImage,
            chapter0DocumentUri = firstDraft?.unit?.entry?.documentUri,
            chapter0Format = firstDraft?.unit?.format,
            prefetchedFirstPageBytes = prefetchedBytes,
        )
    }

    private suspend fun runCoverQueue(cache: LocalCoverCache, tasks: List<CoverTask>) {
        Semaphore(COVER_CONCURRENCY).mapConcurrentCatching(tasks) { task ->
            val rawBytes: ByteArray? = when {
                task.coverEntry != null && fileOpener != null ->
                    runCatchingRethrowingCancellation {
                        fileOpener.readBytes(task.coverEntry.documentUri, MAX_COVER_SOURCE_BYTES)
                    }.getOrNull()

                task.rawFirstImage != null && fileOpener != null ->
                    runCatchingRethrowingCancellation {
                        fileOpener.readBytes(task.rawFirstImage.documentUri, MAX_COVER_SOURCE_BYTES)
                    }.getOrNull()

                task.prefetchedFirstPageBytes != null -> task.prefetchedFirstPageBytes

                task.chapter0DocumentUri != null && task.chapter0Format != null &&
                    task.chapter0Format != LocalEntryFormat.RAW_DIR &&
                    archiveMetadataReader != null ->
                    runCatchingRethrowingCancellation {
                        archiveMetadataReader.inspect(task.chapter0DocumentUri, task.chapter0Format)?.firstPageBytes
                    }.getOrNull()

                else -> null
            }
            if (rawBytes != null && rawBytes.isNotEmpty()) {
                val key = runCatchingRethrowingCancellation {
                    cache.storeCover(task.seriesId, task.sourceFingerprint, rawBytes)
                }.getOrNull()
                if (key != null) {
                    repository.updateSeriesCover(task.seriesId, key, task.sourceFingerprint)
                }
            }
        }
    }

    private suspend fun readSeriesRootComicInfo(seriesId: String, entry: LocalTreeEntry): ComicInfo? {
        val opener = fileOpener ?: return null
        val fp = "${entry.sizeBytes}:${entry.lastModifiedMs}"
        seriesXmlCache[seriesId]?.let { (cachedFp, cachedCi) ->
            if (cachedFp == fp) return cachedCi
        }
        val bytes = runCatchingRethrowingCancellation {
            opener.readBytes(entry.documentUri, MAX_XML_BYTES)
        }.getOrNull()
        val parsed = bytes?.let(::parseComicInfoSafely)
        seriesXmlCache[seriesId] = fp to parsed
        return parsed
    }

    private suspend fun readRawDirComicInfo(entry: LocalTreeEntry?): ComicInfo? {
        val opener = fileOpener ?: return null
        if (entry == null) return null
        val bytes = runCatchingRethrowingCancellation {
            opener.readBytes(entry.documentUri, MAX_XML_BYTES)
        }.getOrNull() ?: return null
        return parseComicInfoSafely(bytes)
    }

    private fun parseComicInfoSafely(bytes: ByteArray): ComicInfo? = runCatching { comicInfoParser(bytes) }.getOrNull()

    private suspend fun detectLayout(
        root: LocalLibraryRoot,
        rootChildren: List<LocalTreeEntry>,
        listDir: suspend (String) -> List<LocalTreeEntry>,
    ): RootLayoutMode {
        when {
            root.displayName.equals("downloads", ignoreCase = true) -> return RootLayoutMode.DOWNLOADS_BY_SOURCE
            root.displayName.equals("local", ignoreCase = true) -> return RootLayoutMode.LOCAL_BY_SERIES
        }
        val topDirs = rootChildren.filter { it.isDirectory }

        // DOWNLOADS_BY_SOURCE content signal: `<Source>/<Series>/<Chapter_hash>` (or hash at depth 2).
        for (d1 in topDirs.take(LAYOUT_PROBE_DIRS)) {
            val lvl2 = listDir(d1.documentUri)
            if (lvl2.any { !it.isDirectory && hasSourceHashName(it.name) }) return RootLayoutMode.DOWNLOADS_BY_SOURCE
            for (d2 in lvl2.filter { it.isDirectory }.take(LAYOUT_PROBE_SERIES)) {
                val lvl3 = listDir(d2.documentUri)
                if (lvl3.any { !it.isDirectory && hasSourceHashName(it.name) }) {
                    return RootLayoutMode.DOWNLOADS_BY_SOURCE
                }
            }
        }

        // LOCAL_BY_SERIES content signal: `<Series>/cover.*` or `<Series>/ComicInfo.xml`.
        for (d1 in topDirs.take(LAYOUT_PROBE_DIRS)) {
            val lvl2 = listDir(d1.documentUri)
            if (lvl2.any { isCoverFile(it) } ||
                lvl2.any { !it.isDirectory && it.name.equals("ComicInfo.xml", ignoreCase = true) }
            ) {
                return RootLayoutMode.LOCAL_BY_SERIES
            }
        }
        return RootLayoutMode.GENERIC
    }

    private suspend fun collectCandidates(
        root: LocalLibraryRoot,
        layout: RootLayoutMode,
        rootChildren: List<LocalTreeEntry>,
        listDir: suspend (String) -> List<LocalTreeEntry>?,
    ): List<SeriesCandidate> {
        val out = mutableListOf<SeriesCandidate>()
        val topDirs = rootChildren.filter { it.isDirectory }
        val topChapterFiles = rootChildren.filter {
            !it.isDirectory && LocalEntryFormat.fromFileName(it.name) != null
        }

        when (layout) {
            RootLayoutMode.DOWNLOADS_BY_SOURCE -> {
                for (sourceDir in topDirs) {
                    val lvl2 = listDir(sourceDir.documentUri) ?: continue
                    for (seriesDir in lvl2.filter { it.isDirectory }) {
                        val children = listDir(seriesDir.documentUri) ?: continue
                        val units = buildUnits(children, listDir)
                        if (units.isEmpty()) continue
                        out += SeriesCandidate(
                            relativePath = joinRelative(sourceDir.name, seriesDir.name),
                            titleHint = seriesDir.name,
                            sourceName = sourceDir.name,
                            coverEntry = children.firstOrNull { isCoverFile(it) },
                            comicInfoEntry = children.firstOrNull { isComicInfoFile(it) },
                            folderVolume = folderVolumeOf(seriesDir.name),
                            units = units,
                        )
                    }
                }
            }

            RootLayoutMode.LOCAL_BY_SERIES -> {
                for (seriesDir in topDirs) {
                    val children = listDir(seriesDir.documentUri) ?: continue
                    val units = buildUnits(children, listDir)
                    if (units.isEmpty()) continue
                    out += SeriesCandidate(
                        relativePath = seriesDir.name,
                        titleHint = seriesDir.name,
                        sourceName = null,
                        coverEntry = children.firstOrNull { isCoverFile(it) },
                        comicInfoEntry = children.firstOrNull { isComicInfoFile(it) },
                        folderVolume = folderVolumeOf(seriesDir.name),
                        units = units,
                    )
                }
                for (file in topChapterFiles) {
                    val unit = buildUnit(file, listDir) ?: continue
                    out += SeriesCandidate(
                        relativePath = file.name,
                        titleHint = stripExtension(file.name),
                        sourceName = null,
                        coverEntry = null,
                        comicInfoEntry = null,
                        folderVolume = null,
                        units = listOf(unit),
                    )
                }
            }

            RootLayoutMode.GENERIC -> {
                suspend fun walk(relDir: String, titleHint: String, children: List<LocalTreeEntry>) {
                    val units = buildUnits(children, listDir)
                    if (units.isNotEmpty()) {
                        out += SeriesCandidate(
                            relativePath = relDir,
                            titleHint = titleHint,
                            sourceName = null,
                            coverEntry = children.firstOrNull { isCoverFile(it) },
                            comicInfoEntry = children.firstOrNull { isComicInfoFile(it) },
                            folderVolume = if (relDir.isEmpty()) null else folderVolumeOf(titleHint),
                            units = units,
                        )
                    }
                    val rawDirUris = units
                        .filter { it.format == LocalEntryFormat.RAW_DIR }
                        .mapTo(mutableSetOf()) { it.entry.documentUri }
                    for (child in children) {
                        if (!child.isDirectory || child.documentUri in rawDirUris) continue
                        val childRel = joinRelative(relDir, child.name)
                        val grandChildren = listDir(child.documentUri) ?: continue
                        walk(childRel, child.name, grandChildren)
                    }
                }
                walk("", root.displayName, rootChildren)
            }

            RootLayoutMode.AUTO -> Unit // AUTO is always resolved to a concrete layout before this call.
        }
        return out
    }

    private suspend fun containsReadableChapterContent(
        entry: LocalTreeEntry,
        listDir: suspend (String) -> List<LocalTreeEntry>?,
    ): Boolean {
        val kids = listDir(entry.documentUri) ?: return false
        if (kids.any { child ->
                !child.isDirectory &&
                    (isImageFile(child.name) || LocalEntryFormat.fromFileName(child.name) != null)
            }
        ) {
            return true
        }
        return kids.any { child ->
            child.isDirectory && containsReadableChapterContent(child, listDir)
        }
    }

    private suspend fun buildUnits(
        children: List<LocalTreeEntry>,
        listDir: suspend (String) -> List<LocalTreeEntry>?,
    ): List<ChapterUnit> {
        val units = mutableListOf<ChapterUnit>()
        for (child in children) {
            buildUnit(child, listDir)?.let { units += it }
        }
        return units.sortedWith { a, b ->
            LocalChapterNameParser.naturalCompare(a.entry.name, b.entry.name)
        }
    }

    private suspend fun buildUnit(
        entry: LocalTreeEntry,
        listDir: suspend (String) -> List<LocalTreeEntry>?,
    ): ChapterUnit? {
        if (!entry.isDirectory) {
            val format = LocalEntryFormat.fromFileName(entry.name) ?: return null
            return ChapterUnit(
                entry = entry,
                format = format,
                sizeBytes = entry.sizeBytes,
                lastModifiedMs = entry.lastModifiedMs,
                rawPageCount = null,
                rawFirstImage = null,
                rawComicInfoEntry = null,
            )
        }
        val kids = listDir(entry.documentUri) ?: return null
        val images = kids.filter { !it.isDirectory && isImageFile(it.name) }
        val archives = kids.filter { !it.isDirectory && LocalEntryFormat.fromFileName(it.name) != null }
        // A folder with direct images is a series container only when a
        // subfolder actually holds readable chapter content (e.g. `cover.jpg`
        // beside nested chapter folders). Empty or metadata-only side folders
        // must not turn a raw chapter into a series container.
        val hasNestedChapters = kids.any { child ->
            child.isDirectory && containsReadableChapterContent(child, listDir)
        }
        if (images.isEmpty() || archives.isNotEmpty() || hasNestedChapters) return null
        val sortedImages = images.sortedWith { a, b -> LocalChapterNameParser.naturalCompare(a.name, b.name) }
        return ChapterUnit(
            entry = entry,
            format = LocalEntryFormat.RAW_DIR,
            sizeBytes = images.sumOf { it.sizeBytes },
            lastModifiedMs = maxOf(entry.lastModifiedMs, images.maxOf { it.lastModifiedMs }),
            rawPageCount = images.size,
            rawFirstImage = sortedImages.firstOrNull(),
            rawComicInfoEntry = kids.firstOrNull { isComicInfoFile(it) },
        )
    }

    private fun isGloballySkipped(entry: LocalTreeEntry): Boolean {
        if (entry.name.startsWith(".")) return true
        if (entry.name.endsWith("_tmp", ignoreCase = true)) return true
        return false
    }

    private fun isCoverFile(entry: LocalTreeEntry): Boolean =
        !entry.isDirectory && COVER_NAME_REGEX.matches(entry.name)

    private fun isComicInfoFile(entry: LocalTreeEntry): Boolean =
        !entry.isDirectory && entry.name.equals("ComicInfo.xml", ignoreCase = true)

    private fun isImageFile(name: String): Boolean {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot == name.length - 1) return false
        return name.substring(dot + 1).lowercase() in IMAGE_EXTENSIONS
    }

    private fun hasSourceHashName(name: String): Boolean {
        val base = stripExtension(name)
        return LocalChapterNameParser.stripSourceHash(base) != base
    }

    private fun stripExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }

    private fun folderVolumeOf(folderName: String): Double? =
        LocalChapterNameParser.parseChapterMetadata(folderName, stripHash = false, comicInfo = null).volumeNumber

    private fun joinRelative(parent: String, child: String): String =
        if (parent.isEmpty()) child else "$parent/$child"

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }

    private class ChapterUnit(
        val entry: LocalTreeEntry,
        val format: LocalEntryFormat,
        val sizeBytes: Long,
        val lastModifiedMs: Long,
        val rawPageCount: Int?,
        val rawFirstImage: LocalTreeEntry?,
        val rawComicInfoEntry: LocalTreeEntry?,
    )

    private class SeriesCandidate(
        val relativePath: String,
        val titleHint: String,
        val sourceName: String?,
        val coverEntry: LocalTreeEntry?,
        val comicInfoEntry: LocalTreeEntry?,
        val folderVolume: Double?,
        val units: List<ChapterUnit>,
    )

    private class ChapterDraft(
        val unit: ChapterUnit,
        val relativePath: String,
        val existing: LocalChapter?,
        val incrementalHit: Boolean,
        val comicInfo: ComicInfo?,
        val pageCount: Int,
        val firstPageBytes: ByteArray?,
        val volumeNumber: Double?,
        val chapterNumber: Double?,
    )

    private class CoverTask(
        val seriesId: String,
        val sourceFingerprint: String,
        val coverEntry: LocalTreeEntry?,
        val rawFirstImage: LocalTreeEntry?,
        val chapter0DocumentUri: String?,
        val chapter0Format: LocalEntryFormat?,
        val prefetchedFirstPageBytes: ByteArray?,
    )

    private companion object {
        const val MAX_XML_BYTES = 4 * 1024 * 1024
        const val MAX_COVER_SOURCE_BYTES = 64 * 1024 * 1024
        const val COVER_CONCURRENCY = 2
        const val DB_FLUSH_SERIES_BATCH = 25
        const val LAYOUT_PROBE_DIRS = 8
        const val LAYOUT_PROBE_SERIES = 3
        val COVER_NAME_REGEX = Regex("""^cover\.(jpg|jpeg|png|webp)$""", RegexOption.IGNORE_CASE)
        val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp")
    }
}
