package com.raulshma.jellyplay.feature.calendar.di

import com.raulshma.jellyplay.feature.calendar.UpcomingCalendarViewModel
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin construction owner for the calendar feature. Koin is the single
 * constructor owner (one framework per type). Both ctor deps resolve
 * from the shared graph — no platform interop edges:
 *  - ArrRepository + SeerrRepository resolve from dataJvmModule
 *    (:shared:core:data) on both platforms;
 *
 * The desktop registration is fully live: nav v1 renders calendarSection in
 * the rail.
 */
val calendarModule: Module = module {
    viewModel {
        UpcomingCalendarViewModel(
            arrRepository = get(),
            seerrRepository = get(),
            libraryApiClient = getOrNull(),
            mediaInfoApiClient = getOrNull(),
            sessionIdentityProvider = getOrNull(),
            libraryStore = getOrNull(),
            appearanceStore = getOrNull(),
            arrPluginCatalog = getOrNull(),
        )
    }
}
