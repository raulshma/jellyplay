# Offline downloads

Going on a flight? Commuting on a subway? JellyPlay's offline download
manager lets you take your Jellyfin library on the go — movies, TV
series, music, and more — and plays it back with zero network.

> This document describes both the **user-facing feature** (how to
> download, configure, and play offline) and the **architecture under
> the hood** (engine, storage layout, and the watch-progress sync
> outbox). Jump to [Under the hood](#under-the-hood) for internals.

## Feature overview

- 📥 **WorkManager-backed queue** — downloads survive app kills, device
  reboots, and OS-imposed background limits. Each download is a unique
  `OneTimeWorkRequest`, so re-enqueueing is idempotent.
- ⏸️ **Pause / resume / retry** — long-press a download in the queue to
  pause, resume, restart, move to front, or cancel.
- 🔁 **HTTP Range resumption** — single-connection downloads resume
  exactly where they left off via `Range:` requests, no wasted bandwidth.
- ⚡ **Multi-connection transfers** — large files (>2 MiB) are split into
  parallel byte-range chunks for faster throughput on fast links.
- 📊 **Foreground notification** — a persistent notification shows live
  progress, download speed, and ETA from the Android notification shade.
- 📚 **Offline library browser** — downloaded content is mirrored into a
  dedicated **Offline Library**, fully browsable without your server.
- 🧩 **Downloads in the normal UI** — downloads live inside the regular
  home and library too: a long-press on any card offers **Download** (or
  **Remove download** once downloaded), and the library's **Downloaded**
  filter serves the grid straight from the local store. See
  [Browsing downloads inline](#browsing-downloads-inline).
- 📺 **Series & episode selection** — download single episodes, full
  seasons, or entire series; JellyPlay pre-calculates storage needs.
- 🎵 **Playlist downloads** — download a whole playlist (or a picked
  subset of it) through one checklist sheet; the saved offline copy is
  the playlist itself. See
  [How to download a playlist](#how-to-download-a-playlist).
- 🔁 **Smart auto-downloads** — optionally fetch new episodes of series
  you've downloaded or armed (by hand or from Sonarr), on a periodic
  schedule, instantly or after asking you.
- 🔄 **Watch-progress sync outbox** — playback position, start/stop,
  played/unplayed state, favorite flips, and book reading positions are
  captured offline and drained back to your
  server the next time you're online.
- 🔁 **Freshness resync** — detect when a download's metadata, artwork,
  subtitles, trickplay, or intro/outro segments have changed server-side and
  refresh just those artifacts (no full re-download). A force-resync lets you
  pick exactly which items and which data categories to refresh. See
  [Keeping downloads fresh](#keeping-downloads-fresh-resync).
- 🎡 **Download rings** _(companion plugin, arr-bridge)_ — when the
  JellyPlay server plugin brokers your Radarr/Sonarr servers, titles
  still downloading server-side show a live progress ring on their
  Home/library posters and detail hero. (These are server-side *arr
  downloads, not offline downloads.)
- 🔒 **App-private storage** — media is kept in Android's per-app sandbox
  and is wiped on uninstall. See [Security note](#security-note) for
  what is and isn't encrypted.

## How to download a movie

1. Open any movie in JellyPlay
2. Tap the **Download** icon (or kebab menu → **Download**)
3. Choose a quality (see [Download qualities](#download-qualities))
4. Confirm — JellyPlay checks free storage and warns on metered networks
   if the file exceeds your cellular-download threshold

The movie appears in **Downloads** with a progress badge, and in
**Offline Library** once complete.

## How to download a playlist

1. Open a playlist and tap **Download** (the action row beside **Play**,
   or the kebab menu)
2. The **Download playlist** sheet lists every entry as a checklist —
   downloaded entries are locked, **Select all / Deselect all** flip the
   set, and new entries are selected by default as the list finishes
   loading
3. Pick a quality; JellyPlay estimates the total size per quality and
   blocks the confirm button while the estimate exceeds your free storage
4. Tap **Download (N)** — the metered-network warning applies to the batch
   total

The selection only narrows what gets queued: the offline copy that is
saved always contains **every** entry in order, so the downloaded playlist
is the playlist. A downloaded playlist opens offline from that copy
(read-only — changes need the server), its offline **Play** queues only
the downloaded entries, and undownloaded rows read "Not downloaded". Its
kebab menu gains **Delete downloads**, which removes every entry's file
after confirmation. Downloaded playlists show up in the Downloads queue,
in the offline home, and in the library's **Playlists** tab while offline.

## How to download a TV series

1. Open any series detail page
2. Tap **Download**
3. Pick **Entire series**, **Specific seasons**, or **Specific episodes**
   (tri-state season checkboxes + per-episode checkboxes, with
   select-all / deselect-all)
4. JellyPlay shows an estimated storage size before you confirm
5. Tap confirm to queue

Each episode is queued as a separate download (up to 4 resolve
concurrently), so you can watch the first one while the rest continue
downloading.

## Browsing downloads inline

Downloads are not confined to the dedicated screens — the long-press
quick-action menu is download-aware across the app: Home, the library
grid, favorites, search, studio / collection / person detail, the
media-detail rows, and the Offline Library itself.

- **Long-press any movie / episode / music track / series** and tap
  **Download**: single-stream items start immediately at your default
  quality, with a "Download started" confirmation. Once an item is
  downloaded, the same menu flips to **Remove download**, which deletes
  the local copy (server untouched) after a confirmation dialog. Series
  removal is the one place hosts differ: a Home series card opens the
  episode-selection delete sheet, while every other surface — the library
  grid included — confirms once and deletes the whole series download.
- **Series downloads** keep their season/episode selection sheet: on Home
  the sheet is presented right where you are, and a Library card routes to
  the detail screen with the sheet pre-opened. On every other surface
  (favorites, search, studio / collection / person detail, media-detail
  rows), a series — or any item whose flow needs the detail screen —
  simply opens its detail screen, and you tap **Download** there; the
  sheet isn't pre-opened.
- **Library → Downloaded filter** — the pinned filter row has a one-tap
  **Downloaded** chip. While active, the grid is served from the on-device
  offline store instead of the server: it's instant, composes with the other
  filters (type, genre, year, rating, played status, sort), and hides the
  Tags dimension, which has no offline copy. Membership is matched against
  the library folder saved on each download, so downloads from multi-folder
  libraries may not appear until they're re-synced. The **Playlists** tab is
  the exception: playlists aren't parented to that view on the server, so the
  tab lists downloaded playlists by type instead.
- **Library while offline** — going offline (manually or on network loss)
  auto-applies the Downloaded filter: the grid switches to the on-device
  store, the chip renders pinned on, and your real filters are kept
  untouched so going back online restores the exact view you had.

The dedicated **Downloads** queue and **Offline Library** screens remain the
power surfaces: transfer control, storage summary, music browsing, and
per-item resync live there. Removing a download from the Offline Library
grid asks for the same confirmation first.

### Auto-download new episodes

**Settings → Downloads → Auto-Download New Episodes** decides what happens
when a series you've downloaded gets new episodes. It is a three-way
choice, not a toggle:

| Mode | Behavior |
| ---- | -------- |
| **Never** (default) | Nothing is fetched automatically. |
| **Instantly** | Every ~6 hours JellyPlay checks armed series for new episodes and queues them — subject to your Wi-Fi-only and schedule settings. |
| **Ask before download** | The same periodic pass runs, but new episodes land in a **New episodes ready to download** card on the Downloads screen instead of the queue. Download items one by one, tap **Download all**, or **Dismiss** — a dismissed prompt is remembered and not asked again. On Android the card is accompanied by a notification; desktop keeps it in-app. |

The mode is global; each series can override it from the series download
sheet's **Default / Instant / Ask / Never** policy chip (**Default** clears
the override).

**Arm a series without downloading anything.** A series only enters the
periodic check once it's *armed* — downloading anything arms it, and you
can also arm directly:

- **From the Downloads screen** — the armed-series list has an
  **Arm a series** picker: search your library for a series and tap it.
  JellyPlay then keeps checking that series for new episodes even with
  zero downloaded episodes. Picking a series you previously stopped
  re-arms it.
- **From the series page** — the download sheet has an explicit
  **Auto-download** action beside the quality and season pickers. It
  also re-arms a stopped series (a stopped series shows the action
  again instead of an "armed" confirmation).

A series you've never downloaded or watched an episode of starts at the
beginning: the check queues its first episodes (up to your lookahead
count), not nothing — so arming from Sonarr or the picker really does
start downloading without a hand-download first.

**Auto-Arm Series Tracked in Sonarr** — **Settings → Downloads** has an opt-in row that arms every series your Sonarr instances
monitor *and* your Jellyfin library actually contains (matched by TVDB
id), so new episodes start downloading as they air without you ever
downloading one by hand. The match runs inside the same periodic pass,
is add-only (it never un-arms or overrides anything you set yourself),
and skips itself silently when a server can't be reached. Sonarr only —
movies are not covered.

**Stop auto-download** (the armed list's stop button) doesn't erase the
series: it leaves an explicit "never" marker, so the series stays
listed with its button flipped to **Auto-download** — tap that to
re-arm. The marker survives list cleanups: deleting a stopped series'
last downloaded episode won't let Sonarr arming re-arm something you
deliberately stopped. Arms are device-local, like downloads themselves:
arming on one device says nothing about your other devices.

**How much auto-download keeps** — the rest of the auto-download group on
**Settings → Downloads** bounds the passes:

| Setting | Default | Notes |
| ------- | ------- | ----- |
| **Download Lookahead** | 3 | Episodes kept ahead of the newest watched or downloaded one (0–10; 0 turns fetching off) |
| **Max Downloads Per Check** | 0 (unlimited) | Cap on new downloads per pass (0–50) |
| **Keep Downloads For** | Off | Delete *watched* downloads older than 7 / 30 / 90 / 365 days ("1 year"); unwatched downloads are never deleted |
| **Allowed Servers** | All | Auto-download only from the selected servers |
| **Check for New Episodes Now** | — action — | Runs an auto-download pass immediately |
| **Clean Up Downloads Now** | — action — | Runs the keep-downloads-for sweep and reports how many downloads it removed |
| **Auto-delete after watching** | Off | Removes a download as soon as it is fully watched |

## Download qualities

Quality maps to a server-side max-bitrate cap. **Original** requests the
file as-is (direct stream, no transcoding); the others ask Jellyfin to
transcode down to the cap.

| Quality | Max bitrate | Notes |
| ------- | ----------- | ----- |
| **Original** | (none) | Best quality, largest file, no transcoding |
| **1080p** (High) | 8 Mbps | High quality, transcoded if needed |
| **720p** (Medium) | 3 Mbps | Good for tablets |
| **480p** (Low) | 1.5 Mbps | Saves space, ideal for phones on a long flight |

Your chosen quality is a single global preference (**Settings →
Downloads → Download quality**, default **Original**).

## Configuring downloads

Download behaviour lives in **Settings → Downloads**. Storage and
network switches live on the sibling **Settings → Storage & network**
screen, whose tuning rows sit behind that screen's **Advanced settings**
toggle. Defaults are shown below.

### Downloads

| Setting | Default | Notes |
| ------- | ------- | ----- |
| **Download quality** | Original | Global quality cap (Original / 1080p / 720p / 480p) |
| **Smart downloads** | Off | Auto-deletes episodes you've watched ≥95% |
| **Auto-Download New Episodes** | Never | Instantly / Ask before download / Never — see [Auto-download new episodes](#auto-download-new-episodes) |
| **Auto-Arm Series Tracked in Sonarr** | Off | Arms every Sonarr-monitored series in your library for auto-download, even with nothing downloaded (requires a configured Sonarr server; inert without one) |
| **Download schedule** | Off | Restrict downloads to a start–end time window (optionally Wi-Fi-only during the window) |
| **Live Updates** (Android 16+) | Off | Promotes the download-progress notification to the lock screen and status area (ProgressStyle); requires the system Live Updates grant — tap the row to open the Android settings screen. Hidden below Android 16 and on desktop. |
| **Max download storage** | Unlimited (0) | Ceiling of 5/10/20/50 GB on downloaded media; once your downloads reach it, further downloads are refused until you free space |
| **Storage location** | Internal | Internal storage or an app-private external mount (SD card / USB; all detected mounts are listed when present). Android only — desktop has a single volume and always stores under its app-data folder |

### Storage & network

**Storage** opens with a used-space bar split into cache / downloads /
images, **Clear Cache** and **Clear Image Cache**. Five more rows appear
only with **Advanced settings** on:

| Setting | Default | Notes |
| ------- | ------- | ----- |
| **Wi-Fi only** | On | "Downloads only on unmetered networks"; off allows downloads on any network |
| **Connections per download** | 4 | Parallel byte-range streams per file (1/2/4/8/12/16; **capped at 8 effective** at runtime) |
| **Max concurrent downloads** | 3 | How many files transfer at once (1–6) |
| **Auto-delete cache** | On | Clears the cache automatically when storage runs low |
| **Max Cache Size** | Unlimited (0) | Caps the image and HTTP caches at 250/500/1000/2000/5000 MB, or **Disabled** (no cache; applies immediately and wipes the image cache). Every other value applies after a restart |

**Max Cache Size** has two effects. It bounds the transient image and
HTTP caches (applied after a restart), and it doubles as a legacy
pre-flight ceiling on downloaded media: once your downloads total that
many MB, new ones are refused with a "download limit reached" message
until you free space or raise the limit. **Max download storage** is the
GB ceiling for the same check — both are compared against your current
downloaded total before each download is enqueued.

**Network & Offline** is always visible:

| Setting | Default | Notes |
| ------- | ------- | ----- |
| **Manual offline mode** | Off | Force JellyPlay offline until you toggle back |
| **Auto offline** | On | Switch to offline automatically when no usable network is active (an unvalidated / captive-portal network still counts as usable — a LAN server may answer on it) |
| **Adaptive bitrate** | On | Caps the streaming bitrate on metered networks; off means full quality (direct play) |
| **Bandwidth cap** | Unlimited | 1 / 2 / 5 / 10 / 20 Mbps manual ceiling |
| **Cellular streaming quality** | Auto | Preferred quality profile on cellular |
| **Data saver mode** | Off | Lower image resolutions, cellular cap, disables auto-downloads |
| **User data sync** | On | Periodically refreshes favourites / played / progress from the server |

**Network diagnostics** (Advanced settings only) holds the fine-tuning:

| Setting | Default | Notes |
| ------- | ------- | ----- |
| **Cellular download size warning** | Off (0) | Warn before downloading files larger than 100/250/500/1000/2000 MB on a metered network |
| **Network timeouts** | Default | Timeout preset for server requests |
| **Verbose network logging** | Off | Logs request headers (restart to apply) |
| **Metered network behavior** | Warn | Allow connection / warn before streaming / block streaming on a metered connection |

## Managing the queue

Open **Downloads** to see every download and its live state.

**Grouping (gh-175):** an **All / Movies / Series** segmented filter and a
**Recent / Name / Size** sort sit above the list. Downloaded episodes group
into **series** (collapsed by default — tap to expand), with **season
sub-groups** when a series spans more than one downloaded season. Episodes
inside a group always sort by numeric season, then episode number —
downloading E08 before E03 still displays E03 first, and no sort choice
scrambles playback order. Group order follows the active sort; music, books
and unidentified legacy rows stay flat. In selection mode each group header
carries a tri-state checkbox that selects/clears the whole group (collapsed
episodes included), and Select-all covers only what the active filter shows.

**Group header extras (gh-175 follow-up):** a partially downloaded group
shows a `N of M downloaded · size` summary under its title (fully downloaded
groups show the size alone); a header carries the same update-available dot
as its flagged episode rows; and a **Play** button starts the group's next
unwatched episode in playback order (falls back to the first episode when
everything is watched). The chevrons control beside the sort menu expands or
collapses every group at once. Your **filter and sort choice persist** across
app restarts; expansion state stays per-session.

**Status filter & bulk actions:** a second, persisted filter row —
**All / Active / Completed / Failed** — sits beside the type filter
(Active folds pending, queued, downloading, and paused). The app bar's
bulk actions act on the whole visible list: **Pause all**, **Resume all**,
**Cancel all** (with confirmation), and **Retry all failed**; each is
disabled when there is nothing for it to act on. Per row, a **More actions**
menu gathers the state-dependent verbs below, and the storage header shows
a quota bar against your **Max download storage** ceiling.

**Stream instead:** a completed download shows a **Stream** action while the
device is online — it plays the server copy instead of the local file
(useful when the local transfer is broken, you're avoiding storage, or you
prefer the transcoded ladder). Offline the action hides; the global
"Offline playback" playback preference still governs regular Play.

**Download states:** `Pending` → `Queued` → `Downloading` → `Completed`
(or `Paused` / `Failed` / `Cancelled`).

- `Downloading` — active transfer; shows `{downloaded} / {total} · {speed} · {ETA}`
- `Queued` — waiting for a concurrency slot (see Max concurrent downloads)
- `Pending` — waiting to start
- `Paused` — manually paused; resumes from where it stopped
- `Failed` — shows the failure reason (network, storage, server error); retry available
- `Cancelled` — stopped; can be restarted
- `Completed` — finished; play or delete

Per-row actions depend on state: **Pause / Cancel / Lower priority**
(downloading), **Move to front / Cancel** (pending/queued), **Resume /
Cancel** (paused), **Retry** (failed), **Play / Delete** (completed).

## Offline playback

Once a download is complete:

- The item appears in **Offline Library** with full metadata (overview,
  ratings, cast, posters, genres) mirrored from your server
- Tap to play — JellyPlay uses the local copy, no network needed
- All player features work: subtitles, audio tracks, trickplay seeking,
  sync, speed control, chapters (chapter names and timings come from the
  download-time snapshot; chapter thumbnail tiles need network and fall
  back to a placeholder image when offline)
- Resume position and played state are tracked locally and synced back
  to your server later (see [Watch-progress sync](#watch-progress-sync))

JellyPlay sniffs the real container of the saved file (so an MKV saved
with a misleading name still picks the right extractor) and attaches any
bundled offline subtitles and local trickplay sprites automatically.

You can also toggle **Offline mode** manually from the home screen at any
time — useful to force offline playback even when a flaky connection is
available. While offline (manually, or automatically when no usable network
is active), the home screen keeps its normal layout and
shows rows derived from your downloads — Continue Watching, Next Up,
Recently Downloaded, Movies, Series, Music — served entirely from the
on-device store:

- **Continue Watching** lists every downloaded item (movies *and*
  episodes) mid-watch — between 1% and 95% progress — most recently played
  first. Episodes count even though the library grid only shows the series:
  they come from their own episode index.
- **Next Up** lists, for each downloaded series, the first unplayed
  downloaded episode that isn't mid-watch (in-progress episodes stay in
  Continue Watching) in season/episode order, with the series you watched
  most recently first (capped at 20). Strict chronology: an episode isn't
  skipped past just because a later one is downloaded — the row follows the
  same order you'd watch in. It reflects offline watching live: finish an
  episode offline and the next one takes its place immediately.
- Both rows honor your home-screen layout preferences (hide-from-
  Continue-Watching, excluded Next Up series, disabled sections, and the
  merge Continue Watching + Next Up toggle) and the server's Next Up
  tuning (rewatching toggle, day cutoff) is mirrored offline too.

All rows are playable offline and tap through to the offline detail screen.
The hero follows the same rule: it features your downloaded movies and
series with their locally saved artwork (the downloaded poster when no
backdrop was stored), and tapping it opens the offline detail screen. The
music home never shows a hero, online or off. The library follows the same
rule as the rows: its grid auto-filters to your downloads, exactly as if
you'd tapped the **Downloaded** chip yourself.

## Keeping downloads fresh (resync)

A download captures a server snapshot at the moment it finished. Servers
keep changing — artwork gets replaced, metadata is corrected, new subtitle
tracks are added, intro/outro markers get refined. JellyPlay's **resync**
brings a download back in step with the server **without re-downloading the
media file**.

### What gets checked

When you open a downloaded item (or tap **Check all for updates** from the
Downloads screen), JellyPlay compares the server's current state against the
baseline captured at download time, across these axes:

- **Metadata** — overview, cast, ratings, genres, studios, runtime, chapter
  list (watched / favorite flips are deliberately excluded so they don't
  trigger a resync)
- **Artwork** — poster and backdrop (Jellyfin issues a new image tag whenever
  an image is replaced)
- **Subtitles** — the set of deliverable external subtitle tracks
- **Trickplay** — the seek-preview thumbnail grid
- **Segments** — intro / outro / recap skip points *(checked only during a
  resync, not on the proactive open-item check — they change rarely and the
  check avoids an extra round-trip)*

If anything differs, an **update available** badge appears on the item.

### Refreshing an item

- **Sync now** (detail screen) refreshes every changed axis at once.
- **Force resync** (Downloads → resync icon → **Force resync**) lets you pick
  exactly which items and which data categories to refresh, regardless of
  whether a change was detected. Skipped categories keep their existing
  baseline, so a partial sync only clears the badge for what it actually
  refreshed.

### When the media file itself changed

If the server's underlying file changed (different media-source id or size),
a metadata resync can't fix that — JellyPlay surfaces it separately and
offers **Re-download media**, which deletes the stale file and re-downloads
the new one.

### How often it checks

The proactive check is **TTL-gated to once per hour per item**, so opening a
download repeatedly doesn't spam the server. It's also a no-op while offline.
There's no background freshness worker; only items you actually open (or a
manual **Check all for updates**) get re-checked.

## Watch-progress sync

When you watch offline, JellyPlay doesn't just remember your position
locally — it records a stream of playback events to a durable **outbox**
and replays them to your Jellyfin server when connectivity returns.

### What gets captured

Each offline playback session emits events to a `playback_outbox` table:

- `START` / `PROGRESS` / `STOP` — the standard Jellyfin playback-report
  lifecycle (session, position, play method)
- `PLAYED` / `UNPLAYED` — watched-state flips, which mirror Jellyfin's
  server-side "mark played" cascade across a series/season hierarchy
- `FAVORITE` / `UNFAVORITE` — favorite-state flips
- `BOOK_PROGRESS` — book reader positions

Progress events are **coalesced per item** (the latest position wins) so
a long watch session doesn't bloat the outbox. Watched-state flips use a
deterministic id so re-toggling updates the same row in place.

### How it drains

- **On reconnect** — a listener watches both the network status *and*
  the offline-mode flag, and triggers an immediate drain the moment you
  go `Offline → Online` (including when you flip manual offline back on).
- **Background backstop** — a periodic worker (every ~4 hours, when
  connected and not low-battery) drains anything still pending.
- **Manual sync** — the home-screen sync icon lets you tap **Sync now**.
- **Manual offline blocks draining** — while you've forced offline mode,
  the drain worker intentionally no-ops (that's a deliberate choice, not
  a transient failure), so the sync indicator correctly shows
  "will sync when online".

Each event is replayed straight to the Jellyfin API. A persistently
undeliverable event is dead-lettered (flagged and retained, excluded
from the pending count) so the sync indicator can return to "up to
date" instead of spinning forever — progress telemetry after 3 failed
attempts, user-intent flips (watched/favorite) after 10.

### Reconciliation

After pushing your offline progress, JellyPlay fetches a fresh copy of
the item from the server and reconciles the local row using a
"latest-wins" rule:

- If the server says **played**, the local row is marked played.
- If you marked something **played offline** but the server says
  unplayed, the unplayed state cascades back down.
- Otherwise the most recent activity (by timestamp) wins — fixing the
  classic "watched half offline, finished online, resume got stuck at
  50%" case.

A successfully delivered STOP also clears redundant telemetry for that
item while preserving any pending played/unplayed flip.

### Where you see it

A **sync status icon** appears on the home top bar whenever there are
pending events: a count badge with a refresh icon that spins while a
drain is in progress. Tapping it opens the **Sync details sheet**, which
lists each pending item (with poster, title, event type, position, and
age) and offers a **Sync now** button (disabled while offline).

## Storage

### Where downloads live

Storage location is set in **Settings → Downloads → Storage location**.

| Location | Video | Audio | Books |
| -------- | ----- | ----- | ----- |
| **Internal** (default) | `<app internal>/downloads/` | `<app internal>/downloads/music/` | `<app internal>/downloads/books/` |
| **External** (SD card / USB) | `<app external>/Movies/` | `<app external>/Music/` | `<app external>/Documents/` |

In both cases the directory is **app-private** (not visible to other
apps, excluded from the media scanner, wiped on uninstall). On internal
storage this is under `/data/data/com.raulshma.jellyplay/files/`; on
external it's under `/Android/data/com.raulshma.jellyplay/files/`. JellyPlay
requires at least 100 MB free before starting a download.

File names follow `${name}_${downloadId-prefix}.${ext}` — the prefix is
the first 8 characters of the download row's id — and the extension
is the **real container** reported by Jellyfin (defaulting to `mp4` /
`mp3`) — this avoids the historical bug where an MKV stream saved as
`.mp4` silently confused the player's extractor.

### Bundled artifacts

Each download brings more than the media file. Sibling artifacts are
written alongside it so offline playback matches online:

- `trickplay_<itemId>/` — sprite sheets (`trickplay_*.jpg` + `meta.json`) for
  thumbnail seeking
- `subtitles_<itemId>/` — external subtitle files + a `manifest.json` describing
  each track (language, codec, default flag)
- `<itemId>_segments.json` — intro / outro / recap markers
- `${itemId}_poster.jpg` / `${itemId}_backdrop.jpg` — artwork, keyed by
  itemId because all downloads share one flat directory

Artifacts are **scoped per item** (the `_<itemId>` suffix) so downloads
sharing the flat directory never overwrite each other's siblings. A resync
that refreshes an axis overwrites exactly that item's artifact in place; the
writers are idempotent and `downloadExternalSubtitles` clears its dir when no
deliverable tracks remain (mirroring a server-side subtitle removal).

Deleting a download removes the media file and all of its artifacts.

### Security note

Downloaded **media files are stored as plaintext** in app-private
storage — they are **not** encrypted on disk. They rely on Android's
per-app sandbox for isolation. What *is* encrypted is your **Jellyfin
access token**: it's stored encrypted at rest in the app database
(AES-256-GCM, Android Keystore-backed) and only decrypted in memory to
attach the `Authorization: MediaBrowser` header while downloading. If you need
file-level encryption, choose a device with encrypted storage (standard
on modern Android) and rely on the app sandbox.

## Background restrictions

On some manufacturers (Xiaomi, Huawei, OnePlus) Android aggressively
kills background processes. To ensure downloads complete:

- Add JellyPlay to the **protected apps** list in your device's battery
  settings
- Disable **Adaptive battery** for JellyPlay
- Allow **Unrestricted background activity** in **App info → Battery**

The download manager runs as a foreground service, so its notification
should remain visible throughout an active transfer.

## Limitations

| Item | Support | Why |
| ---- | ------- | --- |
| **Movies / TV / music videos** | ✅ | Core use case |
| **Audio-only music** | ✅ | See the [music player guide](./lyrics-music-player.md) |
| **HLS / DASH streams** | ✅ | Direct play, no re-encoding |
| **Live TV** | ❌ | Streaming-only by design |
| **DRM-protected content** | ❌ | Jellyfin doesn't host DRM content |
| **Downloaded filter in multi-folder libraries** | ⚠️ | Library membership is matched per download; nested-folder layouts may need a resync |

## Under the hood

A reference for contributors. The feature spans `shared/core/database`,
`shared/core/model`, `shared/core/data`, and the `shared/feature/downloads` /
`shared/feature/home` / `shared/feature/details` / `shared/feature/settings`
modules, wired by Koin (the WorkManager download workers stay in the
Android-only `core/data` remainder).

### Engine: custom WorkManager + OkHttp (not ExoPlayer)

JellyPlay does **not** use ExoPlayer's `DownloadService`. It uses a
custom `DownloadWorker` (`CoroutineWorker`) with OkHttp for the byte
transfer, which gives finer control over Range resumption,
multi-connection chunking, and concurrency than the ExoPlayer helper.

- **Per-download unique work** — each download enqueues as
  `OneTimeWorkRequest` under the unique name `"download_$id"` (KEEP
  policy), with a `NetworkType` constraint from the Wi-Fi-only setting
  and an optional schedule-window delay.
- **Concurrency limiter** — a shared `Semaphore`
  (`DownloadConcurrencyLimiter`) sized from **Max concurrent downloads**
  (default 3, clamped 1–6). The `Queued` write happens before the gate; a
  row then waits for a permit already `Queued`, and the permit covers the
  whole transfer choreography — post-QUEUED re-check, `Downloading` write,
  and the transfer body — so at most **Max concurrent downloads** transfers
  run at once (both orchestrators share this gate through
  `DownloadTransferGate`).
- **Single-connection path** — OkHttp `GET` with the `Authorization:
  MediaBrowser` header and a custom `User-Agent`. If resuming (`existingBytes > 0`) it sends
  `Range: bytes=N-` and appends; handles HTTP 416 (stale range → restart
  from 0) and 206 partial content. It polls the DB every ~2 s for
  pause/cancel and updates progress + the foreground notification.
- **Multi-connection path** — when `totalSize > 2 MiB` **and** the
  connections setting is `> 1`, `MultiConnectionDownloadStrategy` splits
  the file into N equal byte ranges and transfers them concurrently into
  one `RandomAccessFile` (seek per chunk). Because scattered-offset
  partials can't be appended to, **any cancel/failure deletes the
  partial and resets bytes to 0** (a single-connection resume would
  otherwise corrupt a gapped file).
- **Connection cap** — the per-file connections setting is clamped to
  `1..8` at runtime, so selecting 12/16 in the UI is effectively 8.
- **Shared HTTP client** — a pre-tuned `@Named("download")`
  `OkHttpClient` (connect 30 s, read 60 s, write 30 s) is shared rather
  than cloned per call.

### Orchestration layer

- **`DownloadIntake`** — the single feature-facing entry point.
  `start(detail, maxBitrate)` handles a single item; `startSeries(...)`
  handles a batch. It owns the full "artifact bundle recipe" so no call
  site re-implements it.
- **`DownloadDelegate`** — builds a `DownloadRequest` (resolves the
  stream URL, applies the quality bitrate cap), starts the transfer, and
  bundles all offline artifacts (images, trickplay, subtitles, segments,
  metadata).
- **`DownloadRepository`** — the low-level lifecycle + status API
  (`startDownload`, `cancel/pause/resume/retry/delete`,
  `setDownloadPriority`, `enqueueDownload`) and artifact writers. Series
  downloads resolve per-episode URLs under a `Semaphore(4)` and fan out.
- **`OfflineRepository`** — the read side of the offline library,
  joining `offline_media` with live `downloads` rows so each item carries
  current path/status/progress. Also owns offline-side progress and
  played-state writes.
- **`OfflineModeManager`** — a lifecycle observer that derives
  `OfflineMode` (`ONLINE` / `OFFLINE_MANUAL` / `OFFLINE_AUTO`) by
  combining the manual toggle, the auto toggle, and `NetworkMonitor`
  (an active internet-capable network counts as reachable even when
  unvalidated — a LAN Jellyfin server may answer on it; only the absence
  of a usable network engages the auto rule).

### Persistence (Room)

A single `JellyPlayDatabase` (v65; the migration ladder lives in
`Migrations25To45`, `Migrations46To56`, `Migration56To57`,
`Migration57To58`, `Migration58To59`, `Migration59To60`, and
`Migration60To61` through `Migration64To65`) holds five relevant tables:

- **`downloads`** — live transfer state (path, url, sizes, status,
  speed, priority, error, container, series/season linkage). Indexed
  `(status, priority, createdAt)` for queue ordering. Includes a
  cold-start recovery projection and a fast auto-download episode query.
- **`offline_media`** — identity plus the browsable offline metadata
  mirror (overview, ratings, genres, studios, tagline, posters, blurHash)
  and rich-metadata JSON blobs persisted at download time (cast,
  provider ids, external urls, chapter list). Rich columns are nullable so
  rows downloaded before a column existed degrade gracefully until
  re-download.
- **`playback_state`** — playback progress and watched/favorite state per
  item (`playbackPositionTicks`, `playedPercentage`, `isPlayed`,
  `isFavorite`, `lastPlayedDate`), read through the
  `OfflineMediaWithPlayback` LEFT JOIN. `applyPlayedStateToHierarchy`
  cascades a played / unplayed flip across an item and its whole
  series/season hierarchy in one query, mirroring Jellyfin's server-side
  behavior.
- **`sync_baseline`** — the **freshness-resync baseline + result flags**,
  split out of the historical `offline_media` row so a metadata re-persist
  can't clobber them (`syncedPosterTag`, `syncedBackdropTag`,
  `syncedMetadataSignature`, `syncedSubtitleSignature`,
  `syncedTrickplaySignature`, `syncedSegmentsSignature`,
  `syncedMediaSourceId`, `syncedMediaSizeBytes`, `lastSyncedAt`,
  `syncUpdateAvailable`, `syncMediaChanged`, `syncChecking`, `syncError`,
  plus per-axis change flags and a failed-subtitle pending-retry flag).
- **`playback_outbox`** — the offline telemetry queue drained by
  `PlaybackOutboxDrainer`.

### Sync outbox internals

- **Capture** — `PlaybackRepositoryImpl` enqueues to the outbox whenever
  it's offline (or hits a transient HTTP failure) while reporting
  start/progress/stop, and when marking played/unplayed.
- **Drain** — `PlaybackOutboxDrainer` (invoked by `PlaybackSyncWorker`)
  replays entries oldest-first
  directly through the API client (bypassing the repository to avoid
  re-enqueuing). Telemetry dead-letters after 3 attempts, user-intent
  flips after 10.
- **Reconciliation** — `reconcileOfflineRow` pulls a fresh server item
  after a push and applies latest-wins by ISO timestamp.
- **Triggers** — `PlaybackSyncReconnectListener` enqueues an immediate
  drain on `Offline → Online` transitions (watching both network and
  offline-mode signals); `PlaybackSyncScheduler` provides the periodic
  backstop and a manual `enqueueNow()`.

### Freshness & resync

A two-layer split keeps the freshness rules testable and the I/O isolated:

- **`OfflineSyncComparator`** (`shared/core/data/.../sync`) — the pure, side-effect-free
  decision layer. It computes deterministic **content-hash signatures** for each
  resync axis (metadata, subtitles, trickplay, segments) from a `MediaDetail`,
  captures a `SyncBaseline`, and diffs a fresh fetch against it. No I/O here —
  network, DB, and disk live one layer up.
- **`OfflineSyncManager`** (`shared/core/data/.../sync`) — the orchestrator that moves
  data between the network (`MediaRepository`, `PlaybackRepository`), the DAO
  (`OfflineMediaDao`), and the artifact writers (`OfflineDownloadWriter`). Owns
  the TTL gate, the offline short-circuit, batch progress, and the partial-sync
  baseline merge.

**Signatures, not version tags.** Jellyfin exposes no etag/version/count for
these artifacts, so every axis is a content hash: metadata is a SHA-256 over
the user-facing fields (excluding `UserData` so a watched flip elsewhere can't
trigger a resync); subtitles hash the deliverable SUBTITLE streams; trickplay
folds the tile-grid fields (bandwidth-insensitive, since a quality-only change
doesn't invalidate the tiles); segments hash the typed `(start, end)` list.

**TTL gate.** `checkForUpdates` is a no-op network-wise when `lastSyncedAt` is
within `SYNC_TTL_MS` (1 hour) or the device is offline, so the on-entry check
an offline detail screen fires is effectively free most of the time.

**Baseline seeding + first-contact guard.** The poster/backdrop tags and the
metadata/subtitle/trickplay signatures are seeded at download time (all
derived free from `MediaDetail`; the whole baseline seeds once, when no row
exists yet or its metadata signature is missing); the segments signature
seeds on the first segments resync (segments aren't part of `MediaDetail`).
An empty signature means "never recorded" and never flags a spurious change —
so a pre-feature row or a not-yet-synced axis degrades to first-contact
seeding rather than a false "update available". The same rule absorbs
signature-payload format changes: when a release changes a signature's inputs
(v51 added chapters to the metadata hash), its migration retires the stored
values and resets what the retired comparison left behind, so the format
change reads as a one-time silent re-seed instead of a stale badge. The full
rationale lives with `MIGRATION_50_51` in `core/database`.

**Composite badge.** The DB stores one coarse `syncUpdateAvailable` flag for the
metadata/images/subtitles/trickplay/segments axes (the per-axis split lives
only in the in-memory `ResyncCheckResult`), so the badge renders from the DB
with no network. `mediaFileChanged` is a separate flag because a resync can't
fix it — it routes through the delete + re-download path.

**Partial sync.** `ResyncOptions` selects which categories to refresh. A
partial sync blends synced-fresh values with retained (skipped-category) values
via `mergePartial`, then re-runs the comparator against that effective baseline
so the update-available flag clears only for the synced categories.

**Segments cache.** A force-resync busts the 5-minute in-memory `segmentsCache`
(`PlaybackRepositoryImpl`) before refreshing, so the axis sees current server
state instead of a recently cached snapshot. The writer fetches fresh; the
manager re-reads (cache hit) for the signature — one network call total.

**Process-death recovery.** The manager clears stale `syncChecking` markers on
construction so a check interrupted by process death doesn't render as a stuck
"checking…" badge forever.

### UI layer

- **`shared/feature/details`** — **one** `MediaDetailScreen` renders detail for
  online, remote-with-attached-download, and local/offline/fallback items.
  `MediaDetailProvider` (in `shared/core/data`) owns the remote/local source decision,
  the source-dependent read graph (detail, seasons/episodes via the shared
  `EpisodeCatalogue`, album children, local subtitles, local artwork), the
  reactive download/sync attachment, and a compact capability set. `DetailViewModel`
  consumes the provider, drives remote-only discovery (Seerr, ARR, theme music,
  similar/collection, playlists), and owns all write actions (watched/favorite,
  download lifecycle: delete/resync/re-download, per-episode and whole-season
  batch delete). Download/sync presentation (`DownloadInfoCard`,
  `WatchProgressSection`, `SyncUpdateBanner`, `ResyncSheet`, plus
  `DeleteDownloadedEpisodesSheet` from `shared/core/ui`) and a manifest-backed
  local subtitle selector
  live here, gated by capability/attachment so they also serve a remote item with
  a completed download. The `DownloadPickerSheet` (quality / season / episode
  selection) initiates downloads; `DetailViewModel` performs the cellular-warning check and
  calls `DownloadIntake`.
- **`shared/feature/downloads`** — reserved for download **queue** and **offline-library**
  management: `DownloadsScreen` (grouped queue — All/Movies/Series type filter,
  Recent/Name/Size sort (both persisted), series/season groups with numeric season→episode
  ordering, tri-state group selection, header size/progress summaries, update dots,
  expand/collapse-all, group Play (next unwatched), per-row actions including
  Stream-instead-when-online, the storage header with a quota bar against
  `max_download_storage_gb`, the
  freshness-resync appbar action with a batch check + `DownloadsResyncSheet`, and the granular
  per-item / per-category `ForceResyncSheet`) and `OfflineLibraryScreen`
  (grid with search/sort/filter — the Videos tab split into Movies + Series
  tabs (gh-175) — + storage header; series cards badge their downloaded
  episode count). Both drill into
  `Route.MediaDetail(id)` — there is no longer a separate offline detail or series
  screen.
- **`shared/feature/home`** — the `SyncStatusIcon` + `SyncDetailsSheet` that
  surface pending playback-sync events.
- **`shared/feature/settings`** — `DownloadsSettingsScreen` exposes the
  download preferences (quality, smart auto-downloads, schedule, storage
  cap/location); `StorageSettingsScreen` exposes the storage & network
  preferences behind its Advanced settings gate.

## Next steps

- 📺 [Set up JellyPlay on your TV →](./android-tv-setup.md)
- 🎵 [Download music for offline listening →](./lyrics-music-player.md)
