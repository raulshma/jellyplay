# State-machine registry — every implicit machine, its owner, and its disposition

Per-machine inventory behind [`state-machines.md`](state-machines.md) (the narrative
registry + migration recipe). This file is the auditable list: every named machine
with its file/owner, writers→readers, the illegal combination it can represent, and an
explicit decision. Appendix B extends it to every file carrying a census shape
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
|---|---|---|---|---|
| T1-1 | Audio queue cursor `currentIndex=-1` — `AudioQueueStateCore.kt` (core:data commonMain) | W: core transition fns + adapters (`_currentIndex` adapter-side by design) → R: 33 prod files (seed `currentIndex`) | `-1`≡empty∧index-0 sentinel confusion; index valid ∧ queue empty | DEFER(redesign): sealed cursor changes public `StateFlow<Int>` + sync `.value` readers; migrate only with read-through projection pin + androidHost lane. Trigger: desktop/Android adapter unification (`decisions-and-ci.md`) |
| T1-2 | Audio persisted `isPlaying` column | W: persist writer → R: **none** (restore ignores it) | write-only trap: "fixing" restore plausibly cold-start autoplays | DELETE-on-touch: delete column or KDoc write-only-diagnostic when the entity/migration is next touched |
| T1-3 | Track-selection authority (8 fields) — player-video `TrackSelectionHelper.kt` | W: hub verbs/policy → R: `PlaybackSession`, sheets | held-selection ∧ auto-reset ("subtitle flashes then resets"); unlatch-on-auto comment-only | DEFER(redesign): `SelectionAuthority` sealed type needs the hub's 657-line-adjacent suites + device pass. Trigger: next subtitle-selection bugfix, tests-first |
| T1-4 | Token validity over time — core:data `AuthRepositoryImpl` | W: restore/switch 401 checks → R: session flows | valid-token ∧ revoked-server ghost session until restart | DEFER(feature): `SessionValidity(Valid/Revoked/Unverified)` is a behavior addition (mid-session 401 handling), not a shape fold. Trigger: product decision on steady-state revocation UX |
| T1-5 | `PlayerHostExitState.isHostFinishing` — player-video androidMain | W: `MainActivity` lifecycle (2 files, seed `isHostFinishing`) → R: VM teardown handled-offer marker | finishing=false (LMK eviction) ∧ teardown persists marker → next cold start silently skips resume prompt | DEFER(trigger: PlayerActivity lifecycle touch): needs activity-lifecycle pin; shape (process-global volatile) itself is the deliberate seam |
| T1-6 | ServerManagement cert family (`_selfSignedTrustHosts`/`_clientCertificateStatus`/`_certificateMessage`/`_isCertificateOperationInProgress`) — settings `ServerManagementViewModel.kt` (all 4 fields: 1 prod file) | W/R: VM-internal + screen | operation-in-progress ∧ success message; cert status ∧ parked message | DEFER(when-touched): fold into the existing `AddressOperationPhase` family when cert flows next change; screen-local settle-by-hand is the risk |

## D. Tier 2 — cross-module shapes

| ID | Machine (owner) | W→R | Illegal combo / failure | Decision |
|---|---|---|---|---|
| T2-1 | Download lifecycle: `status:String` column + `pausedReason` + `retryCount` — core:database `Entities.kt`/`DownloadDao.kt`, core:data `DownloadRepository*`/`DownloadFailurePolicy.kt` (seeds: `pausedReason`,`retryCount` 8 prod files each) | W: many DAO writers → R: downloads UI/policy | status-string ∧ pausedReason contradicting it; bytes-vs-file invariant comment-only | DEFER(redesign): route ALL status writes through one transition fn — migration + writer audit required. Trigger: next downloads-lifecycle feature |
| T2-2 | `VideoPlayerUiState` cluster (`isPlaying`/`isBuffering`/`isInitializing` + screen remembers + `subtitleHubResetFirst` one-shot) — player-video | W: session/engine → R: screen chrome (12/7 files for buffering/initializing seeds) | playing∧buffering∧initializing combos; one-shot consumed twice | DEFER(when-touched): partially compensated by JVM-tested precedence folds; fold cluster when chrome next changes |
| T2-3 | Warm-next trio — `PlayerSessionManager.kt` (3 `Job` fields + latches) | W/R: session-internal | warm-next armed ∧ no next; double single-flight | DEFER(when-touched): two-latch split is deliberate (see Up Next module) — document, don't merge blindly |
| T2-4 | Playback-session arbitration — `PlaybackSessionManager` | W/R: session-internal | two sessions believing they own the engine | DEFER(when-touched) |
| T2-5 | CastManager triad `released × consumerRefCount × scope-cancelled` + `activeStrategyName` free string — core:data androidMain `CastManager.kt` (seed: both names 1 prod file) | W: register/unregister/release → R: cast consumers | released=true ∧ consumers holding live refs; dangling strategy name (3 different fallbacks); sticky-DLNA string compare | DEFER(redesign): `CastManagerLifecycle` sealed + typed route enum + one resolver; needs androidHost pin. Trigger: next cast lifecycle bug |

## E. Tier 3 — per-VM/per-screen leftovers (each row its own trigger: owner next touched)

| ID | Machine (owner file) | Shape | Illegal combo | Decision |
|---|---|---|---|---|
| T3-1 | Users admin load — `admin/users/UsersViewModel.kt` | `isLoading`+`error` via `loadInto` | loading∧error both rendered by `when` order luck | DEFER(owner-touched): adopt shared sealed load phase with T3-2…T3-4 in one cohort |
| T3-2 | Devices admin load — `admin/devices/DevicesViewModel.kt` | same | same | DEFER(same cohort) |
| T3-3 | ScheduledTasks load — `admin/tasks/ScheduledTasksViewModel.kt` | same (`loadTasksLadder`) | same | DEFER(same cohort) |
| T3-4 | Transcodes load — `admin/transcodes/*ViewModel.kt` | same family | same | DEFER(same cohort; note Analytics twin already sealed) |
| T3-5 | LiveTV Channels — `livetv/channels/ChannelsViewModel.kt` | channels+`isLoading`+error triple | empty∧loading∧error overlaps | DEFER(owner-touched): one sealed phase per VM, screens already `when` on booleans |
| T3-6 | LiveTV ChannelDetail — `livetv/channeldetail/ChannelDetailUiState.kt` | 3-property spinner predicate | spinner predicate ∧ content both derivable | DEFER(owner-touched) |
| T3-7 | LiveTV Epg — `livetv/epg/EpgViewModel.kt` | pair (loading/error) | as T3-5 | DEFER(owner-touched) |
| T3-8 | LiveTV Series/Schedule/Recordings/Programs VMs | same triple pattern ×4 files | as T3-5 | DEFER(owner-touched) |
| T3-9 | Search VM sibling flows + non-snapshot `suggestionsLoaded` — `feature/search/*ViewModel.kt` | 8+ flows hand-synced | suggestionsLoaded lagging list (snapshot-invisible stale) | DEFER(owner-touched): single state + snapshotFlow wake pin per CODING_STANDARDS |
| T3-10 | `HomeSearchStateHolder` 3 flows manual lockstep — home feature | 3 flows | torn triple read | DEFER(owner-touched) |
| T3-11 | Settings VM cache trio — `settings/SettingsViewModel.kt` | cached slices + flags | cache-valid ∧ stale slice | DEFER(owner-touched) |
| T3-12 | Music `composeState` booleans beyond load mode — music VMs | scattered flags | mode∧loading cross-products | DEFER(owner-touched) |
| T3-13 | MainViewModel pending trio (`_pendingRoute`/`_pendingSearchQuery`/`_surpriseOnLaunch`) — shell | 3 nullable signals | route∧search∧surprise all pending (last-writer-wins by collection order) | DEFER(owner-touched): consider one pending-intent slot |
| T3-14 | `SeerrDetailUiState` dual-payload nullability — details | movie?∧tv? both nullable | both-null ∧ both-set renders | DEFER(owner-touched): `SeerrDetailView.of` fold already single-sites the union at screen root |
| T3-15 | Requests `isLoading` ladder + dual error channels — `requests/RequestsViewModel.kt` | ladder + 2 error slots | two errors race to banner | DEFER(owner-touched) |
| T3-16 | `SyncPlayGroupsUiState` + `lastOpenKey` | state + last-open key | open-key ∧ list-generation mismatch | DEFER(owner-touched) |
| T3-17 | AppLock `pinError` saveable — shell | saveable error string | error restored after unlock (ghost banner) | DEFER(owner-touched): check non-saveable precedent (LoginPhase pin) |
| T3-18 | Onboarding step `Int` + persisted flag | Int step | step out of range after IA regroup (wizard-mirror derived axis mitigates) | KEEP-declared: single-owner Int with derived step axis; revisit only if steps become non-linear |
| T3-19 | `BackExitHost` timestamp sentinel | `lastBackAt=0` pattern | first-press ∧ double-press ambiguity at t≈0 | DEFER(owner-touched): nullable Long |
| T3-20 | Downloads `showRowsSheet` singleton — `DownloadsScreen.kt` | 1 boolean | none representable (single surface) | KEEP-declared divergence (ratchet allowlist 2026-11-21) |

## F. Tier 4 — well-owned, migrate only if touched (KEEP until touch)

| ID | Machine (owner) | Decision / trigger |
|---|---|---|
| T4-1 | `GoingOnlineFlag` (core:data offline) | KEEP; single-purpose flag module, tested |
| T4-2 | `SleepCountdown` (core:data playback) | KEEP; countdown semantics owned, try/finally bracket |
| T4-3 | `SessionRestorationController` | KEEP; staged pipeline owned (see R-AUTH-5 for its residue) |
| T4-4 | PlaybackFocus family (`DefaultPlaybackFocus.kt` 3 volatile) | KEEP; ADR-0004-owned |
| T4-5 | `EngineStateChassis` (player-contract) | KEEP; the chassis every engine rides — change is contract-wide |
| T4-6 | PlaybackSettings redetect (`PlaybackSettingsViewModel.kt` 2 Jobs) | KEEP; try/finally + 4 pins exist |
| T4-7 | `DiscordIpcClient` five-field lifecycle | KEEP; converge-on-reconnect absorbs transient disagreement (declared) |
| T4-8 | `FloatingPlayerState` | DEFER(owner-touched): service crash w/o onDestroy sticks `isActive`; `artworkUrl` outlives overlay |
| T4-9 | MainContent mini-player triad (4 flag combos + corrective re-arm) | DEFER(owner-touched): corrective re-arm is the symptom — fold to sealed mini-player phase when shell next changes |
| T4-10 | `ServerAddressRouter.lastReselectAt` (4 volatile, core:network) | KEEP-declared transient: stamped before probes, cancelled round consumes throttle window, self-heals |
| T4-11 | `MpvSoftwareRenderEngine.lastPullFailureCode` (public @Volatile) | KEEP-declared diagnostics cell |
| T4-12 | `PlayerActivity.pipActionReceiver` null-field mirror | KEEP; practically unreachable (documented) |

## G. Residue registers (auth/session · shell/lifecycle · data/sync · playback · feature · core)

Each row: owner from the paragraph registers in `state-machines.md`; decision is
DEFER(owner-touched) unless marked, with the trigger being the named owner's next
behavioral change. Illegal combos are the failure named in the register.

| ID | Machine | Failure if mishandled |
|---|---|---|
| R-AUTH-1 | `ServerInfo.isConnected` (stored-token) vs `AuthRepository.isConnected` (WS handshake) | two notions, one word — consumers pick wrong one. DEFER: rename one when auth next touched |
| R-AUTH-2 | `RealtimeSessionController` auth-edge arm | true-edge before flows populated no-ops, never retries — safe only via atomic publish 2 layers up. PINNED-by-construction; DEFER(doc at owner) |
| R-AUTH-3 | WS client five @Volatile credential-snapshot fields + stale endpoint after failover (`JellyfinWebSocketClient.kt` 5 vol/3 job) | stale creds served to reconnect ladder. DEFER(owner-touched): one snapshot value object |
| R-AUTH-4 | `restoreSession` staged pipeline (code position + booleans + second deferred pass) | stage skipped ∧ session half-restored. DEFER(redesign with T1-4) |
| R-AUTH-5 | Server-health double publisher (monitor vs AuthViewModel map seeding ALL Checking) | list/header disagree on Checking. DEFER(owner-touched): single publisher |
| R-AUTH-6 | Quick sign-in recency-vs-pointer order + success-without-session tri-state | signed-in ∧ no session render. DEFER(owner-touched) |
| R-SHELL-1 | State-loss restore strip 3 one-shots (`AtomicBoolean`→remember→route strip, 3 files) | fresh-VM==state-gone rides retention, prose-enforced. DEFER(owner-touched): one-time consume value type |
| R-SHELL-2 | `PlayerActivity.justExitedPip` copied back by 4 callbacks | one callback forgetting = wrong PiP restore. DEFER(owner-touched) |
| R-SHELL-3 | Orientation intent across 2 activities + process death (#11/#186) | intent lost ∧ rotation wrong. DEFER(owner-touched) |
| R-SHELL-4 | `lockGateRedirected` one-shot + prewarm race (fail-closed 1s timeout drops notification-tap intent) | redirect loop or dropped intent. DEFER(owner-touched) |
| R-SHELL-5 | `AppStartupPrewarms` init-order-as-line-order (incl. `delay(2_000)`); desktop `Main.kt` ordered boot | reorder silently breaks prewarm/lock. PINNED order; KEEP with KDoc (already) |
| R-SHELL-6 | Desktop single-instance `FileLock` reachable only via shutdown hook | deleting "unused" local = dual-writer profile corruption. PINNED — do not "clean up" |
| R-SHELL-7 | Desktop drop-file delete-as-ack 3-step; crash-marker consume-once | double-exec or lost crash marker. KEEP-declared protocol |
| R-SHELL-8 | `PlayerLifecycleManager.activeCallbacks` sole-driver convention (1 volatile) | second driver double-registers. DEFER(owner-touched): enforce at type level |
| R-SHELL-9 | `MainActivity.castPreinitialized` | failure indistinguishable from warming. DEFER(owner-touched) |
| R-SHELL-10 | `AndroidPipController.reset()` hand-enumerated 10-cell clear (2 volatile) | added cell forgetting reset strands across sessions (#145 class). DEFER: holder-object reset (single `reset()` over the holder) when PiP next touched |
| R-SHELL-11 | `JellyPlayPlaybackService.onGetSession` null-guard + `reclaimAudioSessionIfDisplaced` (2 files hard-code holder rule) | reclaim steals a playing holder's session. DEFER(owner-touched): one predicate home |
| R-SHELL-12 | 3 independent foreground-edge derivations (CacheManager/SettingsSyncBackgroundTrigger/HomeLifecycleSeam) | edges disagree under rapid fg/bg. DEFER: one shared seam when any next changes |
| R-DATA-1 | `SyncBaselineEntity` ten 0/1 flags + six signature columns | 6-flag denormalization invariant KDoc-only; leaked `syncChecking=1` heals at next init sweep. DEFER(schema): needs migration; do not overload signature column (dedicated-flag precedent) |
| R-DATA-2 | `dataDegradingToDefaults` bypasses: `ServerIdentityStore` (throws), `PlaybackStore` (deliberate), `HomeDiscoveryStore` (inside fold) | corrupt read = crash vs silent-default inconsistency. DEFER(per-store policy decision) |
| R-DATA-3 | Playback outbox: dead-lettered rows counted by `hasUnsyncedIntent` (2 prod files) but invisible to indicator; desktop `attempt=0` never dead-letters | indicator ∧ count disagree forever. DEFER(owner-touched) |
| R-DATA-4 | `playback_state` sticky-played ladder + no-FK id convention (#153/#157) | comment-discipline only. KEEP; heals are comment-pinned |
| R-DATA-5 | Scan rows: transient IO writes FAILED while worker returns retry(); DELETING halves written by another feature | FAILED ∧ retrying simultaneously. DEFER(owner-touched) |
| R-DATA-6 | Push `Registering` no timeout edge | stuck Registering forever. DEFER(owner-touched): timeout edge |
| R-DATA-7 | `JellyPlayCapabilityState` collapses 404/network into UNAVAILABLE | indistinguishable failure causes (contractMismatch side-channel mitigates). KEEP-declared w/ side channel |
| R-DATA-8 | PIN lockout grace rule derived twice; settings-sync exclusions in 3 registries | two derivations drift. DEFER(owner-touched): one fold each |
| R-DATA-9 | `SecureStorageHealMachine` un-enumerated backing states | failed heal silently serves in-memory writes. DEFER(owner-touched) |
| R-DATA-10 | `RecentLocalUserDataWrites` 3-min echo window (ALL-ids-in-window flips refresh policy) | window-edge flips policy both ways. KEEP-declared semantics; DEFER(trigger: echo bug) |
| R-DATA-11 | Series auto-download policy death from "last download row gone" + `dismissedAt=0` tombstone | armed series silently disarmed. DEFER(owner-touched) |
| R-DATA-12 | Home SWR snapshot no TTL column ("latest row wins") | ancient snapshot served as fresh. DEFER(schema) |
| R-PB-1 | `SessionPositionLedger` latches/sentinels (1 volatile+1 job) | sibling to PlaybackProgressLatches pins. DEFER(owner-touched with its pin suite) |
| R-PB-2 | `MpvCore.released` public mutable var (17 volatile in file) + desktop CAS twin | observer callback after release must guard everywhere. DEFER(redesign with T1-3 cohort) |
| R-PB-3 | mpv load-verify cluster (`pendingRequest`/`pauseRequested`/`loadVerify`/`loadRetryCount`) | state space inferable only from ticker body (v0.11.8 black-screen fix). DEFER(device-pinned; do not reshape without device pass) |
| R-PB-4 | MediaSession pin (5-field) + identity compares | adding a metadata field without pin = silent staleness. DEFER(owner-touched): pin derives from field list |
| R-PB-5 | Up-next double single-flight latches + settle-then-consume | two-latch split deliberate. KEEP-declared |
| R-PB-6 | VideoPlayerScreen chrome flag cluster (6-arg precedence folds, JVM-tested) | folds compensate. KEEP until chrome reshapes (ADR-0009 separate commit) |
| R-PB-7 | Desktop mpv `lastApplied` write-mirror caches | ownership answered for `sub.*` only. DEFER(owner-touched) |
| R-PB-8 | Live pending-zap single slot ("latest zap wins" unstated) | zap ∧ zap race unstated. DEFER(owner-touched): state the rule |
| R-PB-9 | Initial-buffering watchdog per-engine-instance disarm | **PINNED AS IS** by recorded decision — policy change only |
| R-FEAT-1 | Onboarding Seerr debounced-write Job quintet (flush centralized 2026-11-18; `lastSent*` echo triad seeds pre-load) | typing during load window clobbered. DEFER(owner-touched) |
| R-FEAT-2 | `lastEnabledGestureMode` stale-preference capture | stale mode applied on first gesture. DEFER(owner-touched) |
| R-FEAT-3 | SubtitlesTab `hasSearched` remember duplicating VM projection | resets per sheet-open; "no results" flash rules diverge. DEFER(owner-touched): derive from VM phase |
| R-FEAT-4 | MetadataTab PeopleEditor 3-state-in-2-fields | illegal 4th combo. DEFER(owner-touched) |
| R-FEAT-5 | InputBindings `showCaptureDialog` saveable beside plain-remember `pendingNewRow` (1 savebool file) | process death loses pending row (dialog restored, row gone). DEFER(owner-touched): pair the saveables |
| R-FEAT-6 | ShortcutsCustomize draft remember beside saveables | draft lost on death while toggles restore. DEFER(owner-touched) |
| R-FEAT-7 | ShortcutsScreen `remember(filters)` reset by categories refresh | user's filter selection wiped by data refresh. DEFER(owner-touched) |
| R-FEAT-8 | `PlayShuffleSplitButton` unsynced optimistic checkbox | shows off when shuffle on. DEFER(owner-touched): read VM truth |
| R-FEAT-9 | ArrQueue refresh error writes into current list on land (UpcomingCalendar half FIXED 2026-12-10, epoch-guarded) | stale error ∧ fresh list. DEFER(owner-touched): apply calendar's epoch pattern |
| R-CORE-1 | `SessionsRealtimeChannel` freshness-by-convention (`@Volatile lastPushAtMs` beside replay=1 flow; 4 files seed) | consumer skipping check renders ghost sessions. DEFER(owner-touched): emit (list,pushedAt) atomically |
| R-CORE-2 | `FavoriteFlagCache` caller-guess-beats-cache precedence | KDoc-declared. KEEP unless it bites |
| R-CORE-3 | `ItemPlaybackPreferenceEntity` subtitleLanguage+subtitleDisabled contradictory pair (also 1 sentinel in model) | both set = undefined precedence at DAO. DEFER(schema): one typed subtitleIntent slot w/ validated decode |
| R-CORE-4 | `LyricsRepositoryImpl` negative-cache-in-`artistName`-nullability (1 volatile) | null = "not cached" ∧ "cached negative" conflated. DEFER(schema): dedicated column; do NOT overload another column |
| R-CORE-5 | `GoogleCastIntegrationImpl` first-caller-wins `ensureCastPlayer` + pre-failure `sessionEvents` capture | consumer swap w/o release routes drops to DEAD handler. DEFER(owner-touched) |
| R-CORE-6 | SyncPlay core clusters (`SyncPlayPlaybackCore.kt` 13 vol/5 job, `SyncPlayQueueCore.kt`, `TimeSyncManager.kt`) | session cells written from multiple dispatchers. DEFER(owner-touched): cells are the machine; a sealed phase over them is a redesign |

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
