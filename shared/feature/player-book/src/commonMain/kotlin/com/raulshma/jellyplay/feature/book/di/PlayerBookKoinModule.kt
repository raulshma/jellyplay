package com.raulshma.jellyplay.feature.book.di

import com.raulshma.jellyplay.core.data.book.BookSeriesSiblings
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.repository.BookmarksSyncRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.data.repository.ReaderAnnotationsRepository
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import com.raulshma.jellyplay.core.datastore.reader.ReaderStore
import com.raulshma.jellyplay.feature.book.BookContentResolver
import com.raulshma.jellyplay.feature.book.ChapterSequenceProvider
import com.raulshma.jellyplay.feature.book.DefaultChapterSequenceProvider
import com.raulshma.jellyplay.feature.book.JellyfinChapterSequenceProvider
import com.raulshma.jellyplay.feature.book.LocalChapterSequenceProvider
import com.raulshma.jellyplay.feature.book.BookDocumentOpener
import com.raulshma.jellyplay.feature.book.BookReaderViewModel
import com.raulshma.jellyplay.feature.book.ReaderPreferences
import com.raulshma.jellyplay.feature.book.BookSpeechEngine
import com.raulshma.jellyplay.feature.book.NoopBookFormatProbe
import com.raulshma.jellyplay.feature.book.NoopBookSpeechEngine
import com.raulshma.jellyplay.core.data.playback.focus.NoopPlaybackFocus
import com.raulshma.jellyplay.core.data.playback.focus.PlaybackFocus
import com.raulshma.jellyplay.feature.book.PdfOutlineParser
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin construction owner for the book reader. The ViewModel's content/opener
 * deps ([BookContentResolver], [BookDocumentOpener], [PdfOutlineParser]) bind
 * in the platform modules (androidBookPlayerModule / desktopBookPlayerModule);
 * every repository (including the marks-owner [ReaderAnnotationsRepository]),
 * the ReaderStore and the application scope resolve from the shared core
 * graph. The format probe and the speech engine bind where their platform
 * exists (jvmShared / android / desktop); elsewhere `getOrNull()` degrades to
 * the neutral [NoopBookFormatProbe] / [NoopBookSpeechEngine].
 */
val playerBookModule: Module = module {
    single<ChapterSequenceProvider> {
        val localRepo = getOrNull<LocalLibraryRepository>()
        val detailFeed = getOrNull<DetailFeed>()
        val siblings = getOrNull<BookSeriesSiblings>()
        DefaultChapterSequenceProvider(
            localProvider = localRepo?.let { LocalChapterSequenceProvider(it) },
            jellyfinProvider = if (detailFeed != null && siblings != null) {
                JellyfinChapterSequenceProvider(detailFeed, siblings)
            } else {
                null
            },
        )
    }
    viewModel {
        BookReaderViewModel(
            detailFeed = get(),
            playbackRepository = get(),
            playbackIdentity = get(),
            preferences = ReaderPreferences(store = get(), scope = get(DatastoreQualifiers.applicationScope)),
            annotationsRepository = get(),
            bookmarksSyncRepository = get(),
            contentResolver = get(),
            documentOpener = get(),
            pdfOutlineParser = get(),
            formatProbe = getOrNull() ?: NoopBookFormatProbe,
            speechEngine = getOrNull() ?: NoopBookSpeechEngine,
            playbackFocus = getOrNull() ?: NoopPlaybackFocus,
            tocCacheRepository = get(),
            flushScope = get(DatastoreQualifiers.applicationScope),
            localLibraryRepository = getOrNull(),
        )
    }
}
