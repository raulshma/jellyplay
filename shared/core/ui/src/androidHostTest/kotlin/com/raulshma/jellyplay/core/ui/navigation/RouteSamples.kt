package com.raulshma.jellyplay.core.ui.navigation

/**
 * The single shared sample set for the navigation route tests in this lane:
 * [RoutePredicatesTest] consumes it for classification and for the totality
 * pin against the sealed serializer descriptors, and [NavigationRouteTest]
 * consumes it for the NavKeySerializer round-trip.
 *
 * One representative instance per [Route] subclass — objects plus one sample
 * per data class, preferring the richer (non-default) sample where two
 * differed: with `Json.encodeDefaults = false`, near-default samples barely
 * encode, so non-default values (e.g. `VideoPlayer.startPositionTicks`) are
 * load-bearing for the round-trip.
 */
internal val allRouteSamples: List<Route> = listOf(
    // auth
    Route.ServerList,
    Route.AddServer,
    Route.Login("https://example.com"),
    Route.QuickConnect("https://example.com"),
    Route.UserSelection("server-1", "https://example.com", "Example"),
    // library & tabs
    Route.Home,
    Route.Library,
    Route.LibraryBrowse("folder-1", "Folder", collectionType = "movies"),
    Route.LibrarySection(
        title = "Latest Movies",
        parentId = "parent-1",
        collectionType = "movies",
        sortBy = "DateCreated",
        mediaTypes = listOf("Movie"),
        genre = "Action",
        tag = "4k",
    ),
    Route.Search,
    // details
    Route.MediaDetail("item-1"),
    Route.MetadataEditor("item-1"),
    Route.SeerrDetail(tmdbId = 42, mediaType = "movie"),
    Route.PersonDetail("person-1"),
    Route.CastAndCrew("item-1"),
    Route.Reviews("item-1"),
    Route.ManageSeries("series-1"),
    Route.ManageMovie("item-1"),
    Route.CollectionDetail("collection-1"),
    Route.StudioDetail("studio-1", "Studio"),
    Route.MediaInfo("item-1"),
    // players & playback
    Route.VideoPlayer(
        itemId = "video-789",
        mediaSourceId = "source-1",
        startPositionTicks = 50000,
        subtitleStreamIndex = 2,
        audioStreamIndex = 1,
    ),
    Route.AudioPlayer("audio-001"),
    Route.PlayOnCompanion,
    Route.Ambient(imageUrl = "http://test.com/img.jpg", title = "Test Song", artist = "Artist"),
    Route.LiveTvChannelPlayer(
        channelId = "channel-1",
        channelName = "Channel 1",
        subtitleStreamIndex = 1,
        audioStreamIndex = 2,
    ),
    Route.BookReader("book-001"),
    // settings (+ every highlight-carrying settings route)
    Route.Settings,
    Route.ServerManagement(highlightSettingId = "server_management"),
    Route.UserManagement(highlightSettingId = "user_management"),
    Route.SeerrSettings(),
    Route.AppearanceSettings(),
    // ADR-0017 appearance leaves (theme / library views / detail screen /
    // navigation & haptics)
    Route.ThemeSettings(),
    Route.LibraryDisplaySettings(),
    Route.MediaTagSettings(),
    Route.DetailDisplaySettings(),
    Route.NavigationDisplaySettings(),
    Route.HomeSettings(),
    // ADR-0017 home leaves (home display / rows & layout / cards & badges)
    Route.HomeDisplaySettings(),
    Route.HomeRowsSettings(),
    Route.HomeCardsSettings(),
    Route.PinnedHomeSections(),
    Route.HomeLayoutPresets(),
    Route.LibraryHomeSections(),
    Route.MyMediaHidden,
    Route.DiscoverRows(),
    Route.DiscoverRowEditor(rowId = "row-1"),
    Route.PlaybackSettings(),
    // ADR-0017 playback leaves (basics / controls & gestures / player
    // chrome / video & transcoding / player engines / skipping &
    // segments / syncplay & casting / live TV & DVR)
    Route.PlaybackBasics(),
    Route.PlaybackControls(),
    Route.PlayerChromeSettings(),
    Route.PlaybackVideoQuality(),
    Route.PlayerEngineSettings(),
    Route.MediaSegmentSettings(),
    Route.SyncPlayCastingSettings(),
    Route.LiveTvDvrSettings(),
    Route.PerformanceSettings(),
    Route.InputBindings,
    Route.AudioSettings(),
    Route.LanguageSettings(),
    Route.NotificationSettings(),
    Route.StorageSettings(),
    Route.DownloadsSettings(),
    Route.SecuritySettings(),
    Route.PrivacyData(),
    Route.BackupSettings(),
    Route.RestoreWizard(uri = "content://media/document/backup.json"),
    Route.ExperimentalSettings(),
    Route.FactoryReset(),
    Route.Integrations(),
    Route.ArrSettings(),
    Route.SubtitleProviderSettings(),
    // ADR-0017 root-leak screens: the capability-gated Ambient screen
    // (screensaver + idle-ambient merged) and the companion-plugin
    // entrance screen.
    Route.AmbientSettings(),
    Route.JellyPlayPluginSettings(),
    // JellyPlay companion-plugin screens (ADR 0010) — reached from the
    // Settings root's capability-gated entries, no classification flags.
    Route.JellyPlayMessages,
    Route.JellyPlaySync,
    Route.JellyPlayUserRatings,
    Route.JellyPlayYourWatching,
    // music
    Route.MusicBrowse,
    Route.Artists,
    Route.Albums,
    Route.Tracks,
    Route.Genres,
    Route.ArtistDetail("artist-1"),
    Route.AlbumDetail("album-002"),
    Route.SmartPlaylists,
    Route.SmartPlaylistDetail("sp-005"),
    Route.MoodPlaylists,
    Route.MoodPlaylistDetail("mp-006"),
    Route.Playlists,
    Route.GenreDetail("genre-1", "Action"),
    // live tv
    Route.LiveTv,
    Route.ChannelDetail("channel-1", "Channel 1"),
    // admin
    Route.AdminDashboard,
    Route.AdminBackups,
    Route.ScheduledTasks,
    Route.Devices,
    Route.Logs,
    Route.JellyPlayTranscodes,
    Route.JellyPlayAnalytics,
    Route.UserStatistics,
    Route.UserStatisticsDetail("user-1"),
    Route.Users,
    Route.UserDetail("user-1"),
    Route.StaleMedia,
    Route.WatchedMediaCleanup,
    Route.Plugins,
    Route.PluginDetail("plugin-1", "Plugin"),
    Route.PluginConfig("plugin-1", "Plugin"),
    // misc
    Route.Downloads,
    Route.OfflineLibrary,
    Route.Onboarding,
    Route.SyncPlay,
    Route.Newsletter,
    Route.NewsletterSectionList("new"),
    Route.Favorites,
    Route.PhotoAlbum("parent-1", "Photos"),
    Route.PhotoViewer("item-1", "parent-1"),
    Route.About,
    Route.WhatsNew,
    Route.Licenses,
    Route.WatchProgressHeatmap,
    Route.ReadingStats,
    Route.Requests,
    Route.ActivityFeed,
    Route.CatchUp,
    Route.LeavingSoon,
    Route.VideoBookmarks,
    Route.AdminHiddenContent,
    Route.AdminMaintenance,
    Route.AdminCatchUp,
    Route.AdminWhatsNew,
    Route.AdminUsageStats,
    Route.AdminSeerrAutomations,
    Route.SeerrDiscover(),
    Route.ArrQueue,
    Route.UpcomingCalendar,
    Route.Shortcuts,
    Route.ShortcutsCustomize(),
    Route.SubtitleTester,
    Route.NextUpExcluded,
    Route.LocalLibrary,
    Route.LocalSeriesDetail("series-1"),
    Route.LocalLibrarySettings,
)
