# JellyPlay Documentation

Welcome to the JellyPlay documentation. These guides cover installation,
configuration, and integrations for [JellyPlay](https://github.com/raulshma/jellyplay),
the modern, open-source **Jellyfin client for Android, Android TV, Fire TV,
and desktop (preview)** built with Kotlin and Jetpack Compose.

## Table of contents

| Guide | Description |
| ----- | ----------- |
| [Setup](./setup.md) | Install JellyPlay on Android phone, Android TV, and Fire TV |
| [Android TV & Fire TV setup](./android-tv-setup.md) | Sideload and configure JellyPlay on the big screen |
| [Jellyseerr integration](./jellyseerr-integration.md) | Request movies & shows from inside the app |
| [JellyPlay companion server plugin](./jellyplay-plugin.md) | The optional server plugin: what it unlocks, install, and how the client integrates |
| [SyncPlay watch parties](./syncplay-guide.md) | Synchronized group playback with friends |
| [Offline downloads](./offline-downloads.md) | Download media for travel and low-connectivity |
| [Music player & synced lyrics](./lyrics-music-player.md) | Get the most out of your music library |
| [Android Auto](./android-auto.md) | Browse and play your music from the car |
| [Book reader](./book-reader.md) | Read comics (CBZ/CBR), PDFs, and EPUB books in-app |
| [Player engines comparison](./player-engines.md) | Choose between ExoPlayer, libmpv, and LibVLC |
| [Playback progress sync](./playback-progress-sync.md) | How watch progress is reported and synced |

## What is JellyPlay?

JellyPlay is a **self-hosted media player for Android, Android TV, Fire TV,
and desktop (preview)**, designed to be the best companion app for your
[Jellyfin](https://jellyfin.org/) server. It is:

- 🪶 **Native** — written in Kotlin and Jetpack Compose from scratch
  (not a web wrapper).
- 📺 **Universal** — one app, every form factor: phones, tablets, foldables,
  Android TV, Amazon Fire TV, and an early desktop build from the same
  Kotlin Multiplatform codebase.
- 🎬 **Multi-engine** — pick between ExoPlayer / Media3, libmpv, and
  LibVLC for video playback.
- 🧩 **Plugin-extensible** — an optional companion server plugin unlocks
  settings sync, Seerr SSO, ratings, custom home rows, and more; JellyPlay
  degrades gracefully without it.
- 🪪 **Open source** — GPL-3.0, no telemetry, no accounts, no ads.

## Need help?

- 💬 [GitHub Discussions](https://github.com/raulshma/jellyplay/discussions)
- 🐛 [Report a bug](https://github.com/raulshma/jellyplay/issues/new/choose)
- 📖 [Jellyfin documentation](https://jellyfin.org/docs/)
