package com.raulshma.jellyplay.feature.locallibrary.navigation

import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.raulshma.jellyplay.core.model.LocalBookKeys
import com.raulshma.jellyplay.core.ui.navigation.Navigator
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.feature.locallibrary.LocalLibraryScreen
import com.raulshma.jellyplay.feature.locallibrary.LocalLibrarySettingsScreen
import com.raulshma.jellyplay.feature.locallibrary.LocalSeriesDetailScreen

fun EntryProviderScope<NavKey>.localLibrarySection(
    navigator: Navigator,
    onOpenReadingStats: () -> Unit = { navigator.navigate(Route.ReadingStats) },
) {
    entry<Route.LocalLibrary> {
        LocalLibraryScreen(
            onOpenSeries = { seriesId -> navigator.navigate(Route.LocalSeriesDetail(seriesId)) },
            onOpenChapter = { chapterId ->
                navigator.navigate(
                    Route.BookReader(
                        itemId = LocalBookKeys.forChapter(chapterId),
                        localChapterId = chapterId,
                    ),
                )
            },
            onOpenSettings = { navigator.navigate(Route.LocalLibrarySettings) },
            onBack = { navigator.goBack() },
            onOpenReadingStats = onOpenReadingStats,
        )
    }
    entry<Route.LocalSeriesDetail> { key ->
        LocalSeriesDetailScreen(
            seriesId = key.seriesId,
            onBack = { navigator.goBack() },
            onOpenChapter = { chapterId ->
                navigator.navigate(
                    Route.BookReader(
                        itemId = LocalBookKeys.forChapter(chapterId),
                        localChapterId = chapterId,
                    ),
                )
            },
        )
    }
    entry<Route.LocalLibrarySettings> {
        LocalLibrarySettingsScreen(onBack = { navigator.goBack() })
    }
}
