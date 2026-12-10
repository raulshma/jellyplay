# SyncPlay watch parties

[SyncPlay](https://jellyfin.org/docs/general/server/sync-play) is Jellyfin's
built-in feature for watching media in perfect sync with friends and
family, no matter where they are. JellyPlay has first-class SyncPlay
support, including speed/skip correction to keep everyone's playback
frame-aligned.

## What is SyncPlay?

SyncPlay synchronises the position and play state of multiple Jellyfin
clients so that everyone watches the same thing at the same time. Even
with network jitter, JellyPlay uses **server-time synchronization** and
intelligently adjusts playback speed or performs tiny skip-to-sync
corrections to keep the group aligned.

Think "Discord watch party" but built into your media server — no
accounts, no extra service, no cloud.

## Requirements

- A Jellyfin server with SyncPlay enabled (JellyPlay targets 10.x and
  12.x servers)
- All participants must be connected to the same Jellyfin server with
  SyncPlay enabled
- Each participant has their own JellyPlay install (or any other
  SyncPlay-compatible client)
- All users need access to the same media item

## Starting a watch party

### As the host

Fastest way: on any movie/episode detail page, open the ⋯ menu and tap
**Start watch party**. JellyPlay creates a group named after the item,
seeds the queue with it, and opens the player — no playback needed
first, no name prompt. (Hidden on playlists, and when you're offline.)

Alternatively, open **SyncPlay** from the navigation rail/shortcuts to
create a named group or browse/join existing ones. Inside the player,
the SyncPlay pill appears once you're already in a group and opens the
group controls.

### Inviting friends

The group appears in every participant's SyncPlay group list, so
friends can join by tapping **Join** on the group's card. There's no
invite link. (On desktop, Discord Rich Presence can carry a Join
button from a friend's JellyPlay presence.)

## Joining a watch party

### As a guest

1. Open **SyncPlay** from the navigation rail/shortcuts
2. Tap **Join** on the host's group card
3. JellyPlay buffers the media and starts playback in sync

Depending on your settings (see below), joining can also happen
automatically.

### Auto-accept invites (optional)

If your friends start parties often, turn on **Auto-accept invites**
under **Settings → Playback → SyncPlay & casting**. With it on, opening
the SyncPlay screen joins the first active group automatically (only
while you're in no group). Set **Join Behavior** to **Never Join** to
block joining entirely — even manual taps.

## Sync correction

If someone's network drops a packet, JellyPlay uses two correction
strategies:

| Strategy | When used | Visible to the viewer? |
| -------- | --------- | ---------------------- |
| **Speed-to-sync** | Drift between 60 ms and 400 ms | Briefly plays faster or slower to close the gap |
| **Skip-to-sync** | Drift over 400 ms | A small seek to the corrected timestamp |

Correction only kicks in once drift reaches your **Sync Tolerance**
(default 100 ms): under 60 ms is ignored, 60–400 ms drift is closed by
briefly speeding up/slowing down, and drift over 400 ms seeks straight
to the group position.

## SyncPlay settings

SyncPlay options live in **Settings → Playback → SyncPlay & casting**:

- **Join behavior** — Always Ask (default), or Never Join (blocks even
  manual taps)
- **Sync tolerance** — how far drift may wander before correction:
  50 / 100 (default) / 200 / 300 / 500 / 1000 ms
- **Auto-accept invites** — off by default; see above

## Group settings

From the group controls (standalone SyncPlay screen or the in-player
SyncPlay sheet), anyone in the group can set:

- **Repeat** — none / one / all
- **Shuffle** — sorted or shuffled queue order
- **Play/pause/stop for everyone** — any member's play/pause in the
  sheet sends a group pause/unpause; starting playback while the group
  is paused also resumes everyone
- **Ignore Wait** (in-player sheet) — don't pause the group for someone
  who's buffering

## Good to know

- On Android, the player opens automatically, app-wide, when a group
  you've joined starts playing.
- If the connection drops mid-party, JellyPlay re-joins your group
  automatically on reconnect.
- On home/detail screens a chip can show a party already playing the
  title you're viewing, letting you jump straight in.

## What works and what doesn't

| Feature | SyncPlay support |
| ------- | ---------------- |
| Movies, TV episodes, music videos | ✅ |
| Live TV | ❌ (server-side: one stream only) |
| Recorded DVR content | ✅ |
| Music (audio) | ❌ (server-side: audio SyncPlay not yet supported by Jellyfin) |
| Subtitles | ✅ (each viewer can override their own) |
| Audio tracks | ✅ (independent per viewer) |
| Trickplay thumbnails | ✅ |
| Hardware decoding | ✅ |

## Troubleshooting

| Problem | Fix |
| ------- | --- |
| "Group not found" | The host may have left or the server was restarted. Ask them to start a new group. |
| Cannot start SyncPlay | Verify SyncPlay is enabled on the server and that everyone is on the same server with access to the same item. |
| Frame drops during sync | Check the buffering member first — SyncPlay pauses the group for whoever is buffering (unless Ignore Wait is on); a wired connection or lower stream quality helps more than switching engines. |

## Privacy

SyncPlay runs entirely over your Jellyfin server. JellyPlay does **not**
route any media through third-party services. If your
Jellyfin server is exposed via a reverse proxy, the same rules apply —
your traffic stays on your infrastructure.

## Next steps

- ⬇️ [Set up offline downloads for travel →](./offline-downloads.md)
- 📺 [Install JellyPlay on your TV →](./android-tv-setup.md)
- 🎵 [Explore the music player and synced lyrics →](./lyrics-music-player.md)
