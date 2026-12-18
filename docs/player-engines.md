# Choosing a video engine

JellyPlay bundles **three independent video engines** that you can switch
between on a per-device basis. This guide explains the trade-offs so you
can pick the right one for your content, device, and network. On the
Windows/desktop build only **mpv** is offered (it is also the desktop
default); the other engines are Android-only.

> **TL;DR** — ExoPlayer is the default and the right choice for almost
> everyone. Switch to **libmpv** for anime / exotic files / demanding
> color work, or **LibVLC** as a fallback for unusual containers. Live TV
> and background music use dedicated engines that are not user-switchable
> (see [Other playback paths](#other-playback-paths)).

## The three engines at a glance

| Engine | Strengths | Best for |
| ------ | --------- | -------- |
| **ExoPlayer / Media3** *(default)* | Best HLS / DASH streaming, low latency, modern codec support, official AndroidX | Streaming services-style content, modern TVs, fast networks |
| **libmpv** | Best codec coverage, ASS/SSA subtitle rendering, shader support, frame-accurate seeking | Anime / fansubs, exotic codecs, low-end devices, color-graded content |
| **LibVLC** | Broad format support, hardware decoding on most chipsets, well-tested | Legacy files, MKV containers with weird tracks |

## ExoPlayer / Media3

[Media3 / ExoPlayer](https://developer.android.com/media/media3) is
Google's official media playback library for Android. It's the default
engine in JellyPlay and the best choice for most users.

**Pros**

- ✅ HLS and DASH streaming (the formats Jellyfin serves)
- ✅ Hardware decoding with the FFmpeg extension (DTS, TrueHD, E-AC-3)
- ✅ Built-in `MediaSession` integration for lock screen and
  notification controls
- ✅ Excellent track selection, gapless playback, and trickplay
- ✅ Maintained by Google, frequent updates
- ✅ Adaptive bitrate (live quality switch + bandwidth estimate)
- ✅ In-sink audio DSP: channel mix, dynamics, ReplayGain/normalization,
  dialogue boost, night mode

**Cons**

- ❌ Less flexible than mpv for shader-based post-processing
- ❌ ASS/SSA style override applies when the subtitle track loads
  (mpv restyles live)
- ❌ No audio passthrough, no audio delay tweak
- ❌ Some niche codecs (RV40, VP6) are not supported

**Best for:** 99% of users. Use this unless you have a specific reason
not to.

## libmpv

[libmpv](https://github.com/mpv-player/mpv) is the Android port of the
legendary [mpv](https://mpv.io/) player. JellyPlay bundles the
`io.github.abdallahmehiz:mpv-android-lib` packaging by AbdallahMehiz.

**Pros**

- ✅ Plays *anything* — every codec mpv supports, including niche ones
- ✅ Frame-accurate seeking
- ✅ Best-in-class **ASS/SSA** subtitle rendering — including user style
  override (`--ass-override=force`)
- ✅ Advanced configuration via the in-app *Advanced MPV Configuration*
  (Android additionally reads `<app files>/mpv/mpv.conf`)
  - **Subtitle precedence:** any `sub-*` styling key you set in the
    *Advanced MPV Configuration* (or, on Android, in `mpv.conf`) wins —
    the app skips writing that key, at startup and on live subtitle-style
    changes alike. Example: `sub-color="#FF00FF00"` in your conf keeps your
    green captions even with custom subtitle styling enabled in-app.
    **Quoting:** in a hand-written `mpv.conf`, mpv treats everything after
    an unquoted `#` as a comment — color values like `sub-color=#FF0000`
    parse as empty and are silently dropped, so wrap them in quotes
    (`sub-color="#FF0000"`). Values in the in-app *Advanced MPV
    Configuration* go straight to mpv's option API, where `#` is not
    special — but quotes are **not** stripped there: they become part of
    the value, so write values unquoted (`sub-color=#FF0000`).
    **ASS/SSA subtitles:** style keys like `sub-color` only
    affect ASS subs when your config also sets `sub-ass-override=force`
    (which also stops the app's default `sub-ass-override=scale` write);
    with `scale` or `yes`, ASS subs keep their embedded styling.
    Functional keys the player drives at runtime (`sub-visibility`,
    `sub-delay`, `secondary-sub-delay`, `sub-use-margins`,
    `sub-ass-force-margins`, and the font-provider options) stay app-owned
    so in-app subtitle toggle/sync keep working.
    **In-app notice:** when a custom config participates, the subtitle
    hub's *Style* tab (and the standalone subtitle tester) show a notice
    card listing the owned keys, the ASS-track case (ASS subs keep their
    embedded styling; the card points at the *ASS Styling* choice, and
    calls out when the config itself owns `sub-ass-override`), the
    app-owned keys it names (subtitle on/off and subtitle delay — the
    rest of the always-app-owned functional set is enforced without being
    listed), and — when
    mpv.conf values were dropped by the parser — the quoting fix. The card
    reads the same ownership snapshot the engines gate their writes with
    (`MediaEngine.subtitleStyleOwnership`), so it can never disagree with
    what is actually skipped.
  - **Platform note:** the desktop builds run mpv with `config=no`, so
    `~/.config/mpv/mpv.conf` is not read there — only the in-app
    *Advanced MPV Configuration* participates in the precedence above.
- ✅ Shader packs — bundled **Anime4K A/B/C on desktop**; on Android use
  Custom Shaders with your own `.glsl` files (FSRCNNX etc. are not bundled)
- ✅ mpv motion interpolation (`Interpolation` + `Interpolation Filter
  (tscale)`; there is no SVP integration)
- ✅ Audio passthrough and audio-delay control
- ✅ Per-frame video filters (the only engine that exposes both audio
  *and* video runtime filters alongside full audio effects)

**Cons**

- ❌ No adaptive bitrate / live quality switching
- ❌ No mini-player mode (see capability table)

**Best for:** anime fansub enthusiasts, low-end devices (surprisingly
often *more* stable than ExoPlayer on weak hardware), users with
exotic media files, and anyone who loves mpv's color management.

## LibVLC

[LibVLC](https://www.videolan.org/vlc/libvlc.html) is the embedded
engine from the VLC media player.

**Pros**

- ✅ Excellent format support (containers and codecs)
- ✅ Mature, well-tested code
- ✅ Hardware decoding on a wide range of chipsets
- ✅ Brightness / contrast / saturation filter controls
  (in JellyPlay's player)
- ✅ Audio passthrough and audio-delay control

**Cons**

- ❌ No runtime audio effects — dialogue boost, night mode,
  normalization, and channel mixing are unavailable (LibVLC exposes no
  audio session for live effects; only startup `--audio-filter`s)
- ❌ Limited subtitle styling: no free-form colors, no border-style
  options, no ASS override
- ❌ Trickplay sprite sheets are not natively supported
- ❌ No cue support, no mini-player mode
- ❌ Less frequent Android-specific updates
- ❌ Some streaming features (like HLS LL-HLS) are not as smooth as
  ExoPlayer

**Best for:** users with media files in unusual containers/codecs your
server direct-plays, and anyone who wants the "VLC experience" on Android.
(Note: JellyPlay only ever hands engines Jellyfin HTTP stream URLs or local
download files, so LibVLC's network-share demuxers are never exercised.)

## Capability comparison

The table below is the authoritative feature set for each engine. When a
cell is ✗, the engine silently ignores the related control (so the
setting simply won't appear in the player UI).

| Capability | ExoPlayer | libmpv | LibVLC | External |
| ---------- | :-------: | :----: | :----: | :------: |
| Picture-in-Picture³ | ✅ | ✅ | ✅ | ✗ |
| Mini-player mode | ✅ | ✗ | ✗ | ✗ |
| Secondary subtitles (stacked) | ✗ | ✅ | ✗ | ✗ |
| Capture frame (screenshot) | ✅ | ✅ | ✅ | ✗ |
| Deinterlace (gear menu) | ✗ | ✅ | ✗ | ✗ |
| Chapter cues | ✅ | ✅ | ✗ | ✗ |
| Audio delay | ✗ | ✅ | ✅ | ✗ |
| Subtitle delay | ✅ | ✅ | ✅ | ✗ |
| Audio passthrough (SPDIF/HDMI) | ✗ | ✅ | ✅ | ✗ |
| Subtitle style (SRT/VTT) | ✅ | ✅ | ✅ | ✗ |
| Subtitle vertical position | ✅ | ✅ | ✅ | ✗ |
| ASS/SSA *styling applied* | ✅ | ✅ | ✗ | ✗ |
| ASS/SSA *user style override* | ✅ | ✅ | ✗ | ✗ |
| Image subtitles (PGS/VobSub sidecars) | ✗ | ✅ | ✗ | ✗ |
| Font family | ✅ | ✅ | ✅ | ✗ |
| Free-form subtitle colors | ✅ | ✅ | ✗ | ✗ |
| Border styles | ✅ | ✅ | ✗ | ✗ |
| Dialogue boost | ✅ | ✅ | ✗ | ✗ |
| Night mode | ✅ | ✅ | ✗ | ✗ |
| Audio normalization | ✅ | ✅ | ✗ | ✗ |
| Channel mixing | ✅ | ✅ | ✗ | ✗ |
| Video filters (brightness/contrast/etc.) | ✗ | ✅ | ✅ | ✗ |
| Spatial audio (platform spatializer)¹ | ✅ | ✗ | ✗ | ✗ |
| HDR passthrough (prefer HDR output)² | ✗ | ✅ | ✗ | ✗ |
| HDR → SDR tone mapping² | ✅ | (default) | ✗ | ✗ |
| Live quality switch (ABR) | ✅ | ✗ | ✗ | ✗ |
| Bandwidth estimate | ✅ | ✗ | ✗ | ✗ |

³ Desktop mpv reports no engine PiP; the desktop app's floating PiP window
covers the software surface instead (see [Desktop](#desktop)).

¹ ExoPlayer only (API 32+ devices that expose a spatializer), and declared
rather than guaranteed: Android's spatializer has **no app-side enable** — it
engages when the *system* spatial-audio setting is on, the output qualifies
(headphones), and the stream reaches the `AudioTrack` multichannel. JellyPlay's
spatial toggle therefore gates what *we* do: while spatial audio is effective
the engine holds its own 5.1→2.0 downmix, speaker cap, downmix loudness boost
and the Virtualizer effect off (spatial and the Virtualizer are mutually
exclusive) so the platform has a multichannel stream to spatialize. The
headphones-only route qualification is a separate setting
(`spatial_audio_only_headphones`, on by default). The spec's "auto-disable
when passthrough or ≥5.1 output is active" case is covered structurally
rather than by a dedicated rule: ExoPlayer cannot passthrough
(`supportsAudioPassthrough = false` — it always decodes to PCM), and ≥5.1
speaker/receiver routes are declined by the platform's own route rules
(`Spatializer.canBeSpatialized` answers for the route the stream actually
uses — the app-side headphone check counts any connected headphone-class
output, so a mixed BT-headphones + HDMI session rests on that platform
answer, not on the app gate).

² **HDR playback.** The three engines handle HDR (HDR10 / HDR10+ / HLG /
Dolby Vision) very differently:

- **ExoPlayer** decodes and renders natively: on a display that supports the
  content's HDR family you get real HDR output. On a display that does not,
  the raw HDR signal would look *washed out* — so the engine's **HDR Tone
  Mapping** setting (default **Auto**) routes video through Media3's GL
  pipeline whenever the item is HDR and the display probe reports no matching
  HDR type, letting Media3 tone map HDR → SDR. SDR content never pays the GL
  pass, and **Off** restores the native path entirely. Two honest caveats:
  Media3 1.11 has no *forced* tone-map lever (the display's EGL capability
  makes the final call at render time), and Dolby Vision profile 5 on a
  non-DV display can decode to uncorrectable colors on some devices — the
  stats overlay says so, and libmpv is the better engine there.
- **libmpv** tone maps HDR → SDR *by default* (its `tone-mapping` preset,
  configurable on desktop), and with **HDR Passthrough** enabled it asks an
  HDR display to switch to its HDR mode instead (`target-colorspace-hint` on
  `vo=gpu-next`) — on both desktop and Android. The stats overlay reports
  whether the output actually switched (mpv's `video-target-params` probe)
  or the tone mapping took over.
- **LibVLC** has no HDR handling surface: content renders through whatever
  the device's display pipeline does with it.

You can also cap the HDR family itself under **Settings → Playback →
Video & transcoding → HDR Format Preference** (Auto, Prefer Dolby Vision,
SDR only, HDR10 only, or Dolby Vision only). Family restrictions tone-map
disallowed output to SDR rather than transcoding; they have no effect on
LibVLC.

The "HDR output active" and "HDR" rows in the player's stats overlay show
which posture is live for the current session.

**Subtitle nuance.** ExoPlayer and mpv both *render* ASS/SSA subtitles and
both apply *your* style overrides (colors, borders, Force) on top of
ASS/SSA tracks. mpv (`--ass-override=force`) restyles live; ExoPlayer
rewrites the subtitle's embedded `Default` style when the track is
parsed, so Force changes land the next time the subtitle track loads
(new media item or engine rebuild) rather than mid-playback. LibVLC has no
ASS/SSA styling or override surface: ASS tracks render (if at all) with
their embedded styling and your subtitle style does not apply. Free-form
(hex) color picking requires ASS user
style override, so the picker is offered on ExoPlayer and libmpv; on
ExoPlayer the picked colors hold on ASS tracks in Force mode. Scope of
the ExoPlayer override (the spec's "font/color/position" ask): it covers
font, colors, borders, and (PlayRes-scaled) font size — NOT authored ASS
positioning (alignment/margins): rewriting those would break
signage/karaoke event positioning, and the user's vertical position keeps
applying via the overlay host as before. Only the `Style: Default` line
is rewritten (first style line as fallback); authored sign/song styles
keep their design.

Image subtitles delivered as files (bitmap PGS `.sup`, VobSub) play on
mpv only, via its libav decoders — this gates offline side-loading:
downloads bundle such sidecars, but engines without the capability skip
them at playback instead of failing silently at render time. Embedded
image tracks are a separate question: the capability flag gates
**side-loaded** image files (.sup, VobSub) at playback. Embedded PGS follows
each engine's own demuxer, and transcode burn-in serves every engine. How a
side-loaded bitmap is scaled is a setting (Fit / Stretch / Cover; mpv
honors all three, ExoPlayer Fit only).
VobSub is bundled as the full `.idx`+`.sub` pair (the palette alone or
the bitmap alone renders nothing); PGS `.sup` sidecars are
self-contained.

## How to switch engines

1. Open **Settings → Playback → Basics → Preferred Player**
2. Pick **ExoPlayer**, **mpv**, **LibVLC**, or **External**
3. Tap to apply — JellyPlay reloads the player

The choice is **per-device and manual** — JellyPlay does not auto-pick
an engine based on the file's codec or stream type. You can use
ExoPlayer on your phone and libmpv on your NVIDIA Shield at the same
time. If you hit a file no bundled engine handles well, use an
[external player](#external-player) instead of switching engines.

> **No silent fallback.** If the chosen engine fails to decode a file,
> JellyPlay reports the error rather than secretly swapping engines
> behind your back. Re-resolving the stream (Direct Play ↔ Transcode)
> reuses the *same* engine type. If playback fails, the recovery banner
> explains why (including server transcode reasons) and may offer a
> one-tap retry on another engine for this session only — it never
> switches silently, and never during cast or SyncPlay.

## Per-engine tuning (advanced)

**Settings → Playback → Player engines** (turn on the Advanced toggle at
the top of that leaf) holds the **Engine Config** knobs for the active
engine. Defaults are sane for almost everyone; reach for these only if a
particular file misbehaves.

- **ExoPlayer** — video scaling mode, frame-rate strategy, preferred
  video MIME types, skip-silence, audio offload mode, back-buffer
  duration, decoder fallback, HDR tone mapping.
- **libmpv** — video output (`gpu-next` default), scaler (bilinear
  default), hardware-decode override, audio output (device picker and
  exclusive mode on desktop, output mode Auto/Stereo/Optical/HDMI),
  demuxer max bytes, frame drop, skip-loop-filter, interpolation, deband,
  HDR passthrough, shader pack, tone-mapping curve, debanding level,
  motion interpolation, audio fallback, custom input bindings
  (`input.conf`), and custom player buttons (JSON).
- **LibVLC** — audio output, video output, network caching,
  time-stretch, skip-loop-filter, decoder threads, drop-late-frames,
  skip frames.

> On low-RAM devices, JellyPlay automatically trims the mpv / VLC
> demuxer buffer — no setting to change.

## External player

If none of the bundled engines work for a specific file, JellyPlay can
hand playback to an **external player** (MX Player, VLC, mpv for
Android, etc.):

1. Set **Preferred Player → External** (**Settings → Playback → Basics**)
2. Choose the app under **Settings → Playback → Player engines →
   Preferred External App** (mpv-android, MX Player, MX Player Pro,
   VLC, or mpvKt; default is "ask every time")
3. Start playback on any video; JellyPlay launches the external app
   with the stream and steps aside

Internally this selects the **External** engine type, which is a no-op
in-app placeholder — playback happens entirely in the third-party app.
JellyPlay reports a start on launch and a stop when you return; if your
external player reports its final position, resume continues from
there, and finishing without a position marks the item played.
External isn't offered on desktop.

## Hardware vs. software decoding

Each engine has a **decoder mode** setting under **Settings → Playback →
Video & transcoding** (advanced group):

- **Hardware (Preferred)** *(default)* — hardware decode with software
  fallback. Lower battery, smoother 4K HDR.
- **Hardware Only** — never fall back to software.
- **Software Only** — CPU-only decoding. Needed for some exotic codecs
  or when hardware decoders have bugs on specific devices.

(Desktop's software-render surface always decodes in software regardless;
mpv's separate HW Dec Override engine-config setting takes precedence
over this choice, and External ignores it.) If you see **green
artifacts**, **macroblocking**, or **black frames** on certain files,
try switching to software decoding.

## Recommended combinations

| Use case | Engine | Decoder | Notes |
| -------- | ------ | ------- | ----- |
| **Streaming services-style content (HLS/DASH)** | ExoPlayer | Hardware | Best perf, lowest battery |
| **Anime fansubs with .ass subtitles** | libmpv | Hardware | Best ASS rendering + style override |
| **Local 4K HDR remuxes** | ExoPlayer | Hardware | Direct play, frame-rate matching, HDR output on HDR displays, tone-mapped on SDR |
| **Low-end TV box (ONN, generic)** | libmpv | Hardware | Often more stable than ExoPlayer |
| **Slow WiFi, stutter issues** | ExoPlayer | Hardware | Adaptive bitrate (HLS/DASH) |
| **Color-graded cinema (REC.2020, HDR10+)** | libmpv | Hardware | mpv's tone mapping is excellent |
| **Screencasts / unusual framerates** | libmpv | Hardware | mpv handles weird framerates well |
| **Offline downloaded content** | ExoPlayer | Hardware | Lowest CPU usage on plane mode |
| **Tweaking audio sync / passthrough** | libmpv or LibVLC | Hardware | ExoPlayer has no audio delay control |

## Subtitle Style Tester

A standalone screen (`:shared:feature:subtitle-tester`) lets you preview subtitle
styling with a switchable-engine live render over a bundled color host clip,
then **Apply** the config to your real preference. Because subtitle rendering
differs across engines (e.g. only mpv honours full ASS style override), the
tester lets you see how the same config renders on each engine before
committing it.

**Open it from:**
- **Settings → Language & Subtitles → Subtitle style tester**, or
- The **in-player Subtitle Style sheet → Open tester** button.

The tester runs fully offline (bundled sample clip + sample subtitle presets)
and never disturbs your running playback — it owns its own isolated engine
instance. (Android only — the tester isn't registered on desktop.)

## Finding and remembering subtitles

Engine choice is only half of the subtitle story; these work the same way
on every engine:

- **Multi-provider search** — the subtitle download sheet searches
  **Jellyfin**, **Wyzie**, and **OpenSubtitles** together (configure
  providers under **Settings → Integrations → Subtitle Providers**;
  OpenSubtitles uses username/password login, Wyzie an API key), with
  provenance badges and per-provider failures isolated. Each remote
  subtitle has its own download state (downloading / ready /
  device-only / failed) with inline retry and a Use action.
- **Upload back to your server** — downloaded provider subtitles are
  uploaded to Jellyfin so every device has them (device-only saves get a
  retry-upload), and a streaming subtitle store persists downloaded
  provider subtitles on-device and re-attaches them during offline
  playback.
- **Per-series role memory** — your subtitle language + forced/SDH
  choice is remembered per series (including an explicit subtitles-off
  choice), matched across episodes with tiered fallback (exact → relax
  SDH → language only).
- **Cross-episode track memory & language rules** — audio/subtitle
  selections carry across episodes with role-aware scoring (and the
  remembered container codec), and **track-selection presets & language
  rules** (ordered rules with language preferences and title patterns,
  under **Settings → Language & Subtitles → Track Selection**) automate
  the choice.
- **Subtitle sync preview** — the subtitle Delay tab is a live
  bidirectional preview with a cue stack of the played range and an
  offset slider (±30 s), so you can dial in delay before committing.
- **Zoom-safe captions** — screen-pinned subtitles stay put during
  pinch/crop zoom (ExoPlayer reparents its native + libass subtitle views
  into a host outside the zoom transform, sized to the letterboxed video
  rect so libass frame geometry is unchanged; mpv emits a live cue
  rendered as a Compose overlay sized with mpv's own libass formula —
  ASS-native per-event styling is lost while zoomed there; LibVLC has
  neither).

## Player features that cut across engines

- **Render profiles (render sheet)** — pick a shader pack (bundled
  Anime4K A/B/C on desktop, custom `.glsl` elsewhere), HDR→SDR tone
  mapping and curve, render quality, deband level, and motion
  interpolation in-player; apply for this session only or save as a
  per-item / per-series override.
- **A/B repeat** — set A and B from the overflow menu and loop any
  segment, visualized as a highlighted seek-bar region with repeat
  badges (resets per item).
- **Hold speed** — press and hold to temporarily play faster
  (multiplier and pill style configurable; on by default).
- **Buffered seek bar** — the bar visualizes every buffered range, not
  just the contiguous band, with optional buffered-percent display; a
  stalled-at-end detector completes the item cleanly when the stream
  freezes near the finish.
- **Refresh-rate / resolution matching** — Off / Frame Rate Only /
  Frame Rate + Resolution, with judder-free cadence matching and
  ±0.5 Hz tolerance. (Distinct from ExoPlayer's frame-rate *strategy*
  engine-config row.)
- **Video byte cache** (ExoPlayer on Android) — direct-play/direct-stream
  segments are cached to disk (Video Cache Size, 1024 MB default) so
  backward seeks don't re-fetch; transcodes and HLS sessions bypass it.
- **Trickplay anywhere** — seek-preview tiles come from the server, the
  on-disk cache, or a downloaded bundle (downloads bundle trickplay
  tiles for offline seeking), whichever is available, on every engine.
- **A/V Sync sheet** — audio-delay adjustment (±30 s, with reset) from
  the player overflow menu, on engines that support audio delay
  (mpv/LibVLC); subtitle delay lives in the subtitle hub's Delay tab.

## Desktop

The desktop build is **mpv-only** (the picker offers no other engine;
saved ExoPlayer/LibVLC choices ride mpv, External isn't offered).
Playback runs software-first, with a hardware-window (`gpu-next`) path
for HDR passthrough that degrades to audio-only if the window can't be
created. Desktop gets keyboard media keys and custom `input.conf`
bindings (synced under the app-data `mpv` folder), its own floating PiP
window, frame capture to `~/Pictures/JellyPlay`, an audio-device picker
with exclusive mode, and Discord Rich Presence with a Join action.
mpv runs with `config=no`, so only the in-app Advanced MPV Configuration
participates — there is no `mpv.conf` on desktop.

## Other playback paths

The three switchable engines above cover **on-demand video**. Two other
playback paths exist and are **not** user-switchable:

- **Live TV** uses a dedicated live engine (Media3 ExoPlayer — HLS for
  transcodes, progressive TS for direct streams — always joins at the
  live edge) regardless of your Preferred Player setting. Delivery is
  one global **Auto / Direct Stream / Transcode** preference
  (**Settings → Playback → Video & transcoding**, or the in-player
  sheet) with a live DIRECT/TRANSCODE badge; on error it falls back to
  transcoding automatically.
- **Background music / audio** (Android) runs on its own Media3
  `MediaLibraryService` with a separate audio-only player, lock-screen
  controls, and the full audio-effects chain. It does not use the video
  engine tree at all. On desktop, music plays through the mpv audio
  path instead.

## Next steps

- 🚀 [Install JellyPlay →](./setup.md)
- 📺 [Set up JellyPlay on Android TV →](./android-tv-setup.md)
- ⬇️ [Configure offline downloads →](./offline-downloads.md)
