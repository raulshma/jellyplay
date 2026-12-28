package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.book.BookSeriesSiblings
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.LocalChapter
import com.raulshma.jellyplay.core.model.LocalChapterNameParser
import com.raulshma.jellyplay.core.model.MediaItem
import kotlinx.coroutines.flow.first

internal data class ChapterLink(
    val source: BookSource,
    val title: String,
    val chapterLabel: String? = null,
)

internal data class ChapterSequence(
    val current: ChapterLink?,
    val previous: ChapterLink?,
    val next: ChapterLink?,
    val localChapters: List<LocalChapter> = emptyList(),
) {
    fun neighbor(forward: Boolean): ChapterLink? = if (forward) next else previous
}

internal val EMPTY_CHAPTER_SEQUENCE = ChapterSequence(current = null, previous = null, next = null)

internal interface ChapterSequenceProvider {
    suspend fun resolve(source: BookSource): ChapterSequence
}

/**
 * Story-order sibling chain for local chapters from `local_chapters`. Always
 * ascending `sortOrder` (story order) regardless of the series screen's UI
 * `sortDescending` toggle, and never chains into rows currently missing
 * from disk (all 7 local formats are readable since Phase 4).
 */
internal class LocalChapterSequenceProvider(
    private val localLibraryRepository: LocalLibraryRepository,
) : ChapterSequenceProvider {

    override suspend fun resolve(source: BookSource): ChapterSequence {
        val chapterSource = source as? BookSource.LocalChapter ?: return EMPTY_CHAPTER_SEQUENCE
        val chapter = runCatchingRethrowingCancellation {
            localLibraryRepository.getChapter(chapterSource.chapterId)
        }.getOrNull() ?: return EMPTY_CHAPTER_SEQUENCE

        val current = chapter.toChapterLink(sourceOverride = chapterSource)
        if (!chapter.format.isReadable) {
            return ChapterSequence(current = current, previous = null, next = null)
        }

        val chapters = runCatchingRethrowingCancellation {
            localLibraryRepository.observeChapters(chapter.seriesId).first()
        }.getOrNull() ?: return ChapterSequence(current = current, previous = null, next = null)

        val ordered = chapters
            .filter { it.format.isReadable && !it.missing }
            .sortedBy { it.sortOrder }
        val index = ordered.indexOfFirst { it.id == chapter.id }
        if (index < 0) return ChapterSequence(current = current, previous = null, next = null)

        return ChapterSequence(
            current = current,
            localChapters = ordered,
            previous = ordered.getOrNull(index - 1)?.toChapterLink(),
            next = ordered.getOrNull(index + 1)?.toChapterLink(),
        )
    }
}

internal fun ChapterSequence.filtered(skipRead: Boolean, skipDuplicates: Boolean): ChapterSequence {
    if (!skipRead && !skipDuplicates) return this
    val id = (current?.source as? BookSource.LocalChapter)?.chapterId ?: return this
    val index = localChapters.indexOfFirst { it.id == id }
    if (index < 0) return this
    val here = localChapters[index]
    fun neighbor(indices: IntProgression): ChapterLink? {
        for (i in indices) {
            val candidate = localChapters[i]
            if (skipRead && candidate.isRead) continue
            if (skipDuplicates && here.chapterNumber != null &&
                candidate.chapterNumber == here.chapterNumber && here.volumeNumber == candidate.volumeNumber
            ) continue
            return candidate.toChapterLink()
        }
        return null
    }
    return copy(previous = neighbor(index - 1 downTo 0), next = neighbor(index + 1 until localChapters.size))
}

private fun LocalChapter.toChapterLink(sourceOverride: BookSource? = null): ChapterLink = ChapterLink(
    source = sourceOverride ?: BookSource.LocalChapter(id),
    title = displayTitle,
    chapterLabel = localChapterLabel(this),
)

/**
 * Jellyfin 12+ book-series sibling chain via shared `parentId`. Flat or
 * standalone books (`parentId == null`, Jellyfin 10.x) return null prev/next
 * and never guess chapter order from filenames (D13).
 *
 * Within a series, server `SortOption.SORT_NAME` is lexicographic (`Chapter 10`
 * before `Chapter 2`) and filenames can drift from `indexNumber`, so chainable
 * siblings are re-ordered deterministically: ascending non-null `indexNumber`
 * first (null `indexNumber` last), natural title tiebreak, then id tiebreak.
 */
internal class JellyfinChapterSequenceProvider(
    private val detailFeed: DetailFeed,
    private val bookSeriesSiblings: BookSeriesSiblings,
) : ChapterSequenceProvider {

    override suspend fun resolve(source: BookSource): ChapterSequence {
        val jellyfin = source as? BookSource.Jellyfin ?: return EMPTY_CHAPTER_SEQUENCE
        val detail = runCatchingRethrowingCancellation {
            detailFeed.getMediaDetail(jellyfin.itemId, force = false)
        }.getOrNull()?.getOrNull() ?: return EMPTY_CHAPTER_SEQUENCE

        val current = detail.item.toChapterLink(fallbackSource = source)
        val parentId = detail.item.parentId?.takeIf { it.isNotBlank() }
            ?: return ChapterSequence(current = current, previous = null, next = null)

        val siblings = runCatchingRethrowingCancellation {
            bookSeriesSiblings.getSiblingBooks(parentId)
        }.getOrNull()?.getOrNull() ?: return ChapterSequence(current = current, previous = null, next = null)

        val chainable = siblings
            .filter { isChainableBookContainer(it.container) }
            .sortedWith(JELLYFIN_SIBLING_ORDER)
        val index = chainable.indexOfFirst { it.id == jellyfin.itemId }
        if (index < 0) return ChapterSequence(current = current, previous = null, next = null)

        return ChapterSequence(
            current = current,
            previous = chainable.getOrNull(index - 1)?.toChapterLink(fallbackSource = null),
            next = chainable.getOrNull(index + 1)?.toChapterLink(fallbackSource = null),
        )
    }

    private fun MediaItem.toChapterLink(fallbackSource: BookSource?): ChapterLink = ChapterLink(
        source = fallbackSource ?: BookSource.Jellyfin(id),
        title = name,
        chapterLabel = indexNumber?.let { "#$it" },
    )
}

/** Routes a [BookSource] to its matching sequence provider. */
internal class DefaultChapterSequenceProvider(
    private val localProvider: ChapterSequenceProvider?,
    private val jellyfinProvider: ChapterSequenceProvider?,
) : ChapterSequenceProvider {

    override suspend fun resolve(source: BookSource): ChapterSequence = when (source) {
        is BookSource.LocalChapter -> localProvider?.resolve(source) ?: EMPTY_CHAPTER_SEQUENCE
        is BookSource.Jellyfin -> jellyfinProvider?.resolve(source) ?: EMPTY_CHAPTER_SEQUENCE
    }
}

private val JELLYFIN_SIBLING_ORDER: Comparator<MediaItem> = Comparator { a, b ->
    val na = a.indexNumber
    val nb = b.indexNumber
    val indexCmp = when {
        na != null && nb != null -> na.compareTo(nb)
        na != null -> -1
        nb != null -> 1
        else -> 0
    }
    if (indexCmp != 0) {
        indexCmp
    } else {
        val nameCmp = LocalChapterNameParser.naturalCompare(a.name, b.name)
        if (nameCmp != 0) nameCmp else a.id.compareTo(b.id)
    }
}

internal fun localChapterLabel(chapter: LocalChapter): String? =
    chapter.chapterNumber?.let { "#${trimTrailingZero(it)}" }
        ?: chapter.volumeNumber?.let { "V${trimTrailingZero(it)}" }

private fun trimTrailingZero(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()

internal fun jellyfinContainerBookFormat(container: String?): BookFormat? {
    if (container.isNullOrBlank()) return null
    val normalized = container.trim().lowercase().substringAfterLast('/')
    return when (normalized) {
        "cbz", "zip" -> BookFormat.CBZ
        "cbr", "rar" -> BookFormat.CBR
        "cb7", "7z" -> BookFormat.CB7
        "cbt", "tar" -> BookFormat.CBT
        "pdf" -> BookFormat.PDF
        "epub" -> BookFormat.EPUB
        else -> BookFormat.fromPath("book.$normalized")
    }
}

/**
 * Whether a sibling `MediaItem` from `BookSeriesSiblings` can be chained in a
 * comic/book sequence. Jellyfin book listings omit `container` (books have no
 * MediaSources; `container == null` means unprojected metadata on an item the
 * server already typed as `Book`, and the reader probes format on open). Only
 * known EPUB or known non-book containers are excluded.
 */
internal fun isChainableBookContainer(container: String?): Boolean {
    if (container.isNullOrBlank()) return true
    return when (jellyfinContainerBookFormat(container)) {
        BookFormat.CBZ, BookFormat.CBR, BookFormat.CB7, BookFormat.CBT, BookFormat.PDF, BookFormat.DIRECTORY -> true
        BookFormat.EPUB, null -> false
    }
}
