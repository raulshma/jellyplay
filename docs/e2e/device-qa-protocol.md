# Device QA protocol — driving JellyPlay on real hardware

The standing protocol for on-device passes (adb + the `android` CLI), with the
automation quirks that cost a session to rediscover. Read before the first
device tap of a pass. Passes that applied it: `device-pip-pass.md`,
`device-locale-pass.md`, `device-settings-smoke-pass.md`.

## Build & install

- `./gradlew :app:assemblePhoneStoreDebug` (arm64) → install via adb or the
  `android` CLI. Debug applicationId: `com.raulshma.jellyplay.dev`.
- The engine under test is a user setting: Settings → Playback → Basics →
  **Player Engine** (the Playback row labelled "Engine Config" is per-engine
  config, not the selector). The `jellyplay://settings` deeplink opens
  Settings directly.

## The chaining rule

One UI interaction = **one chained shell command**. Inter-command latency is
20–30s (tool round-trip plus capture), and player controls auto-hide well
inside that window — a tap sent as its own command lands on a hidden HUD or
misses entirely. Show-controls → tap → capture in a single adb invocation,
and verify the result with a screenshot inside the same chain where
possible.

## Ground truth

- **Position**: the burned-in clock in test-media frames (testsrc2 overlay)
  is ground truth. MediaSession/dumpsys position lags during playback and
  goes stale on mpv seek-while-paused.
- **Engine state**: logcat. Tags seen in the wild: `SubtitleUse`;
  `AssHandler` / `ASS clock pump` (Exo libass);
  `MpvPlayerEngine: MPV subtitle render state (<reason>): sid=…, activeText=…`
  (mpv — `activeText` is the currently polled cue text, `sid=no` means
  subtitles off).
- **View wiring**: `dumpsys activity top` (e.g. built-in `exo_subtitles` GONE
  vs engine-managed `SubtitleView` VISIBLE).
- Layout dumps: the `android` CLI's layout inspector sees only system
  windows — Compose content is invisible to it. `uiautomator dump` exposes
  Compose once the screen settles, but fails during playback (no idle) and
  intermittently right after transitions — see `device-settings-smoke-pass.md`.

## Input primitives

- `input keyevent 127` (pause) / `126` (play) — control-visibility
  independent; the reliable pause.
- Seek **while paused** via seekbar tap freezes position → exact probe
  points.
- Dismiss bottom sheets with the **back keyevent**: the dismiss-swipe on a
  sheet handle can escape and exit playback (observed on both engines).
- Tap only at coordinates measured from a full-res screenshot (scale-aware,
  annotated when ambiguous). A center-screen tap toggles pause when controls
  are hidden.
- Landscape detail pages have no Play button — start playback from portrait,
  then `settings put system user_rotation 1`. Record the original
  `accelerometer_rotation` / `user_rotation` and restore them at cleanup.

## Probe design

- Capture at **natural cue on-transitions** rather than seeking into an
  active window: seek-into-window rendering has historically blanked cues on
  both engines (see the latest pass findings). A seek landing *before* the
  window's first on-transition gives deterministic evidence either way.
- Time-bound captures: arm a background waiter that fires on a logcat line
  (the boundary event), and scope its grep to the current session only —
  logcat history from prior sessions re-fires stale triggers.

## Session quirks

- mpv sessions start **paused at 0** — send play after engine init.
- EOF auto-exits the player cleanly; a 300s item gives 5 minutes of wall
  clock — budget captures inside it.
- Restarting playback resumes at the leftover position (session restore):
  seek to the probe point explicitly.
- Track selection persists across restarts; per-item track preferences die
  with the media item.

## Subtitle style state

- The style is **global** and persists across sessions *and* engines —
  leftovers from an earlier run pollute later captures in both directions.
  Canonical `SubtitleStyle.DEFAULT` (`core/model PreferenceModelsSubtitle.kt`):
  fontSize 24, backgroundOpacity 0.0, verticalPosition 0.05,
  `applyCustomStyle = true`.
- Reset route: Settings → Language & Subtitles → Subtitles → **Subtitle
  style tester** → Apply. The tester commits the whole draft and forces
  `applyCustomStyle = true` (the canonical default). The in-player Style
  sheet's Reset is unreliable while its controls render dimmed (ASS
  sessions).

## Staging test media (on the connected Jellyfin server)

- Locate the media directory the server serves from and its ffmpeg (the
  server install bundles one) — build test MKVs there.
- **Unique item names per run**: recreating media at a used path keeps the
  old library identity and serves the earlier run's cached stale content.
- ≥300s runtime with **wide cue windows and dead zones** between them —
  automation latency eats short media, and dead zones distinguish "nothing
  scheduled" from "render broken".
- The library monitor ingests new files automatically; cleanup means
  deleting the staged items and their source files, then confirming the
  "Item Deleted Notifier Completed" entries in the server log.

## Evidence & reporting

- Screenshots go to `/tmp/<pass>/` (ephemeral by convention — pass docs
  carry conclusions, not images; keep `*_small.png` beside full-res).
- The pass report lands in `docs/e2e/` alongside this file. Deterministic
  probes that graduate into a standing gate live in `tools/e2e/` as
  `<pass-name>-pass.sh` (precedent: `device-settings-smoke-pass.sh`).

## Cleanup checklist

- [ ] Player Engine restored (ExoPlayer unless the pass changed the default).
- [ ] Subtitle style back to canonical `SubtitleStyle.DEFAULT` (tester route).
- [ ] Rotation restored (`accelerometer_rotation=1`, `user_rotation=0`).
- [ ] Staged media deleted; deletions confirmed in the server log.
- [ ] Findings written into the pass report in `docs/e2e/` — numbered, with
      evidence file names and a suggested fix direction each.
