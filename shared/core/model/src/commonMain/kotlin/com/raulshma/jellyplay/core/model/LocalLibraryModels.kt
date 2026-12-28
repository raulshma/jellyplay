package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Canonical key namespace for local-library books (ADR-0027 D2). Every
 * consumer checks [PREFIX]/[isLocal]/[chapterIdOrNull] — never raw `"local:"`
 * string literals — so local marks, TOC rows and reader prefs can never leak
 * into Jellyfin sync namespaces (D15).
 */
object LocalBookKeys {
    const val PREFIX: String = "local:"

    fun forChapter(chapterId: String): String = "$PREFIX$chapterId"

    fun isLocal(bookKey: String): Boolean = bookKey.startsWith(PREFIX)

    fun chapterIdOrNull(bookKey: String): String? =
        bookKey.takeIf { it.startsWith(PREFIX) }?.removePrefix(PREFIX)?.takeIf { it.isNotEmpty() }
}

/**
 * Sealed reader entry identity: a Jellyfin item or a local chapter row.
 * [bookKey] is the opaque string key shared by marks, TOC cache and reader prefs.
 */
@Immutable
sealed interface BookSource {
    val bookKey: String

    @Immutable
    data class Jellyfin(val itemId: String) : BookSource {
        override val bookKey: String get() = itemId
    }

    @Immutable
    data class LocalChapter(val chapterId: String) : BookSource {
        override val bookKey: String get() = LocalBookKeys.forChapter(chapterId)
    }

    companion object {
        fun fromRoute(itemId: String, localChapterId: String? = null): BookSource = when {
            !localChapterId.isNullOrEmpty() -> LocalChapter(localChapterId)
            LocalBookKeys.isLocal(itemId) -> LocalChapter(itemId.removePrefix(LocalBookKeys.PREFIX))
            else -> Jellyfin(itemId)
        }
    }
}

@Immutable
@Serializable
enum class RootLayoutMode {
    AUTO,
    DOWNLOADS_BY_SOURCE,
    LOCAL_BY_SERIES,
    GENERIC,
}

@Immutable
@Serializable
enum class LocalRootStatus {
    AVAILABLE,
    UNAVAILABLE,
    PERMISSION_REVOKED,
}

/**
 * Local-library container format (ADR-0027 D5). Kept separate from
 * [BookFormat] so raw folders (`extension == null`) and SAF-only formats
 * never resolve from a Jellyfin path or MIME type.
 */
@Immutable
@Serializable
enum class LocalEntryFormat(val extension: String?, val isReadable: Boolean) {
    CBZ("cbz", true),
    CBR("cbr", true),
    CB7("cb7", true),
    CBT("cbt", true),
    RAW_DIR(null, true),
    PDF("pdf", true),
    EPUB("epub", true),
    ;

    /** Maps every local format onto its [BookFormat] reader identity. */
    fun toBookFormatOrNull(): BookFormat? = when (this) {
        CBZ -> BookFormat.CBZ
        CBR -> BookFormat.CBR
        CB7 -> BookFormat.CB7
        CBT -> BookFormat.CBT
        RAW_DIR -> BookFormat.DIRECTORY
        PDF -> BookFormat.PDF
        EPUB -> BookFormat.EPUB
    }

    companion object {
        /** Case-insensitive extension match on a filename (never on a directory name). */
        fun fromFileName(name: String): LocalEntryFormat? {
            val dot = name.lastIndexOf('.')
            if (dot <= 0 || dot == name.lastIndexOf('/') + 1) return null
            val ext = name.substring(dot + 1).lowercase()
            if ('/' in ext || '\\' in ext) return null
            return entries.firstOrNull { it.extension == ext }
        }

        fun fromStoredName(name: String): LocalEntryFormat? =
            entries.firstOrNull { it.name == name }
    }
}

@Immutable
@Serializable
enum class ReadingSourceKind {
    LOCAL,
    JELLYFIN,
}

/**
 * The persisted Local Library browse preferences (sort / status / source
 * filter, view mode, poster density, source grouping). Every field but
 * [groupBySource] is an enum-name token reconciled by the feature module
 * (unknown tokens fall back to the defaults below — the
 * `detail_section_order` precedent), so this install-local view state never
 * needs a schema migration when the feature's enums evolve. Search text is
 * deliberately not persisted (session-only).
 */
@Immutable
@Serializable
data class LocalLibraryViewPrefs(
    val sortToken: String = "TITLE",
    val statusToken: String = "ALL",
    val source: String? = null,
    val viewModeToken: String = "GRID",
    val posterDensityToken: String = "MEDIUM",
    val groupBySource: Boolean = false,
)

@Immutable
data class LocalLibraryRoot(
    val id: String,
    val treeUri: String,
    val displayName: String,
    val layoutMode: RootLayoutMode,
    val detectedLayout: RootLayoutMode? = null,
    val status: LocalRootStatus,
    val detached: Boolean = false,
    val lastIndexedAtMs: Long? = null,
    val addedAtMs: Long,
)

@Immutable
data class LocalSeries(
    val id: String,
    val rootId: String,
    val relativePath: String,
    val sourceName: String? = null,
    val title: String,
    val summary: String? = null,
    val authors: String? = null,
    val genres: String? = null,
    val tags: String? = null,
    val statusText: String? = null,
    val languageIso: String? = null,
    val comicInfoManga: String? = null,
    val comicInfoWeb: Boolean = false,
    val coverCacheKey: String? = null,
    val coverFingerprint: String? = null,
    val sortDescending: Boolean = false,
    val lastReadAtMs: Long? = null,
    val lastReadChapterId: String? = null,
    val missing: Boolean = false,
    val unreadCount: Int = 0,
    val chapterCount: Int = 0,
)

@Immutable
data class LocalChapter(
    val id: String,
    val seriesId: String,
    val relativePath: String,
    val documentUri: String,
    val format: LocalEntryFormat,
    val rawFileName: String,
    val displayTitle: String,
    val volumeNumber: Double? = null,
    val chapterNumber: Double? = null,
    val sortOrder: Int = 0,
    val sizeBytes: Long = 0,
    val lastModifiedMs: Long = 0,
    val pageCount: Int = 0,
    val positionTicks: Long = 0,
    val isRead: Boolean = false,
    val lastReadAtMs: Long? = null,
    val readAtMs: Long? = null,
    val missing: Boolean = false,
)

@Immutable
@Serializable
data class ComicInfo(
    val title: String? = null,
    val series: String? = null,
    val summary: String? = null,
    val writer: String? = null,
    val penciller: String? = null,
    val inker: String? = null,
    val colorist: String? = null,
    val genre: String? = null,
    val tags: String? = null,
    val volume: String? = null,
    val number: String? = null,
    val count: Int? = null,
    val manga: String? = null,
    val web: String? = null,
    val year: Int? = null,
    val month: Int? = null,
    val day: Int? = null,
    val languageIso: String? = null,
    val notes: String? = null,
) {
    val isWebYes: Boolean get() = web.equals("yes", ignoreCase = true)

    /** Comma-joined creator credits from `<Writer>`, `<Penciller>`, `<Inker>`, `<Colorist>`. */
    fun authorsText(): String? =
        listOfNotNull(writer, penciller, inker, colorist)
            .flatMap { it.split(',', ';') }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
            .joinToString(", ")
            .takeIf { it.isNotEmpty() }
}

@Immutable
data class LocalPageMetrics(
    val bookKey: String,
    val fingerprint: String,
    val pageIndex: Int,
    val widthPx: Int,
    val heightPx: Int,
    val cropLeft: Int? = null,
    val cropTop: Int? = null,
    val cropRight: Int? = null,
    val cropBottom: Int? = null,
    val updatedAtMs: Long = 0L,
)

@Immutable
data class ReadingSession(
    val id: String,
    val bookKey: String,
    val sourceKind: ReadingSourceKind,
    val seriesKey: String? = null,
    val titleSnapshot: String,
    val format: String,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val activeDurationMs: Long,
    val localDayKey: Int,
    val pagesTurned: Int = 0,
    val completedChapter: Boolean = false,
)

/**
 * Deterministic 128-bit hex id (two decorrelated 64-bit FNV-1a folds over the
 * NUL-joined [parts]) so `(rootId, relativePath)` and `(seriesId, relativePath)`
 * hash ids are stable across scans, relinks and process restarts without
 * platform UUID APIs.
 */
fun stableLocalId(vararg parts: String): String {
    val hex = "0123456789abcdef"
    val out = CharArray(32)
    for (slot in 0..1) {
        var h = if (slot == 0) -0x340d631b7bdddcdbL else -0x62d04d7a83f6c19bL
        for (partIndex in parts.indices) {
            if (partIndex > 0 || slot == 1) {
                h = (h xor (0x1fL + slot)) * 0x100000001b3L
            }
            val part = parts[partIndex]
            for (i in part.indices) {
                h = (h xor part[i].code.toLong()) * 0x100000001b3L
            }
        }
        for (byteIndex in 0 until 8) {
            val byte = ((h ushr (56 - byteIndex * 8)) and 0xFFL).toInt()
            val base = slot * 16 + byteIndex * 2
            out[base] = hex[byte ushr 4]
            out[base + 1] = hex[byte and 0x0F]
        }
    }
    return out.concatToString()
}

/** Distinguishes a reader-selected page from a scanner-derived cover. */
object SelectedCoverFingerprint {
    private const val PREFIX = "selected:"
    fun forPage(fingerprint: String, index: Int): String = "$PREFIX$fingerprint:$index"
    fun matches(value: String?): Boolean = value?.startsWith(PREFIX) == true
}
