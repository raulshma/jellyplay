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

Screenshots and the request-path log are temporary evidence under
`/tmp/jp-0121-check/`. The log omits query strings and request headers.
