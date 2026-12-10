package com.raulshma.jellyplay.feature.admin.di

import com.raulshma.jellyplay.core.data.repository.AdminBackupRepository
import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.data.repository.AdminStatisticsRepository
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.PluginAdminRepository
import com.raulshma.jellyplay.feature.admin.analytics.JellyPlayAnalyticsViewModel
import com.raulshma.jellyplay.feature.admin.backups.AdminBackupsViewModel
import com.raulshma.jellyplay.feature.admin.dashboard.AdminDashboardViewModel
import com.raulshma.jellyplay.feature.admin.devices.DevicesViewModel
import com.raulshma.jellyplay.feature.admin.hiddencontent.AdminHiddenContentViewModel
import com.raulshma.jellyplay.feature.admin.maintenance.AdminMaintenanceViewModel
import com.raulshma.jellyplay.feature.admin.catchup.AdminCatchUpViewModel
import com.raulshma.jellyplay.feature.admin.ops.AdminUsageStatsViewModel
import com.raulshma.jellyplay.feature.admin.ops.AdminWhatsNewViewModel
import com.raulshma.jellyplay.feature.admin.seerrautomation.AdminSeerrAutomationsViewModel
import com.raulshma.jellyplay.feature.admin.logs.LogsViewModel
import com.raulshma.jellyplay.feature.admin.plugins.PluginDetailViewModel
import com.raulshma.jellyplay.feature.admin.plugins.PluginsViewModel
import com.raulshma.jellyplay.feature.admin.stalemedia.StaleMediaViewModel
import com.raulshma.jellyplay.feature.admin.statistics.UserStatisticsViewModel
import com.raulshma.jellyplay.feature.admin.statistics.detail.UserStatisticsDetailViewModel
import com.raulshma.jellyplay.feature.admin.tasks.ScheduledTasksViewModel
import com.raulshma.jellyplay.feature.admin.transcodes.JellyPlayTranscodesViewModel
import com.raulshma.jellyplay.feature.admin.users.UsersViewModel
import com.raulshma.jellyplay.feature.admin.users.detail.UserDetailViewModel
import com.raulshma.jellyplay.feature.admin.watchedremoval.WatchedMediaCleanupViewModel
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin construction owner for the admin feature (the admin conveyor). Koin is
 * the single constructor owner (one framework per type). Ctor deps all resolve
 * from the shared core:data Koin graph (dataJvmModule) on BOTH platforms:
 *  - AdminRepository + AdminStatisticsRepository are dataJvmModule singles
 *    (the app's DataModule only keeps koin().get() @Provides bridges for its
 *    remaining Hilt injectors);
 *  - AuthRepository likewise resolves from dataJvmModule.
 *
 * The Android-only PluginConfigViewModel (WebView quartet, Context ctor dep)
 * lives in androidAdminModule in this module's androidMain.
 */
val adminModule: Module = module {
    viewModel {
        AdminDashboardViewModel(
            adminRepository = get(),
            // The dashboard's live session feed (the AdminSessionFeed facade
            // split's single — the sessions WS push behind the session list).
            sessionFeed = get(),
            jellyPlayStatusStore = get(),
            jellyPlayFeatureGate = get(),
            // The broadcast composer's api seam (the `events` family's
            // POST jellyplay/broadcast).
            jellyPlayPluginApiClient = get(),
        )
    }
    viewModel {
        JellyPlayTranscodesViewModel(
            pluginApiClient = get(),
            statusStore = get(),
            featureGate = get(),
        )
    }
    viewModel {
        JellyPlayAnalyticsViewModel(
            pluginApiClient = get(),
            statusStore = get(),
            featureGate = get(),
        )
    }
    viewModel {
        ScheduledTasksViewModel(
            adminRepository = get(),
        )
    }
    viewModel {
        DevicesViewModel(
            adminRepository = get(),
        )
    }
    viewModel {
        LogsViewModel(
            adminRepository = get(),
        )
    }
    viewModel {
        AdminBackupsViewModel(
            backupRepository = get<AdminBackupRepository>(),
            authRepository = get<AuthRepository>(),
        )
    }
    viewModel {
        PluginsViewModel(
            pluginAdminRepository = get<PluginAdminRepository>(),
        )
    }
    viewModel {
        PluginDetailViewModel(
            pluginAdminRepository = get<PluginAdminRepository>(),
        )
    }
    viewModel {
        UserStatisticsViewModel(
            repository = get<AdminStatisticsRepository>(),
        )
    }
    viewModel {
        UserStatisticsDetailViewModel(
            repository = get<AdminStatisticsRepository>(),
        )
    }
    viewModel {
        StaleMediaViewModel(
            repository = get<AdminStatisticsRepository>(),
            authRepository = get<AuthRepository>(),
        )
    }
    viewModel {
        WatchedMediaCleanupViewModel(
            repository = get<AdminStatisticsRepository>(),
            authRepository = get<AuthRepository>(),
        )
    }
    viewModel {
        UsersViewModel(
            adminRepository = get<AdminRepository>(),
        )
    }
    viewModel {
        UserDetailViewModel(
            adminRepository = get<AdminRepository>(),
        )
    }
    viewModel {
        AdminHiddenContentViewModel(
            adminRepository = get<AdminRepository>(),
            hiddenRepository = get(),
            detailFeed = get(),
            libraryFeed = get(),
        )
    }
    viewModel {
        AdminMaintenanceViewModel(
            maintenanceRepository = get(),
        )
    }
    viewModel {
        AdminSeerrAutomationsViewModel(
            automationsRoutes = get(),
        )
    }
    viewModel {
        AdminCatchUpViewModel(
            catchUpRepository = get(),
        )
    }
    viewModel {
        AdminWhatsNewViewModel(opsRepository = get())
    }
    viewModel {
        AdminUsageStatsViewModel(opsRepository = get())
    }
}
