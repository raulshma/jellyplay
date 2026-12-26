package com.raulshma.jellyplay.feature.settings.di

import com.raulshma.jellyplay.feature.settings.AboutViewModel
import com.raulshma.jellyplay.feature.settings.AppLogsViewModel
import com.raulshma.jellyplay.feature.settings.AdvancedSettingsGate
import com.raulshma.jellyplay.feature.settings.AppearanceSettingsViewModel
import com.raulshma.jellyplay.feature.settings.MediaTagSettingsViewModel
import com.raulshma.jellyplay.feature.settings.HomeSettingsViewModel
import com.raulshma.jellyplay.feature.settings.ArrSettingsViewModel
import com.raulshma.jellyplay.feature.settings.AudioSettingsViewModel
import com.raulshma.jellyplay.feature.settings.ExperimentalSettingsViewModel
import com.raulshma.jellyplay.feature.settings.FactoryResetViewModel
import com.raulshma.jellyplay.feature.settings.RestoreWizardViewModel
import com.raulshma.jellyplay.feature.settings.LanguageSettingsViewModel
import com.raulshma.jellyplay.feature.settings.LicensesViewModel
import com.raulshma.jellyplay.feature.settings.DiscoverRowsViewModel
import com.raulshma.jellyplay.feature.settings.InputBindingsViewModel
import com.raulshma.jellyplay.feature.settings.JellyPlayMessagesViewModel
import com.raulshma.jellyplay.feature.settings.JellyPlaySyncViewModel
import com.raulshma.jellyplay.feature.settings.JellyPlayUserRatingsViewModel
import com.raulshma.jellyplay.feature.settings.JellyPlayYourWatchingViewModel
import com.raulshma.jellyplay.feature.settings.LibraryLayoutViewModel
import com.raulshma.jellyplay.feature.settings.NotificationSettingsViewModel
import com.raulshma.jellyplay.feature.settings.PerformanceSettingsViewModel
import com.raulshma.jellyplay.feature.settings.PlaybackSettingsViewModel
import com.raulshma.jellyplay.feature.settings.PrivacyDataViewModel
import com.raulshma.jellyplay.feature.settings.SecretsBackupAssembler
import com.raulshma.jellyplay.feature.settings.SecuritySettingsViewModel
import com.raulshma.jellyplay.feature.settings.SeerrSettingsViewModel
import com.raulshma.jellyplay.feature.settings.ServerManagementViewModel
import com.raulshma.jellyplay.feature.settings.ServerSettingsViewModel
import com.raulshma.jellyplay.feature.settings.SettingsSearchCatalog
import com.raulshma.jellyplay.feature.settings.SettingsSearchCatalogPrewarmer
import com.raulshma.jellyplay.feature.settings.SettingsViewModel
import com.raulshma.jellyplay.feature.settings.StorageSettingsViewModel
import com.raulshma.jellyplay.feature.settings.SubtitleProviderSettingsViewModel
import com.raulshma.jellyplay.feature.settings.WhatsNewViewModel
import com.raulshma.jellyplay.core.datastore.di.DatastoreQualifiers
import com.raulshma.jellyplay.core.ui.settingssearch.SettingsSearchProvider
import org.koin.compose.viewmodel.dsl.viewModel
import org.koin.compose.viewmodel.dsl.viewModelOf
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Koin construction owner for the settings feature. Koin is the single
 * constructor owner (one framework per type). Ctor deps split three ways:
 *  - datastore projections/stores (PreferenceProjections, UserPreferencesStore,
 *    PreferencesEditor, AppearanceStore, HomeDiscoveryStore, ...) resolve from the
 *    shared-datastore graph;
 *  - repository deps (AuthRepository/SeerrRepository/AdminRepository/MediaRepository/
 *    SearchHistoryRepository/...) resolve from shared :core:data — the Admin/
 *    Media-repository cluster impls flipped to Koin singles in dataJvmModule
 *, so these resolve on BOTH platforms;
 *  - the platform seams (SettingsBackupIo, AppLocaleSetter, StorageAreas,
 *    StorageMountsProvider, AppMetaProvider, LogCollector, AboutLibrariesJsonSource)
 *    resolve from the androidMain/jvmMain platform modules
 *    (androidSettingsPlatformModule / desktopSettingsPlatformModule).
 *
 * The ViewModel seam adapters (AutoDownloadSync, AutoDownloadCleanup,
 * NotificationSync, WatchNextRefresher, AudioCacheClearer) are platform-module
 * defs too: their Android halves wrap core:data's Android-only types, all
 * visible from this module's androidMain (the feature depends on core:data),
 * so androidSettingsPlatformModule binds them beside the Context-shaped picks;
 * the desktop actuals of all five live in desktopSettingsPlatformModule.
 */
val settingsModule: Module = module {
    includes(platformSettingsModule())

    // The catalog object is the single SettingsSearchProvider implementation
    // (this module's own SettingsScreen uses direct object access; shared
    // consumers like feature/home resolve it from their own Koin module
    // graphs).
    single<SettingsSearchProvider> { SettingsSearchCatalog }

    // One shared instance of the stateless advanced-settings gate (read flow
    // + write command over the shared AppearanceStore) instead of a per-VM
    // rebuild in every settings ViewModel.
    single { AdvancedSettingsGate(get(), get()) }

    // Eager at startKoin so the settings string table is warm on a background
    // dispatcher LONG before the settings screen's first composition can block
    // on cold per-entry reads (the mechanism behind the settings-open ANR —
    // see [SettingsSearchCatalogPrewarmer]).
    single(createdAtStart = true) {
        SettingsSearchCatalogPrewarmer(get(DatastoreQualifiers.applicationScope))
            .apply { warm() }
    }

    // The secrets-block gather/apply seam, shared by the export
    // (SettingsViewModel) and the restore wizard's file arm. Resolves
    // the three secure credential stores (datastore platform modules) plus
    // core:data's ServerBackupMetadataStore (the token-free server-list seam).
    single {
        SecretsBackupAssembler(
            arrStore = get(),
            seerrStore = get(),
            subtitleStore = get(),
            serverMetadataStore = get(),
        )
    }

    viewModelOf(::SettingsViewModel)

    // The companion-plugin inbox screen. Reachability is gated at
    // the settings root's "Messages" entry; the VM still re-checks the
    // `messages` gate (probe AND the user's toggle) before every api call.
    viewModelOf(::JellyPlayMessagesViewModel)

    // The companion-plugin "My ratings" screen. Reachability is
    // gated at the settings root's entry; the VM still re-checks the
    // `user-ratings` gate (probe AND the user's toggle) before every api call.
    viewModelOf(::JellyPlayUserRatingsViewModel)

    // The companion-plugin "Your watching" screen. Reachability is gated at
    // the settings root's entry; the VM still re-checks the `analytics` gate
    // (probe AND the user's toggle — the per-user analytics face, not the
    // admin route) before every api call.
    viewModelOf(::JellyPlayYourWatchingViewModel)

    // The companion-plugin settings-sync screen. Reachability is
    // gated at the settings root's "Sync" entry (probe AND the `settings-sync`
    // meta key — no user toggle exists for meta keys); the VM still re-checks
    // the same probe-only gate before every api call.
    // Hand-written, not viewModelOf: the ctor's trailing ioDispatcher default
    // (the plain settingsIoDispatcher property — never a Koin definition) was
    // resolved by viewModelOf's per-param hard get() and crashed the screen
    // with NoDefinitionFound on first navigation. The optional scheduler seam
    // rides getOrNull like the PlaybackSettings optional seams (always bound in
    // production); ioDispatcher stays at its default.
    viewModel {
        JellyPlaySyncViewModel(
            syncRepository = get(),
            pluginApiClient = get(),
            deviceRegistry = get(),
            statusStore = get(),
            syncScheduler = getOrNull(),
        )
    }

    viewModelOf(::AppearanceSettingsViewModel)

    // Poster & Media Tags studio: config writes ride the library
    // slice; admin faces ride the hoisted media-tag store.
    viewModel {
        MediaTagSettingsViewModel(
            libraryStore = get(),
            mediaTagStore = get(),
        )
    }

    // The Performance hub (the master level dial + the granular overrides +
    // the ExoPlayer buffer quartet). Reads the appearance + playback stores
    // directly (the hub's fields live on their slices) and writes through the
    // shared edit command.
    viewModelOf(::PerformanceSettingsViewModel)

    // The home-layout DisplayPreferences bridge (core:data) — the manual
    // Upload/Restore actions + the autopush engine.
    viewModelOf(::HomeSettingsViewModel)

    viewModelOf(::LanguageSettingsViewModel)

    // Hand-written, not viewModelOf: the nullable audio-device seam resolves
    // with getOrNull (the ctor KDoc owns the rationale), which viewModelOf's
    // per-param hard get() cannot express. The connection-speed probe and the
    // performance-profile resolver (core:data singles) ride the same
    // getOrNull shape (always bound in production; nullable keeps the VM's
    // unit-test construction seam-free).
    viewModel {
        PlaybackSettingsViewModel(
            projections = get(),
            advancedSettings = get(),
            editor = get(),
            watchNextRefresher = get(),
            audioDeviceEnumerator = getOrNull(),
            connectionSpeedTester = getOrNull(),
            videoPerformanceResolver = getOrNull(),
        )
    }

    // Hand-written, not viewModelOf: syncRepository rides getOrNull so unit
    // tests and plugin-absent environments stay seam-free while production
    // surfaces admin-forced binding locks via ProfileSyncRepository.forcedKeys.
    viewModel {
        InputBindingsViewModel(
            projections = get(),
            editor = get(),
            syncRepository = getOrNull(),
        )
    }

    viewModelOf(::AudioSettingsViewModel)

    viewModelOf(::ExperimentalSettingsViewModel)

    // Hand-written, not viewModelOf: diffLabelResolver is a function-typed
    // ctor default (::resolveDiffLabels) with no Koin binding — viewModelOf
    // resolves every ctor param with a hard get() and would crash here.
    viewModel {
        FactoryResetViewModel(
            snapshotReader = get(),
            editor = get(),
            // The pre-reset safety restore point's api + gate seams.
            pluginApiClient = get(),
            statusStore = get(),
        )
    }

    // The unified restore wizard: ONE flow for restoring settings
    // regardless of source — the file arm's parser/diff/restore logic over
    // the same seams, plus the sync screen's import + one-click snapshot
    // restore rows.
    // Hand-written, not viewModelOf: diffLabelResolver/textResolver are
    // function-typed ctor defaults with no Koin binding — viewModelOf
    // resolves every ctor param with a hard get() and would crash here.
    viewModel {
        RestoreWizardViewModel(
            settingsBackupIo = get(),
            userPreferencesStore = get(),
            // The live diff snapshot rides the factory-reset review's seam —
            // the snapshot reader over the PreferenceStores bundle — instead
            // of enumerating the stores here, so a new slice extends the
            // bundle, not this definition.
            snapshotReader = get(),
            secretsBackupAssembler = get(),
            // The server arm: restore points, current-state diff, apply batch,
            // plus the pre-apply safety capture.
            pluginApiClient = get(),
            statusStore = get(),
            syncRepository = get(),
            serverIdentityStore = get(),
            messageBus = get(),
        )
    }
    // ──: storage / privacy / server / security / integrations / about ──
    viewModelOf(::StorageSettingsViewModel)

    viewModelOf(::PrivacyDataViewModel)

    // The per-server self-signed trust toggle state + grants (network
    // DataStore, same store the OkHttp config StateFlow flows from); the
    // trust-toggle DECISION seam (core:data) — grants still observed/written
    // through that store above, matching happens behind this repository so no
    // core:network type reaches here; and the app-level client certificate
    // (mTLS) import / toggle / remove seam (core:data) — delegates to the
    // same manager single the handshake layer (applyTls) reads.
    viewModelOf(::ServerManagementViewModel)

    viewModelOf(::ServerSettingsViewModel)

    viewModelOf(::SecuritySettingsViewModel)

    viewModelOf(::SeerrSettingsViewModel)

    viewModelOf(::ArrSettingsViewModel)

    viewModelOf(::SubtitleProviderSettingsViewModel)

    viewModel {
        AboutViewModel(
            appMetaProvider = get(),
            logCollector = get(),
            serverAdminActions = get(),
            authRepository = get(),
            experimentalStore = get(),
            networkOfflineStore = getOrNull(),
            advancedSettings = getOrNull(),
        )
    }

    // Hand-written, not viewModelOf: trailing ioDispatcher/maxTailLines
    // defaults have no Koin bindings.
    viewModel {
        AppLogsViewModel(
            logCollector = get(),
            appMetaProvider = get(),
            authRepository = get(),
            serverAdminActions = getOrNull(),
            networkOfflineStore = getOrNull(),
        )
    }

    viewModelOf(::LicensesViewModel)

    viewModelOf(::WhatsNewViewModel)

    // ──  final slice: home-layout cluster + notifications ──
    viewModelOf(::LibraryLayoutViewModel)

    viewModelOf(::DiscoverRowsViewModel)

    viewModelOf(::NotificationSettingsViewModel)
}
