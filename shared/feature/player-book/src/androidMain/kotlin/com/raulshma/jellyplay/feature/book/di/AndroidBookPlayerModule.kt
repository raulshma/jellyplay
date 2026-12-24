package com.raulshma.jellyplay.feature.book.di

import android.app.ActivityManager
import android.content.Context
import com.raulshma.jellyplay.core.data.book.BookTocProber
import com.raulshma.jellyplay.core.data.local.LocalArchiveExtractionCacheControl
import com.raulshma.jellyplay.core.data.local.LocalArchiveMetadataReader
import com.raulshma.jellyplay.core.network.di.NetworkQualifiers
import com.raulshma.jellyplay.feature.book.AndroidBookDocumentOpener
import com.raulshma.jellyplay.feature.book.AndroidBookSpeechEngine
import com.raulshma.jellyplay.feature.book.AndroidSafArchiveOpener
import com.raulshma.jellyplay.feature.book.ArchiveExtractionCache
import java.io.File
import com.raulshma.jellyplay.feature.book.BookContentResolver
import com.raulshma.jellyplay.feature.book.BookDocumentOpener
import com.raulshma.jellyplay.feature.book.BookFormatProbe
import com.raulshma.jellyplay.feature.book.BookHttpFetcher
import com.raulshma.jellyplay.feature.book.BookSpeechEngine
import com.raulshma.jellyplay.feature.book.ComicSessionOpener
import com.raulshma.jellyplay.feature.book.ComicTileCacheRegistry
import com.raulshma.jellyplay.feature.book.ImageBoundsDecoder
import com.raulshma.jellyplay.feature.book.JvmComicSessionOpener
import com.raulshma.jellyplay.feature.book.LocalBookTocProber
import com.raulshma.jellyplay.feature.book.OkHttpBookContentResolver
import com.raulshma.jellyplay.feature.book.OkHttpBookFetcher
import com.raulshma.jellyplay.feature.book.OkHttpBookFormatProbe
import com.raulshma.jellyplay.feature.book.PageDimensionProber
import com.raulshma.jellyplay.feature.book.PdfOutlineParser
import com.raulshma.jellyplay.feature.book.platformImageBoundsDecoder
import com.raulshma.jellyplay.feature.book.epub.EpubCustomFontStore
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Android wiring for the book reader: the OkHttp fetcher rides the shared
 * streaming client (NetworkQualifiers.streamingHttpClient), the reader cache
 * roots at the app cacheDir, and PDF pages render through the platform
 * PdfRenderer. Lazy singles — nothing touches disk or the network until the
 * reader screen first resolves them.
 */
fun androidBookPlayerModule(context: Context): Module = module {
    single<BookHttpFetcher> { OkHttpBookFetcher(get(NetworkQualifiers.streamingHttpClient)) }
    single<BookFormatProbe> { OkHttpBookFormatProbe(get(NetworkQualifiers.streamingHttpClient)) }
    single<BookContentResolver> {
        OkHttpBookContentResolver(
            playbackSourceResolver = get(),
            fetcher = get(),
            cacheRoot = context.cacheDir.absolutePath.toPath(),
        )
    }
    // Bounded 512 MB LRU cache for extracted CBT/CB7 pages (ADR-0027 D4).
    // Shared by local SAF open, Jellyfin cached-file open and settings clear/size.
    single {
        ArchiveExtractionCache(File(context.cacheDir, "local-archive-extract"))
    }
    single<LocalArchiveExtractionCacheControl> { get<ArchiveExtractionCache>() }
    // The RAR back-end rides the distribution seam: getOrNull resolves the
    // store-bound junrar factory, or null on fdroid (RAR comics unsupported —
    // junrar's UnRAR license is non-free there).
    single {
        AndroidSafArchiveOpener(
            context = context.applicationContext,
            rarEntryReaderFactory = getOrNull(),
            extractionCache = get<ArchiveExtractionCache>(),
            treeEnumerator = getOrNull(),
        )
    }
    single<LocalArchiveMetadataReader> { get<AndroidSafArchiveOpener>() }
    single<BookDocumentOpener> {
        AndroidBookDocumentOpener(
            rarEntryReaderFactory = getOrNull(),
            safArchiveOpener = get(),
            extractionCache = get<ArchiveExtractionCache>(),
        )
    }
    single<ImageBoundsDecoder> { platformImageBoundsDecoder() }
    single { PageDimensionProber(get(), get()) }
    single {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memoryClassBytes = (am?.memoryClass ?: 256).toLong() * 1024L * 1024L
        ComicTileCacheRegistry(maxBytes = minOf(memoryClassBytes / 6L, 192L * 1024L * 1024L).coerceAtLeast(1L))
    }
    single<ComicSessionOpener> {
        JvmComicSessionOpener(
            detailFeed = get(),
            playbackRepository = get(),
            playbackIdentity = get(),
            contentResolver = get(),
            documentOpener = get(),
            localLibraryRepository = getOrNull(),
            metricsRepository = get(),
            rarEntryReaderFactory = getOrNull(),
            desktop = false,
            extractionCache = get<ArchiveExtractionCache>(),
        )
    }
    // Read-aloud TTS — the engine connects its service lazily on first
    // speak, so this binding stays cheap until the reader actually speaks.
    single<BookSpeechEngine> { AndroidBookSpeechEngine(context.applicationContext) }
    // pdfbox-android needs one PDFBoxResourceLoader.init(context) before its
    // first call — the parser lazy-inits from this context (see its KDoc).
    single<PdfOutlineParser> { PdfOutlineParser(context.applicationContext) }
    // The detail screen's TOC probe (never-opened books) — same PDFBox
    // binding, plus the jvmShared EPUB/comic parsers.
    single<BookTocProber> { LocalBookTocProber(get()) }
    single { EpubCustomFontStore(File(context.filesDir, "reader-fonts").absolutePath.toPath()) }
}
