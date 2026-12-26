# Music player & synced lyrics

JellyPlay isn't just for video — the audio player is a first-class
experience for music lovers. From synchronized lyrics to a 10-band
equalizer, here's how to get the most out of your music library.

## Music home

The **Music** home section is a Spotify-style browse experience with:

- **Favorite Artists** — the artists you actually listen to
- **Latest Albums** — newest additions to your music library
- **Recently played** — quick access to what you last streamed
- **Top Rated Albums** — your highest-rated records
- **Favorite Tracks** — the songs you've hearted

Mood and smart playlists live on their own screens, reachable from the
music browse tabs (see below).

To make music your landing experience, pick the **Music** home layout
during onboarding, or adjust your layout anytime under
**Settings → Home**.

## Mood playlists

JellyPlay ships with 10 mood presets that auto-generate from your
library. Moods match on track **genre keywords** plus a minimum
community rating (3.5 stars; Sleep uses 3.0), capped at 50 tracks and
shuffled — they don't analyze tempo, key, energy, or lyrics:

| Mood | What it picks |
| ---- | ------------- |
| 🌟 Happy Vibes | pop / dance / disco / funk / soul / happy… |
| 🌤️ Chill Out | chill / lo-fi / ambient / downtempo / lounge / acoustic… |
| ⚡ Energetic | rock / metal / punk / edm / electronic / dance… |
| 🧠 Deep Focus | classical / ambient / instrumental / soundtrack… (metal/punk excluded) |
| 💪 Workout | hip-hop / trap / edm / rock / metal / pop / dance… |
| 🎵 Melancholy | blues / sad / indie folk / ballad / piano… |
| 💖 Romantic | r&b / soul / romantic / love / ballad / jazz… |
| 🎉 Party Time | pop / dance / hip-hop / disco / funk / house… |
| 🌙 Sleep | ambient / classical / new age / meditation / piano… (rock/metal/hip-hop excluded) |
| 🚗 Late Night Drive | synthwave / indie / alternative / rock / dream pop / shoegaze… |

## Smart playlists

Four ready-made smart playlists ship out of the box — **Top Rated**,
**Recently Added**, **Unplayed Tracks**, and **Favorites** — each built
live from rules like genre, artist, album, year, rating, play count, or
tag (every rule must match), capped at 50 tracks. (The rule builder
itself isn't exposed in the UI yet.)

Results are computed from your live library, so a smart playlist always
reflects the music currently on your server.

## Endless radio (auto-mix)

Seed an endless mix from **any track, album, or artist** — the ⋮ menu's
"Start radio" on a music detail screen. JellyPlay plays a Jellyfin
instant mix for the seed, then keeps the music going: when you're within
3 tracks of the queue's end it fetches a fresh batch (up to 20 tracks
you haven't heard in this radio yet) and appends it, so playback keeps
refilling as you near the end of the queue. Radios stop growing once
the queue reaches 300 tracks — playback continues, it just stops
refilling.

Details worth knowing:

- The active radio shows a **chip in the queue sheet**; tap it to stop
  the radio (the current queue keeps playing — it just stops growing).
- Starting any new queue (another album, playlist, or mix) silently
  ends the radio — a radio never refills a queue it didn't seed.
- Offline servers deactivate the radio after 3 failed refills in a row
  instead of hammering the connection.

## Synced lyrics

Lyrics come from your library first — embedded lyrics, an `.lrc` file,
or external lyrics served by Jellyfin. Enable **Automatic lyrics** under
**Settings → Security → Privacy and external services** to allow automatic
lookups on this device. With that option enabled, JellyPlay falls
back to the [LRCLIB](https://lrclib.net/) database for missing lyrics (except on
local-network-only connections) and caches the result for 30 days.
The lookup can send the artist, track title and duration to LRCLIB as soon
as you open track details, start playback or advance the queue, even when the lyrics panel is closed.

- 🟢 **Synced lyrics** — lines highlight in time with playback,
  word-by-word when the file has word timings (Enhanced LRC)
- 🟡 **Plain lyrics** — unsynced lyrics display as static text
- 🔴 **No lyrics** — you see a "no lyrics found" panel with a **Search**
  button to pick an LRCLIB match yourself (the lyrics button itself is
  always shown)

Tap the **Lyrics** icon in the audio player to toggle the view. The
lyrics view has a timing-offset slider (±0.5 s; synced lyrics start
0.3 s early by default, remembered per track for the session).

**Karaoke Mode** (player ⋯ menu, only when word timings are present)
highlights each word as it's sung, overlaid inside the artwork card.

## Equalizer & audio effects

Open **Settings → Audio Player** to access (the equalizer itself also
lives in the player's effects sheet):

### 10-band equalizer

- 10 frequency bands (60 Hz to 16 kHz)
- 13 presets: Flat, Bass Boost, Treble Boost, Rock, Pop, Jazz,
  Classical, Electronic, Hip Hop, Vocal, Acoustic, Podcast, Latin
- Adjusting any band switches you to **Custom**

### Night Mode

`LoudnessEnhancer`-based compression that makes quiet sections louder
and loud sections quieter. Ideal for late-night listening when you
don't want to wake the house. Strength: Off / Low / Moderate / High.

### Dialogue Boost

Equalizer pre-shape that emphasizes vocal frequencies (1-4 kHz) to
make podcasts and audiobooks more intelligible. Toggle it from the
audio player's menu. Strength: Off / Low / Moderate / High.

### Audio normalization (ReplayGain)

Matches perceived volume across tracks so you don't have to constantly
adjust the volume when an old quiet album is followed by a modern loud
one. Supports both track-level and album-level ReplayGain tags, with
an optional ReplayGain pre-amp. Modes: off, dynamic compression,
per-track, or per-album.

### Channel mix

Auto (default) / Stereo Downmix / Surround Upmix / Mono — off unless
you enable Channel Mixing.

### Virtualizer & Reverb

3D-audio virtualizer with a percentage strength (0–100%), plus six
reverb presets (Small Room, Medium Room, Large Room, Medium Hall,
Large Hall, Plate) for headphones.

### More effects

**Bass Boost** (with strength), **Volume Boost** (with gain), and
**Auto-EQ by Genre** round out the effects sheet; finer tools —
L/R balance and pitch shift — live in the Audio Player fine-tuning
group.

### Gapless playback & crossfade

- **Gapless** — for classical and concept albums where silence
  between tracks is wrong. JellyPlay pre-buffers the next track.
- **Crossfade** — fade-out the current track while fading-in the
  next, with a duration of Off, 2, 3, 5, 8, or 12 seconds

## Ambient Mode

While playing music, tap the **⋯** menu and select **Ambient Mode**.
The album art scales up to a full-screen background with animated
color blobs derived from the artwork's dominant colors, perfect for
party or focus backgrounds. Tap anywhere to exit.

## Sleep timer

From the audio player, tap the moon icon to set a sleep timer:

- 15, 30, 45, 60, or 90 minutes
- End of episode

JellyPlay fades out smoothly in the last 10 seconds. The sheet shows
when playback will stop, remembers your last-used duration, and asks
before cancelling a timer with more than 5 minutes left. The fade
applies to timed timers; End of episode stops without fading.

## Volume memory & playback focus

- **Volume memory** remembers one volume level each for video, music,
  and audiobooks (master toggle in Audio Player settings; written by
  the desktop mpv player and the audio players — Android video stays
  on the system stream).
- **Playback focus** — music, book read-aloud, video, and Live TV
  never talk over each other: starting one pauses the others, and the
  interrupted side stays paused for you to resume manually.

## Widgets & shortcuts

JellyPlay adds four home-screen widgets:

- **Now Playing** — album art + title / artist / playback controls
  (4x1 size)
- **Continue Watching** — video items you're mid-watch on (4x2 size)
- **Library Recommendations** — suggested picks from your library
- **Seerr Recommendations** — trending picks via your Seerr instance

App shortcuts (long-press the launcher icon):

- Continue watching
- Search
- Play music
- Downloads
- Surprise me
- Random pick
- Settings

After you listen, a dynamic **Continue listening** shortcut appears
too, resuming your last audio session.

## Next steps

- 🎬 [Configure the video player engines →](./player-engines.md)
- ⬇️ [Download music for offline listening →](./offline-downloads.md)
