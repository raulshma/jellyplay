package com.raulshma.jellyplay.feature.player.video.subtitle

import com.raulshma.jellyplay.feature.player.video.engine.TimedCue
import java.text.Normalizer
import kotlin.math.abs

/**
 * Pure search & sync-math helpers for the "Sync to Heard Line" subtitle cue
 * sheet. Accent/case/punctuation-insensitive multi-word AND matching, with
 * computed offsets clamped to JellyPlay's supported ±30 s range.
 */
internal object SubtitleCueSearch {

    const val MIN_DELAY_MS: Long = -30_000L
    const val MAX_DELAY_MS: Long = 30_000L

    private val COMBINING_MARKS_REGEX = Regex("\\p{M}+")
    private val NON_ALNUM_REGEX = Regex("[^\\p{L}\\p{Nd}]+")

    /** One cue together with its original index in the full subtitle track. */
    data class IndexedCue(
        val index: Int,
        val cue: TimedCue,
    ) {
        val startMs: Long get() = cue.startTimeUs / 1_000L
        val endMs: Long get() = cue.endTimeUs / 1_000L
    }

    /** Result of computing the subtitle delay needed to align a cue with [heardAtMs]. */
    data class ComputedSyncDelay(
        val rawDelayMs: Long,
        val clampedDelayMs: Long,
        val wasClamped: Boolean,
    )

    /**
     * Strips accents (NFKD + combining marks), lowercases, replaces
     * punctuation/whitespace runs with single spaces, and trims.
     */
    fun normalize(text: String): String {
        if (text.isBlank()) return ""
        if (isAscii(text)) return normalizeAscii(text)
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFKD)
        val noMarks = COMBINING_MARKS_REGEX.replace(decomposed, "")
        return NON_ALNUM_REGEX.replace(noMarks.lowercase(), " ").trim()
    }

    private fun isAscii(text: String): Boolean {
        for (c in text) {
            if (c.code > 0x7F) return false
        }
        return true
    }

    private fun normalizeAscii(text: String): String = buildString(text.length) {
        var pendingSpace = false
        for (c in text) {
            val alnum = when {
                c in 'A'..'Z' -> (c.code + 32).toChar()
                c in 'a'..'z' || c in '0'..'9' -> c
                else -> null
            }
            if (alnum != null) {
                if (pendingSpace && isNotEmpty()) append(' ')
                pendingSpace = false
                append(alnum)
            } else {
                pendingSpace = true
            }
        }
    }

    /**
     * Reusable normalized cue-text index. Normalized strings are materialized
     * lazily on the first query with at least one normalized token, so blank
     * sheet opens do not normalize the whole track.
     */
    class Index(private val cues: List<TimedCue>) {
        private var normalizedTexts: Array<String>? = null

        /**
         * Multi-word AND search with the same normalization, original cue
         * offsets, duplicate preservation and blank-query behavior as
         * [SubtitleCueSearch.search].
         */
        fun search(query: String): List<IndexedCue> {
            if (cues.isEmpty()) return emptyList()
            val tokens = SubtitleCueSearch.normalize(query).split(' ').filter { it.isNotEmpty() }
            if (tokens.isEmpty()) {
                return cues.mapIndexed { idx, cue -> IndexedCue(idx, cue) }
            }
            val texts: Array<String> = normalizedTexts ?: Array<String>(cues.size) { idx ->
                SubtitleCueSearch.normalize(cues[idx].text.toString())
            }.also { normalizedTexts = it }
            return buildList(cues.size.coerceAtMost(64)) {
                cues.forEachIndexed { idx, cue ->
                    if (tokens.all { token -> texts[idx].contains(token) }) {
                        add(IndexedCue(idx, cue))
                    }
                }
            }
        }
    }

    /**
     * Multi-word AND search: every normalized whitespace-separated token in
     * [query] must occur in the cue's normalized text. A blank query returns
     * all cues in chronological order.
     */
    fun search(cues: List<TimedCue>, query: String): List<IndexedCue> =
        Index(cues).search(query)

    /**
     * Returns the index of the cue closest to the currently heard position
     * (accounting for any already-applied [currentDelayMs]: when delay `d` is
     * active, a cue with raw start `t` renders at playback time `t + d`, so the
     * target raw timestamp is `positionMs - currentDelayMs`).
     *
     * Returns `-1` when [cues] is empty.
     */
    fun findNearestCueIndex(
        cues: List<TimedCue>,
        positionMs: Long,
        currentDelayMs: Long = 0L,
    ): Int {
        if (cues.isEmpty()) return -1
        val targetUs = (positionMs - currentDelayMs) * 1_000L

        // Prefer a cue actively covering targetUs.
        val activeIdx = cues.indexOfFirst { targetUs in it.startTimeUs..it.endTimeUs }
        if (activeIdx >= 0) return activeIdx

        // Otherwise choose the cue whose start timestamp is closest to targetUs.
        var bestIdx = 0
        var bestDist = abs(cues[0].startTimeUs - targetUs)
        for (i in 1 until cues.size) {
            val dist = abs(cues[i].startTimeUs - targetUs)
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        return bestIdx
    }

    /**
     * Computes the absolute subtitle delay that moves a cue starting at
     * [cueStartMs] to appear at [heardAtMs]:
     *   `delay = (heardAtMs - cueStartMs).coerceIn(-30_000L, 30_000L)`.
     *
     * Example: dialogue heard at 10 000 ms, subtitle cue starts at 12 000 ms
     * (subtitle appeared 2 s late) → `-2 000 ms` shifts the subtitle 2 s
     * earlier so it aligns with 10 000 ms.
     */
    fun computeSyncDelay(heardAtMs: Long, cueStartMs: Long): ComputedSyncDelay {
        val raw = heardAtMs - cueStartMs
        val clamped = raw.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)
        return ComputedSyncDelay(
            rawDelayMs = raw,
            clampedDelayMs = clamped,
            wasClamped = raw != clamped,
        )
    }

    /** Formats milliseconds as `MM:SS` or `H:MM:SS` for cue timestamps. */
    fun formatCueTimestampMs(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L)) / 1_000L
        val hours = totalSeconds / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            "%d:%02d:%02d".format(hours, minutes, seconds)
        } else {
            "%02d:%02d".format(minutes, seconds)
        }
    }
}
