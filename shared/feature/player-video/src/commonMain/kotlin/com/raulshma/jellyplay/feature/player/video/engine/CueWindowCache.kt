package com.raulshma.jellyplay.feature.player.video.engine

/**
 * Identity descriptor for a subtitle track whose parsed cue windows are
 * retained for seek-time restoration.
 */
internal data class CueTrackKey(
    val id: String?,
    val mimeType: String?,
    val language: String?,
    val label: String?,
)

/**
 * Active cue payloads at a playback timestamp together with the earliest
 * window boundary at which those restored cues must be re-evaluated.
 */
internal data class ActiveCueWindowMatch<T>(
    val payloads: List<T>,
    val earliestEndTimeUs: Long,
    val nextStartTimeUs: Long? = null,
) {
    /** Earliest upcoming boundary (either an active cue ending or a future cue starting). */
    val nextReevaluationTimeUs: Long
        get() = if (nextStartTimeUs != null && nextStartTimeUs < earliestEndTimeUs) {
            nextStartTimeUs
        } else {
            earliestEndTimeUs
        }
}

/**
 * Pure per-track time-window cache of parsed subtitle cue batches.
 *
 * Media3's `TextRenderer.onPositionReset` clears rendered cues on every seek
 * and does not re-emit cues whose start time precedes the seek target, leaving
 * `SubtitleView` blank until playback reaches the next cue boundary. Caching
 * `(startTimeUs, endTimeUs, payload)` windows per track as `SubtitleParser`
 * decodes them allows the engine to restore active cues immediately after a
 * seek discontinuity and expire them when playback crosses `earliestEndTimeUs`.
 *
 * Threading: not internally synchronized; callers that parse on a background
 * loader thread and query on the player thread synchronize externally.
 */
internal class CueWindowCache<T>(
    private val maxWindowsPerTrack: Int = DEFAULT_MAX_WINDOWS_PER_TRACK,
) {
    private data class CueWindow<T>(
        val startTimeUs: Long,
        val endTimeUs: Long,
        val payload: T,
    )

    private class TrackBucket<T> {
        val windows = mutableListOf<CueWindow<T>>()
        var maxDurationUs: Long = 0L
    }

    private val buckets = LinkedHashMap<CueTrackKey, TrackBucket<T>>()
    private val trackMatchCache = HashMap<CueTrackKey, CueTrackKey?>()

    fun record(
        track: CueTrackKey,
        startTimeUs: Long,
        durationUs: Long,
        payload: T,
    ) {
        if (startTimeUs == CUE_TIME_UNSET || durationUs == CUE_TIME_UNSET || durationUs <= 0L) {
            return
        }
        val endTimeUs = safeAddEndTimeUs(startTimeUs, durationUs) ?: return
        if (endTimeUs <= startTimeUs) return

        var bucket = buckets[track]
        if (bucket == null) {
            bucket = TrackBucket()
            buckets[track] = bucket
            trackMatchCache.clear()
        }
        val windows = bucket.windows
        val entry = CueWindow(startTimeUs, endTimeUs, payload)

        // Windows are kept sorted by startTimeUs. Check duplicates only within
        // the contiguous run sharing startTimeUs — O(1) on monotonic appends,
        // O(log N) on out-of-order inserts instead of O(N) per cue.
        if (windows.isEmpty() || windows.last().startTimeUs <= startTimeUs) {
            var i = windows.lastIndex
            while (i >= 0 && windows[i].startTimeUs == startTimeUs) {
                val existing = windows[i]
                if (existing.endTimeUs == endTimeUs && existing.payload == payload) {
                    return
                }
                i--
            }
            windows += entry
        } else {
            val insertAt = findInsertionIndex(windows, startTimeUs)
            var i = insertAt - 1
            while (i >= 0 && windows[i].startTimeUs == startTimeUs) {
                val existing = windows[i]
                if (existing.endTimeUs == endTimeUs && existing.payload == payload) {
                    return
                }
                i--
            }
            windows.add(insertAt, entry)
        }
        if (durationUs > bucket.maxDurationUs) {
            bucket.maxDurationUs = durationUs
        }
        if (windows.size > maxWindowsPerTrack) {
            windows.removeAt(0)
        }
    }

    fun activeAt(query: CueTrackKey, positionUs: Long): ActiveCueWindowMatch<T>? {
        val matchedTrack = findMatchingTrack(query) ?: return null
        val bucket = buckets[matchedTrack] ?: return null
        val windows = bucket.windows
        if (windows.isEmpty()) return null
        // Any window with startTimeUs <= positionUs - maxDurationUs is
        // guaranteed to have endTimeUs <= positionUs and cannot be active.
        val startIndex = if (bucket.maxDurationUs > 0L && positionUs > Long.MIN_VALUE + bucket.maxDurationUs) {
            findInsertionIndex(windows, positionUs - bucket.maxDurationUs)
        } else {
            0
        }
        var matchingPayloads: MutableList<T>? = null
        var earliestEnd = Long.MAX_VALUE
        var nextStart: Long? = null
        for (i in startIndex until windows.size) {
            val window = windows[i]
            if (window.startTimeUs > positionUs) {
                nextStart = window.startTimeUs
                break
            }
            if (positionUs < window.endTimeUs) {
                val target = matchingPayloads ?: mutableListOf<T>().also { matchingPayloads = it }
                target += window.payload
                if (window.endTimeUs < earliestEnd) {
                    earliestEnd = window.endTimeUs
                }
            }
        }
        val payloads = matchingPayloads ?: return null
        return ActiveCueWindowMatch(
            payloads = payloads,
            earliestEndTimeUs = earliestEnd,
            nextStartTimeUs = nextStart,
        )
    }

    /** Returns true when at least one cue window has been recorded for [query]. */
    fun hasTrack(query: CueTrackKey): Boolean = findMatchingTrack(query) != null

    internal fun findMatchingTrack(query: CueTrackKey): CueTrackKey? {
        if (buckets.isEmpty()) return null
        if (query in buckets) return query
        if (trackMatchCache.containsKey(query)) return trackMatchCache[query]

        val queryIds = normalizedTrackIdCandidates(query.id)
        val queryMime = query.mimeType?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val queryLang = query.language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val queryLabel = query.label?.trim()?.takeIf { it.isNotEmpty() }

        var bestCandidate: CueTrackKey? = null
        var bestScore = 0
        for (candidate in buckets.keys) {
            val score = scoreTrackMatch(candidate, queryIds, queryMime, queryLang, queryLabel)
            if (score > bestScore) {
                bestScore = score
                bestCandidate = candidate
            }
        }
        val matched = bestCandidate ?: run {
            // Single-track sidecar fallback when Media3 swaps synthetic ids or leaves
            // track metadata partially populated, while never leaking across explicit
            // language or mime mismatches.
            if (buckets.size == 1) {
                val sole = buckets.keys.first()
                val soleLang = sole.language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                val soleMime = sole.mimeType?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
                val langCompatible = queryLang == null || soleLang == null || queryLang == soleLang
                val mimeCompatible = queryMime == null || soleMime == null || queryMime == soleMime
                if (langCompatible && mimeCompatible) sole else null
            } else {
                null
            }
        }
        if (trackMatchCache.size < MAX_TRACK_MATCH_CACHE_ENTRIES) {
            trackMatchCache[query] = matched
        }
        return matched
    }

    fun clear() {
        buckets.clear()
        trackMatchCache.clear()
    }

    private fun scoreTrackMatch(
        candidate: CueTrackKey,
        queryIds: Set<String>,
        queryMime: String?,
        queryLang: String?,
        queryLabel: String?,
    ): Int {
        val candidateIds = normalizedTrackIdCandidates(candidate.id)
        val candidateMime = candidate.mimeType?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val candidateLang = candidate.language?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        val candidateLabel = candidate.label?.trim()?.takeIf { it.isNotEmpty() }

        val langMismatch = queryLang != null && candidateLang != null && queryLang != candidateLang
        if (langMismatch) return 0

        val idMatch = queryIds.isNotEmpty() && candidateIds.any { it in queryIds }
        val mimeMatch = queryMime != null && candidateMime != null && queryMime == candidateMime
        val langMatch = queryLang != null && candidateLang != null && queryLang == candidateLang
        val labelMatch = queryLabel != null && candidateLabel != null && queryLabel == candidateLabel

        if (idMatch && mimeMatch) return 400 + if (langMatch) 20 else 0
        if (idMatch) return 300
        if (mimeMatch && langMatch && labelMatch) return 250
        if (mimeMatch && langMatch) return 200
        if (langMatch && labelMatch) return 150
        return 0
    }

    private fun findInsertionIndex(windows: List<CueWindow<T>>, startTimeUs: Long): Int {
        var low = 0
        var high = windows.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (windows[mid].startTimeUs <= startTimeUs) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return low
    }

    private fun safeAddEndTimeUs(startTimeUs: Long, durationUs: Long): Long? {
        if (startTimeUs > Long.MAX_VALUE - durationUs) return null
        return startTimeUs + durationUs
    }

    private fun normalizedTrackIdCandidates(rawId: String?): Set<String> {
        val trimmed = rawId?.trim()?.takeIf { it.isNotEmpty() } ?: return emptySet()
        val suffix = trimmed.substringAfter(':').takeIf { ':' in trimmed && it.isNotEmpty() }
        return if (suffix != null) setOf(trimmed, suffix) else setOf(trimmed)
    }

    internal companion object {
        const val CUE_TIME_UNSET: Long = Long.MIN_VALUE + 1
        const val DEFAULT_MAX_WINDOWS_PER_TRACK: Int = 10_000
        private const val MAX_TRACK_MATCH_CACHE_ENTRIES: Int = 64
    }
}
