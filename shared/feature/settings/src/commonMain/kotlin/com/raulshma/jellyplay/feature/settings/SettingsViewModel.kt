package com.raulshma.jellyplay.feature.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.raulshma.jellyplay.core.concurrency.PollSpec
import com.raulshma.jellyplay.core.concurrency.RefreshCycle
import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.session.JellyPlayFeatureGate
import com.raulshma.jellyplay.core.datastore.PreferencesEditor
import com.raulshma.jellyplay.core.datastore.BackupSecretsCodec
import com.raulshma.jellyplay.core.datastore.SettingsBackup
import com.raulshma.jellyplay.core.datastore.UserPreferencesStore
import com.raulshma.jellyplay.core.datastore.search.SettingsRecentsStore
import com.raulshma.jellyplay.core.datastore.settings.PreferenceProjections
import com.raulshma.jellyplay.core.model.AudioPreferences
import com.raulshma.jellyplay.core.model.DownloadPreferences
import com.raulshma.jellyplay.core.model.HomeScreenPreferences
import com.raulshma.jellyplay.core.model.LanguagePreferences
import com.raulshma.jellyplay.core.model.PlaybackPreferences
import com.raulshma.jellyplay.core.model.SettingsScreenPreferences
import com.raulshma.jellyplay.core.model.StoragePreferences
import com.raulshma.jellyplay.core.model.UserInfo
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The ~15 preference fields the settings root screen reads, projected
 * centrally off the owning store slices by [PreferenceProjections]. Spans
 * appearance (advanced-settings toggle + the appearance summary set), playback,
 * audio, subtitle, notification, security, screensaver, and experimental.
 */
class SettingsViewModel(
    private val settingsBackupIo: SettingsBackupIo,
    private val preferencesStore: UserPreferencesStore,
    private val projections: PreferenceProjections,
    private val authRepository: AuthRepository,
    private val seerrRepository: SeerrRepository,
    private val serverAdminActions: ServerAdminActions,
    editor: PreferencesEditor,
    private val recentsStore: SettingsRecentsStore,
    /**
     * The JellyPlay companion-plugin seams. Nullable-with-default
     * keeps the direct-construction test harnesses compiling; the Koin
     * factory passes the real singles and the UI renders the sync section
     * only when both are present AND the probe reports AVAILABLE.
     */
    private val jellyPlayStatusStore: com.raulshma.jellyplay.core.data.session.JellyPlayPluginStatusStore? = null,
    private val jellyPlaySyncRepository: com.raulshma.jellyplay.core.data.repository.ProfileSyncRepository? = null,
    /**
     * The plugin's events/messages face — backs the capability-gated
     * "Messages" entry (unread badge) on the settings root. Same
     * nullable-with-default discipline as the two seams above.
     */
    private val jellyPlayEventsRepository: com.raulshma.jellyplay.core.data.repository.JellyPlayEventsRepository? = null,
    /**
     * The per-feature gate seam (probe AND the user's toggle). Same
     * nullable-with-default discipline as the seams above.
     */
    private val jellyPlayFeatureGate: JellyPlayFeatureGate? = null,
    /**
     * The plugin's push face — backs the `push` toggle row's
     * dynamic subtitle (Registered / No distributor app / Server push
     * disabled). Same nullable-with-default discipline as the seams above.
     */
    private val jellyPlayPushRepository: com.raulshma.jellyplay.core.data.repository.JellyPushRepository? = null,
    /**
     * The secrets-block seam: gathers the device's secret material for
     * the "Export with secrets" flow. Nullable-with-default keeps the
     * direct-construction test harnesses compiling; a null seam with secrets
     * requested fails the export with a clear message.
     */
    private val secretsBackupAssembler: SecretsBackupAssembler? = null,
    /**
     * Session identity — stamps [SettingsBackup.originUserId]/[originServerId]
     * at secrets export so a cross-account restore can warn.
     * Same nullable-with-default discipline as the seams above.
     */
    private val serverIdentityStore: com.raulshma.jellyplay.core.datastore.identity.ServerIdentityStore? = null,
    /** Device-global local-library root stream backing the Local library entrance
     *  summary. Nullable-with-default keeps direct-construction tests compiling. */
    private val localLibraryRepository: com.raulshma.jellyplay.core.data.local.LocalLibraryRepository? = null,
) : SettingsEditorViewModel(editor) {

    private val preferencesFlow: kotlinx.coroutines.flow.StateFlow<SettingsScreenPreferences> =
        projections.settingsScreenPreferences

    /** Home-config slice backing the root Home row's live entrance summary. */
    val homePreferences: kotlinx.coroutines.flow.StateFlow<HomeScreenPreferences> =
        projections.homeScreenPreferences

    // ── The entrance-summary slices (ADR-0017 decision 3): the root's live
    // entrance subtitles read their OWN domain's screen slice — the same
    // projections the domain screens read — one exposure per domain, beside
    // the [homePreferences] precedent above.

    /** Playback slice backing the root Playback row's live entrance summary. */
    val playbackPreferences: kotlinx.coroutines.flow.StateFlow<PlaybackPreferences> =
        projections.playbackPreferences

    /** Audio slice backing the root Audio row's live entrance summary. */
    val audioPreferences: kotlinx.coroutines.flow.StateFlow<AudioPreferences> =
        projections.audioPreferences

    /** Language slice backing the root Language row's live entrance summary. */
    val languagePreferences: kotlinx.coroutines.flow.StateFlow<LanguagePreferences> =
        projections.languagePreferences

    /** Downloads slice backing the root Downloads row's live entrance summary. */
    val downloadPreferences: kotlinx.coroutines.flow.StateFlow<DownloadPreferences> =
        projections.downloadPreferences

    /** Storage/network slice backing the root Storage row's live entrance summary. */
    val storagePreferences: kotlinx.coroutines.flow.StateFlow<StoragePreferences> =
        projections.storagePreferences

    /** Configured (non-detached) local folder count backing the Local library row's summary. */
    val localLibraryRootCount: kotlinx.coroutines.flow.StateFlow<Int> =
        (localLibraryRepository?.observeRoots()
            ?: kotlinx.coroutines.flow.flowOf(emptyList<com.raulshma.jellyplay.core.model.LocalLibraryRoot>()))
            .map { roots -> roots.size }
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    /**
     * The Reduce Motion flag behind the root Performance row's summary marker
     * — projected off the appearance-screen slice (the flag's owning
     * projection), reduced to the one field the row reads.
     */
    val reduceMotionEnabled: kotlinx.coroutines.flow.StateFlow<Boolean> =
        projections.appearanceScreenPreferences
            .map { it.reduceMotionEnabled }
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), false)

    var preferences by composeState(SettingsScreenPreferences())
        private set

    var currentUserName by composeState("")
        private set

    var cacheSizeMb by composeState(0L)
        private set

    var cacheError by composeState<String?>(null)
        private set

    var currentUser by composeState<UserInfo?>(null)
        private set

    var currentServerUsers by composeState<List<UserInfo>>(emptyList())
        private set

    val currentServerAddress = authRepository.currentServer
        .map { it?.address ?: "" }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), "")

    /**
     * The Seerr pending-request count for the Activity Insights badge.
     * Backed by the repository's shared StateFlow, but with a ONE-SHOT
     * refetch wired to subscription instead of the 60s background poll:
     * whenever the badge surface becomes active (the first lifecycle-aware
     * collector appears, or re-appears after the [SharingStarted.WhileSubscribed]
     * grace window) exactly one [SeerrRepository.getRequestCount] fires, and
     * the repository stamps its shared flow on success — same contract as
     * [SeerrRepository.currentUser].
     *
     * Settings deliberately does NOT keep the repository's poll loop alive
     * for this badge (an earlier `init { startPolling() }` woke every 60s
     * for any user who merely opened Settings, and `onCleared` then stopped
     * the singleton loop even while the Requests screen was still consuming
     * it). The loop's only owner is the Requests screen's
     * start/stop pair; see [SeerrRepository.startPolling].
     */
    val pendingRequestCount: kotlinx.coroutines.flow.StateFlow<Int> = seerrRepository.pendingRequestCount
        .onSubscription { refreshPendingRequestCount() }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    /**
     * The ids of the last [SettingsRecentsStore.MAX_RECENTS] settings opened from
     * the settings search, most-recent first. Backed by [recentsStore]; exposed
     * directly (it is already an app-scoped `StateFlow`) so the screen can collect
     * it lifecycle-aware without re-subscribing here.
     */
    val recentSettingIds: kotlinx.coroutines.flow.StateFlow<List<String>> = recentsStore.recents

    /** Companion-plugin availability (UNKNOWN until [refreshJellyPlayPluginStatus] probes). */
    val jellyPlayPluginStatus: kotlinx.coroutines.flow.StateFlow<com.raulshma.jellyplay.core.model.JellyPlayPluginStatus> =
        jellyPlayStatusStore?.status
            ?: kotlinx.coroutines.flow.MutableStateFlow(com.raulshma.jellyplay.core.model.JellyPlayPluginStatus.UNAVAILABLE)

    /**
     * The shared capability gate (the plugin capability gate module) — the
     * probe-once-while-UNKNOWN / re-arm-on-identity-reset discipline behind
     * [refreshJellyPlayPluginStatus]. Null with the store: direct-construction
     * harnesses without the plugin seam simply never probe.
     */
    private val jellyPlayCapabilityGate = jellyPlayStatusStore?.let {
        com.raulshma.jellyplay.core.data.session.JellyPlayCapabilityGate(it, scope)
    }

    /** The sync engine's outcome (opt-in toggle, last sync, errors). */
    val jellyPlaySyncState: kotlinx.coroutines.flow.StateFlow<com.raulshma.jellyplay.core.data.repository.ProfileSyncRepository.SyncState> =
        jellyPlaySyncRepository?.state
            ?: kotlinx.coroutines.flow.MutableStateFlow(com.raulshma.jellyplay.core.data.repository.ProfileSyncRepository.SyncState())

    /**
     * The synced keys whose admin default is `forced` (composite `"ns/key"`
     * form, derived from each sync cycle's resolved payload) — the "Server
     * plugin" section's forced-lock treatment: a toggle whose sync key is in
     * here renders disabled with the admin-set subtitle. Defaults to an empty
     * flow where the sync repository seam is absent (direct-construction
     * harnesses, old graphs).
     */
    val jellyPlayForcedKeys: kotlinx.coroutines.flow.StateFlow<Set<String>> =
        jellyPlaySyncRepository?.forcedKeys
            ?: kotlinx.coroutines.flow.MutableStateFlow(emptySet())

    /**
     * The plugin's live feature keys (the capability registry — the ONE
     * gating mechanism). The "Messages" entry gates on
     * [com.raulshma.jellyplay.core.model.JellyPlayPluginFeatures.Messages]
     * being present, reactively.
     */
    val jellyPlayPluginFeatures: kotlinx.coroutines.flow.StateFlow<Set<String>> =
        jellyPlayStatusStore?.features
            ?: kotlinx.coroutines.flow.MutableStateFlow(emptySet())

    /**
     * The plugin's own version string from the last decoded probe (null before
     * the first probe) — the "Server plugin" section's version line. Set even
     * when the contract gate refused the payload, so the mismatch banner can
     * name what the server is running.
     */
    val jellyPlayPluginVersion: kotlinx.coroutines.flow.StateFlow<String?> =
        jellyPlayStatusStore?.servedPluginVersion
            ?: kotlinx.coroutines.flow.MutableStateFlow(null)

    /**
     * Non-null when the last probe decoded a capabilities payload whose
     * contractVersion this client refuses (the drift diagnostic — "update the
     * plugin or the app"), null for the ordinary UNAVAILABLE reasons. The
     * section renders the update banner off it.
     */
    val jellyPlayContractMismatch: kotlinx.coroutines.flow.StateFlow<com.raulshma.jellyplay.core.model.JellyPlayContractMismatch?> =
        jellyPlayStatusStore?.contractMismatch
            ?: kotlinx.coroutines.flow.MutableStateFlow(null)

    /**
     * The per-feature USER toggles behind the "Server plugin" section's
     * switches: the set of
     * [JellyPlayFeatureGate.TOGGLEABLE_FEATURES]
     * keys currently switched ON (absent pref = enabled). A row's VISIBILITY
     * rides the probe registry above; this is only the switch state.
     */
    val jellyPlayFeatureToggles: kotlinx.coroutines.flow.StateFlow<Set<String>> =
        jellyPlayFeatureGate?.enabledFeatures
            ?: kotlinx.coroutines.flow.MutableStateFlow(
                JellyPlayFeatureGate.TOGGLEABLE_FEATURES.toSet(),
            )

    /**
     * The push registration machine's state — the `push` toggle row's dynamic
     * subtitle reads it (Registered / No distributor app / Server push
     * disabled / …). Defaults to a plain Unregistered flow where the push
     * repository seam is absent (direct-construction harnesses, old graphs).
     */
    val jellyPlayPushState: kotlinx.coroutines.flow.StateFlow<com.raulshma.jellyplay.core.data.repository.JellyPushState> =
        jellyPlayPushRepository?.state
            ?: kotlinx.coroutines.flow.MutableStateFlow(
                com.raulshma.jellyplay.core.data.repository.JellyPushState.Unregistered,
            )

    /**
     * The plugin's inbox messages — the durable counterpart of the live
     * events stream. Feeds the "Messages" entry's unread badge; the
     * [com.raulshma.jellyplay.feature.settings.JellyPlayMessagesViewModel]
     * owns the screen-side consumption.
     */
    val jellyPlayInbox: kotlinx.coroutines.flow.StateFlow<List<com.raulshma.jellyplay.core.network.api.JellyPlayMessage>> =
        jellyPlayEventsRepository?.inbox
            ?: kotlinx.coroutines.flow.MutableStateFlow(emptyList())

    /** Unread count behind the "Messages" entry's badge. */
    val jellyPlayUnreadMessageCount: kotlinx.coroutines.flow.StateFlow<Int> =
        jellyPlayInbox
            .map { list -> list.count { !it.read } }
            .stateIn(scope, SharingStarted.WhileSubscribed(5_000), 0)

    /**
     * One inbox refresh so the badge is fresh whenever the settings root
     * becomes visible. Called from the gated entry (AVAILABLE + Messages
     * feature), never on its own — the repository's api client 404s against
     * a stock server.
     */
    fun refreshJellyPlayInbox() {
        val repo = jellyPlayEventsRepository ?: return
        scope.launch { repo.refreshInbox() }
    }

    /** One capabilities probe while the store is still UNKNOWN — the shared capability gate's arm; called when the sync section becomes visible. */
    fun refreshJellyPlayPluginStatus() {
        jellyPlayCapabilityGate?.arm()
    }

    /**
     * Persists one per-feature toggle (the "Server plugin" section's switch
     * rows). The write is an ordinary synced pref — the gate's reactive flows
     * re-emit and every consumer surface re-gates on the next read/collect.
     */
    fun setJellyPlayFeatureEnabled(feature: String, enabled: Boolean) {
        val gate = jellyPlayFeatureGate ?: return
        scope.launch { gate.setEnabled(feature, enabled) }
    }

    fun setJellyPlaySyncEnabled(enabled: Boolean) {
        val repo = jellyPlaySyncRepository ?: return
        repo.setEnabled(enabled)
        if (enabled) {
            // First enable pulls + pushes immediately so the toggle has an effect.
            scope.launch { repo.requestSync() }
        }
    }

    fun syncJellyPlayNow() {
        jellyPlaySyncRepository?.let { repo -> scope.launch { repo.requestSync() } }
    }

    var activeSessions by composeState<List<com.raulshma.jellyplay.core.model.SessionInfo>>(emptyList())
        private set

    var isLoadingSessions by composeState(false)
        private set

    /**
     * One-shot user feedback ([SettingsUserMessage]) — the buffered
     * never-replayed Channel that replaced the former `messageSentEvent` +
     * `backupRestoreStatus` parked nullable fields and their
     * clear-it-after-handling calls (the codified StateManagementConventions
     * §2 idiom: a StateFlow replays its current value to every new collector,
     * so the parked fields re-fired the snackbar on re-subscription for an
     * action that happened once). The consuming screens collect [messages] in
     * a single [androidx.compose.runtime.LaunchedEffect] and post the same
     * bus texts they always have ([SettingsUserMessage.busText]).
     */
    private val messageChannel = Channel<SettingsUserMessage>(Channel.BUFFERED)

    /** The one-shot feedback stream; each message is delivered exactly once. */
    val messages: Flow<SettingsUserMessage> = messageChannel.receiveAsFlow()

    /**
     * The 30s `/Sessions` poll cycle, registered once — the hand-rolled
     * cancel-delay-fetch + stop pair (the refresh cycle module). The settings root screen binds it to visibility (STARTED,
     * admin-keyed) via [startSessionAutoRefresh]/[stopSessionAutoRefresh] so
     * polling does not run while settings sits in the back stack; the
     * non-admin branch of the user collector stops it reactively.
     */
    private val sessionRefreshCycle = RefreshCycle(
        scope = scope,
        poll = PollSpec(intervalMs = SESSIONS_POLL_INTERVAL_MS),
        fetch = { pollSessions() },
    )

    init {
        launch {
            preferencesFlow.collect { prefs ->
                preferences = prefs
            }
        }
        launch {
            authRepository.currentUser
                .distinctUntilChanged { old, new ->
                    old?.id == new?.id && old?.isAdmin == new?.isAdmin && old?.name == new?.name
                }
                .collect { user ->
                    currentUser = user
                    currentUserName = user?.name ?: ""
                    if (user?.isAdmin == true && serverAdminActions.isSupported) {
                        loadSessions()
                    } else {
                        stopSessionAutoRefresh()
                        activeSessions = emptyList()
                    }
                }
        }
        launch {
            authRepository.currentServerUsers.collect { users ->
                currentServerUsers = users
            }
        }
    }

    /**
     * Recomputes cache size from disk. The internal and external cache
     * directories are walked concurrently by the [SettingsBackupIo] platform
     * actual under a single IO switch. Invoked explicitly by the settings root
     * screen on entry — not from [init] — so the walk only fires when the user
     * actually views settings.
     */
    fun refreshCacheSize() {
        launch {
            cacheSizeMb = settingsBackupIo.estimateCacheSizeBytes() / (1024 * 1024)
        }
    }

    private fun loadSessions() {
        launch {
            isLoadingSessions = true
            serverAdminActions.getSessions()
                .onSuccess { sessions -> activeSessions = sessions.filterActiveSessions() }
            isLoadingSessions = false
        }
    }

    /**
     * The poll arm's silent fetch — a failed poll keeps the previous list and
     * never raises the loading flag (unlike the user-triggered [loadSessions]).
     */
    private suspend fun pollSessions() {
        serverAdminActions.getSessions()
            .onSuccess { sessions -> activeSessions = sessions.filterActiveSessions() }
    }

    /**
     * Starts the session auto-refresh cycle — the settings root screen's
     * LifecycleStartEffect binding calls this on STARTED (only for admins);
     * repeated calls replace the previous loop ([RefreshCycle.start]).
     */
    fun startSessionAutoRefresh() {
        sessionRefreshCycle.start()
    }

    /** Stops the session auto-refresh cycle started by [startSessionAutoRefresh]. */
    fun stopSessionAutoRefresh() {
        sessionRefreshCycle.stop()
    }

    /**
     * Keeps only active, non-server Jellyfin sessions: drops the headless
     * "Jellyfin Server" entry and any session inactive for more than 5 minutes
     * (unless it is currently playing). An unparseable `lastActivityDate`
     * resolves to [Instant.DISTANT_PAST], which predates the cutoff and so
     * excludes the session — deliberate, since a session with no resolvable
     * activity timestamp should not appear as live. (: kotlin.time
     * Instant — `DISTANT_PAST` replaces the java.time `MIN` sentinel, and
     * `isAfter` folds into the comparison operators, which are all
     * kotlin.time.Instant offers.)
     */
    private fun List<com.raulshma.jellyplay.core.model.SessionInfo>.filterActiveSessions(): List<com.raulshma.jellyplay.core.model.SessionInfo> {
        val cutoff = Clock.System.now() - 5.minutes
        return filter {
            val lastActivity = try { Instant.parse(it.lastActivityDate) } catch (_: Exception) { Instant.DISTANT_PAST }
            it.isActive && it.client.isNotBlank() && it.deviceName.isNotBlank() && it.client != "Jellyfin Server" &&
                (it.nowPlayingItem != null || lastActivity > cutoff)
        }
    }

    fun sendMessageToSession(sessionId: String, header: String, text: String) {
        launch {
            serverAdminActions.sendMessageToSession(sessionId, header, text)
                .onSuccess {
                    messageChannel.trySend(SettingsUserMessage.MessageSent)
                }
                .onFailure {
                    messageChannel.trySend(SettingsUserMessage.MessageSendFailed)
                }
        }
    }

    /**
     * One-shot Seerr pending-count refresh behind the Activity Insights
     * badge ([pendingRequestCount]). Fire-and-forget: the repository writes
     * its shared StateFlow on success, so the badge flow above updates
     * without this VM re-plumbing the value. Triggered by subscription, not
     * [init] — same screen-entry discipline as [refreshCacheSize] — so the
     * fetch only fires when the badge is actually being observed, never on a
     * 60s loop while Settings sits in the back stack.
     */
    private fun refreshPendingRequestCount() {
        launch { seerrRepository.getRequestCount() }
    }

    /**
     * Records that the setting with [id] was opened from search. Destructive
     * *actions* (logout, sign-out-from-server) are filtered out by the caller —
     * only real settings are tracked.
     */
    fun recordSettingUsed(id: String) {
        launch { recentsStore.addRecent(id) }
    }

    /** Clears the recorded recent settings list. */
    fun clearRecentSettings() {
        launch { recentsStore.clearRecents() }
    }

    /** Clears all preferences and resets to factory defaults. */
    fun clearAllPreferences() {
        editor.clearAllPreferences()
    }

    /**
     * Exports the v2 backup to [uri]. With [includeSecrets] the secrets block rides along: the payload is gathered from the secure
     * stores + server list, encrypted under [passphrase]
     * ([BackupSecretsCodec], PBKDF2-600k → AES-256-GCM), and attached to the
     * envelope together with the exporting session's origin ids. Without it
     * the written document carries no `secrets` key at all — byte-shape as
     * every export without the secrets block.
     *
     * [passphrase] is consumed and zeroed before this returns; it is never
     * persisted anywhere. The KDF runs on [Dispatchers.Default] — a
     * 600,000-iteration PBKDF2 must not pin the main thread.
     *
     * The outcome rides the one-shot [messages] channel — [SettingsUserMessage.BackupExported]
     * / [SettingsUserMessage.BackupExportFailed] — never a parked state field
     * (convention §2: a StateFlow replays its current value to every new
     * collector).
     */
    fun exportSettings(
        uri: String,
        includeSecrets: Boolean = false,
        passphrase: CharArray? = null,
    ) {
        launch {
            runCatchingRethrowingCancellation {
                // v2 export: snapshot every domain slice + app-runtime extras.
                // No buildUserPreferences round-trip — the per-store slices are
                // the canonical payload.
                val snapshot = preferencesStore.snapshotForBackup()
                var backup = SettingsBackup(slices = snapshot.slices, extras = snapshot.extras)
                if (includeSecrets) {
                    val assembler = secretsBackupAssembler
                        ?: throw IllegalStateException("Secrets export is unavailable")
                    val chars = passphrase ?: throw IllegalStateException("A passphrase is required")
                    try {
                        val secrets = assembler.gather()
                        val envelope = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                            BackupSecretsCodec.encrypt(secrets, chars)
                        }
                        val identity = serverIdentityStore?.identity?.value
                        backup = backup.copy(
                            secrets = envelope,
                            // The typed identity's projections are blank-free
                            // (the store's uniform blank==absent rule) — the
                            // former `takeIf { isNotBlank }` guards are dead.
                            originUserId = identity?.userId,
                            originServerId = identity?.serverId,
                        )
                    } finally {
                        // Zero the passphrase material regardless of outcome.
                        chars.fill('\u0000')
                    }
                }
                val jsonString = com.raulshma.jellyplay.core.datastore.PreferencesJson.export
                    .encodeToString(SettingsBackup.serializer(), backup)
                if (!settingsBackupIo.writeExportPayload(uri, jsonString)) {
                    throw IllegalStateException("Cannot open output stream")
                }
            }.onSuccess {
                messageChannel.trySend(SettingsUserMessage.BackupExported)
            }.onFailure {
                messageChannel.trySend(SettingsUserMessage.BackupExportFailed(it.message))
            }
        }
    }

    /** The session poll's cadence. */
    private companion object {
        const val SESSIONS_POLL_INTERVAL_MS = 30_000L
    }
}