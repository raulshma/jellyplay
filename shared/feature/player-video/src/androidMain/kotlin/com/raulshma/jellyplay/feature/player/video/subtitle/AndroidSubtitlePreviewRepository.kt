package com.raulshma.jellyplay.feature.player.video.subtitle

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import com.raulshma.jellyplay.core.model.lruMapOf
import com.raulshma.jellyplay.feature.player.video.engine.SubtitleSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import com.raulshma.jellyplay.core.network.api.useResponse

/**
 * Resolves and parses the active external subtitle track into a [TimedCue] list
 * for the subtitle-sync preview.
 *
 * (renamed from `SubtitlePreviewRepository` — the commonMain
 * [SubtitlePreviewRepository] seam interface took the old name; this class is
 * its Android actual.) Covers side-loaded text subs (user pick,
 * provider download, Jellyfin/OpenSubtitles/Wyzie delivery) and the text subs
 * the app side-loads alongside transcoded playback.
 *
 * NOT covered (returns null, surfaced by the UI as "preview unavailable"):
 *  - Embedded text subs during DIRECT_PLAY (demuxed by the engine; no bytes).
 *  - Image subs (PGS/VOBSUB/DVB) — not text-parseable.
 *
 * Results are memoized per [SubtitleSource.url] for the process lifetime; the
 * caller clears the cache when the active track changes via [clearCache]. The
 * memo is bounded to [MAX_CACHED_SUBTITLE_TRACKS] entries (access-order LRU) so
 * previewing many tracks over a long session can't grow it unbounded — an
 * evicted entry is simply re-parsed on next access (it's network/file-backed).
 */
@UnstableApi
class AndroidSubtitlePreviewRepository(
    private val context: Context,
    private val okHttpClient: OkHttpClient,
) : SubtitlePreviewRepository {
    private val delegate = JellyfinSubtitleCueRepository(
        fetchHttp = { url, headers ->
            val builder = Request.Builder().url(url)
            headers.forEach { (k, v) -> builder.header(k, v) }
            okHttpClient.newCall(builder.build()).execute().useResponse { resp ->
                if (!resp.isSuccessful) null else resp.body?.bytes()
            }
        },
        readContentUri = { uriStr ->
            context.contentResolver.openInputStream(Uri.parse(uriStr))?.use { it.readBytes() }
        },
        fallbackParse = { bytes, source ->
            val mime = mimeFor(source) ?: return@JellyfinSubtitleCueRepository null
            SubtitleParserHelper.parseSubtitles(bytes, mime).takeIf { it.isNotEmpty() }
        },
    )

    override suspend fun loadCues(source: SubtitleSource, headers: Map<String, String>): List<TimedCue>? =
        delegate.loadCues(source, headers)

    override fun clearCache(url: String?) = delegate.clearCache(url)

    private fun mimeFor(source: SubtitleSource): String? {
        source.mimeType?.let { return it }
        val codec = source.codec?.lowercase()
        parseableTextMime(codec)?.let { return it }
        val extension = source.url.substringAfterLast('.', "").lowercase()
        return parseableTextMime(SubtitleFormatCatalog.codecForExtension(extension))
    }

    private fun parseableTextMime(codecOrExtension: String?): String? {
        return when (codecOrExtension) {
            "ttml", "dfxp", "srt", "subrip", "vtt", "webvtt" ->
                SubtitleFormatCatalog.mapCodecToMime(codecOrExtension)
            else -> null
        }
    }
}
