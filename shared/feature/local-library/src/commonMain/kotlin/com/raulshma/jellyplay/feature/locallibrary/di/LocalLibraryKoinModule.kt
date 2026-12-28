package com.raulshma.jellyplay.feature.locallibrary.di

import com.raulshma.jellyplay.feature.locallibrary.LocalLibrarySettingsViewModel
import com.raulshma.jellyplay.feature.locallibrary.LocalLibraryViewModel
import com.raulshma.jellyplay.feature.locallibrary.LocalSeriesDetailViewModel
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.core.module.Module
import org.koin.dsl.module

val localLibraryModule: Module = module {
    viewModel {
        LocalLibraryViewModel(
            repository = get(),
            scanner = get(),
            coverCache = getOrNull(),
            readingStatsRepository = getOrNull(),
            libraryStore = getOrNull(),
        )
    }
    viewModel {
        LocalSeriesDetailViewModel(
            repository = get(),
            scanner = get(),
            coverCache = getOrNull(),
            readerStore = getOrNull(),
        )
    }
    viewModel {
        LocalLibrarySettingsViewModel(
            repository = get(),
            scanner = get(),
            coverCache = getOrNull(),
            metricsRepository = getOrNull(),
            extractionCache = getOrNull(),
        )
    }
}
