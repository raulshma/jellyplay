package com.raulshma.jellyplay.feature.player.video.subtitle

import com.raulshma.jellyplay.core.model.lruMapOf
import com.raulshma.jellyplay.feature.player.video.engine.SubtitleSource
import com.raulshma.jellyplay.feature.player.video.engine.TimedCue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

/**
 * Cross-platform (Android + Desktop JVM) [SubtitlePreviewRepository] backed by
 * [SubtitleCueParser]. Fetches HTTP(S) tracks (including Jellyfin's
 * `/Videos/{id}/{sourceId}/Subtitles/{index}/Stream.vtt` endpoint for embedded
 * text tracks) and local `file://` sidecars, parses VTT/SRT/ASS cues directly
 * in commonMain, and memoizes the parsed cue lists in a bounded LRU cache.
 *
 * Platform adapters supply optional hooks:
 *  - [fetchHttp]: Android passes its configured `OkHttpClient` (honoring custom
 *    TLS/pinning/timeouts); Desktop uses the built-in `HttpURLConnection`
 *    default.
 *  - [readContentUri]: Android supplies `ContentResolver` reading for SAF
 *    `content://` picks.
 *  - [fallbackParse]: Android may delegate uncommon text formats (e.g. TTML /
 *    DFXP) to Media3's parser when [SubtitleCueParser] returns empty.
 */
class JellyfinSubtitleCueRepository(
    private val fetchHttp: (suspend (url: String, headers: Map<String, String>) -> ByteArray?) = ::defaultFetchHttp,
    private val readContentUri: ((uri: String) -> ByteArray?)? = null,
    private val fallbackParse: ((bytes: ByteArray, source: SubtitleSource) -> List<TimedCue>?)? = null,
) : SubtitlePreviewRepository {

    private val cacheLock = Any()
    private val cache: MutableMap<String, List<TimedCue>> =
        lruMapOf(MAX_CACHED_SUBTITLE_TRACKS)

    override suspend fun loadCues(
        source: SubtitleSource,
        headers: Map<String, String>,
    ): List<TimedCue>? = withContext(Dispatchers.IO) {
        synchronized(cacheLock) { cache[source.url] }?.let { return@withContext it }

        if (isImageSubtitleCodec(source.codec)) return@withContext null

        val bytes = readBytes(source.url, headers) ?: return@withContext null
        val hint = source.mimeType ?: source.codec ?: source.url
        val cues = SubtitleCueParser.parse(bytes, hint).ifEmpty {
            fallbackParse?.invoke(bytes, source).orEmpty()
        }
        if (cues.isEmpty()) return@withContext null

        synchronized(cacheLock) { cache[source.url] = cues }
        cues
    }

    override fun clearCache(url: String?) {
        synchronized(cacheLock) {
            if (url == null) cache.clear() else cache.remove(url)
        }
    }

    private suspend fun readBytes(url: String, headers: Map<String, String>): ByteArray? = try {
        val scheme = url.substringBefore(':', missingDelimiterValue = "").lowercase()
        when (scheme) {
            "http", "https" -> fetchHttp(url, headers)
            "file" -> readLocalFile(url)
            "content" -> readContentUri?.invoke(url)
            "" -> File(url).takeIf { it.isFile }?.readBytes()
            else -> null
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (_: Exception) {
        null
    }

    private fun readLocalFile(url: String): ByteArray? {
        val file = try {
            val uri = URI(url)
            val path = uri.path?.takeIf { it.isNotEmpty() }
                ?: URLDecoder.decode(url.removePrefix("file://"), StandardCharsets.UTF_8.name())
            File(path)
        } catch (_: Exception) {
            val decoded = URLDecoder.decode(url.removePrefix("file://"), StandardCharsets.UTF_8.name())
            File(decoded)
        }
        return file.takeIf { it.isFile && it.length() <= MAX_SUBTITLE_BYTES }?.readBytes()
    }

    companion object {
        private const val MAX_CACHED_SUBTITLE_TRACKS = 8
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000
        private const val MAX_SUBTITLE_BYTES = 16 * 1024 * 1024L // 16 MiB safety cap

        internal fun isImageSubtitleCodec(codec: String?): Boolean {
            val normalized = codec?.lowercase()?.trim() ?: return false
            return normalized in IMAGE_SUBTITLE_CODECS
        }

        private val IMAGE_SUBTITLE_CODECS = setOf(
            "pgs",
            "pgssub",
            "hdmv_pgs_subtitle",
            "dvdsub",
            "dvd_subtitle",
            "vobsub",
            "dvbsub",
            "dvb_subtitle",
            "xsub",
        )

        private fun defaultFetchHttp(url: String, headers: Map<String, String>): ByteArray? {
            val conn = (URL(url).openConnection() as? HttpURLConnection) ?: return null
            return try {
                conn.connectTimeout = CONNECT_TIMEOUT_MS
                conn.readTimeout = READ_TIMEOUT_MS
                conn.instanceFollowRedirects = true
                headers.forEach { (k, v) -> conn.setRequestProperty(k, v) }
                val code = conn.responseCode
                if (code !in 200..299) return null
                conn.inputStream.use { input ->
                    val raw = input.readBytes()
                    if (raw.size > MAX_SUBTITLE_BYTES) null else raw
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}
