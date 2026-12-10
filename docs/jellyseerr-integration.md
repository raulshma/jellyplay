# Jellyseerr & Overseerr integration

[Jellyseerr](https://github.com/Fallenbagel/jellyseerr) (and its sibling
[Overseerr](https://overseerr.dev/)) is a self-hosted media-request and
discovery manager for Jellyfin, Plex, and Emby. JellyPlay integrates
natively with both, so you can discover, request, and track content
without ever leaving the couch.

## What you get

- 🔍 **Discover** — browse trending, popular, and upcoming movies & TV
  shows in the **Discover hub**, with category/person feeds, a full
  filter sheet, and saved filters
- 🛒 **Request** — request movies and full TV series, or pick specific
  seasons, from inside the app; Seerr routes the request to its
  configured Radarr/Sonarr services (on a detail page you can also
  **Add to Radarr/Sonarr** directly)
- 📊 **Track** — see request status (Pending, Approved, Declined,
  Processing, Partially Available, Available, …) in **Requests**, which
  also has **Coming Soon**, **Issues**, and **History** sections
- 🔔 **Live-ish updates** — while the Requests screen is open, JellyPlay
  polls Seerr every minute, so approvals and the pending badge stay
  current

## Prerequisites

- A running [Jellyseerr](https://github.com/Fallenbagel/jellyseerr) **or**
  [Overseerr](https://overseerr.dev/) instance connected to your Jellyfin
  server

## Step 1 — Get your Seerr API key

Only needed for the **API Key** sign-in method — Jellyfin/Local sign-in
and the via-server bridge (below) need no key. To get one:

1. Open your Seerr / Overseerr web UI in a browser
2. Sign in as an admin
3. Go to **Settings → General → API Key** (Overseerr) or
   **Settings → Users → (your user) → Jellyseerr API Key**
4. Copy the key

## Step 2 — Connect Seerr in JellyPlay

1. Open **Settings → Integrations → Seerr Integration** (the **Seerr
   Settings** leaf)
2. Choose how to connect:
   - **Direct connection** (default): enter your **Seerr server URL**
     (e.g. `http://192.168.1.100:5055`), pick **API Key**, **Jellyfin**,
     or **Local** sign-in, enter the matching credentials, and tap
     **Test Connection** (or **Sign In**). JellyPlay shows the connected
     server's version so you can confirm you're talking to the right
     instance.
   - **Via JellyPlay server** (shown only when your server runs the
     [JellyPlay companion plugin](./jellyplay-plugin.md) with the Seerr
     bridge): select it and **Link with Quick Connect** — the plugin
     brokers your Seerr session server-side, so no Seerr key ever lives
     on the device.
3. Once connected, turn on **Enable Seerr Integration** and the feature
   toggles in the **Integration Features** group (Advanced Discover,
   search integration, report button, and friends). Those groups stay
   hidden until a connection succeeds.

## Step 3 — Configure regions

The **Content Regions** group sits in the same **Seerr Settings** leaf
and also appears only once connected:

1. Pick your **Streaming region** — drives watch-provider availability
   on Seerr detail pages
2. Pick your **Discover region** — drives the discover feeds

Both default to US.

## Step 4 — Request a movie

There are three ways to request content:

### A) From the Home discover rows and the Discover hub

1. Open the **Home** screen and browse the **Trending**, **Popular**, or
   **Upcoming** rows (enable **Advanced Discover** under
   **Settings → Integrations → Seerr Integration → Integration Features**),
   or open the standalone **Discover hub** from the compass on the
   Requests screen
2. Tap any poster to open its **Seerr detail page**
3. Tap **Request** — choose destination server, quality profile, root
   folder and tags (and seasons for TV) — and confirm
4. Status updates appear in **Requests → My Requests**

### B) From search

1. Search for any movie or TV show
2. Seerr hits appear as cards beside your library results (when Search
   Integration is on)
3. Tap a card for its Seerr page, or use its request action to open the
   request sheet (server, profile, folder, seasons)

### C) From a media detail page

From a library title, request related unavailable titles from its
**Seerr Recommendations** / **Seerr Similar** rows when those are enabled
under Integration Features. (Library details also carry an opt-in
**Report Issue** button — off by default.)

## TV show requests

When requesting a TV show, JellyPlay shows a season picker with an
**All seasons** switch plus per-season checkboxes — leave the switch on
for everything, or turn it off and tick exactly the seasons you want.
(Unless **One Season at a Time** is enabled in Seerr settings, which
limits partial requests to a single season.)

## Status badges

Search and discover cards carry a single-glyph Seerr badge:

| Badge | Meaning |
| ----- | ------- |
| ✓ Available | Already in your Jellyfin library |
| ⟳ Processing | Approved and downloading via Radarr/Sonarr |
| ⏳ Pending | Request submitted, awaiting admin approval |
| → Requested | You (or someone) already requested it |

The **Requests** list uses fuller status chips — Pending, Approved,
Declined, Failed, Processing, Partially Available, Available,
Blocklisted.

## Requests, queues, calendar, and \*arr

Seerr hands approved requests to its Radarr/Sonarr services; JellyPlay
can also talk to those services more directly:

- **Activity Queue** (Activity & Insights quick link) manages the
  Radarr/Sonarr queues — delete (remove / remove+search /
  blocklist+search, incl. bulk), Grab, force-Import, and a per-row
  release search sheet. Per-series/per-movie **Manage** screens on
  detail pages handle episode-file delete & re-download and monitor
  toggles.
- **Upcoming releases calendar** merges Radarr/Sonarr release dates
  (Day/Week/Month/Agenda views; AND/OR tag filters), and via the
  companion plugin's *arr bridge also **Shoko** anime episodes. Its
  preferences live on the calendar screen itself — there is no calendar
  settings leaf.
- Servers are resolved in this order: plugin-brokered servers (companion
  plugin *arr bridge, keys stay on the server), manual servers
  (**Settings → Integrations → Radarr / Sonarr**), then
  Seerr-discovered servers (needs a Seerr **admin** account). At least
  one configured Radarr/Sonarr enables the queue, calendar, and
  download-progress features; with none, those screens show a
  "no servers" state. **Bazarr** (configured server-side in the plugin)
  appears as "Open in Bazarr" links on detail pages.
- Server admins also get a **Seerr Automations** screen in the admin
  dashboard (companion plugin): a Jellyfin↔Seerr permission audit plus
  one-tap **Import users** and **Sync watchlist**.

## Troubleshooting

| Problem | Fix |
| ------- | --- |
| "Connection failed" | Verify the URL is reachable from the device. Try `http://` if HTTPS certs are misconfigured. |
| 401 Unauthorized | Re-paste the API key from Seerr (API Key method), or re-sign-in with your Jellyfin/Local credentials. |
| No trending content | Connect Seerr, enable **Seerr Integration** + **Advanced Discover** + the feed toggles, and set regions under **Content Regions**. Feature groups stay hidden until connected. |
| Requests errors | The Requests destination always exists — finish the Seerr connection in **Settings → Integrations → Seerr Integration**. |

## Next steps

- 👯 [Start a SyncPlay watch party with the new content →](./syncplay-guide.md)
- ⬇️ [Set up offline downloads for travel →](./offline-downloads.md)
- 📺 [Install JellyPlay on your TV →](./android-tv-setup.md)
