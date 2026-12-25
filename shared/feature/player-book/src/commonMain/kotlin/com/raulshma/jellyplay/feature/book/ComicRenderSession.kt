package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.model.BookFormat
import com.raulshma.jellyplay.core.model.BookSource
import com.raulshma.jellyplay.core.model.ComicInfo
import com.raulshma.jellyplay.core.model.LocalPageMetrics

/** Minimal page-decoding surface [ComicTileLoader] needs (satisfied by an open session). */
internal interface ComicPageBackend {
    val bookKey: String
    val fingerprint: String
    val pageCount: Int
    val regionDecoder: PageRegionDecoder

    /** Returns cached + newly probed intrinsic dimensions ordered by `pageIndex`. */
    suspend fun probeMetrics(): List<LocalPageMetrics>

    /** Incremental variant: invokes [onBatch] as each batch completes (defaults to [probeMetrics]). */
    suspend fun probeMetrics(onBatch: (List<LocalPageMetrics>) -> Unit): List<LocalPageMetrics> =
        probeMetrics().also { if (it.isNotEmpty()) onBatch(it) }
}

/** An open comic archive plus its region decoder and metrics prober. */
internal interface ComicRenderSession : ComicPageBackend, AutoCloseable {
    suspend fun readComicInfo(): ComicInfo?
    override fun close()
}

/**
 * Opens a [BookSource] comic (local SAF/file chapter or Jellyfin item, resolved
 * through the reader cache so an already-opened chapter never re-downloads)
 * into a [ComicRenderSession]. Zero default arguments (seam rule).
 */
internal interface ComicSessionOpener {
    suspend fun open(source: BookSource, format: BookFormat, onProgress: (Float?) -> Unit): ComicRenderSession?
}
