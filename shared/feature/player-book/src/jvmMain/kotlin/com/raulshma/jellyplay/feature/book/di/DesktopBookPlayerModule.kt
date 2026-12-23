package com.raulshma.jellyplay.feature.book.di

import com.raulshma.jellyplay.core.data.book.BookTocProber
import com.raulshma.jellyplay.core.data.local.LocalArchiveExtractionCacheControl
import com.raulshma.jellyplay.core.network.di.NetworkQualifiers
import com.raulshma.jellyplay.feature.book.BookContentResolver
import com.raulshma.jellyplay.feature.book.BookDocumentOpener
import com.raulshma.jellyplay.feature.book.BookFormatProbe
import com.raulshma.jellyplay.feature.book.BookHttpFetcher
import com.raulshma.jellyplay.feature.book.ArchiveExtractionCache
import com.raulshma.jellyplay.feature.book.BookSpeechEngine
import com.raulshma.jellyplay.feature.book.ComicSessionOpener
import com.raulshma.jellyplay.feature.book.ComicTileCacheRegistry
import com.raulshma.jellyplay.feature.book.DesktopBookDocumentOpener
import com.raulshma.jellyplay.feature.book.ImageBoundsDecoder
import com.raulshma.jellyplay.feature.book.JvmComicSessionOpener
import com.raulshma.jellyplay.feature.book.LocalBookTocProber
import com.raulshma.jellyplay.feature.book.NoopBookSpeechEngine
import com.raulshma.jellyplay.feature.book.OkHttpBookContentResolver
import com.raulshma.jellyplay.feature.book.OkHttpBookFetcher
import com.raulshma.jellyplay.feature.book.OkHttpBookFormatProbe
import com.raulshma.jellyplay.feature.book.PageDimensionProber
import com.raulshma.jellyplay.feature.book.PdfOutlineParser
import com.raulshma.jellyplay.feature.book.platformImageBoundsDecoder
import com.raulshma.jellyplay.feature.book.SapiBookSpeechEngine
import com.sun.jna.Platform
import com.raulshma.jellyplay.feature.book.epub.EpubCustomFontStore
import com.raulshma.jellyplay.feature.book.epub.EpubDesktopEnv
import com.raulshma.jellyplay.feature.book.epub.KcefRuntime
import okhttp3.OkHttpClient
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Desktop wiring for the book reader. Self-contained EXCEPT for the cache
 * root: the desktop shell owns the data-dir seam (DesktopPaths), so this
 * factory takes the dir as a parameter — the registration site must call
 * `desktopBookPlayerModule(DesktopPaths.dataDir)`. PDF pages render through
 * PDFBox (catalog `pdfbox`); EPUB renders through KCEF, whose bundle/cache
 * dirs and reader-page scratch dir also derive from the data dir.
 */
fun desktopBookPlayerModule(dataDir: okio.Path): Module = module {
    single<BookHttpFetcher> { OkHttpBookFetcher(get(NetworkQualifiers.streamingHttpClient)) }
    single<BookFormatProbe> { OkHttpBookFormatProbe(get(NetworkQualifiers.streamingHttpClient)) }
    single<BookContentResolver> {
        OkHttpBookContentResolver(
            playbackSourceResolver = get(),
            fetcher = get(),
            cacheRoot = dataDir,
        )
    }
    // The RAR back-end is host-supplied: getOrNull resolves the desktop
    // module's junrar binding (apps/desktop), or null in hosts that bind none
    // (RAR comics unsupported there).
    single {
        ArchiveExtractionCache(rootDir = (dataDir / "local-archive-extract").toFile())
    }
    single<LocalArchiveExtractionCacheControl> { get<ArchiveExtractionCache>() }
    single<BookDocumentOpener> {
        DesktopBookDocumentOpener(
            rarEntryReaderFactory = getOrNull(),
            extractionCache = get<ArchiveExtractionCache>(),
        )
    }
    single<ImageBoundsDecoder> { platformImageBoundsDecoder() }
    single { PageDimensionProber(get(), get()) }
    single {
        val budget = minOf(Runtime.getRuntime().maxMemory() / 6L, 192L * 1024L * 1024L).coerceAtLeast(1L)
        ComicTileCacheRegistry(maxBytes = budget)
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
            desktop = true,
            extractionCache = get<ArchiveExtractionCache>(),
        )
    }
    // Read-aloud: Windows speaks through SAPI (ISpVoice via the jna-platform
    // COM bridge); every other desktop OS keeps the Noop engine (reports
    // UNAVAILABLE — the reader degrades to a caption + hidden controls).
    // Binding it here keeps the degradation a platform decision, not a
    // missing one.
    single<BookSpeechEngine> {
        if (Platform.isWindows()) SapiBookSpeechEngine() else NoopBookSpeechEngine
    }
    single<PdfOutlineParser> { PdfOutlineParser() }
    // The detail screen's TOC probe (never-opened books) — same PDFBox
    // binding, plus the jvmShared EPUB/comic parsers.
    single<BookTocProber> { LocalBookTocProber(get()) }
    single {
        EpubDesktopEnv(
            kcefDir = (dataDir / "kcef").toFile(),
            cacheDir = (dataDir / "kcef-cache").toFile(),
            readerHtmlDir = (dataDir / "epub-reader").toFile(),
        )
    }
    single { KcefRuntime(get()) }
    single { EpubCustomFontStore(dataDir / "reader-fonts") }
}
