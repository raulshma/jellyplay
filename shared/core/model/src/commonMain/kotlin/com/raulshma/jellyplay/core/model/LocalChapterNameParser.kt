package com.raulshma.jellyplay.core.model

/** Pure chapter-name parsing + natural comparison (ADR-0027 D6, §3.3 rule 7). */
object LocalChapterNameParser {
    private val SOURCE_HASH_REGEX = Regex("""_([a-zA-Z0-9]{6,})$""")
    private val EXTENSION_REGEX = Regex("""\.[a-zA-Z]{2,4}$""")
    private val VOLUME_REGEX = Regex("""(?:vol\.?|volume|v)\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val CHAPTER_REGEX = Regex("""(?:ch\.?|chapter|ep\.?|c|#)\s*(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
    private val TRAILING_NUMBER_REGEX = Regex("""(?:^|[\s\-_(\[])(\d+(?:\.\d+)?)\s*$""")

    /**
     * Strips a trailing `_<hash>` suffix (`Vol.02 Ch.0014_a1b2c3` → `Vol.02 Ch.0014`).
     * The suffix must be ≥ 6 alphanumerics and carry at least one letter so
     * ordinary numeric suffixes (`_01`, `_0001`) and pure-digit tails are never
     * mistaken for source-download hashes.
     */
    fun stripSourceHash(baseName: String): String {
        val trimmed = baseName.trimEnd()
        val match = SOURCE_HASH_REGEX.find(trimmed) ?: return trimmed
        val suffix = match.groupValues[1]
        if (!suffix.any { it.isLetter() }) return trimmed
        return trimmed.removeRange(match.range).trimEnd()
    }

    /**
     * Resolves `(displayTitle, volumeNumber, chapterNumber)` with precedence:
     * `ComicInfo.xml` `<Volume>`/`<Number>` → filename regex (decimal-aware,
     * e.g. `12.5`) → trailing standalone number → natural filename sort.
     *
     * `<Title>` is preferred for [ParsedChapterMeta.displayTitle] unless it is
     * simply repeating [seriesTitle] (a common ComicInfo quirk where every
     * chapter carries the series title in `<Title>`) and the cleaned filename
     * says more.
     */
    fun parseChapterMetadata(
        rawFileName: String,
        stripHash: Boolean,
        comicInfo: ComicInfo?,
        seriesTitle: String? = null,
    ): ParsedChapterMeta {
        val withoutExt = rawFileName.replace(EXTENSION_REGEX, "")
        val cleaned = (if (stripHash) stripSourceHash(withoutExt) else withoutExt).ifBlank { rawFileName }

        val volumeNumber = parseDecimal(comicInfo?.volume)
            ?: VOLUME_REGEX.find(cleaned)?.groupValues?.get(1)?.toDoubleOrNull()

        val volumeMatch = VOLUME_REGEX.find(cleaned)
        val chapterMatch = CHAPTER_REGEX.find(cleaned)
        val trailingMatch = TRAILING_NUMBER_REGEX.find(cleaned)
            ?.takeIf { m -> volumeMatch == null || m.range.first > volumeMatch.range.last }

        val chapterNumber = parseDecimal(comicInfo?.number)
            ?: chapterMatch?.groupValues?.get(1)?.toDoubleOrNull()
            ?: trailingMatch?.groupValues?.get(1)?.toDoubleOrNull()

        val ciTitle = comicInfo?.title?.trim()?.takeIf { it.isNotEmpty() }
        val displayTitle = if (
            ciTitle != null &&
            (seriesTitle.isNullOrBlank() || !ciTitle.equals(seriesTitle.trim(), ignoreCase = true))
        ) {
            ciTitle
        } else {
            cleaned
        }
        return ParsedChapterMeta(
            displayTitle = displayTitle,
            volumeNumber = volumeNumber,
            chapterNumber = chapterNumber,
        )
    }

    private fun parseDecimal(raw: String?): Double? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        trimmed.toDoubleOrNull()?.let { if (it.isFinite()) return it }
        val match = Regex("""\d+(?:\.\d+)?""").find(trimmed) ?: return null
        return match.value.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    /** Volume (nulls last) → chapter number (nulls last) → digit-aware natural filename order. */
    fun compareChapterOrder(
        volumeA: Double?,
        chapterA: Double?,
        nameA: String,
        volumeB: Double?,
        chapterB: Double?,
        nameB: String,
    ): Int {
        compareNullableNumbers(volumeA, volumeB).takeIf { it != 0 }?.let { return it }
        compareNullableNumbers(chapterA, chapterB).takeIf { it != 0 }?.let { return it }
        return naturalCompare(nameA, nameB)
    }

    fun compareChapters(a: LocalChapter, b: LocalChapter): Int =
        compareChapterOrder(
            a.volumeNumber, a.chapterNumber, a.rawFileName,
            b.volumeNumber, b.chapterNumber, b.rawFileName,
        )

    private fun compareNullableNumbers(a: Double?, b: Double?): Int = when {
        a == null && b == null -> 0
        a == null -> 1
        b == null -> -1
        else -> a.compareTo(b)
    }

    /** Digit-aware natural order — `"2"` < `"10"`; digit runs compare numerically, the rest char-wise. */
    fun naturalCompare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var ie = i
                while (ie < a.length && a[ie].isDigit()) ie++
                var je = j
                while (je < b.length && b[je].isDigit()) je++
                val na = a.substring(i, ie)
                val nb = b.substring(j, je)
                val cmp = if (na.length <= 18 && nb.length <= 18) {
                    na.toLong().compareTo(nb.toLong())
                } else {
                    na.length.compareTo(nb.length).takeIf { it != 0 } ?: na.compareTo(nb)
                }
                if (cmp != 0) return cmp
                i = ie
                j = je
            } else {
                if (ca != cb) return ca.compareTo(cb)
                i++
                j++
            }
        }
        return (a.length - i).compareTo(b.length - j)
    }
}

data class ParsedChapterMeta(
    val displayTitle: String,
    val volumeNumber: Double?,
    val chapterNumber: Double?,
)
