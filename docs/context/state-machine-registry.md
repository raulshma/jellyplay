# State-machine registry — every implicit machine, its owner, and its disposition

Per-machine inventory behind [`state-machines.md`](state-machines.md) (the narrative
registry + migration recipe). This file is the auditable list: every named machine
with its file/owner, writers→readers, the illegal combination it can represent, and an
explicit decision. Appendix C enumerates every ratchet-counted file (spinner 62/48,
parked 10/7, composition 22/22 — totals cross-checked against `ImplicitStateRatchetTest`
ceilings) with the same columns. Appendix D extends both appendices to the `app/` shell,
TV, widgets, and `apps/desktop` (same shapes + a supplementary pass; D.0 reconciles the
named shell/desktop machines against §A–G so nothing is double-counted). Appendix B extends it to every file carrying a census shape
(`@Volatile` cell, nullable `Job` field, `-1` sentinel initializer, `String` status
field, saveable boolean) as of 2026-12-10, so nothing is reachable only by grep lore.

**What counts as a machine here:** ≥2 fields (or one field + a sentinel/null encoding)
that together answer one lifecycle question ("what phase is this in?") and can
represent a combination no writer intends. A single deliberate cell (a stats counter,
a cached last-value) is listed in Appendix B as `single-cell` and is *not* a machine —
forcing a sealed type onto it is ceremony (the DownloadsScreen divergence precedent).

**Decision taxonomy:** `KEEP` declared-correct as-is (incl. LANDED sealed machines) ·
`MIGRATED (date)` slot/phase landed this cohort · `DELETE` dead/write-only field:
delete when touched, never extend · `DEFER(trigger)` migrate when the named trigger
fires (owner touched / redesign scheduled / device or host pin exists) — until then
the shape is frozen by the ratchet or this row · `PINNED` deliberate quirk: changing
it is a policy decision, not a refactor.

W→R = writers → readers (owner-internal unless named). Grep seeds are the field
tokens a reader can re-run to verify the row.

## A. Landed sealed machines — KEEP (pins in each module's suites)

| Machine | Owner | Illegal combo now unrepresentable |
|---|---|---|
| WebSocket `WsConnectionPhase` | core:network `websocket/WsConnectionPhase.kt` | connected∧reconnecting; poison counters deleted with flags |
| `DiscoveryPhase`+`ConnectPhase` (AddServer) | auth `AddServerViewModel` | connecting∧tls-pending; double-tap (retry? nullability) |
| `LaunchPhase` (splash/session gate) | shell `SessionRestore`/`SessionCoordinator.phase` | authenticated∧needs-auth flash frame |
| `LoginPhase`+`LoginError` | auth `AuthViewModel` | submitting∧failed; stuck-saveable spinner after process death |
| Player error/load (`PlaybackErrorUi`? + `LoadPhase`) | player-video | error dialog ∧ stale title load |
| `CastSessionPhase` (read-through projections) | core:data `cast/CastSessionPhase.kt` | sync `.value` stale window (Eagerly `stateIn` banned) |
| `ShellSurface`+`AppUpdateDecision` gating | app `ShellSurface` | update overlay mid-onboarding stamping dismissal |
| Editor Load/Save/Search/Download phases | editor `EditorViewModel` | save∧idle ambiguity; search/download deliberately TWO machines (overlap reachable). **PINNED quirk:** Save no-item early-return strands `Saving` — do not silently fix |
| `SeerrBridgePhase` | settings `SeerrBridgeController` | busy∧waiting confusion; timeout strands code |
| `RestorePhase` (admin backups) | admin `AdminBackupsViewModel` | Restoring∧Complete both true |
| `SnapshotActionPhase` | settings `JellyPlaySyncViewModel` | create∧export both running |
| Play-On session target | app `PlayOnViewModel` | target named before Connected; vanished session keeps name |
| `HomeLoadPhase`, `LibraryLoadPhase`, live-buffering chrome, subtitle search machines, `PersistedIdentity`, `updateSession`, requests `liveSelectedIds`, mute/duck, crossfade bracket | home/library/livetv/session owners (see domain docs) | per-domain illegal combos pinned at owners |
| Restore wizard (`SourcePhase`/`DiffStage`/`SecretsPhase`/`ApplyPhase` + Rules) | settings `RestoreWizardViewModel` | two wizard faces; passphrase-arm dismissal leak |
| `SyncCapabilityState<T>` per section | settings `JellyPlaySyncViewModel` | four-meaning sentinel nulls |
| `AnalyticsLoadPhase` | admin analytics/transcodes VMs | refreshing∧loaded∧failed combos; stale-session overwrite |
| `SelectedLogFile` atomic value + `LogPanelPhase` | admin `LogsViewModel` | torn name/content/lines mid-load |
| VLC deferred-play verify | player-video `DeferredPlayVerifier` | play-never-issued ∧ no error (declared deviation kept) |
| Cinema intro single-flight slot | `PlaybackSession` sessionTasks | double intro |
| Channel one-shots (settings/admin/insights/newsletter/series) | respective VMs + `UserMessageBus` | replayed parked message re-firing |
| Sheet slots: `SearchSheet`, `DiscoverRowSheet`, `LanguageSettingsDialog`, `RestoreWizardDialog`, `OverflowSubmenu`, `ColorPickerTarget`, `AudioPlayerSheetStack.current`, `AppBarMenu`, `ResyncSheet`, `LibrarySheet`, `PlayerSheet` | feature screens | two sheets stacked (one slot) |
| Cast picker dismissal split (user vs teardown) | player-audio `CastButton.android` | SSDP churn self-closing picker |
| `SavePhotoPhase`+back ladder | photos VM/screen | `isSaving && result` both set |
| Dream slideshow cursor/loop | app tv `DreamSlideshowAdvancer` | zero-writer `isAnimating` (deleted) |
| Widget config `update()` mutex; `stop()` cancel+join | app widget VMs/host | lost update; collectors outliving gate reset |
| Subtitle-delay flush + cast handoff latch | player-video `SubtitleDelayOverlay`/VM init | deadened re-seed guard (redundant reload) |
| `AddressOperationPhase` + switch-failure slot | settings `ServerManagementViewModel` | parked message; guard-free re-entry **PINNED verbatim** (flagged) |
| `SecurityDialogPhase` + `QuickConnectAuthorizePhase` + Rules | settings `SecuritySettingsScreen` | ghost error after scrim-close race; loading∧error |
| `JellyPlayEventsSessionPhase` + controller | core:data | three Job slots disagreeing with phase |
| MPV surface reattach policy (#220) | player-video `MpvSurfaceReattachPolicy` | mid-session re-attach reload; `vo=[null]` black screen |
| `PlaybackProgressLatches` holder | player-video | reset-set drift re-opening mark-watched-on-error. **PINNED:** `cancelJobs` keeps `errorLatch`+stop-dedup deliberately; `stalledLastAdvancedAtMs` cleared by neither, on purpose |
| `AudioRepeatMode` enum (Int only at persistence edge) | core:data | shadow loading flags in adapters (deleted) |

## B. Migrated 2026-12-10 — dialog/sheet slot cohort (this registry's cohort)

| ID | Machine | Owner file | Shape before → after | Illegal combo removed | Pin |
|---|---|---|---|---|---|
| M-1 | Admin dashboard dialogs + broadcast send | admin `dashboard/AdminDashboardScreen.kt` | 3 `show*Dialog` booleans + `isBroadcasting`/`broadcastFailed` → `AdminDashboardDialog` slot + `BroadcastPhase` via `BroadcastComposerRules` | two dialogs stacked; Sending∧Failed | `AdminDashboardDialogSlotTest` (8) |
| M-2 | Editor Images sheets | editor `components/ImagesTab.kt` | `showUploadSheet`/`showBrowseSheet` → `EditorImagesSheet` slot | two sheets stacked | `EditorTabsSheetSlotTest` (4) |
| M-3 | Editor Subtitles sheets | editor `components/SubtitlesTab.kt` | `showUploadSheet`/`showSearchSheet` → `EditorSubtitlesSheet` slot | two sheets stacked | same suite |
| M-4 | Home-layout presets surfaces | settings `HomeLayoutPresetsScreen.kt` | 2 booleans + `actionTarget` + `resetConfirm` → sealed `HomeLayoutPresetsSheet` (`Action(preset)`) | sheet+sheet+dialog pile | `HomeLayoutPresetsSheetSlotTest` (3) |
| M-5 | Detail top-bar options menu | details `DetailTopBar.kt` | `menuExpanded`+`showTvOptionsMenu` → `DetailOptionsMenu` slot + pure `detailOptionsMenuForTv` fork | dropdown ∧ TV sheet over each other | `DetailTopBarMenuSlotTest` (3) |
| M-6 | Access-schedule time pickers | admin `users/detail/components/AccessScheduleSheet.kt` | `pickingStart`/`pickingEnd` → `AccessScheduleTimePicker` slot | two time pickers stacked | `AccessScheduleTimePickerSlotTest` (2) |
| M-7 | Editor screen dialogs (saveable) | editor `EditorScreen.kt` | 2 `rememberSaveable` booleans → `EditorScreenDialog` enum + ordinal `EditorScreenDialogSaver` (MutableState saver, NavigationState precedent); out-of-range restore → None | discard-dialog ∧ refresh-sheet both saveable-true | `EditorScreenDialogSlotTest` (3, saver round-trip) |

Composition ratchet: 34 → 25 (M-1…M-4) → 22 (M-5, M-7; ceiling+floor lowered together).
Parked-message stale floor repaired the same day: 15 → 10 (live residue in
settings/music VMs — migrate to Channel/terminal-phase when those VMs are touched).

## C. Tier 1 — highest risk / agent-trap (individual dispositions)

| ID | Machine (owner) | W→R | Illegal combo / failure | Decision |
| --- | --- | --- | --- | --- |
| T1-1 | Audio queue cursor `currentIndex=-1` — `AudioQueueStateCore.kt` (core:data commonMain) | W: core transition fns + adapters (`_currentIndex` adapter-side by design) → R: 33 prod files (seed `currentIndex`) | `-1`≡empty∧index-0 sentinel confusion; index valid ∧ queue empty | DEFER(redesign): sealed cursor changes public `StateFlow<Int>` + sync `.value` readers; migrate only with read-through projection pin + androidHost lane. Trigger: desktop/Android adapter unification (`decisions-and-ci.md`) |
| T1-2 | Audio persisted `isPlaying` column | W: persist writer → R: **none** (restore ignores it) | write-only trap: "fixing" restore plausibly cold-start autoplays | DELETE-on-touch: delete column or KDoc write-only-diagnostic when the entity/migration is next touched |
| T1-3 | Track-selection authority (8 fields) — player-video `TrackSelectionHelper.kt` | W: hub verbs/policy → R: `PlaybackSession`, sheets | held-selection ∧ auto-reset ("subtitle flashes then resets"); unlatch-on-auto comment-only | DEFER(redesign): `SelectionAuthority` sealed type needs the hub's 657-line-adjacent suites + device pass. Trigger: next subtitle-selection bugfix, tests-first |
| T1-4 | Token validity over time — core:data `AuthRepositoryImpl` | W: restore/switch 401 checks → R: session flows | valid-token ∧ revoked-server ghost session until restart | DEFER(feature): `SessionValidity(Valid/Revoked/Unverified)` is a behavior addition (mid-session 401 handling), not a shape fold. Trigger: product decision on steady-state revocation UX |
| T1-5 | `PlayerHostExitState.isHostFinishing` — player-video androidMain | W: `MainActivity` lifecycle (2 files, seed `isHostFinishing`) → R: VM teardown handled-offer marker | finishing=false (LMK eviction) ∧ teardown persists marker → next cold start silently skips resume prompt | DEFER(trigger: PlayerActivity lifecycle touch): needs activity-lifecycle pin; shape (process-global volatile) itself is the deliberate seam |
| T1-6 | ServerManagement cert family (`_selfSignedTrustHosts`/`_clientCertificateStatus`/`_certificateMessage`/`_isCertificateOperationInProgress`) — settings `ServerManagementViewModel.kt` (all 4 fields: 1 prod file) | W/R: VM-internal + screen | operation-in-progress ∧ success message; cert status ∧ parked message | DEFER(when-touched): fold into the existing `AddressOperationPhase` family when cert flows next change; screen-local settle-by-hand is the risk |

## D. Tier 2 — cross-module shapes

| ID | Machine (owner) | W→R | Illegal combo / failure | Decision |
| --- | --- | --- | --- | --- |
| T2-1 | Download lifecycle: `status:String` column + `pausedReason` + `retryCount` — core:database `Entities.kt`/`DownloadDao.kt`, core:data `DownloadRepository*`/`DownloadFailurePolicy.kt` (seeds: `pausedReason`,`retryCount` 8 prod files each) | W: many DAO writers → R: downloads UI/policy | status-string ∧ pausedReason contradicting it; bytes-vs-file invariant comment-only | DEFER(redesign): route ALL status writes through one transition fn — migration + writer audit required. Trigger: next downloads-lifecycle feature |
| T2-2 | `VideoPlayerUiState` cluster (`isPlaying`/`isBuffering`/`isInitializing` + screen remembers + `subtitleHubResetFirst` one-shot) — player-video | W: session/engine → R: screen chrome (12/7 files for buffering/initializing seeds) | playing∧buffering∧initializing combos; one-shot consumed twice | DEFER(when-touched): partially compensated by JVM-tested precedence folds; fold cluster when chrome next changes |
| T2-3 | Warm-next trio — `PlayerSessionManager.kt` (3 `Job` fields + latches) | W/R: session-internal | warm-next armed ∧ no next; double single-flight | DEFER(when-touched): two-latch split is deliberate (see Up Next module) — document, don't merge blindly |
| T2-4 | Playback-session arbitration — `PlaybackSessionManager` | W/R: session-internal | two sessions believing they own the engine | DEFER(when-touched) |
| T2-5 | CastManager triad `released × consumerRefCount × scope-cancelled` + `activeStrategyName` free string — core:data androidMain `CastManager.kt` (seed: both names 1 prod file) | W: register/unregister/release → R: cast consumers | released=true ∧ consumers holding live refs; dangling strategy name (3 different fallbacks); sticky-DLNA string compare | DEFER(redesign): `CastManagerLifecycle` sealed + typed route enum + one resolver; needs androidHost pin. Trigger: next cast lifecycle bug |

## E. Tier 3 — per-VM/per-screen leftovers (each row its own trigger: owner next touched)

| ID | Machine (owner file) | W→R | Shape | Illegal combo | Decision |
| --- | --- | --- | --- | --- | --- |
| T3-1 | Users admin load — `admin/users/UsersViewModel.kt` | W→R: W: `UsersViewModel.loadUsers` (loadInto arms) → R: users screen `when` | `isLoading`+`error` via `loadInto` | loading∧error both rendered by `when` order luck | DEFER(owner-touched): adopt shared sealed load phase with T3-2…T3-4 in one cohort |
| T3-2 | Devices admin load — `admin/devices/DevicesViewModel.kt` | W→R: W: `DevicesViewModel.loadDevices` → R: devices screen | same | same | DEFER(same cohort) |
| T3-3 | ScheduledTasks load — `admin/tasks/ScheduledTasksViewModel.kt` | W→R: W: `ScheduledTasksViewModel.loadTasksLadder` → R: tasks screen | same (`loadTasksLadder`) | same | DEFER(same cohort) |
| T3-4 | Transcodes load — `admin/transcodes/*ViewModel.kt` | W→R: W: transcodes VM load → R: transcodes screen (gate-drop resets `initialLoadStarted`) | same family | same | DEFER(same cohort; note Analytics twin already sealed) |
| T3-5 | LiveTV Channels — `livetv/channels/ChannelsViewModel.kt` | W→R: W: `ChannelsViewModel` load → R: channels screen | channels+`isLoading`+error triple | empty∧loading∧error overlaps | DEFER(owner-touched): one sealed phase per VM, screens already `when` on booleans |
| T3-6 | LiveTV ChannelDetail — `livetv/channeldetail/ChannelDetailUiState.kt` | W→R: W: channel-detail load → R: detail screen (3-property predicate) | 3-property spinner predicate | spinner predicate ∧ content both derivable | DEFER(owner-touched) |
| T3-7 | LiveTV Epg — `livetv/epg/EpgViewModel.kt` | W→R: W: `EpgViewModel` load → R: epg screen | pair (loading/error) | as T3-5 | DEFER(owner-touched) |
| T3-8 | LiveTV Series/Schedule/Recordings/Programs VMs | W→R: W: each VM's load → R: own screen (×4 files, Appendix C.1) | same triple pattern ×4 files | as T3-5 | DEFER(owner-touched) |
| T3-9 | Search VM sibling flows + non-snapshot `suggestionsLoaded` — `feature/search/*ViewModel.kt` | W→R: W: search VM flows → R: search screen + `snapshotFlow` wake sites | 8+ flows hand-synced | suggestionsLoaded lagging list (snapshot-invisible stale) | DEFER(owner-touched): single state + snapshotFlow wake pin per CODING_STANDARDS |
| T3-10 | `HomeSearchStateHolder` 3 flows manual lockstep — home feature | W→R: W: holder setters (3 flows) → R: home search overlay reads | 3 flows | torn triple read | DEFER(owner-touched) |
| T3-11 | Settings VM cache trio — `settings/SettingsViewModel.kt` | W→R: W: settings VM cache fills → R: settings screens | cached slices + flags | cache-valid ∧ stale slice | DEFER(owner-touched) |
| T3-12 | Music `composeState` booleans beyond load mode — music VMs | W→R: W: music VMs' `composeState` setters → R: music screens | scattered flags | mode∧loading cross-products | DEFER(owner-touched) |
| T3-13 | MainViewModel pending trio (`_pendingRoute`/`_pendingSearchQuery`/`_surpriseOnLaunch`) — shell | W→R: W: shell intent producers → R: navigator/deep-link consumers | 3 nullable signals | route∧search∧surprise all pending (last-writer-wins by collection order) | DEFER(owner-touched): consider one pending-intent slot |
| T3-14 | `SeerrDetailUiState` dual-payload nullability — details | W→R: W: detail VM → R: `SeerrDetailView.of` fold at screen root | movie?∧tv? both nullable | both-null ∧ both-set renders | DEFER(owner-touched): `SeerrDetailView.of` fold already single-sites the union at screen root |
| T3-15 | Requests `isLoading` ladder + dual error channels — `requests/RequestsViewModel.kt` | W→R: W: requests VM actions → R: requests screen banner/list | ladder + 2 error slots | two errors race to banner | DEFER(owner-touched) |
| T3-16 | `SyncPlayGroupsUiState` + `lastOpenKey` | W→R: W: syncplay VM → R: groups screen | state + last-open key | open-key ∧ list-generation mismatch | DEFER(owner-touched) |
| T3-17 | AppLock `pinError` saveable — shell | W→R: W: lock screen PIN entry → R: lock screen banner (saveable) | saveable error string | error restored after unlock (ghost banner) | DEFER(owner-touched): check non-saveable precedent (LoginPhase pin) |
| T3-18 | Onboarding step `Int` + persisted flag | W→R: W: onboarding VM `navigateToPage` → R: wizard pager + persisted flag | Int step | step out of range after IA regroup (wizard-mirror derived axis mitigates) | KEEP-declared: single-owner Int with derived step axis; revisit only if steps become non-linear |
| T3-19 | `BackExitHost` timestamp sentinel | W→R: W: back-press host → R: exit decision (timestamp compare) | `lastBackAt=0` pattern | first-press ∧ double-press ambiguity at t≈0 | DEFER(owner-touched): nullable Long |
| T3-20 | Downloads `showRowsSheet` singleton — `DownloadsScreen.kt` | W→R: W: armed-series card tap → R: `DownloadsScreen` sheet render (only writer/reader: the flag itself) | 1 boolean | none representable (single surface) | KEEP-declared divergence (ratchet allowlist 2026-11-21) |

## F. Tier 4 — well-owned, migrate only if touched (KEEP until touch)

| ID | Machine (owner) | W→R | Decision / trigger |
| --- | --- | --- | --- |
| T4-1 | `GoingOnlineFlag` (core:data offline) | W→R: W: offline/online transitions → R: gated sync/download paths | KEEP; single-purpose flag module, tested |
| T4-2 | `SleepCountdown` (core:data playback) | W→R: W: sleep-timer start/stop → R: audio engine end-of-queue hook | KEEP; countdown semantics owned, try/finally bracket |
| T4-3 | `SessionRestorationController` | W→R: W: restore pipeline stages → R: session flows | KEEP; staged pipeline owned (see R-AUTH-5 for its residue) |
| T4-4 | PlaybackFocus family (`DefaultPlaybackFocus.kt` 3 volatile) | W→R: W: focus gain/loss events → R: playback focus consumers | KEEP; ADR-0004-owned |
| T4-5 | `EngineStateChassis` (player-contract) | W→R: W: engine adapters via chassis → R: all engine consumers | KEEP; the chassis every engine rides — change is contract-wide |
| T4-6 | PlaybackSettings redetect (`PlaybackSettingsViewModel.kt` 2 Jobs) | W→R: W: redetect action → R: playback settings rows (4 pins) | KEEP; try/finally + 4 pins exist |
| T4-7 | `DiscordIpcClient` five-field lifecycle | W→R: W: IPC connect/disconnect → R: presence reporter | KEEP; converge-on-reconnect absorbs transient disagreement (declared) |
| T4-8 | `FloatingPlayerState` | W→R: W: floating overlay service lifecycle → R: mini-player UI | DEFER(owner-touched): service crash w/o onDestroy sticks `isActive`; `artworkUrl` outlives overlay |
| T4-9 | MainContent mini-player triad (4 flag combos + corrective re-arm) | W→R: W: main-content host → R: mini-player render (corrective re-arm) | DEFER(owner-touched): corrective re-arm is the symptom — fold to sealed mini-player phase when shell next changes |
| T4-10 | `ServerAddressRouter.lastReselectAt` (4 volatile, core:network) | W→R: W: `ServerAddressRouter` probe entry (seed `lastReselectAt`, 1 prod file) → R: reselect throttle (same file) | KEEP-declared transient: stamped before probes, cancelled round consumes throttle window, self-heals |
| T4-11 | `MpvSoftwareRenderEngine.lastPullFailureCode` (public @Volatile) | W→R: W: mpv pull path → R: diagnostics readers (public @Volatile) | KEEP-declared diagnostics cell |
| T4-12 | `PlayerActivity.pipActionReceiver` null-field mirror | W→R: W: activity PiP callbacks → R: receiver dispatch (null-field mirror, PlayerActivity) | KEEP; practically unreachable (documented) |

## G. Residue registers (auth/session · shell/lifecycle · data/sync · playback · feature · core)

Each row: owner from the paragraph registers in `state-machines.md`; decision is
DEFER(owner-touched) unless marked, with the trigger being the named owner's next
behavioral change. Illegal combos are the failure named in the register.

| ID | Machine | W→R | Failure if mishandled |
| --- | --- | --- | --- |
| R-AUTH-1 | `ServerInfo.isConnected` (stored-token) vs `AuthRepository.isConnected` (WS handshake) | W→R: W: DB token projection / WS handshake resp. → R: auth-gated UI (seed `isConnected`, 37 prod files — two meanings) | two notions, one word — consumers pick wrong one. DEFER: rename one when auth next touched |
| R-AUTH-2 | `RealtimeSessionController` auth-edge arm | W→R: W: auth flow publisher → R: `RealtimeSessionController` edge arm | true-edge before flows populated no-ops, never retries — safe only via atomic publish 2 layers up. PINNED-by-construction; DEFER(doc at owner) |
| R-AUTH-3 | WS client five @Volatile credential-snapshot fields + stale endpoint after failover (`JellyfinWebSocketClient.kt` 5 vol/3 job) | W→R: W: WS client credential refresh → R: reconnect ladder (`JellyfinWebSocketClient.kt`) | stale creds served to reconnect ladder. DEFER(owner-touched): one snapshot value object |
| R-AUTH-4 | `restoreSession` staged pipeline (code position + booleans + second deferred pass) | W→R: W: restore pipeline stages → R: session flows (second deferred pass) | stage skipped ∧ session half-restored. DEFER(redesign with T1-4) |
| R-AUTH-5 | Server-health double publisher (monitor vs AuthViewModel map seeding ALL Checking) | W→R: W: `ServerHealthMonitor` + `AuthViewModel` map seeder → R: server list/header (two publishers) | list/header disagree on Checking. DEFER(owner-touched): single publisher |
| R-AUTH-6 | Quick sign-in recency-vs-pointer order + success-without-session tri-state | W→R: W: quick-sign-in outcomes → R: auth screens | signed-in ∧ no session render. DEFER(owner-touched) |
| R-SHELL-1 | State-loss restore strip 3 one-shots (`AtomicBoolean`→remember→route strip, 3 files) | W→R: W: `consumeStateLossRestore` AtomicBoolean → R: remember capture → route strip (3 files) | fresh-VM==state-gone rides retention, prose-enforced. DEFER(owner-touched): one-time consume value type |
| R-SHELL-2 | `PlayerActivity.justExitedPip` copied back by 4 callbacks | W→R: W: PiP callbacks → R: PiP restore decision copy-back (4 callbacks) | one callback forgetting = wrong PiP restore. DEFER(owner-touched) |
| R-SHELL-3 | Orientation intent across 2 activities + process death (#11/#186) | W→R: W: activity A intent → R: activity B reader + process-death restore | intent lost ∧ rotation wrong. DEFER(owner-touched) |
| R-SHELL-4 | `lockGateRedirected` one-shot + prewarm race (fail-closed 1s timeout drops notification-tap intent) | W→R: W: lock-gate redirect → R: prewarm consumer (1s timeout race) | redirect loop or dropped intent. DEFER(owner-touched) |
| R-SHELL-5 | `AppStartupPrewarms` init-order-as-line-order (incl. `delay(2_000)`); desktop `Main.kt` ordered boot | W→R: W: line order in `AppStartupPrewarms`/`Main.kt` → R: every startup consumer | reorder silently breaks prewarm/lock. PINNED order; KEEP with KDoc (already) |
| R-SHELL-6 | Desktop single-instance `FileLock` reachable only via shutdown hook | W→R: W: shutdown hook keeps FileLock reachable → R: second-instance check | deleting "unused" local = dual-writer profile corruption. PINNED — do not "clean up" |
| R-SHELL-7 | Desktop drop-file delete-as-ack 3-step; crash-marker consume-once | W→R: W: drop-file writer → R: running instance (delete-as-ack); crash-marker writer → next-start consumer | double-exec or lost crash marker. KEEP-declared protocol |
| R-SHELL-8 | `PlayerLifecycleManager.activeCallbacks` sole-driver convention (1 volatile) | W→R: W: sole-driver registration → R: lifecycle callbacks (`PlayerLifecycleManager.kt`, 1 volatile) | second driver double-registers. DEFER(owner-touched): enforce at type level |
| R-SHELL-9 | `MainActivity.castPreinitialized` | W→R: W: cast init → R: `MainActivity` warm-state readers | failure indistinguishable from warming. DEFER(owner-touched) |
| R-SHELL-10 | `AndroidPipController.reset()` hand-enumerated 10-cell clear (2 volatile) | W→R: W: PiP session events → R: `AndroidPipController.reset()` 10-cell clear (2 volatile) | added cell forgetting reset strands across sessions (#145 class). DEFER: holder-object reset (single `reset()` over the holder) when PiP next touched |
| R-SHELL-11 | `JellyPlayPlaybackService.onGetSession` null-guard + `reclaimAudioSessionIfDisplaced` (2 files hard-code holder rule) | W→R: W: service session bind/reclaim → R: both files' holder predicate | reclaim steals a playing holder's session. DEFER(owner-touched): one predicate home |
| R-SHELL-12 | 3 independent foreground-edge derivations (CacheManager/SettingsSyncBackgroundTrigger/HomeLifecycleSeam) | W→R: W: ProcessLifecycleOwner edges ×3 derivations → R: CacheManager / SettingsSyncBackgroundTrigger / HomeLifecycleSeam | edges disagree under rapid fg/bg. DEFER: one shared seam when any next changes |
| R-DATA-1 | `SyncBaselineEntity` ten 0/1 flags + six signature columns | W→R: W: sync baseline writers (10 flags + 6 signature cols) → R: sync diff/engine | 6-flag denormalization invariant KDoc-only; leaked `syncChecking=1` heals at next init sweep. DEFER(schema): needs migration; do not overload signature column (dedicated-flag precedent) |
| R-DATA-2 | `dataDegradingToDefaults` bypasses: `ServerIdentityStore` (throws), `PlaybackStore` (deliberate), `HomeDiscoveryStore` (inside fold) | W→R: W: corrupt-read catch sites (3 stores) → R: callers (throw vs default split) | corrupt read = crash vs silent-default inconsistency. DEFER(per-store policy decision) |
| R-DATA-3 | Playback outbox: dead-lettered rows counted by `hasUnsyncedIntent` (2 prod files) but invisible to indicator; desktop `attempt=0` never dead-letters | W→R: W: outbox drainer/DAO (`hasUnsyncedIntent`, 2 prod files) → R: sync indicator (dead-letter invisible) | indicator ∧ count disagree forever. DEFER(owner-touched) |
| R-DATA-4 | `playback_state` sticky-played ladder + no-FK id convention (#153/#157) | W→R: W: playback-state writers → R: sticky-played ladder readers | comment-discipline only. KEEP; heals are comment-pinned |
| R-DATA-5 | Scan rows: transient IO writes FAILED while worker returns retry(); DELETING halves written by another feature | W→R: W: scan worker + cleanup feature → R: scan-state observers | FAILED ∧ retrying simultaneously. DEFER(owner-touched) |
| R-DATA-6 | Push `Registering` no timeout edge | W→R: W: push registration → R: push consumers (no timeout edge) | stuck Registering forever. DEFER(owner-touched): timeout edge |
| R-DATA-7 | `JellyPlayCapabilityState` collapses 404/network into UNAVAILABLE | W→R: W: capability probe → R: plugin gates (`contractMismatch` side channel) | indistinguishable failure causes (contractMismatch side-channel mitigates). KEEP-declared w/ side channel |
| R-DATA-8 | PIN lockout grace rule derived twice; settings-sync exclusions in 3 registries | W→R: W: PIN lockout rule (derived twice); exclusion registries ×3 → R: lockout/settings-sync consumers | two derivations drift. DEFER(owner-touched): one fold each |
| R-DATA-9 | `SecureStorageHealMachine` un-enumerated backing states | W→R: W: heal attempts → R: secure-storage readers (in-memory fallback invisible) | failed heal silently serves in-memory writes. DEFER(owner-touched) |
| R-DATA-10 | `RecentLocalUserDataWrites` 3-min echo window (ALL-ids-in-window flips refresh policy) | W→R: W: confirmed user-data writes (announcer) → R: refresh-policy readers (3-min window) | window-edge flips policy both ways. KEEP-declared semantics; DEFER(trigger: echo bug) |
| R-DATA-11 | Series auto-download policy death from "last download row gone" + `dismissedAt=0` tombstone | W→R: W: download-row deletions + policy store → R: auto-download universe derivation | armed series silently disarmed. DEFER(owner-touched) |
| R-DATA-12 | Home SWR snapshot no TTL column ("latest row wins") | W→R: W: SWR snapshot writers (no TTL col) → R: home cold-start readers | ancient snapshot served as fresh. DEFER(schema) |
| R-PB-1 | `SessionPositionLedger` latches/sentinels (1 volatile+1 job) | W→R: W: session position ledger → R: restore/report consumers | sibling to PlaybackProgressLatches pins. DEFER(owner-touched with its pin suite) |
| R-PB-2 | `MpvCore.released` public mutable var (17 volatile in file) + desktop CAS twin | W→R: W: engine release (`MpvCore.kt`, 17 volatile) → R: every observer callback (guard-per-callback) | observer callback after release must guard everywhere. DEFER(redesign with T1-3 cohort) |
| R-PB-3 | mpv load-verify cluster (`pendingRequest`/`pauseRequested`/`loadVerify`/`loadRetryCount`) | W→R: W: load-verify ticker → R: retry/error arms (state inferred from ticker body) | state space inferable only from ticker body (v0.11.8 black-screen fix). DEFER(device-pinned; do not reshape without device pass) |
| R-PB-4 | MediaSession pin (5-field) + identity compares | W→R: W: metadata writers → R: MediaSession pin compare (5-field identity) | adding a metadata field without pin = silent staleness. DEFER(owner-touched): pin derives from field list |
| R-PB-5 | Up-next double single-flight latches + settle-then-consume | W→R: W: up-next latches ×2 → R: card/advance verdicts (deliberate split) | two-latch split deliberate. KEEP-declared |
| R-PB-6 | VideoPlayerScreen chrome flag cluster (6-arg precedence folds, JVM-tested) | W→R: W: chrome visibility inputs → R: 6-arg JVM-tested precedence folds | folds compensate. KEEP until chrome reshapes (ADR-0009 separate commit) |
| R-PB-7 | Desktop mpv `lastApplied` write-mirror caches | W→R: W: config applier → R: `lastApplied` mirrors (sub.* entered only) | ownership answered for `sub.*` only. DEFER(owner-touched) |
| R-PB-8 | Live pending-zap single slot ("latest zap wins" unstated) | W→R: W: live zap requests → R: single pending slot (latest-wins unstated) | zap ∧ zap race unstated. DEFER(owner-touched): state the rule |
| R-PB-9 | Initial-buffering watchdog per-engine-instance disarm | W→R: W: per-engine-instance arm → R: watchdog tick (disarm is PINNED) | **PINNED AS IS** by recorded decision — policy change only |
| R-FEAT-1 | Onboarding Seerr debounced-write Job quintet (flush centralized 2026-11-18; `lastSent*` echo triad seeds pre-load) | W→R: W: wizard flow verbs (flush centralized) → R: Seerr settings writes; `lastSent*` echo triad seeds pre-load | typing during load window clobbered. DEFER(owner-touched) |
| R-FEAT-2 | `lastEnabledGestureMode` stale-preference capture | W→R: W: gesture-mode pref read (captured once) → R: first-gesture handler | stale mode applied on first gesture. DEFER(owner-touched) |
| R-FEAT-3 | SubtitlesTab `hasSearched` remember duplicating VM projection | W→R: W: search button → R: `hasSearched && results.isEmpty()` no-results face (sheet-local duplicate) | resets per sheet-open; "no results" flash rules diverge. DEFER(owner-touched): derive from VM phase |
| R-FEAT-4 | MetadataTab PeopleEditor 3-state-in-2-fields | W→R: W: people-editor field edits → R: editor person dialog (3-state-in-2-fields) | illegal 4th combo. DEFER(owner-touched) |
| R-FEAT-5 | InputBindings `showCaptureDialog` saveable beside plain-remember `pendingNewRow` (1 savebool file) | W→R: W: capture dialog (saveable) vs `pendingNewRow` (plain remember) → R: input-bindings confirm | process death loses pending row (dialog restored, row gone). DEFER(owner-touched): pair the saveables |
| R-FEAT-6 | ShortcutsCustomize draft remember beside saveables | W→R: W: draft remembers → R: shortcuts customize save (draft not saveable) | draft lost on death while toggles restore. DEFER(owner-touched) |
| R-FEAT-7 | ShortcutsScreen `remember(filters)` reset by categories refresh | W→R: W: categories refresh → R: `remember(filters)` reset in ShortcutsScreen | user's filter selection wiped by data refresh. DEFER(owner-touched) |
| R-FEAT-8 | `PlayShuffleSplitButton` unsynced optimistic checkbox | W→R: W: local optimistic checkbox → R: VM shuffle truth (unsynced) | shows off when shuffle on. DEFER(owner-touched): read VM truth |
| R-FEAT-9 | ArrQueue refresh error writes into current list on land (UpcomingCalendar half FIXED 2026-12-10, epoch-guarded) | W→R: W: ArrQueue refresh landing → R: error banner writes into current list (calendar twin epoch-fixed) | stale error ∧ fresh list. LANDED (2026-12-10): ArrQueue refresh epoch-guarded via the shared `RefreshEpoch` (core:concurrency), mirroring the calendar twin — a stale refresh's failure arm and settle never land over the newer refresh |
| R-CORE-1 | `SessionsRealtimeChannel` + `ScheduledTasksRealtimeChannel` freshness-by-convention (`@Volatile lastPushAtMs` beside replay=1 flow) | W→R: W: channel pushes → R: dashboard freshness checks | consumer skipping check renders ghost sessions/tasks. MIGRATED (2026-12-10): both channels emit `StampedList(value, pushedAtMs)` atomically (core:network commonMain), distinctUntilChanged dropped so identical pushes advance the stamp; AdminRepository/AdminSessionFeed collapsed to the single stamped flow (lastPushAtMs members deleted); dashboard VM judges freshness from the stamp on the last snapshot its collector received |
| R-CORE-2 | `FavoriteFlagCache` caller-guess-beats-cache precedence | W→R: W: caller guess → R: favorite flag (guess-beats-cache, KDoc-declared) | KDoc-declared. KEEP unless it bites |
| R-CORE-3 | `ItemPlaybackPreferenceEntity` subtitleLanguage+subtitleDisabled contradictory pair (also 1 sentinel in model) | W→R: W: DAO writers (language+disabled pair) → R: `TrackSelectionHelper` restore precedence | both set = undefined precedence at DAO. DEFER(schema): one typed subtitleIntent slot w/ validated decode |
| R-CORE-4 | `LyricsRepositoryImpl` negative-cache-in-`artistName`-nullability (1 volatile) | W→R: W: lyrics negative-cache writes into `artistName` nullability → R: lyrics readers | null = "not cached" ∧ "cached negative" conflated. LANDED (2026-12-10): dedicated negative-cache column `lyrics_cache.noLyrics` (DB66, `Migration65To66` backfills from the former artistName-nullability predicate) — the column is no longer overloaded |
| R-CORE-5 | `GoogleCastIntegrationImpl` first-caller-wins `ensureCastPlayer` + pre-failure `sessionEvents` capture | W→R: W: first `ensureCastPlayer` caller → R: `sessionEvents` handler (pre-failure capture) | consumer swap w/o release routes drops to DEAD handler. DEFER(owner-touched) |
| R-CORE-6 | SyncPlay core clusters (`SyncPlayPlaybackCore.kt` 13 vol/5 job, `SyncPlayQueueCore.kt`, `TimeSyncManager.kt`) | W→R: W: syncplay cores' volatile cells → R: playback/queue consumers (multi-dispatcher writers) | session cells written from multiple dispatchers. DEFER(owner-touched): cells are the machine; a sealed phase over them is a redesign |

## H. How to use this registry

1. Touching a file in Appendix B? Its row (or Table A–G row) tells you the decision
   *before* you edit: KEEP/PINNED = don't reshape; DEFER(trigger) = this touch *is*
   the trigger — migrate per the recipe in `state-machines.md` or record why not.
2. Adding a machine? Add a row here the same commit; if it's mechanically countable
   (booleans, `show*` flags, parked fields), extend `ImplicitStateRatchetTest`
   vocabulary instead of prose (ceiling AND floor together).
3. Deleting a flag? Dead-flag rule: reader-with-no-writer is DELETED, never migrated.

## Appendix B — census file clusters (generated 2026-12-10)

Every production/test file under `shared/src/*/kotlin` carrying ≥1 census shape.
`sent:` `-1` sentinel initializers · `vol:` `@Volatile` fields · `job:` nullable
`Job` fields · `status:` `String` status fields · `savebool:` saveable booleans.
Disposition shorthand: named rows above win; otherwise `single-cell KEEP` for 1-field
files, `DEFER(owner-touched)` for multi-field clusters (the touch trigger above).
Test/fixture files are doubles of production machines, never machines themselves.

- `core/concurrency/src/commonMain/kotlin/com/raulshma/jellyplay/core/concurrency/FetchGovernor.kt` — job:1(job) → single-cell KEEP
- `core/concurrency/src/commonMain/kotlin/com/raulshma/jellyplay/core/concurrency/RestartableJob.kt` — job:1(job) → single-cell KEEP
- `core/data/src/androidHostTest/kotlin/com/raulshma/jellyplay/core/data/playback/AudioPlaybackManagerQueueSemanticsTest.kt` — sent:1(lastSeekIndex) → test-double KEEP
- `core/data/src/androidHostTest/kotlin/com/raulshma/jellyplay/core/data/playback/QueuePlaylistMirrorTest.kt` — vol:1(gate) → test-double KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/cast/CastManager.kt` — vol:1(released) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/cast/dlna/DlnaCastStrategy.kt` — vol:2(connectedDevice,discoveryActive); job:1(deviceFetchJob) → DEFER(owner-touched)
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/cast/dlna/SsdpDiscovery.kt` — job:1(discoveryJob) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/cast/remote/JellyfinRemotePlayCastStrategy.kt` — vol:2(connectedSessionId,discoveryActive) → DEFER(owner-touched)
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/log/Log.android.kt` — vol:1(minimumLevel) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/AmbientVideoPlayer.kt` — vol:1(currentUrl) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/AndroidPipController.kt` — vol:2(isControlsLocked,pipSourceRect) → DEFER(owner-touched)
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/AudioCrossfader.kt` — job:1(crossfadeJob) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/AudioPlaybackManager.kt` — job:1(positionJob) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/AudioPrefetchEngine.kt` — job:2(watchJob,triggerJob) → DEFER(owner-touched)
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/AudioStreamCache.kt` — vol:3(available,cachedUpstreamFactory,cachedCacheFactory) → DEFER(owner-touched)
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/BalanceAudioProcessor.kt` — vol:1(active) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/DynamicsCompressorAudioProcessor.kt` — vol:2(enabled,envelopeDb) → DEFER(owner-touched)
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/FrameRateMatcher.kt` — vol:1(originalModeId) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/HighPassFilterAudioProcessor.kt` — vol:1(enabled) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/JellyPlayNotificationProvider.kt` — vol:3(cachedBitmap,cachedAccentColor,cachedContentIntent) → DEFER(owner-touched)
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/ReplayGainAudioProcessor.kt` — vol:1(multiplier) → single-cell KEEP
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/playback/ThemeMusicPlayer.kt` — vol:2(currentPlayerItemId,muted); job:1(fetchJob) → DEFER(owner-touched)
- `core/data/src/androidMain/kotlin/com/raulshma/jellyplay/core/data/remote/RemotePlaybackReporter.kt` — job:1(progressJob) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/network/ServerHealthMonitor.kt` — vol:1(currentServerAddress) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/offline/GoingOnlineFlag.kt` — job:1(watchdogJob) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/playback/AudioLyricsManager.kt` — job:1(lyricsJob) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/playback/DownloadConcurrencyLimiter.kt` — vol:2(max,permits) → DEFER(owner-touched)
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/playback/PeriodicProgressReportLoop.kt` — job:1(job) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/playback/PlayerLifecycleManager.kt` — vol:1(activeCallbacks) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/playback/SleepCountdown.kt` — job:1(timerJob) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/playback/TranscodeReasonsRefresh.kt` — job:1(job) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/playback/focus/DefaultPlaybackFocus.kt` — vol:3(videoOsLegEnabled,videoLossDirective,musicDuckOnTransientLoss) → DEFER(owner-touched)
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/playback/focus/VideoPlaybackSurface.kt` — vol:2(targetProvider,onRestore) → DEFER(owner-touched)
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/repository/JellyPlayEventsRepository.kt` — job:1(streamJob) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/repository/JellyPlayLiveResyncConnector.kt` — job:2(lifecycleJob,streamJob) → DEFER(owner-touched)
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/repository/JellyPushRepository.kt` — job:1(gateJob) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/repository/OpsRepositories.kt` — vol:1(lastEpoch) → single-cell KEEP
- `core/data/src/commonMain/kotlin/com/raulshma/jellyplay/core/data/session/JellyPlayEventsSessionController.kt` — vol:1(phase); job:3(sessionJob,sessionGateJob,eventsRunJob) → DEFER(owner-touched)
- `core/data/src/jvmMain/kotlin/com/raulshma/jellyplay/core/data/playback/DesktopAudioQueueManager.kt` — job:2(prefetchJob,positionJob) → DEFER(owner-touched)
- `core/data/src/jvmMain/kotlin/com/raulshma/jellyplay/core/data/worker/DesktopAutoDownloadScheduler.kt` — job:1(job) → single-cell KEEP
- `core/data/src/jvmMain/kotlin/com/raulshma/jellyplay/core/data/worker/DesktopDownloadManager.kt` — job:1(loopJob) → single-cell KEEP
- `core/data/src/jvmMain/kotlin/com/raulshma/jellyplay/core/data/worker/DesktopSettingsSyncScheduler.kt` — vol:2(lastFocusFlushNanos,pendingFlushJob); job:1(pendingFlushJob) → DEFER(owner-touched)
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/playback/AudioQueueFacade.kt` — vol:1(radioArmed) → single-cell KEEP
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/playback/AudioRadioController.kt` — job:1(refillJob) → single-cell KEEP
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/realtime/SessionsRealtimeChannel.kt` — vol:1(lastPushAtMs) → single-cell KEEP
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/remote/RemoteControlReceiver.kt` — job:1(collectionJob) → single-cell KEEP
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/repository/DetailContentResolver.kt` — vol:1(probedStreamsCache) → single-cell KEEP
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/repository/HomeSectionsSnapshotStore.kt` — vol:1(lastHomeSnapshotDedup) → single-cell KEEP
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/repository/LyricsRepositoryImpl.kt` — vol:1(lastLyricsEvictionMs) → single-cell KEEP
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/repository/UnifiedMediaDetailProviderImpl.kt` — vol:3(started,lastTick,lastMode) → DEFER(owner-touched)
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/syncplay/SyncPlayManager.kt` — job:3(eventJob,pingReportJob,reconnectWatchJob) → DEFER(owner-touched)
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/syncplay/SyncPlayPlaybackCore.kt` — vol:13(lastCommand,currentPlaylistItemId,syncEnabled,syncCorrectionJob,scheduledCommandJob,enableSyncJob +7); job:5(syncCorrectionJob,scheduledCommandJob,enableSyncJob,speedToSyncJob,bufferingReportJob) → DEFER(owner-touched)
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/syncplay/SyncPlayQueueCore.kt` — vol:2(lastPlayQueueUpdate,cachedPlaylistItemMap) → DEFER(owner-touched)
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/syncplay/TimeSyncManager.kt` — job:2(syncJob,forceUpdateJob) → DEFER(owner-touched)
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/worker/DownloadSummarySurface.kt` — job:1(job) → single-cell KEEP
- `core/data/src/jvmShared/kotlin/com/raulshma/jellyplay/core/data/worker/ReconnectTrigger.kt` — job:1(job) → single-cell KEEP
- `core/database/src/commonMain/kotlin/com/raulshma/jellyplay/core/database/dao/DownloadDao.kt` — status:2(status,status) → DEFER(owner-touched)
- `core/database/src/commonMain/kotlin/com/raulshma/jellyplay/core/database/dao/ScanStateDao.kt` — status:1(status) → single-cell KEEP
- `core/database/src/commonMain/kotlin/com/raulshma/jellyplay/core/database/entity/AudioQueueEntities.kt` — sent:1(currentIndex) → single-cell KEEP
- `core/database/src/commonMain/kotlin/com/raulshma/jellyplay/core/database/entity/AuditEntities.kt` — status:1(status) → single-cell KEEP
- `core/database/src/commonMain/kotlin/com/raulshma/jellyplay/core/database/entity/Entities.kt` — status:1(status) → single-cell KEEP
- `core/datastore/src/commonMain/kotlin/com/raulshma/jellyplay/core/datastore/SeerrSecureCredentialsStore.kt` — vol:2(cachedApiKey,cachedSessionCookie) → DEFER(owner-touched)
- `core/datastore/src/commonMain/kotlin/com/raulshma/jellyplay/core/datastore/downloads/DownloadsStore.kt` — status:1(downloadsListStatusFilter) → single-cell KEEP
- `core/datastore/src/commonMain/kotlin/com/raulshma/jellyplay/core/datastore/widget/WidgetDataStore.kt` — vol:2(cachedPerWidgetConfigs,cachedLegacyWidgetConfig) → DEFER(owner-touched)
- `core/designsystem/src/androidMain/kotlin/com/raulshma/jellyplay/core/designsystem/theme/ThemeFontRegistry.kt` — vol:1(overrides) → single-cell KEEP
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/AdminModels.kt` — status:1(status) → single-cell KEEP
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/CacheConstants.kt` — sent:1(CACHE_SIZE_DISABLED) → single-cell KEEP
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/EditorModels.kt` — status:1(status) → single-cell KEEP
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/EngineConfigs.kt` — sent:2(exoTargetBufferBytes,targetBufferBytes) → DEFER(owner-touched)
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/ItemPlaybackPreference.kt` — sent:1(indexWithinLanguage) → single-cell KEEP
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/ManagedUser.kt` — sent:1(loginAttemptsBeforeLockout) → single-cell KEEP
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/MediaDetail.kt` — status:1(status) → single-cell KEEP
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/MediaTagsModels.kt` — status:1(status) → single-cell KEEP
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/TtlCacheGate.kt` — vol:2(lastFetchEpochMs,invalidated) → DEFER(owner-touched)
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/arr/ArrModels.kt` — status:2(trackedDownloadStatus,status) → DEFER(owner-touched)
- `core/model/src/commonMain/kotlin/com/raulshma/jellyplay/core/model/seerr/SeerrModels.kt` — status:2(status,status) → DEFER(owner-touched)
- `core/network/src/commonMain/kotlin/com/raulshma/jellyplay/core/network/api/JellyPlayPluginApiClient.kt` — status:1(status) → single-cell KEEP
- `core/network/src/commonMain/kotlin/com/raulshma/jellyplay/core/network/arr/ArrWireDto.kt` — status:5(status,status,trackedDownloadStatus,status,trackedDownloadStatus) → DEFER(owner-touched)
- `core/network/src/commonMain/kotlin/com/raulshma/jellyplay/core/network/library/HomeSectionsFetcher.kt` — vol:1(lastKnownSeerrRows) → single-cell KEEP
- `core/network/src/commonMain/kotlin/com/raulshma/jellyplay/core/network/seerr/SeerrWireDtos.kt` — status:2(status,status) → DEFER(owner-touched)
- `core/network/src/commonMain/kotlin/com/raulshma/jellyplay/core/network/user/UserWireDto.kt` — sent:1(loginAttemptsBeforeLockout) → single-cell KEEP
- `core/network/src/jvmShared/kotlin/com/raulshma/jellyplay/core/network/api/AuthApiClientImpl.kt` — vol:1(unauthenticatedClient) → single-cell KEEP
- `core/network/src/jvmShared/kotlin/com/raulshma/jellyplay/core/network/api/JellyfinApiEngine.kt` — vol:1(_api) → single-cell KEEP
- `core/network/src/jvmShared/kotlin/com/raulshma/jellyplay/core/network/cache/StructureWriteFeed.kt` — vol:1(browseCachePoisonedUntilMs) → single-cell KEEP
- `core/network/src/jvmShared/kotlin/com/raulshma/jellyplay/core/network/failover/ServerAddressRouter.kt` — vol:4(endpoints,primaryUrl,activeUrl,lastReselectAt) → DEFER(owner-touched)
- `core/network/src/jvmShared/kotlin/com/raulshma/jellyplay/core/network/realtime/ActivityLogRealtimeChannel.kt` — job:1(reconnectJob) → single-cell KEEP
- `core/network/src/jvmShared/kotlin/com/raulshma/jellyplay/core/network/realtime/ScheduledTasksRealtimeChannel.kt` — vol:1(lastPushAtMs); job:1(deferredStartJob) → DEFER(owner-touched)
- `core/network/src/jvmShared/kotlin/com/raulshma/jellyplay/core/network/websocket/JellyfinWebSocketClient.kt` — vol:5(serverUrl,token,deviceId,deviceName,clientName); job:3(reconnectJob,backgroundRetryJob,keepAliveJob) → DEFER(owner-touched)
- `core/player-contract/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/chrome/PlayerChromeController.kt` — job:1(autoHideJob) → single-cell KEEP
- `core/player-contract/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/EngineEventCoordinator.kt` — vol:3(directPlayFallbackOffered,lastInteractionElapsedMs,currentSource); job:1(watchdogJob) → DEFER(owner-touched)
- `core/player-contract/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/MpvConfigApplier.kt` — vol:1(lastAppliedConfigProps) → single-cell KEEP
- `core/player-contract/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/VolumeCommandChassis.kt` — vol:1(lastUnmuteVolume) → single-cell KEEP
- `core/player-contract/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/mpv/MpvFoldApplier.kt` — vol:1(latches) → single-cell KEEP
- `core/player-contract/src/commonTest/kotlin/com/raulshma/jellyplay/feature/player/video/engine/EngineEventCoordinatorTest.kt` — sent:1(audioSessionId) → test-double KEEP
- `core/player-contract/src/commonTest/kotlin/com/raulshma/jellyplay/feature/player/video/engine/EngineStateChassisTest.kt` — sent:1(audioSessionId) → test-double KEEP
- `core/test-fixtures/src/jvmMain/kotlin/com/raulshma/jellyplay/core/testfixtures/DesktopAudioQueueManagerFixtures.kt` — vol:2(replaceQueueCalls,persistedState) → test-double KEEP
- `core/test-fixtures/src/jvmShared/kotlin/com/raulshma/jellyplay/core/testfixtures/FakeMediaEngine.kt` — sent:1(audioSessionId); vol:3(volumeValue,subtitleDelayMs,lastUnmuteVolume) → test-double KEEP
- `core/ui/src/androidHostTest/kotlin/com/raulshma/jellyplay/core/ui/util/SafePagingItemsTest.kt` — sent:1(presented) → test-double KEEP
- `core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/SettingItems.kt` — savebool:1(hasAnimatedHighlight) → single-cell KEEP
- `core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/components/filter/MediaFilterSheet.kt` — status:1(status) → single-cell KEEP
- `core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/harness/HarnessClickBridge.kt` — vol:1(enabled) → single-cell KEEP
- `core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/tv/FocusRestorer.kt` — sent:2(row,column) → DEFER(owner-touched)
- `core/ui/src/commonMain/kotlin/com/raulshma/jellyplay/core/ui/viewmodel/DeferredFetchCoordinator.kt` — job:1(fetchJob) → single-cell KEEP
- `core/ui/src/jvmTest/kotlin/com/raulshma/jellyplay/core/ui/viewmodel/JellyPlayViewModelTest.kt` — sent:1(last) → test-double KEEP
- `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/logs/LogsViewModel.kt` — job:1(liveCollectJob) → single-cell KEEP
- `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/mediacleanup/MediaCleanupScanStateHolder.kt` — job:1(progressJob) → single-cell KEEP
- `feature/arrqueue/src/commonMain/kotlin/com/raulshma/jellyplay/feature/arrqueue/ReleaseSearchViewModel.kt` — job:1(searchJob) → single-cell KEEP
- `feature/auth/src/commonMain/kotlin/com/raulshma/jellyplay/feature/auth/AddServerViewModel.kt` — job:1(discoveryJob) → single-cell KEEP
- `feature/auth/src/commonMain/kotlin/com/raulshma/jellyplay/feature/auth/AuthViewModel.kt` — job:1(healthCheckJob) → single-cell KEEP
- `feature/auth/src/commonMain/kotlin/com/raulshma/jellyplay/feature/auth/LoginScreen.kt` — savebool:1(contentVisible) → single-cell KEEP
- `feature/auth/src/commonMain/kotlin/com/raulshma/jellyplay/feature/auth/QuickConnectScreen.kt` — savebool:1(contentVisible) → single-cell KEEP
- `feature/auth/src/commonMain/kotlin/com/raulshma/jellyplay/feature/auth/QuickConnectSession.kt` — job:1(job) → single-cell KEEP
- `feature/calendar/src/commonMain/kotlin/com/raulshma/jellyplay/feature/calendar/UpcomingCalendarViewModel.kt` — job:1(monthCollectorJob) → single-cell KEEP
- `feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/SeerrDetailView.kt` — status:1(status) → single-cell KEEP
- `feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/VideoBookmarksViewModel.kt` — job:1(hydrateJob) → single-cell KEEP
- `feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/ArrDetailHolders.kt` — job:1(searchJob) → single-cell KEEP
- `feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/DetailLoadOrchestrator.kt` — job:3(loadJob,bookExtrasJob,playlistLoadJob) → DEFER(owner-touched)
- `feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/DownloadLifecycleActions.kt` — job:1(playlistEstimateJob) → single-cell KEEP
- `feature/details/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/details/MetadataAdminActions.kt` — job:1(refreshReloadJob) → single-cell KEEP
- `feature/editor/src/commonMain/kotlin/com/raulshma/jellyplay/feature/editor/EditableItemMetadataForm.kt` — status:1(status) → single-cell KEEP
- `feature/editor/src/commonMain/kotlin/com/raulshma/jellyplay/feature/editor/EditorViewModel.kt` — job:2(providerSubtitleSearchJob,refreshReloadJob) → DEFER(owner-touched)
- `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HiddenContentViewModel.kt` — job:1(hydrateJob) → single-cell KEEP
- `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HomeContentSections.kt` — status:1(statusBanner); savebool:1(hasBeenVisible) → DEFER(owner-touched)
- `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HomeHero.kt` — savebool:3(heroVideoPausedForSession,slideshowRevealed,heroVideoPausedForSession) → DEFER(owner-touched)
- `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HomeRefresher.kt` — job:3(refreshJob,transitionJob,discoverJob) → DEFER(owner-touched)
- `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HomeUserDataReactor.kt` — job:1(userDataRefreshJob) → single-cell KEEP
- `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/SeriesDeleteStateHolder.kt` — job:1(loadJob) → single-cell KEEP
- `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/SeriesDownloadStateHolder.kt` — job:1(loadJob) → single-cell KEEP
- `feature/livetv/src/commonMain/kotlin/com/raulshma/jellyplay/feature/livetv/programs/ProgramsViewModel.kt` — vol:1(lastFullRender) → single-cell KEEP
- `feature/photos/src/commonMain/kotlin/com/raulshma/jellyplay/feature/photos/PhotoViewerViewModel.kt` — job:3(slideshowJob,detailJob,widenJob) → DEFER(owner-touched)
- `feature/player-audio/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/audio/AudioPlayerUiState.kt` — sent:1(currentIndex) → single-cell KEEP
- `feature/player-audio/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/audio/AudioPlayerViewModel.kt` — job:1(downloadJob) → single-cell KEEP
- `feature/player-book/src/commonMain/kotlin/com/raulshma/jellyplay/feature/book/BookReaderViewModel.kt` — job:2(directionJob,loadJob) → DEFER(owner-touched)
- `feature/player-book/src/commonMain/kotlin/com/raulshma/jellyplay/feature/book/PagedPagerCoordinator.kt` — job:1(reportingJob) → single-cell KEEP
- `feature/player-book/src/commonMain/kotlin/com/raulshma/jellyplay/feature/book/ReaderProgressReporter.kt` — job:1(debounceJob) → single-cell KEEP
- `feature/player-book/src/commonMain/kotlin/com/raulshma/jellyplay/feature/book/ReaderSpeechController.kt` — sent:1(unitIndex) → single-cell KEEP
- `feature/player-book/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/book/OkHttpBookContentResolver.kt` — sent:1(lastReportedPercent) → single-cell KEEP
- `feature/player-book/src/jvmTest/kotlin/com/raulshma/jellyplay/feature/book/ReaderSpeechControllerTest.kt` — sent:1(activeIndex) → test-double KEEP
- `feature/player-book/src/jvmTest/kotlin/com/raulshma/jellyplay/feature/book/SapiTtsBindingTest.kt` — vol:1(done) → test-double KEEP
- `feature/player-live/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/live/engine/ExoLiveEngine.kt` — vol:1(released) → single-cell KEEP
- `feature/player-live/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/live/LiveFallbackPhase.kt` — vol:1(phase) → single-cell KEEP
- `feature/player-live/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/live/LivePlaybackSession.kt` — job:1(enginePlaybackMapJob) → single-cell KEEP
- `feature/player-video/src/androidHostTest/kotlin/com/raulshma/jellyplay/feature/player/video/engine/BasePlayerEngineScopeLawTest.kt` — sent:1(audioSessionId) → test-double KEEP
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/AndroidPlayerKeyBridge.kt` — vol:2(sink,deliveryCount) → DEFER(owner-touched)
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/AndroidVideoPlayerPlatform.kt` — vol:1(noisyPauseAtMs) → single-cell KEEP
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/PlayerHostExitState.kt` — vol:1(isHostFinishing) → single-cell KEEP
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/AndroidPlayerEngineFactory.kt` — vol:1(sharedBandwidthMeter) → single-cell KEEP
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/DisplayHdrCapabilitiesProbe.kt` — vol:1(released) → single-cell KEEP
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/ExoPlayerEngine.kt` — sent:5(lastAppliedAudioSessionId,lastFrameW,lastFrameH,lastSubW,lastSubH); vol:6(cachedVolume,lastAppliedAudioSessionId,currentMediaItem,serverDurationMs,spatialSupersededVirtualizer,videoDecoderCounters) → DEFER(owner-touched)
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/LibVlcPlayerEngine.kt` — sent:1(lastAppliedBufferPercent); vol:5(statsInputsDirty,cachedPlaybackSpeed,sideLoadedSubtitleIds,mediaGeneration,generation) → DEFER(owner-touched)
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/MpvPlayerEngine.kt` — vol:1(generatedAudioSessionId); job:1(watchdogTickerJob) → DEFER(owner-touched)
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/NoOpEngine.kt` — sent:1(audioSessionId); vol:1(volumeValue) → DEFER(owner-touched)
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/VideoStreamCache.kt` — vol:1(cache) → single-cell KEEP
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/subtitle/AndroidFontProvider.kt` — vol:3(bundledFallbackVerified,legacyFontsConfCleaned,cachedFontBytesSnapshot) → DEFER(owner-touched)
- `feature/player-video/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/subtitle/SubtitleParserHelper.kt` — sent:3(result,result,result) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/AutoPlayController.kt` — vol:6(enabled,cancelled,consecutiveAutoPlays,stillWatchingThreshold,wifiOnly,connectionMetered) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/EngineAttachController.kt` — job:1(collectionJob) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/PlaybackProgressLatches.kt` — vol:2(errorLatch,stalledStopReportedSessionId) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/PlaybackProgressReporter.kt` — job:1(positionJob) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/PlaybackSession.kt` — vol:4(cachedAggregate,mediaDetail,released,cinemaIntroContext); job:1(engineEventOutputsJob) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/PlayerSessionManager.kt` — job:3(sidecarCatchUpJob,engineReadyJob,warmNextJob) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/SessionLoadWatchdog.kt` — job:1(watchdogJob) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/SessionPositionLedger.kt` — vol:1(stopReportedForSession); job:1(seekProgressJob) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/SessionRenderState.kt` — vol:3(override,pending,deinterlace) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/SubtitleManager.kt` — job:3(searchJob,remoteSubtitlesJob,providerSearchJob) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/SubtitlePreviewController.kt` — job:1(loadJob) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/SubtitleStyleController.kt` — job:1(delayApplyJob) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/SyncPlayBridge.kt` — job:1(eventJob) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/TrackScorer.kt` — sent:3(indexWithinLanguage,candidateIndexWithinLanguage,optionId) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/VideoPlayerScreen.kt` — savebool:3(controlsHasFocus,isSeeking,isOverflowMenuOpen) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/ChapterPickerSheet.kt` — sent:1(found) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/SubtitleManagerSection.kt` — savebool:2(isForced,isHearingImpaired) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/ExoBufferBytes.kt` — sent:1(EXO_TARGET_BUFFER_AUTO_BYTES) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/TimePosDedupe.kt` — vol:1(lastAcceptedSec) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/mpv/MpvCore.kt` — sent:1(cachedSubStartSec); vol:17(released,cachedPositionMs,cachedDurationMs,cachedBufferedPositionMs,cachedSubStartSec,cachedSpeed +11) → DEFER(owner-touched)
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/session/SegmentSkipDispatcher.kt` — job:1(noticeJob) → single-cell KEEP
- `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/state/GestureSeekController.kt` — job:1(overlayDismissJob) → single-cell KEEP
- `feature/player-video/src/jvmMain/kotlin/com/raulshma/jellyplay/desktop/player/MpvDesktopEngine.kt` — sent:1(audioSessionId); vol:11(volumePercent,running,onReleased,lastAppliedAudioChannels,lastAppliedPitch,lastAppliedAfChain +5) → DEFER(owner-touched)
- `feature/player-video/src/jvmMain/kotlin/com/raulshma/jellyplay/desktop/player/MpvSoftwareRenderEngine.kt` — vol:3(swContext,lastFrameAtMs,lastPullFailureCode) → DEFER(owner-touched)
- `feature/player-video/src/jvmMain/kotlin/com/raulshma/jellyplay/feature/player/video/DesktopPipController.kt` — vol:4(controller,controlsLocked,enteredAutomatically,restoreMainWindowHandler) → DEFER(owner-touched)
- `feature/player-video/src/jvmMain/kotlin/com/raulshma/jellyplay/feature/player/video/DesktopPlayerKeyBridge.kt` — vol:2(sink,deliveryCount) → DEFER(owner-touched)
- `feature/player-video/src/jvmMain/kotlin/com/raulshma/jellyplay/feature/player/video/DesktopPlayerVideoStubs.kt` — sent:1(audioSessionId); vol:1(volumeValue) → DEFER(owner-touched)
- `feature/player-video/src/jvmMain/kotlin/com/raulshma/jellyplay/feature/player/video/DesktopVideoSurfaceBridge.kt` — vol:2(handleProvider,softwareSurfaceProbe) → DEFER(owner-touched)
- `feature/player-video/src/jvmTest/kotlin/com/raulshma/jellyplay/feature/player/video/PlayerScreenLogicTest.kt` — sent:1(seekDirection) → test-double KEEP
- `feature/requests/src/commonMain/kotlin/com/raulshma/jellyplay/feature/requests/SeerrDiscoverViewModel.kt` — sent:1(personCreditsForId) → single-cell KEEP
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/DiscoverRowsViewModel.kt` — job:2(peopleSearchJob,previewJob) → DEFER(owner-touched)
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/InputBindingsScreen.kt` — savebool:1(showCaptureDialog) → single-cell KEEP
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/LibraryLayoutViewModel.kt` — job:1(pinnedBrowseJob) → single-cell KEEP
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/NotificationSettingsViewModel.kt` — job:1(seriesHydrateJob) → single-cell KEEP
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/PlaybackSettingsViewModel.kt` — job:2(speedTestJob,redetectJob) → DEFER(owner-touched)
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/RestoreWizardScreen.kt` — savebool:1(expanded) → single-cell KEEP
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SeerrBridgeController.kt` — job:2(quickConnectJob,statusFetchJob) → DEFER(owner-touched)
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SettingsPickers.kt` — savebool:1(searching) → single-cell KEEP
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SettingsSearchCatalogPrewarmer.kt` — vol:1(warmJob); job:1(warmJob) → DEFER(owner-touched)
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/WhatsNewScreen.kt` — savebool:1(seeded) → single-cell KEEP
- `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/components/PreferenceDiffComponents.kt` — savebool:1(expanded) → single-cell KEEP
- `feature/settings/src/jvmTest/kotlin/com/raulshma/jellyplay/feature/settings/PreferenceScreenScaffoldWiringGuardTest.kt` — sent:1(close) → test-double KEEP
- `feature/shell/src/commonMain/kotlin/com/raulshma/jellyplay/feature/shell/SessionRestore.kt` — job:1(phaseJob) → single-cell KEEP
- `feature/shortcuts/src/commonMain/kotlin/com/raulshma/jellyplay/feature/shortcuts/ShortcutsScreen.kt` — savebool:1(isSearchActive) → single-cell KEEP
- `feature/shortcuts/src/commonMain/kotlin/com/raulshma/jellyplay/feature/shortcuts/customize/ShortcutsCustomizeScreen.kt` — savebool:1(confirmReset) → single-cell KEEP
- `feature/subtitle-tester/src/androidMain/kotlin/com/raulshma/jellyplay/feature/subtitle/tester/SubtitleTesterViewModel.kt` — job:1(loopJob) → test-double KEEP
- `feature/syncplay/src/commonMain/kotlin/com/raulshma/jellyplay/feature/syncplay/SyncPlayViewModel.kt` — job:1(commandJob) → single-cell KEEP

## Appendix C — ratchet files enumerated (owner, fields, W→R, illegal combo, disposition)

Generated 2026-12-10 with the ratchet's own stripper semantics (comments stripped,
literal contents blanked; state-carrier scope for spinner/parked; dated divergences excluded).
Totals prove exhaustiveness against `ImplicitStateRatchetTest`: spinner **62 declarations / 48 files**
(ceiling 62), parked **10 / 7** (ceiling 10), composition **22 / 22** (ceiling 22).
W = assignment sites in the owner file; R = same-feature production files referencing the field
(readers scoped to the owner directory tree, capped at 3 files; generic tokens like `isLoading` therefore name only same-package screens).
Illegal-combo defaults: spinner = loading∧error∧populated-content (render `when` order picks the face);
parked = replays to every new collector/process restore + clear-race; composition singleton =
no illegal combination representable (one surface) — except where noted.

### C.1 Spinner/progress flags (62)

| File (owner) | Fields | W→R | Illegal combo | Disposition |
|---|---|---|---|---|
| `feature/admin/src/androidMain/kotlin/com/raulshma/jellyplay/feature/admin/plugins/PluginConfigViewModel.kt` | isLoading | `isLoading` W: owner-internal (2 writes) → R: same-directory consumers (1 files): PluginConfigScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/backups/AdminBackupsViewModel.kt` | isLoading, isRefreshing | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (1 files): AdminBackupsScreen.kt; `isRefreshing` W: owner-internal (2 writes) → R: owner-internal only | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/dashboard/AdminDashboardViewModel.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (1 files): AdminDashboardScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/devices/DevicesViewModel.kt` | isLoading, isRefreshing | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (1 files): DevicesScreen.kt; `isRefreshing` W: owner-internal (3 writes) → R: same-directory consumers (1 files): DevicesScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-2, owner-touched): same cohort |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/logs/LogsViewModel.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: owner-internal only | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/mediacleanup/MediaCleanupScanStateHolder.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (1 files): MediaCleanupScaffold.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/plugins/PluginDetailViewModel.kt` | isLoading | `isLoading` W: owner-internal (4 writes) → R: same-directory consumers (4 files): PluginDetailScreen.kt, PluginsScreen.kt, PluginsViewModel.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/plugins/PluginsViewModel.kt` | isLoading, isRefreshing | `isLoading` W: owner-internal (2 writes) → R: same-directory consumers (4 files): PluginDetailScreen.kt, PluginDetailViewModel.kt, PluginsScreen.kt; `isRefreshing` W: owner-internal (2 writes) → R: same-directory consumers (1 files): PluginsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/statistics/UserStatisticsViewModel.kt` | isLoading, isRefreshing | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (3 files): UserStatisticsDetailScreen.kt, UserStatisticsDetailViewModel.kt, UserStatisticsScreen.kt; `isRefreshing` W: owner-internal (3 writes) → R: same-directory consumers (1 files): UserStatisticsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/statistics/detail/UserStatisticsDetailViewModel.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (1 files): UserStatisticsDetailScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/tasks/ScheduledTasksViewModel.kt` | isLoading, isRefreshing | `isLoading` W: owner-internal (2 writes) → R: same-directory consumers (1 files): ScheduledTasksScreen.kt; `isRefreshing` W: owner-internal (2 writes) → R: same-directory consumers (1 files): ScheduledTasksScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-3, owner-touched): same cohort |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/users/UsersViewModel.kt` | isLoading, isRefreshing | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (3 files): UserDetailScreen.kt, UserDetailViewModel.kt, UsersScreen.kt; `isRefreshing` W: owner-internal (3 writes) → R: same-directory consumers (1 files): UsersScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-1, owner-touched): adopt shared sealed load phase with the admin quartet |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/users/detail/UserDetailViewModel.kt` | isLoading, isSaving | `isLoading` W: owner-internal (2 writes) → R: same-directory consumers (1 files): UserDetailScreen.kt; `isSaving` W: owner-internal (5 writes) → R: same-directory consumers (1 files): UserDetailScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/arrqueue/src/commonMain/kotlin/com/raulshma/jellyplay/feature/arrqueue/ArrQueueViewModel.kt` | isLoading | `isLoading` W: owner-internal (2 writes) → R: same-directory consumers (1 files): ArrQueueScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/calendar/src/commonMain/kotlin/com/raulshma/jellyplay/feature/calendar/UpcomingCalendarViewModel.kt` | isLoading | `isLoading` W: owner-internal (2 writes) → R: same-directory consumers (1 files): UpcomingCalendarScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/ManageSeriesUiState.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (14 files): AddToCollectionSheet.kt, AddToPlaylistSheet.kt, CastAndCrewUiState.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/details/src/commonMain/kotlin/com/raulshma/jellyplay/feature/details/SeerrDetailUiState.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (14 files): AddToCollectionSheet.kt, AddToPlaylistSheet.kt, CastAndCrewUiState.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-14, owner-touched) |
| `feature/downloads/src/commonMain/kotlin/com/raulshma/jellyplay/feature/downloads/DownloadsViewModel.kt` | isLoading | `isLoading` W: owner-internal (2 writes) → R: same-directory consumers (3 files): DownloadsScreen.kt, OfflineLibraryScreen.kt, OfflineLibraryViewModel.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/downloads/src/commonMain/kotlin/com/raulshma/jellyplay/feature/downloads/OfflineLibraryViewModel.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (3 files): DownloadsScreen.kt, DownloadsViewModel.kt, OfflineLibraryScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HomeUiState.kt` | isLoading, isRefreshing, isSearching | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (8 files): HomeContentSections.kt, HomeLoadPhase.kt, HomeRefresher.kt; `isRefreshing` W: owner-internal (0 writes) → R: same-directory consumers (4 files): HomeLoadPhase.kt, HomeMediaRows.kt, HomeRefresher.kt; `isSearching` W: owner-internal (0 writes) → R: same-directory consumers (3 files): HomeScreen.kt, HomeSearchOverlay.kt, HomeSearchStateHolder.kt | derived verdicts over `HomeLoadPhase` — no illegal combo (see disposition) | KEEP-derived: phase-verdict folds over sealed `HomeLoadPhase`, counted deliberately (ratchet KDoc §1) |
| `feature/insights/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/insights/heatmap/WatchProgressHeatmapViewModel.kt` | isLoading | `isLoading` W: owner-internal (6 writes) → R: same-directory consumers (1 files): WatchProgressHeatmapScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/livetv/src/commonMain/kotlin/com/raulshma/jellyplay/feature/livetv/channeldetail/ChannelDetailUiState.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (2 files): ChannelDetailScreen.kt, ChannelDetailViewModel.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-6, owner-touched) |
| `feature/livetv/src/commonMain/kotlin/com/raulshma/jellyplay/feature/livetv/channels/ChannelsViewModel.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (1 files): ChannelsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-5, owner-touched) |
| `feature/livetv/src/commonMain/kotlin/com/raulshma/jellyplay/feature/livetv/epg/EpgViewModel.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (1 files): EpgScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-7, owner-touched) |
| `feature/livetv/src/commonMain/kotlin/com/raulshma/jellyplay/feature/livetv/programs/ProgramsViewModel.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (1 files): ProgramsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-8, owner-touched) |
| `feature/livetv/src/commonMain/kotlin/com/raulshma/jellyplay/feature/livetv/recordings/RecordingsViewModel.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (1 files): RecordingsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-8, owner-touched) |
| `feature/livetv/src/commonMain/kotlin/com/raulshma/jellyplay/feature/livetv/schedule/ScheduleViewModel.kt` | isLoading | `isLoading` W: owner-internal (2 writes) → R: same-directory consumers (1 files): ScheduleScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-8, owner-touched) |
| `feature/livetv/src/commonMain/kotlin/com/raulshma/jellyplay/feature/livetv/series/SeriesViewModel.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (1 files): SeriesScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-8, owner-touched) |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/GeneratedPlaylistState.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (21 files): AlbumDetailScreen.kt, AlbumDetailViewModel.kt, ArtistDetailScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/albumdetail/AlbumDetailViewModel.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (1 files): AlbumDetailScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/artistdetail/ArtistDetailViewModel.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (1 files): ArtistDetailScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/genres/GenresViewModel.kt` | isLoading | `isLoading` W: owner-internal (1 writes) → R: same-directory consumers (1 files): GenresScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/moodplaylist/MoodPlaylistsViewModel.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (2 files): MoodPlaylistDetailScreen.kt, MoodPlaylistsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/musichome/MusicHomeUiState.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (2 files): MusicHomeScreen.kt, MusicHomeViewModel.kt | derived verdicts over `HomeLoadPhase` — no illegal combo (see disposition) | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/playlists/PlaylistsViewModel.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (1 files): PlaylistsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/smartplaylist/SmartPlaylistsViewModel.kt` | isLoading | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (2 files): SmartPlaylistDetailScreen.kt, SmartPlaylistsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/newsletter/src/commonMain/kotlin/com/raulshma/jellyplay/feature/newsletter/NewsletterUiState.kt` | isLoading, isRefreshing | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (3 files): NewsletterContent.kt, NewsletterScreen.kt, NewsletterViewModel.kt; `isRefreshing` W: owner-internal (0 writes) → R: same-directory consumers (2 files): NewsletterScreen.kt, NewsletterViewModel.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/photos/src/commonMain/kotlin/com/raulshma/jellyplay/feature/photos/PhotoViewerViewModel.kt` | isSaving, isLoading | `isSaving` W: owner-internal (2 writes) → R: same-directory consumers (1 files): PhotoViewerScreen.kt; `isLoading` W: owner-internal (4 writes) → R: same-directory consumers (1 files): PhotoViewerScreen.kt | loading∧error∧content — face decided by render `when` order | KEEP-declared: `isSaving` is a derived projection of `SavePhotoPhase` (counted deliberately, code KDoc) |
| `feature/player-audio/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/audio/AudioPlayerUiState.kt` | isLoading, isSearching | `isLoading` W: owner-internal (0 writes) → R: same-directory consumers (4 files): AudioPlayerControls.kt, AudioPlayerScreen.kt, AudioPlayerStateSlices.kt; `isSearching` W: owner-internal (0 writes) → R: same-directory consumers (4 files): AudioPlayerScreen.kt, AudioPlayerViewModel.kt, AudioStateProjection.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/requests/src/commonMain/kotlin/com/raulshma/jellyplay/feature/requests/RequestsViewModel.kt` | isLoading | `isLoading` W: owner-internal (13 writes) → R: same-directory consumers (5 files): RequestsList.kt, RequestsScreen.kt, RequestsSections.kt | loading∧error∧content — face decided by render `when` order | DEFER(T3-15, owner-touched) |
| `feature/requests/src/commonMain/kotlin/com/raulshma/jellyplay/feature/requests/SeerrDiscoverViewModel.kt` | isLoading | `isLoading` W: owner-internal (5 writes) → R: same-directory consumers (5 files): RequestsList.kt, RequestsScreen.kt, RequestsSections.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/ArrSettingsViewModel.kt` | isRefreshing | `isRefreshing` W: owner-internal (0 writes) → R: same-directory consumers (1 files): ArrSettingsScreen.kt | in-progress∧settled arms both representable | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/JellyPlaySyncViewModel.kt` | isLoading | `isLoading` W: owner-internal (1 writes) → R: same-directory consumers (8 files): JellyPlaySyncScreen.kt, JellyPlayUserRatingsScreen.kt, JellyPlayUserRatingsViewModel.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/JellyPlayUserRatingsViewModel.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (8 files): JellyPlaySyncScreen.kt, JellyPlaySyncViewModel.kt, JellyPlayUserRatingsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/JellyPlayYourWatchingViewModel.kt` | isLoading | `isLoading` W: owner-internal (3 writes) → R: same-directory consumers (8 files): JellyPlaySyncScreen.kt, JellyPlaySyncViewModel.kt, JellyPlayUserRatingsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/LicensesViewModel.kt` | isLoading | `isLoading` W: owner-internal (2 writes) → R: same-directory consumers (8 files): JellyPlaySyncScreen.kt, JellyPlaySyncViewModel.kt, JellyPlayUserRatingsScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/subtitle-tester/src/commonMain/kotlin/com/raulshma/jellyplay/feature/subtitle/tester/SubtitleTesterUiState.kt` | isApplying | `isApplying` W: owner-internal (0 writes) → R: owner-internal only | in-progress∧settled arms both representable | DEFER(owner-touched): fold into one sealed load phase when this VM next changes (admin-quartet cohort pattern) |
| `feature/syncplay/src/commonMain/kotlin/com/raulshma/jellyplay/feature/syncplay/SyncPlayViewModel.kt` | isLoading | `isLoading` W: owner-internal (6 writes) → R: same-directory consumers (1 files): SyncPlayScreen.kt | loading∧error∧content — face decided by render `when` order | DEFER(owner-touched; group state T3-16 sibling) |

### C.2 Parked one-shot messages (10)

| File (owner) | Fields | W→R | Illegal combo | Disposition |
|---|---|---|---|---|
| `feature/auth/src/commonMain/kotlin/com/raulshma/jellyplay/feature/auth/AuthViewModel.kt` | _loginError | `_loginError` W: owner-internal (1 writes) → R: owner-internal only | message replays on re-collect/restore; clear-after-read race | DEFER(owner-touched): fold into typed `LoginError` terminal arm / Channel |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/playlists/PlaylistsViewModel.kt` | _commandError | `_commandError` W: owner-internal (1 writes) → R: owner-internal only | message replays on re-collect/restore; clear-after-read race | DEFER(owner-touched): Channel one-shot per conventions §2 |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/LibraryLayoutViewModel.kt` | libraryError, pinnedBrowseError, presetImportError | `libraryError` W: owner-internal (2 writes) → R: same-directory consumers (1 files): NotificationSettingsViewModel.kt; `pinnedBrowseError` W: owner-internal (3 writes) → R: same-directory consumers (1 files): PinnedHomeSectionsScreen.kt; `presetImportError` W: owner-internal (2 writes) → R: same-directory consumers (1 files): HomeLayoutPresetsScreen.kt | message replays on re-collect/restore; clear-after-read race | DEFER(owner-touched): three parked errors → Channel/phase arms (`presetImportError` is read by the presets Import sheet) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/NotificationSettingsViewModel.kt` | libraryError | `libraryError` W: owner-internal (2 writes) → R: same-directory consumers (1 files): LibraryLayoutViewModel.kt | message replays on re-collect/restore; clear-after-read race | DEFER(owner-touched): Channel one-shot |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/ServerManagementViewModel.kt` | _switchServerFailure, _certificateMessage | `_switchServerFailure` W: owner-internal (1 writes) → R: owner-internal only; `_certificateMessage` W: owner-internal (1 writes) → R: owner-internal only | message replays on re-collect/restore; clear-after-read race | DEFER(T1-6, owner-touched): `_switchServerFailure` is the documented screen-resolved slot; `_certificateMessage` folds with the cert family |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SettingsViewModel.kt` | cacheError | `cacheError` W: owner-internal (0 writes) → R: same-directory consumers (1 files): StorageSettingsViewModel.kt | message replays on re-collect/restore; clear-after-read race | DEFER(T3-11, owner-touched) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/StorageSettingsViewModel.kt` | cacheError | `cacheError` W: owner-internal (4 writes) → R: same-directory consumers (1 files): SettingsViewModel.kt | message replays on re-collect/restore; clear-after-read race | DEFER(owner-touched) |

### C.3 Composition sheet/dialog/menu flags (22 singletons)

| File (owner) | Fields | W→R | Illegal combo | Disposition |
|---|---|---|---|---|
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/backups/AdminBackupsScreen.kt` | showCreateDialog | `showCreateDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/plugins/PluginDetailScreen.kt` | showUninstallDialog | `showUninstallDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/plugins/components/PluginCatalogCard.kt` | showTrustDialog | `showTrustDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/plugins/components/RepositoriesTab.kt` | showAddDialog | `showAddDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/admin/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/admin/statistics/UserStatisticsScreen.kt` | showSortMenu | `showSortMenu` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/editor/src/commonMain/kotlin/com/raulshma/jellyplay/feature/editor/components/MetadataTab.kt` | showPersonDialog | `showPersonDialog` W: owner-internal (4 writes) → R: owner-internal only | see disposition | KEEP slot-shaped: nullable payload (`EditorPerson?`), already one slot |
| `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HiddenContentScreen.kt` | showUnhideAllDialog | `showUnhideAllDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/HomeSearchOverlay.kt` | showClearHistoryDialog | `showClearHistoryDialog` W: owner-internal (2 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/home/src/commonMain/kotlin/com/raulshma/jellyplay/feature/home/MyMediaHiddenScreen.kt` | showRestoreAllDialog | `showRestoreAllDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/music/src/commonMain/kotlin/com/raulshma/jellyplay/feature/music/components/TrackRow.kt` | showMenu | `showMenu` W: owner-internal (6 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/photos/src/commonMain/kotlin/com/raulshma/jellyplay/feature/photos/PhotoAlbumScreen.kt` | showSortMenu | `showSortMenu` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/player-audio/src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/audio/components/CastButton.android.kt` | showDialog | `showDialog` W: owner-internal (4 writes) → R: owner-internal only | see disposition | DEFER(owner-touched): cast-picker dismissal machine (user vs teardown arms) |
| `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/SleepTimerSheet.kt` | showCustomDialog | `showCustomDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/player-video/src/commonMain/kotlin/com/raulshma/jellyplay/feature/player/video/components/SubtitleStylePresets.kt` | showSaveDialog | `showSaveDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/ArrSettingsScreen.kt` | showAddDialog | `showAddDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/InputBindingsScreen.kt` | showCaptureDialog | `showCaptureDialog` W: owner-internal (3 writes) → R: owner-internal only | see disposition | DEFER(R-FEAT-5, owner-touched): pair with `pendingNewRow` saveable |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/JellyPlaySyncScreen.kt` | showRenameDialog | `showRenameDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/PinnedHomeSectionsScreen.kt` | showAddSheet | `showAddSheet` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/PreferenceScreenScaffold.kt` | showResetDialog | `showResetDialog` W: owner-internal (3 writes) → R: owner-internal only | see disposition | KEEP singleton, high fan-out: one reset dialog for every preference screen |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/SeriesNotificationsSheet.kt` | showRestoreAllDialog | `showRestoreAllDialog` W: owner-internal (3 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/settings/src/commonMain/kotlin/com/raulshma/jellyplay/feature/settings/ThemeSettingsScreen.kt` | showBlueLightStrengthSheet | `showBlueLightStrengthSheet` W: owner-internal (4 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |
| `feature/subtitle-tester/src/androidMain/kotlin/com/raulshma/jellyplay/feature/subtitle/tester/SubtitleTesterScreen.kt` | showDiscardDialog | `showDiscardDialog` W: owner-internal (0 writes) → R: owner-internal only | none (single surface) | KEEP-declared singleton: genuinely two-state, one-member slot would be ceremony (DownloadsScreen precedent) |

## Appendix D — app shell, TV, widgets, desktop (`app/src/**`, `apps/desktop/src/**`)

Same census+ratchet shapes as Appendices B/C, plus a supplementary pass
(`mutableStateOf` clusters, `Atomic*` cells, `0L` timestamp sentinels, `lateinit`,
backing-flow fields) because shell/desktop machines mostly avoid the shared shapes.
315 kt files scanned. Same-shape union: 20 files (sent 1, vol 16, job 10, spin 1, comp 1,
parked 2, status 0, savebool 0 — the ratchet vocabularies barely reach the shell, which is
exactly why the 2026-11-16 cohort found ~28 machines here that shared/ counts miss).
Supplementary union: 42 files. Overlaps between D.1/D.2 are merged in D.1's favour.

### D.0 Reconciliation — named app/desktop machines already dispositioned in §A–G (no double-count)

| Machine | File | Registry row | Disposition there |
|---|---|---|---|
| DreamSlideshowAdvancer cursor/loop | `app/src/tv/.../DreamSlideshow.kt:179` | §A | KEEP (zero-writer isAnimating DELETED) |
| Dream service loop | `app/src/tv/.../JellyPlayDreamService.kt` | §A + D.1 | KEEP |
| Widget config `update()` mutex (-1 routing) | `app/src/main/.../widget/config/WidgetConfigViewModel.kt` | §A + D.1 | KEEP |
| Widget updater stop (cancel+join) | `app/src/main/.../widget/NowPlayingWidgetUpdater.kt` | §A + D.1 | KEEP |
| External-player stash settle | `app/src/main/.../navigation/playbackhost/ExternalPlayerHost.kt` | §A | KEEP |
| PlayOn target name | `app/src/main/.../PlayOnViewModel.kt` | §A + D.2 | KEEP |
| PlayOn sheet flag | `app/src/main/.../navigation/ShellLayouts.kt` | D.1 singleton | KEEP-declared |
| Update/What's-New gating | `app/src/store/.../shell/UpdateCoordinator.kt (+fdroid twin)` | §A + D.1/D.2 | KEEP |
| Splash/session `LaunchPhase` | `app/src/main/.../shell/SessionCoordinator.kt` | §A + D.2 | KEEP |
| MainViewModel pending trio | `app/src/main/.../MainViewModel.kt` | T3-13 + D.2 (atomic `_isStateLossRestore` captured; SharedFlow trio fields) | DEFER(owner-touched) |
| State-loss restore strip | `app/src/main/.../MainViewModel.kt` | R-SHELL-1 + D.2 | DEFER(owner-touched) |
| PlayerActivity `justExitedPip` (plain var, no census shape) | `app/src/main/.../PlayerActivity.kt:647` | R-SHELL-2 | DEFER(owner-touched) |
| Orientation intent (2 activities+death) | `app/src/main/.../PipOrientationPolicy.kt` | R-SHELL-3 | DEFER(owner-touched) |
| LockGate redirect + prewarm race | `app/src/main/.../shell/LockGateHost.kt` | R-SHELL-4 | DEFER(owner-touched) |
| AppStartupPrewarms line-order | `app/src/main/.../startup/AppStartupPrewarms.kt` | R-SHELL-5 | PINNED order |
| Desktop ordered boot + pipWindowRef | `apps/desktop/.../Main.kt` | R-SHELL-5 + D.2 | PINNED |
| Desktop single-instance FileLock / drop-file ack | `apps/desktop/.../DesktopSingleInstanceGuard.kt` | R-SHELL-6/7 | PINNED protocol |
| Desktop crash marker | `apps/desktop/.../DesktopCrashHandler.kt` | R-SHELL-7 | KEEP-declared |
| Desktop boot-stage atomics | `apps/desktop/.../DesktopStartupPerf.kt` | R-SHELL-5-adjacent + D.2 | PINNED order-adjacent |
| MainActivity castPreinitialized + fullyDrawn atomics | `app/src/main/.../MainActivity.kt` | R-SHELL-9 + D.2 | DEFER(owner-touched) |
| FloatingPlayerState triad | `app/src/main/.../floating/FloatingPlayerState.kt` | T4-8 | DEFER(owner-touched) |
| GoogleCast first-caller-wins | `app/src/store/.../cast/GoogleCastIntegrationImpl.kt` | R-CORE-5 + D.1 | DEFER(owner-touched) |
| Discord IPC lifecycle | `apps/desktop/.../discord/DiscordIpcClient.kt` | T4-7 + D.1/D.2 | KEEP-declared |
| AppLockState (ts0 + unlocked flow) | `app/src/main/.../shell/AppLockState.kt` | T3-17 + D.2 | DEFER(owner-touched) |
| Tile service refresh job | `app/src/main/.../tile/JellyPlayTileService.kt` | D.1 (new) | DEFER(owner-touched) |
| Widget work cooldown slot | `app/src/main/.../widget/WidgetWorkScheduler.kt` | D.2 (new) | DEFER(owner-touched) |
| Desktop idle/ambient monitor | `apps/desktop/.../DesktopIdleMonitor.kt + DesktopIdleAmbientController.kt` | D.1/D.2 (new) | DEFER(owner-touched) |

### D.1 Same census+ratchet shapes (20 files)

| File (owner) | Shapes/fields | W→R | Illegal combo | Disposition |
|---|---|---|---|---|
| `app/src/main/java/com/raulshma/jellyplay/navigation/ShellLayouts.kt` | comp: showPlayOnSheet | `showPlayOnSheet` W: owner-internal (3 writes) → R: owner-internal only | two dialogs/sheets stacked (singleton here: none) | KEEP-declared singleton: Play-On sheet flag, one surface (§A PlayOn row) |
| `app/src/main/java/com/raulshma/jellyplay/tile/JellyPlayTileService.kt` | job: job | `job` W: owner-internal (3 writes) → R: owner-internal only | Job liveness as state (job∧settled ambiguity; cancel-not-join risk) | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `app/src/main/java/com/raulshma/jellyplay/widget/NowPlayingWidgetUpdater.kt` | job: metadataJob, positionJob | `metadataJob` W: owner-internal (3 writes) → R: owner-internal only; `positionJob` W: owner-internal (2 writes) → R: owner-internal only | Job liveness as state (job∧settled ambiguity; cancel-not-join risk) | KEEP (§A widget stop choreography: cancel AND join before gate reset) |
| `app/src/main/java/com/raulshma/jellyplay/widget/WidgetPushGate.kt` | vol: lastPushedRender | `lastPushedRender` W: owner-internal (3 writes) → R: owner-internal only | gate volatile read cross-thread; gate∧push race | DEFER(owner-touched) |
| `app/src/main/java/com/raulshma/jellyplay/widget/config/WidgetConfigViewModel.kt` | sent: appWidgetId | `appWidgetId` W: owner-internal (1 writes) → R: owner-internal only | -1 sentinel ≡ none/empty (valid-value ∧ unset conflation) | KEEP (§A widget config: `update()` mutex-serialized; -1→global routing preserved) |
| `app/src/store/java/com/raulshma/jellyplay/core/data/cast/GoogleCastIntegrationImpl.kt` | vol: sessionListenerRegistered, sessionEvents, castPlayer | `sessionListenerRegistered` W: owner-internal (3 writes) → R: same-directory consumers (1): GoogleCastStrategy.kt; `sessionEvents` W: owner-internal (2 writes) → R: owner-internal only; `castPlayer` W: owner-internal (2 writes) → R: owner-internal only | cross-thread volatile cell: stale/torn read ∧ writer race | DEFER(R-CORE-5, owner-touched) |
| `app/src/store/java/com/raulshma/jellyplay/core/data/cast/GoogleCastStrategy.kt` | vol: sessionListenerRegistered, castStateListenerRegistered, discoveryActive; spin: isConnecting | `sessionListenerRegistered` W: owner-internal (3 writes) → R: same-directory consumers (1): GoogleCastIntegrationImpl.kt; `castStateListenerRegistered` W: owner-internal (3 writes) → R: owner-internal only; `discoveryActive` W: owner-internal (3 writes) → R: owner-internal only; `isConnecting` W: owner-internal (0 writes) → R: owner-internal only | cross-thread volatile cell: stale/torn read ∧ writer race; loading∧settled both representable | DEFER(owner-touched): cast-strategy phase cells; fold with T2-5/R-CORE-5 cohort |
| `app/src/store/java/com/raulshma/jellyplay/shell/UpdateCoordinator.kt` | job: downloadJob | `downloadJob` W: owner-internal (4 writes) → R: owner-internal only | Job liveness as state (job∧settled ambiguity; cancel-not-join risk) | KEEP (§A update gating: overlay only on Main surface) |
| `app/src/tv/java/com/raulshma/jellyplay/screensaver/JellyPlayDreamService.kt` | job: fetchJob | `fetchJob` W: owner-internal (3 writes) → R: owner-internal only | Job liveness as state (job∧settled ambiguity; cancel-not-join risk) | KEEP (§A dream slideshow: one effect keyed on images.size) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/DesktopIdleAmbientController.kt` | job: countJob | `countJob` W: owner-internal (2 writes) → R: owner-internal only | Job liveness as state (job∧settled ambiguity; cancel-not-join risk) | DEFER(owner-touched) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/DesktopIdleMonitor.kt` | vol: lastInputMs; job: tickJob | `lastInputMs` W: owner-internal (2 writes) → R: owner-internal only; `tickJob` W: owner-internal (2 writes) → R: owner-internal only | idle∧active-remote-count fold (see _isIdle/_activeRemoteSessionCount) | DEFER(owner-touched) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/discord/DiscordIpcClient.kt` | vol: transport; job: connectJob | `transport` W: owner-internal (2 writes) → R: same-directory consumers (1): DiscordIpcTransport.kt; `connectJob` W: owner-internal (2 writes) → R: owner-internal only | cross-thread volatile cell: stale/torn read ∧ writer race; Job liveness as state (job∧settled ambiguity; cancel-not-join risk) | KEEP (T4-7: converge-on-reconnect absorbs transient disagreement, declared) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/discord/DiscordPresenceService.kt` | job: collectJob | `collectJob` W: owner-internal (2 writes) → R: owner-internal only | Job liveness as state (job∧settled ambiguity; cancel-not-join risk) | KEEP-declared (T4-7 adjacent presence loop) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/harness/DesktopFlowHarness.kt` | vol: currentFatalHandler; parked: lastError | `currentFatalHandler` W: owner-internal (1 writes) → R: same-directory consumers (3): DesktopNativeDialogHarness.kt, DesktopSessionHarness.kt, HarnessRunner.kt; `lastError` W: owner-internal (1 writes) → R: owner-internal only | cross-thread volatile cell: stale/torn read ∧ writer race; parked message replays on re-collect/restore | harness-only KEEP (test harness state, not app production state) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/harness/DesktopNativeDialogHarness.kt` | vol: currentFatalHandler | `currentFatalHandler` W: owner-internal (1 writes) → R: same-directory consumers (3): DesktopFlowHarness.kt, DesktopSessionHarness.kt, HarnessRunner.kt | cross-thread volatile cell: stale/torn read ∧ writer race | harness-only KEEP (test harness state, not app production state) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/harness/DesktopSessionHarness.kt` | vol: backStackProvider, currentFatalHandler | `backStackProvider` W: owner-internal (1 writes) → R: owner-internal only; `currentFatalHandler` W: owner-internal (1 writes) → R: same-directory consumers (3): DesktopFlowHarness.kt, DesktopNativeDialogHarness.kt, HarnessRunner.kt | cross-thread volatile cell: stale/torn read ∧ writer race | harness-only KEEP (test harness state, not app production state) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/harness/HarnessRunner.kt` | vol: lastOverallPass | `lastOverallPass` W: owner-internal (1 writes) → R: owner-internal only | cross-thread volatile cell: stale/torn read ∧ writer race | harness-only KEEP (test harness state, not app production state) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/hooks/DesktopHookRunner.kt` | job: collectJob | `collectJob` W: owner-internal (2 writes) → R: owner-internal only | Job liveness as state (job∧settled ambiguity; cancel-not-join risk) | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/player/EngineActivityRecorder.kt` | vol: jobs | `jobs` W: owner-internal (1 writes) → R: same-directory consumers (1): DesktopMpvPlayerEngineFactory.kt | cross-thread volatile cell: stale/torn read ∧ writer race | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/player/MpvSoftwareSurfaceSupport.kt` | vol: lastProbeFailure; parked: lastProbeFailure | `lastProbeFailure` W: owner-internal (4 writes) → R: owner-internal only | cross-thread volatile cell: stale/torn read ∧ writer race; parked message replays on re-collect/restore | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |

### D.2 Supplementary shapes: mutableState clusters / atomics / 0L sentinels / lateinit / backing flows (files not already in D.1)

| File (owner) | Shapes/fields | W→R | Illegal combo | Disposition |
|---|---|---|---|---|
| `app/src/fdroid/java/com/raulshma/jellyplay/shell/NoopAppUpdateCoordinator.kt` | flowvar: _updateState, _selfUpdateDownloadEnabled | `_updateState` W: owner-internal (1 writes) → R: owner-internal only; `_selfUpdateDownloadEnabled` W: owner-internal (1 writes) → R: owner-internal only | flow-as-state (declared; illegal combo only if co-written unsynchronized) | KEEP twin of UpdateCoordinator (fdroid no-op arm) |
| `app/src/main/java/com/raulshma/jellyplay/MainActivity.kt` | mutstate: castPreinitialized; atomic: fullyDrawnReported | `castPreinitialized` W: owner-internal (1 writes) → R: owner-internal only; `fullyDrawnReported` W: owner-internal (1 writes) → R: owner-internal only | mutableState cluster: illegal combos depend on co-writers (see fields); atomic-as-state: CAS/check-set race between read and write | DEFER(R-SHELL-9, owner-touched) |
| `app/src/main/java/com/raulshma/jellyplay/MainViewModel.kt` | atomic: _isStateLossRestore; flowvar: _surpriseRequests | `_isStateLossRestore` W: owner-internal (1 writes) → R: owner-internal only; `_surpriseRequests` W: owner-internal (1 writes) → R: owner-internal only | atomic-as-state: CAS/check-set race between read and write; flow-as-state (declared; illegal combo only if co-written unsynchronized) | DEFER(R-SHELL-1 + T3-13, owner-touched) |
| `app/src/main/java/com/raulshma/jellyplay/PlayOnViewModel.kt` | flowvar: _targetDeviceName | `_targetDeviceName` W: owner-internal (1 writes) → R: owner-internal only | flow-as-state (declared; illegal combo only if co-written unsynchronized) | KEEP (§A PlayOn: name written only on synchronous Connected flip) |
| `app/src/main/java/com/raulshma/jellyplay/floating/FloatingPlayerService.kt` | lateinit: windowManager | `windowManager` W: owner-internal (1 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `app/src/main/java/com/raulshma/jellyplay/shell/AppLockState.kt` | ts0: backgroundedAtMs; flowvar: _unlocked | `backgroundedAtMs` W: owner-internal (5 writes) → R: owner-internal only; `_unlocked` W: owner-internal (1 writes) → R: owner-internal only | 0L sentinel ≡ never-happened (first-event ambiguity); flow-as-state (declared; illegal combo only if co-written unsynchronized) | DEFER(T3-17, owner-touched) |
| `app/src/main/java/com/raulshma/jellyplay/shell/SessionCoordinator.kt` | flowvar: _libraryFolders | `_libraryFolders` W: owner-internal (1 writes) → R: owner-internal only | flow-as-state (declared; illegal combo only if co-written unsynchronized) | KEEP (§A LaunchPhase owner sibling) |
| `app/src/main/java/com/raulshma/jellyplay/shell/SyncPlayOpenCoordinator.kt` | flowvar: _openRequests | `_openRequests` W: owner-internal (1 writes) → R: owner-internal only | flow-as-state (declared; illegal combo only if co-written unsynchronized) | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `app/src/main/java/com/raulshma/jellyplay/shell/WhatsNewCoordinator.kt` | flowvar: _state | `_state` W: owner-internal (1 writes) → R: owner-internal only | flow-as-state (declared; illegal combo only if co-written unsynchronized) | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `app/src/main/java/com/raulshma/jellyplay/startup/CacheMaintenanceInitializer.kt` | atomic: ran | `ran` W: owner-internal (1 writes) → R: owner-internal only | atomic-as-state: CAS/check-set race between read and write | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `app/src/main/java/com/raulshma/jellyplay/widget/WidgetWorkScheduler.kt` | atomic: cooldownSlot | `cooldownSlot` W: owner-internal (2 writes) → R: owner-internal only | atomic-as-state: CAS/check-set race between read and write | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `app/src/test/java/com/raulshma/jellyplay/PlayerActivityLockRedirectTest.kt` | lateinit: storeScope, dataStore, securityStore, appLockState | `storeScope` W: owner-internal (1 writes) → R: owner-internal only; `dataStore` W: owner-internal (1 writes) → R: owner-internal only; `securityStore` W: owner-internal (1 writes) → R: owner-internal only; `appLockState` W: owner-internal (1 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `app/src/test/java/com/raulshma/jellyplay/floating/FloatingPlayerStateTest.kt` | lateinit: activePlayerController, miniPlayerState, engine, state | `activePlayerController` W: owner-internal (1 writes) → R: owner-internal only; `miniPlayerState` W: owner-internal (1 writes) → R: owner-internal only; `engine` W: owner-internal (1 writes) → R: owner-internal only; `state` W: owner-internal (5 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `app/src/test/java/com/raulshma/jellyplay/navigation/components/OverflowMenuItemsAnimationRobolectricTest.kt` | mutstate: visible | `visible` W: owner-internal (2 writes) → R: owner-internal only | mutableState cluster: illegal combos depend on co-writers (see fields) | test-double KEEP (not a production machine) |
| `app/src/test/java/com/raulshma/jellyplay/shell/SessionCoordinatorTest.kt` | lateinit: coordinator | `coordinator` W: owner-internal (1 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `app/src/test/java/com/raulshma/jellyplay/shell/WhatsNewCoordinatorTest.kt` | lateinit: coordinator | `coordinator` W: owner-internal (1 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `app/src/test/java/com/raulshma/jellyplay/widget/WidgetRefreshSlotTest.kt` | atomic: slot | `slot` W: owner-internal (5 writes) → R: owner-internal only | atomic-as-state: CAS/check-set race between read and write | test-double KEEP (not a production machine) |
| `app/src/test/java/com/raulshma/jellyplay/widget/WidgetWorkSchedulerTest.kt` | lateinit: workManager | `workManager` W: owner-internal (1 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `app/src/testStore/java/com/raulshma/jellyplay/shell/UpdateCoordinatorTest.kt` | lateinit: coordinator | `coordinator` W: owner-internal (1 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/DesktopStartupPerf.kt` | atomic: boot, preKoinDone, koinStarted, appEntry, firstComposition, windowShown, firstFrame, flushGuard | `boot` W: owner-internal (1 writes) → R: same-directory consumers (13): DesktopAppIcon.kt, DesktopAppRoot.kt, DesktopCrashHandler.kt; `preKoinDone` W: owner-internal (1 writes) → R: owner-internal only; `koinStarted` W: owner-internal (1 writes) → R: owner-internal only; `appEntry` W: owner-internal (1 writes) → R: same-directory consumers (1): Main.kt; `firstComposition` W: owner-internal (1 writes) → R: same-directory consumers (1): Main.kt; `windowShown` W: owner-internal (1 writes) → R: same-directory consumers (2): DesktopStartup.kt, Main.kt; +2 more fields (same method) | atomic-as-state: CAS/check-set race between read and write | PINNED order-adjacent (R-SHELL-5): boot-stage atomics are the ordered-boot record; do not reorder |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/DesktopTitleBar.kt` | ts0: lastPressAt | `lastPressAt` W: owner-internal (3 writes) → R: owner-internal only | 0L sentinel ≡ never-happened (first-event ambiguity) | DEFER(owner-touched, minor): double-click timestamp sentinel (`lastPressAt=0L` ≡ never pressed) |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/DesktopWindowPlacementController.kt` | mutstate: maximizedRestoreBounds | `maximizedRestoreBounds` W: owner-internal (3 writes) → R: same-directory consumers (1): DesktopWindowStateStore.kt | mutableState cluster: illegal combos depend on co-writers (see fields) | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/Main.kt` | atomic: pipWindowRef | `pipWindowRef` W: owner-internal (2 writes) → R: same-directory consumers (1): DesktopPipWindow.kt | atomic-as-state: CAS/check-set race between read and write | PINNED (R-SHELL-5/6): ordered boot + FileLock reachability via shutdown hook — see §G |
| `apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/player/DesktopAudioPlayerCast.kt` | flowvar: _isConnected, _discoveredDeviceNames | `_isConnected` W: owner-internal (1 writes) → R: owner-internal only; `_discoveredDeviceNames` W: owner-internal (1 writes) → R: owner-internal only | flow-as-state (declared; illegal combo only if co-written unsynchronized) | DEFER(owner-touched): cluster triaged at owner touch; single-field files are single-cell KEEP until then |
| `apps/desktop/src/test/kotlin/com/raulshma/jellyplay/desktop/DesktopIdleAmbientControllerTest.kt` | ts0: now | `now` W: owner-internal (1 writes) → R: owner-internal only | 0L sentinel ≡ never-happened (first-event ambiguity) | test-double KEEP (not a production machine) |
| `apps/desktop/src/test/kotlin/com/raulshma/jellyplay/desktop/DesktopIdleMonitorTest.kt` | ts0: now | `now` W: owner-internal (11 writes) → R: owner-internal only | 0L sentinel ≡ never-happened (first-event ambiguity) | test-double KEEP (not a production machine) |
| `apps/desktop/src/test/kotlin/com/raulshma/jellyplay/desktop/DesktopOpenRequestChannelTest.kt` | lateinit: configDir | `configDir` W: owner-internal (1 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `apps/desktop/src/test/kotlin/com/raulshma/jellyplay/desktop/DesktopShellServicesTest.kt` | lateinit: tempDir | `tempDir` W: owner-internal (1 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `apps/desktop/src/test/kotlin/com/raulshma/jellyplay/desktop/player/DesktopAudioQueueManagerRealEngineTest.kt` | atomic: engineRef | `engineRef` W: owner-internal (2 writes) → R: owner-internal only | atomic-as-state: CAS/check-set race between read and write | test-double KEEP (not a production machine) |
| `apps/desktop/src/test/kotlin/com/raulshma/jellyplay/desktop/player/DesktopMpvPlayerEngineFactorySurfaceSelectionTest.kt` | atomic: calls | `calls` W: owner-internal (1 writes) → R: owner-internal only | atomic-as-state: CAS/check-set race between read and write | test-double KEEP (not a production machine) |
| `apps/desktop/src/test/kotlin/com/raulshma/jellyplay/desktop/player/MpvDesktopEngineVideoTest.kt` | lateinit: tempDir | `tempDir` W: owner-internal (0 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `apps/desktop/src/test/kotlin/com/raulshma/jellyplay/desktop/player/MpvSoftwareRenderEngineTest.kt` | atomic: stop; lateinit: tempDir | `stop` W: owner-internal (1 writes) → R: owner-internal only; `tempDir` W: owner-internal (0 writes) → R: owner-internal only | atomic-as-state: CAS/check-set race between read and write; uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |
| `apps/desktop/src/test/kotlin/com/raulshma/jellyplay/desktop/player/MpvSwRenderPipelineTest.kt` | lateinit: tempDir | `tempDir` W: owner-internal (0 writes) → R: owner-internal only | uninitialized-use lifecycle (init-order-as-state) | test-double KEEP (not a production machine) |

