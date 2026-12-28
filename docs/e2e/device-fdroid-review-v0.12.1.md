# F-Droid review follow-up on a POCO F1

On 2026-12-28 we checked the proxy and playback reports in
[fdroiddata !56862](https://gitlab.com/fdroid/fdroiddata/-/merge_requests/56862#note_4577787401)
using the arm64 phone build of JellyPlay Beta v0.12.1-beta.4 (`be7285d08`)
on Android 15. The reviewer used the x86_64 F-Droid build of v0.12.0
on an Android 14 emulator. These checks cover code shared by the two
distributions. The beta includes the store updater, so its startup traffic
cannot establish the network behavior of the F-Droid APK.

The fixture was a disposable Jellyfin 12.4.0 server behind a loopback
HTTP proxy reachable over ADB reverse. The proxy accepted only paths
starting with `/stable/` and stripped that prefix before forwarding HTTP
requests. It did not forward WebSockets. The library contained a two-minute
640×360 MPEG-4 Part 2 Advanced Simple Profile test pattern with silent AAC
audio. This exercises the codec family with a generated clip. It does not
reproduce the reviewer's exact movie or device decoder.

## Findings

1. **First launch and sign-in passed.** A clean install opened the server
   picker without a notification prompt. Sign-in reached
   `/stable/Users/AuthenticateByName` and onboarding completed. See
   `screen.png`, `connected.png` and `home.png`.
2. **Home passed on sign-in and cold restart.** The fixture movie appeared
   in Home both times. The proxy recorded `/stable/UserItems/Resume`,
   `/stable/Items` and `/stable/Shows/NextUp`. A request missing the prefix
   would have returned HTTP 404. See `landing.png`, `restored.png` and
   `proxy.log`.
3. **ExoPlayer played the MPEG-4 source through transcoding.** The player
   showed moving video and the Transcode indicator. The server served HLS
   segments under `/stable/videos/` and Android reported an AVC decoder.
   This verifies playback with server transcoding allowed. See
   `basics.png`, `start.png` and `proxy.log`.
4. **LibVLC direct play passed with a long first start.** On the first
   play after installation, the picture stayed black during startup.
   Android allocated the MPEG-4 decoder about 34 seconds after loading
   LibVLC. Video started without a retry or an error dialog. The clock
   in the test pattern advanced from 29.625 to 31.500 seconds between
   captures. A warm replay and a replay after force-stopping and reopening
   the app both showed video in about 1–2 seconds. All three plays used
   the direct stream under `/stable/Videos/`. See `vlc.png`, `vlc3.png`,
   `sub-now1.png`, `sub-now2.png`, `r3_02.png` and `c3_02.png`.

The first-start delay remains an issue. The interval from library load to
decoder allocation is distinct from the player's buffer timeout. Profile
first-run initialization separately before changing that timeout. This pass
did not reproduce the emulator's playback error or exercise its retry path.

We removed the temporary beta install, proxy, ADB reverse mapping and test
server after the pass. The existing stable and debug installs were preserved.

Screenshots and the request-path log are temporary evidence under
`/tmp/jp-0121-check/`. The log omits query strings and request headers.

## Follow-up verification (`98cdf33ca`, LibVLC font cache warmup & HUD)

Later on 2026-12-28 we re-verified the same POCO F1 with a debug-signed arm64
phone build of JellyPlay Beta `0.12.1-beta.5` (`98cdf33ca`) against a fresh
disposable Jellyfin 12.4.0 fixture behind the same `/stable/` loopback proxy
(640 requests, 0 missing the prefix; WS `501` harness artifact only).

- **Default ExoPlayer unchanged:** On a genuine cold install, launch, sign-in,
  and several minutes on Home produced zero `libvlc.so` loads.
- **Immediate background warmup on switch:** Selecting LibVLC loaded
  `libvlc.so` 7 ms after the tap, before opening any video. When the scan
  finished in the background while on the detail page, tapping Play allocated
  `c2.android.mpeg4.decoder` in **645 ms** with no black screen or HUD.
- **First-use preparing HUD & Cancel:** Tapping Play 7.0 s after switching
  (while the ~33.9 s cold scan was in flight) showed the 500 ms-debounced
  `"Preparing LibVLC fonts for first use…"` spinner with **Cancel** until
  decoding started 27.2 s later; the burned-in clock advanced to `00:01:40.417`.
  In a second clean cycle, tapping Cancel 3.6 s after Play returned cleanly to
  the detail page while the background scan completed at 33.4 s; re-playing
  allocated the decoder in **351 ms**.
- **Warm cold-process relaunch:** After force-stopping and reopening, `libvlc.so`
  loaded 2.101 s after process start (the 2 s cold-start deferral window), no
  fontconfig cache rewrite occurred, Play allocated the decoder in **401 ms**,
  and no preparing HUD flashed.
- **Note on perf logs:** `app/proguard-rules.pro` strips `android.util.Log.i`
  in release builds, so `[JellyPlay][perf] vlcFontCacheMs=…` is omitted from
  signed beta logcat; timings above come from `libvlc.so` load, fontconfig
  cache-write audit, and `CCodec` decoder-allocation timestamps.

Temporary evidence for this follow-up lives under `/tmp/jp-0121-v2/`.
The temporary beta install, proxy, ADB reverse mapping, and test server were
removed afterward; existing stable and debug installs and rotation (`1`/`0`)
were preserved.
