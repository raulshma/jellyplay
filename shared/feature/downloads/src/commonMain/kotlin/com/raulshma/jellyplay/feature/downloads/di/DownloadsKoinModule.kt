package com.raulshma.jellyplay.feature.downloads.di

import com.raulshma.jellyplay.feature.downloads.DownloadsViewModel
import com.raulshma.jellyplay.feature.downloads.OfflineLibraryViewModel
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin construction owner for the Downloads feature. Koin is the single
 * constructor owner (one framework per type). Ctor deps:
 *  - DownloadQueue / OfflineResync resolve from core:data's graph (the
 *    commonMain interfaces — implemented DIRECTLY by the jvmShared
 *    DownloadRepositoryImpl / OfflineSyncManager singles and bound in
 *    dataJvmModule).
 *  - OfflineRepository / SeriesArtReads (the downloads VM's batched series-art
 *    read family) resolve from dataJvmModule — the same OfflineRepositoryImpl
 *    single behind both interfaces — and UserDataMutator from the
 *    shared-module graph.
 *  - OfflineSyncManager is a Koin single in dataJvmModule.
 *
 * DownloadsViewModel's delete feedback emits DownloadsUserMessage values on a
 * messages Flow that DownloadsScreen renders, posting the resolved text to
 * the shared UserMessageBus.
 */
val downloadsModule: Module = module {
    viewModel {
        DownloadsViewModel(
            queue = get(),
            offlineRepository = get(),
            seriesArt = get(),
            resync = get(),
            downloadsStore = get(),
            policyStore = get(),
            intake = get(),
            // The arm picker's series search rides the library browse family
            // (the MediaRepositoryImpl single behind the seam).
            libraryFeed = get(),
            // The manual arm's schedule reconcile (core:data's scheduler
            // single — the WorkManager arm on Android, the desktop loop).
            autoDownloadScheduler = get(),
        )
    }
    viewModel {
        OfflineLibraryViewModel(
            offlineRepository = get(),
            userDataMutator = get(),
            // A playlist copy's "Remove download" deletes every entry's
            // download through the saved entry list.
            offlinePlaylistEntries = get(),
        )
    }
}
