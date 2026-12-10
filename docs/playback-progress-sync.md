# Playback progress sync

JellyPlay reports every play, pause, and stop back to the Jellyfin server so
resume positions, "watched" state, and Continue Watching stay accurate across
devices. This doc explains how that flow works **online**, what happens
**offline**, and how the two are reconciled when connectivity returns.

## Feature overview

- 🔁 **Single chokepoint** — every play path (video, audio, external
  player, and book reading) funnels through `PlaybackRepository`, so offline
  handling lives in one place. (Live TV is the exception: live tunes
  currently send no session telemetry.)
- 📥 **Offline outbox** — playback events captured while offline are staged in
  a Room table and drained automatically on reconnect.
- ⚖️ **Latest-wins reconciliation** — on reconnect, local cached progress is
  compared against fresh server state and the newer side wins.
- 🔄 **Cascade sync** — marking a season/series played or unwatched online
  mirrors the server's child-cascade into the local offline store.
- 🔔 **Visible status** — the home header shows a pending-sync badge; a
  low-priority notification appears while the drain runs.

## Architecture

```
 Player (video / audio / external)
        │  reportPlaybackStart / Progress / Stopped
        ▼
 PlaybackRepositoryImpl  ◄────────── PlaybackOutboxRepository
        │                                │
        │ online + success → apiClient   │ enqueue on offline / failure
        │ online + failure → enqueue     │ coalesce PROGRESS per item
        │ offline        → enqueue       │
        ▼                                ▼
 family ApiClients            PlaybackSyncWorker  (drain + reconcile)
                                       ▲
                                       │  enqueue on reconnect + periodic
                            PlaybackSyncReconnectListener
                                       ▲
                                       │  + UserDataSyncScheduler.enqueueNow
                              NetworkMonitor.networkStatus
```

The diagram is Android-shaped. On desktop the same drainer runs
in-process (`DesktopPlaybackSyncScheduler`): startup drain,
reconnect/offline-toggle edges, and manual Sync now — there is no
periodic backstop and no drain notification.

## Online reporting

Three event types are reported to the Jellyfin `/Sessions/Playing` endpoints:

| Event | Trigger | Endpoint |
|---|---|---|
| **Start** | Playback begins | `reportPlaybackStart` |
| **Progress** | Every 10 s (a paused, unmoving position reports once) | `reportPlaybackProgress` |
| **Stop** | Playback ends, the player is cleared, or a stalled stream is detected at the tail (stop-reported at full duration) | `reportPlaybackStopped` |

Each reporter (`PlaybackProgressReporter` for video,
`AudioProgressReporter` for audio, `ExternalPlayerReports` for external
players) calls
the matching `PlaybackRepository` method, which delegates to
the playback family client (`PlaybackApiClient`). The result is fire-and-forget from the reporter's
perspective — the repository absorbs failures.

### Incognito mode

When incognito mode is enabled, `PlaybackProgressReporter` (video) skips
reporting entirely via its per-cycle gate (`getIncognitoModeEnabled()`).
No outbox entries are created. This is the correct behavior — incognito
watches should never reach the server. (The audio reporter has no
incognito gate; its only gate is a remote/cast session owning reporting.)

## Offline handling

`PlaybackRepositoryImpl` consults `OfflineModeManager.isOffline` before each
report. The decision matrix:

| State | Action | Returns |
|---|---|---|
| Online + API success | Delegate to `apiClient` | `Result.success` |
| Online + API failure | Enqueue to outbox, return the failure | the API `Result` failure |
| Offline | Enqueue to outbox, skip API | `Result.success` |

Callers ignore the result (reporters are fire-and-forget), so returning
the failure is harmless; enqueueing guarantees eventual delivery.
Book-progress reporting is the exception: it always returns success.

### The outbox

`playback_outbox` table (Room, migrated via `MIGRATION_35_36`). Each row is one
event: `START`, `PROGRESS`, `STOP`, `PLAYED`, `UNPLAYED`, `FAVORITE`,
`UNFAVORITE`, or `BOOK_PROGRESS`. The first three carry the full playback payload (sessionId,
positionTicks, isPaused, playMethod, mediaSourceId); `PLAYED`/`UNPLAYED` carry
only the target state (a user-driven watched flip); `FAVORITE`/`UNFAVORITE`
carry only the target favorite state. All rows carry `recordedAt` (capture
time, for reconciliation) and `createdAt` (drain ordering).

**Coalescence** (`PlaybackOutboxRepositoryImpl`):
- Multiple `PROGRESS` entries for the same item collapse to one — the latest
  position/session/paused state wins. Only the most recent position matters.
- `START` and `STOP` never coalesce — each is a distinct session boundary.
- Enqueueing a `STOP` deletes earlier pending `PROGRESS` for the item under the
  coalescence mutex: the STOP carries the final position, and a surviving
  mid-position PROGRESS could otherwise drain after a dead-lettered STOP and
  leave the server at a stale mid position.
- `BOOK_PROGRESS` (book reading position) coalesces per item exactly like
  `PROGRESS` — latest page wins. It carries only `positionTicks` (the
  pageIndex × 10,000 encoding books persist in UserData). Replay posts
  `POST /Users/{userId}/PlayingItems/{itemId}/Progress` — books carry no
  playback session, so no START/STOP machinery surrounds it.
- `PLAYED`/`UNPLAYED` use a deterministic id (`played_state:$itemId`) so a
  re-flip REPLACE-lands in place — latest user intent wins, never more than one
  row per item. They do not touch the START/PROGRESS/STOP rows: a final position
  and a watched state are orthogonal and can coexist. `FAVORITE`/`UNFAVORITE`
  mirror this with `favorite_state:$itemId`.

### Local resume cache

Separately from the outbox, `PlaybackSession.persistPlaybackPosition`
writes the current position to `offline_media` on every position tick (throttled).
This is what the `SessionLoadPipeline`'s `resolveOfflineResumeTicks` hook reads
when resuming a downloaded item
offline. The outbox is the *upward* sync path; `offline_media` is the *local*
resume cache.

Two #153 hardening rules on this write path:
- Each progress write stamps `isPlayed = isWatchedPercentage(percentage)` —
  once playback crosses the watched threshold (95%), the local row itself reads
  as watched, even if the explicit threshold flip was lost to process death.
- `playback_state`'s upsert keeps `isPlayed` sticky on conflict
  (`isPlayed = playback_state.isPlayed OR excluded.isPlayed`): a sub-threshold
  tick racing the threshold flip must never downgrade the row back to unwatched.
  Only the explicit unwatch path clears the flag.

The session's stop report also falls back to `lastPersistedPositionMs` when the
engine reports position 0 right after `STATE_ENDED`, so the stop telemetry (and
the server's chance to resolve final resume position) is not silently dropped.

## Drain on reconnect

`PlaybackSyncReconnectListener` watches both `NetworkMonitor.networkStatus` and
the app's `OfflineMode`, firing `PlaybackSyncScheduler.enqueueNow()` whenever
the combined state becomes ready (validated Online + Offline Mode disabled).
That includes an Offline/Local → Online transition and turning **manual Offline
Mode** off while connectivity is already online. (`Local` is treated the same
as Offline here — a portal's LAN cannot *reliably* reach the server, so sync
drains wait for a validated connection; auto-offline, by contrast, stays
online over a Local network since the LAN server may answer.) It also fires
once at app start so
progress captured while the process was killed flushes shortly after launch.

`PlaybackOutboxDrainer.drainOnce()` — invoked by `PlaybackSyncWorker.doWork()`,
which maps the outcome to WorkManager retry/success:

1. **Bail** if Offline Mode is still enabled → success without
   draining. This releases the unique one-shot work slot; the ready-state
   listener immediately schedules a fresh drain when Offline Mode is disabled.
2. **Drop superseded telemetry**: once a `PLAYED` flip is staged for an item,
   its `START`/`PROGRESS`/`STOP` rows (and any `BOOK_PROGRESS`) are deleted
   without replay. A trailing
   STOP replayed after the flip can leave the server with a near-end position
   and `Played=false` (the #153 "watched offline, online home shows mostly
   completed" bug), and `markPlayedItem` already records a full-runtime
   position, so the telemetry carries nothing the flip needs.
3. **Drain** the outbox (oldest-first). For each entry, replay directly through
   the family ApiClients (bypassing the repository — a retry must not recurse into
   the outbox). On success, `outbox.delete(id)`. On failure, leave it and mark
   the run as failed.
4. **Push derived watched flips**: items with no undelivered `PLAYED`/`UNPLAYED`
   intent row (pending or dead-lettered — the intent row is the authority) that
   the drain snapshot still surfaces via a telemetry row, and whose local
   offline row already reads as watched (`isPlayed`, or ≥ the watched threshold
   via `isFinishedOffline`), get a `markPlayed` derived at drain time — the
   second net for a flip lost to process death at the threshold or an older
   build's missing row (#153). (An item whose entire outbox was lost is not
   surfaced here; reconcile's downloaded-items batch is its net.) The flip
   routes through `recordDrainedPlays` so the detail / home / catalogue
   caches drop in the same pass. `flip()` reports success even when the server call failed — it
   stages a `PLAYED` outbox row instead — so delivery is detected from the
   outbox: a row surviving the call means the flip did not land and the drain
   marks itself failed for retry.
5. **Reconcile** each successfully-pushed item, **plus downloaded items
   whose server state may have drifted even when the outbox is empty**
   (capped at 50 items per drain, 4-way concurrent; the rest defer to
   the periodic backstop — see below).
6. **Post foreground notification** only when outbox rows are being
   pushed (a reconcile-only run stays silent); dismiss on completion.
7. **Invalidate caches + emit a synthetic user-data change** for the drained
   items — open detail sessions and the home refresher listen on the same
   flow as WebSocket pushes and refresh, because the drain's `markPlayedItem`
   calls may never arrive as a `UserDataChanged` echo on this socket. Then
   trigger `UserDataSyncScheduler.enqueueNow()` so Continue Watching, Next
   Up, and detail caches re-fetch fresh server state instead of waiting for
   their 60s/2min TTLs or the 12h periodic tick.
8. **Return** success (all drained) or retry (some failed,
   under the retry budget). Budget-exhausted entries are already dead-lettered
   by then, so the drain always converges to success and the pending count
   reaches 0.

**Retry budgets** differ by event type: telemetry (`START`/`PROGRESS`/`STOP`)
dead-letters after `MAX_RETRIES` (3) attempts — a stale position is harmless.
User-intent events (`PLAYED`/`UNPLAYED`/`FAVORITE`/`UNFAVORITE`) get a much
larger budget (`MAX_INTENT_RETRIES`, 10) before dead-lettering — a
dead-lettered watched flip is a silently lost user action, which is precisely
the #153 report. Dead-lettered rows are skipped by every later drain and
excluded from the pending count; the only resurrection path is reconcile's
delete-before-push (below), which re-pushes the intent with a fresh budget.
(Desktop exception: every in-process drain runs at attempt 0, so budgets
never exhaust there — a persistently failing row stays pending until the
next reconnect, manual sync, or restart.)

`reconcileOfflineRow` reports a sealed `ReconcileOutcome`: `Changed(result)` /
`NoChange` / `UndeliveredIntent`. The last one — `flip()` failed server-side
and re-staged the outbox row — marks the drain failed for retry: returning
success there would strand the freshly enqueued row until the 4-hour periodic
backstop. A reconcile that merely *throws* stays best-effort/ignored, as
before.

A 4-hour periodic backstop (`PlaybackSyncScheduler.enqueuePeriodic`) catches
any drain the reconnect signal misses.

## Reconciliation (latest-wins)

After pushing local progress up, the drainer's
`reconcileOfflineRow(itemId)`
compares the local `offline_media` row against fresh server state. Three
branches, with an undelivered-intent exception on the first two (#153):

1. **Server says played** → reset local to played (position 0, percentage 100).
   Covers: watched half offline, finished online, back offline.
   *Exception*: if an undelivered `UNPLAYED` intent exists for the item
   (pending or dead-lettered), the user marked it unwatched offline and the
   server never heard it — the server's watched state is not newer knowledge,
   so the unwatched flip is re-pushed instead.
2. **Local played but server unplayed** → `applyPlayedState(itemId, false)` with
   hierarchy cascade. Covers: marked season unwatched online, reconnect races
   the offline cascade.
   *Exception*: if an undelivered `PLAYED` intent exists (pending or
   dead-lettered, or an offline watch whose flip was lost), the watch never
   reached the server — `markPlayed` is pushed instead of clearing the local
   state.
3. **Neither played** → timestamp comparison. If server `lastPlayedDate` is
   newer than local `lastPlayedDate`, overwrite local position from server.
   Otherwise leave local (it's authoritative).

In both intent branches the intent row is deleted **before** the push:
`flip()` re-enqueues it when the server call fails, so the row survives
exactly when the intent is still undelivered — and a formerly dead-lettered
row returns with a fresh retry budget instead of lingering as a zombie that
every later reconcile re-pushes over newer state set on another device.

**Timestamp caveat**: `lastPlayedDate` from the Jellyfin SDK mapper is a bare
`LocalDateTime` string with no offset (see `JellyfinDtoMappers`); local rows are
stamped via `OffsetDateTime.now().toString()`. Both are parsed in the system
zone for comparison — the same zone the SDK used to produce the bare form.

## Cascade sync for seasons/series

Jellyfin's `markPlayedItem` / `markUnplayedItem` endpoints recurse into a
season's or series's children server-side. The client mirrors that cascade
locally so the offline screens stay consistent.

`MediaRepositoryImpl.markPlayed` / `markUnplayed` delegate the fan-out to
`PlayedStateSync.flip`, which:
1. **Offline** (or transient online failure): optimistically call
   `offlineRepository.applyPlayedState(itemId, isPlayed)` so the UI flips
   immediately, then `outbox.enqueuePlayedState(itemId, isPlayed)` for the
   worker to deliver on reconnect. Returns `Result.success` so the ViewModel's
   optimistic flip runs.
2. **Online + success**: call `apiClient.markPlayed/markUnplayed(itemId)`, then
   `offlineRepository.applyPlayedState(itemId, isPlayed)` as the mirror.
3. **Online + failure**: same as the offline path — apply locally + enqueue,
   swallow the failure.
4. `PlaybackStateDao.applyPlayedStateToHierarchy` runs one batch upsert
   matching `id == itemId OR parentId == itemId OR seasonId == itemId OR
   seriesId == itemId` — one query covers episode/season/series uniformly. It
   clears every matching resume position in both directions, matching
   Jellyfin's explicit watched/unwatched endpoints and preventing stale local
   progress from resurfacing in offline UI.

The offline write is best-effort (`runCatching`); the server mutation has
already succeeded (or is queued), and `PlaybackSyncWorker` reconciliation will
correct any drift on the next drain.

## Conflict resolution summary

| Scenario | Winner | How |
|---|---|---|
| Watched offline, reconnect | Server (gets the pushed position) | Drain + reconcile no-op |
| Watched offline to completion | Server (marks played) | Drain pushes STOP; reconcile confirms |
| Half offline → finish online → back offline | Server | Reconcile branch 1: server played wins |
| Marked unwatched online → offline | Server | Immediate cascade via `applyPlayedState` |
| Marked watched/unwatched **offline** | Outbox | `enqueuePlayedState` + local mirror; drained on reconnect |
| Race: marked unwatched, reconnect before cascade lands | Server | Reconcile branch 2: server unplayed wins |
| Multi-device: another device marks played | Server | Reconcile by timestamp (server newer) |
| Watched offline, flip row lost (process death) | Local | Drain-time derived `markPlayed` (#153) |
| Undelivered intent vs. server's opposite state | Local intent | Reconcile pushes the intent instead of mirroring the server (#153) |

## User-visible indicators

### Home header

Whenever entries are queued, the home status capsule shows a sync icon
with a count badge (capped at 99); while online it rotates to signal
draining. Tapping it opens the **Sync details sheet** — every queued
event with its title/poster, type, position, and age — with a manual
**Sync now** button (disabled while offline). With nothing queued,
nothing shows.

State flows through `SyncStatusStateHolder` (`PlaybackOutboxDao.countFlow()`
→ outbox repository → holder → home), not a raw ViewModel count.

### Device notification

`PlaybackSyncNotificationHelper` (channel `"playback_sync"`, `IMPORTANCE_LOW`):
- Foreground notification "Syncing watch progress" / "N items queued" while the
  drain runs.
- Count ticks down as entries drain.
- Cancelled the moment the drain ends — not persistent.
- `FOREGROUND_SERVICE_TYPE_DATA_SYNC` on Android 14+. No new permissions
  required (`FOREGROUND_SERVICE_DATA_SYNC` + `POST_NOTIFICATIONS` already in
  manifest).

## Testing

| Test file | Covers |
|---|---|
| `PlaybackRepositoryImplTest` | Chokepoint: online success/failure, offline enqueue, field propagation, STOP clears stale PROGRESS |
| `PlaybackOutboxRepositoryImplTest` | Coalescence (session/position/paused), no-coalesce for START/STOP, drain order, countFlow reactivity |
| `PlaybackOutboxDrainerTest` / `PlaybackOutboxDrainerResilienceTest` (jvmTest) | Empty outbox, offline retry, drain+delete, partial failure, reconcile branches, dead-letter budgets |
| `PlaybackSyncWorkerResilienceTest` + `OfflineWatchSyncContractTest` (androidHostTest) | Worker mapping, enqueueNow trigger, end-to-end watch sync contract |
| `PlaybackSyncSchedulerTest` | Periodic + enqueueNow work, KEEP policy idempotency |
| `PlaybackSyncReconnectListenerTest` | Offline→Online transition fires drain; steady-state doesn't |
| `UserDataSyncSchedulerTest` | Periodic + enqueueNow (post-drain cache refresh) |
| `OfflineMediaDaoTest` | `PlaybackStateDao.applyPlayedStateToHierarchy` cascade: series/season/episode, no-op for unknown |
| `MigrationTest` | `playback_outbox` table created via `MIGRATION_35_36`, contiguity |

## Key files

| File | Role |
|---|---|
| `shared/core/data/.../repository/PlaybackRepositoryImpl.kt` | Chokepoint — online/offline decision per event |
| `shared/core/data/.../repository/PlaybackOutboxRepository.kt` | Outbox interface + coalescence |
| `shared/core/data/src/jvmShared/.../worker/PlaybackOutboxDrainerImpl.kt` | Drain choreography + reconcile |
| `shared/core/data/src/jvmShared/.../worker/PlaybackOutboxReplay.kt` | Entry-type → API dispatch (the single replay home) |
| `shared/core/data/src/androidMain/.../worker/PlaybackSyncWorker.kt` | Worker shell — maps drain result to retry/success |
| `shared/core/data/src/commonMain/.../worker/PlaybackSyncScheduler.kt` | Periodic + reconnect enqueue (interface) |
| `shared/core/data/src/androidMain/.../worker/PlaybackSyncScheduler.kt` (`PlaybackSyncSchedulerImpl`) | Android WorkManager impl |
| `shared/core/data/src/jvmMain/.../worker/DesktopPlaybackSyncScheduler.kt` | Desktop in-process impl (attempt-0 drains, no periodic backstop) |
| `shared/core/data/src/androidMain/.../worker/PlaybackSyncReconnectListener.kt` | Offline→Online trigger |
| `shared/core/data/src/androidMain/.../worker/PlaybackSyncNotificationHelper.kt` | Drain notification |
| `shared/core/data/.../repository/PlayedStateSync.kt` | `markPlayed`/`markUnplayed` fan-out (`flip`) |
| `shared/core/data/.../repository/MediaRepositoryImpl.kt` | `markPlayed`/`markUnplayed` cascade |
| `shared/core/data/.../repository/OfflineRepositoryImpl.kt` | `applyPlayedState` wrapper |
| `shared/core/database/.../dao/PlaybackOutboxDao.kt` | Outbox queries + `countFlow` |
| `shared/core/database/.../dao/PlaybackStateDao.kt` | `applyPlayedStateToHierarchy` batch upsert |
| `shared/core/database/.../migration/Migrations.kt` | `MIGRATION_35_36` (outbox table) |

## Known limitations

- **Multi-device clock skew**: if another device's `lastPlayedDate` is
  future-dated relative to this device, the sanity guard in `reconcileOfflineRow`
  skips the overwrite. Rare in practice.
- **Audio resume**: the outbox fix covers audio reporting (same chokepoint),
  but audio resume doesn't read `offline_media` the same way video does. If you
  hit audio-specific offline resume issues, file a bug.
- **Pending-sync UI lives on Home only**: the badge, the sync details
  sheet, and manual Sync now are on the home screen; other screens don't
  surface the queue.
