package com.raulshma.jellyplay.core.datastore.security

import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.datastore.PinHasher
import com.raulshma.jellyplay.core.datastore.PreferenceCodec
import com.raulshma.jellyplay.core.datastore.dataDegradingToDefaults
import com.raulshma.jellyplay.core.datastore.sliceStateFlow
import com.raulshma.jellyplay.core.model.PreferenceResetCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * Deep module owning the **security &amp; access-control** preference domain:
 * the PIN-lock toggle and stored PIN hash, the biometric-lock fallback, the
 * PIN-protect-player-when-resuming toggle, the auto-lock timer, and the
 * remote-control (DIAL/cast) switch.
 *
 * Extracted from the `UserPreferencesStore` god object so this concern owns its
 * keys, its setters (including the nullable-pin-hash removal below), its read
 * projection, and its reset-key list end-to-end. Mirrors the `PlaybackStore` /
 * `AppearanceStore` shape.
 *
 * **Storage &amp; verification scope:** the low-level PBKDF2 derivation and
 * constant-time compare live in `PinHasher`, and PIN *rate-limit* escalation
 * state (failed-attempt counter / lockout deadline) lives in `PinRateLimiter` —
 * neither is duplicated here. This store owns the six user-tunable security
 * keys plus the composite PIN operations that combine storage with hashing
 * (`setPin`, `clearPin`, `verifyPinOffMainThread`, legacy-format upgrade).
 * `setPinHash(null)` removes the stored hash so callers that have just
 * re-hashed via `PinHasher` can clear it atomically.
 *
 * **Storage:** reuses the shared `"user_prefs"` DataStore; key strings match the
 * legacy `UserPreferencesStore.Keys` names — no migration file.
 */
class SecurityStore constructor(
    private val dataStore: DataStore<Preferences>,
    private val externalScope: CoroutineScope,
) {
    private val scope = externalScope

    internal object Keys {
        val PIN_LOCK_ENABLED = booleanPreferencesKey("pin_lock_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val BIOMETRIC_LOCK_ENABLED = booleanPreferencesKey("biometric_lock_enabled")
        val USE_PIN_FOR_PLAYER_LOCK = booleanPreferencesKey("use_pin_for_player_lock")
        val AUTO_LOCK_TIMER_MS = longPreferencesKey("auto_lock_timer_ms")
        val REMOTE_CONTROL_ENABLED = booleanPreferencesKey("remote_control_enabled")
        val REMOTE_DISPLAY_CONTENT_ENABLED = booleanPreferencesKey("remote_display_content_enabled")
        val DEEP_LINKS_ENABLED = booleanPreferencesKey("deep_links_enabled")
        val NOTIFICATIONS_REQUESTED = booleanPreferencesKey("notifications_requested")
        val EXTERNAL_METADATA = booleanPreferencesKey("external_metadata_enabled")
        val AUTOMATIC_LYRICS = booleanPreferencesKey("automatic_lyrics_enabled")
        val EXTERNAL_WEB_DEEP_LINKS_ENABLED = booleanPreferencesKey("external_web_deep_links_enabled")
    }

    companion object {
        /**
         * Key names that must never leave the device through settings sync —
         * the whole security domain is per-device by design (the stored PIN
         * hash above all). Referenced by the sync adapter's registration
         * (core/data DI), never by sync logic itself; mirrored in the plugin's
         * settings-catalog generator denylist.
         */
        val SyncExcludedKeys: Set<String> = setOf(
            Keys.NOTIFICATIONS_REQUESTED,
            Keys.PIN_LOCK_ENABLED,
            Keys.PIN_HASH,
            Keys.BIOMETRIC_LOCK_ENABLED,
            Keys.USE_PIN_FOR_PLAYER_LOCK,
            Keys.AUTO_LOCK_TIMER_MS,
            Keys.REMOTE_CONTROL_ENABLED,
            Keys.REMOTE_DISPLAY_CONTENT_ENABLED,
            Keys.DEEP_LINKS_ENABLED,
            Keys.EXTERNAL_WEB_DEEP_LINKS_ENABLED,
            Keys.EXTERNAL_METADATA, Keys.AUTOMATIC_LYRICS,
        ).map { it.name }.toSet()
    }

    // Android permission history belongs to this install. Never export or restore it.
    suspend fun notificationsRequested(): Boolean = sharedPrefs.first()[Keys.NOTIFICATIONS_REQUESTED] == true

    suspend fun markNotificationsRequested() {
        dataStore.edit { it[Keys.NOTIFICATIONS_REQUESTED] = true }
    }

    // Consent is local to this device. Neither backup restore nor sync can grant it.
    suspend fun setExternalMetadataEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.EXTERNAL_METADATA] = enabled }
    }

    suspend fun setAutomaticLyricsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTOMATIC_LYRICS] = enabled }
    }

    private val sharedPrefs: Flow<Preferences> = dataStore.dataDegradingToDefaults()

    val security: StateFlow<SecuritySlice> =
        dataStore.sliceStateFlow(scope, seed = SecuritySlice(), read = ::read)

    /**
     * The FIRST **persisted** slice — suspends until DataStore's initial read
     * lands. [security]` .value` can still be the `SecuritySlice()`
     * seed on a cold process: the Eagerly-collected upstream has been started
     * but the file read is asynchronous, and a caller reading `.value`
     * immediately after the store is first resolved would see the defaults —
     * for the lock-redirect consumer in PlayerActivity that false-negative
     * would defeat the whole gate. Collecting the underlying cold flow instead
     * always replays the persisted file contents as the first emission (from
     * DataStore's in-memory snapshot in a warm process, from disk on a cold
     * one), so a no-gate user gets the real defaults, not the seed race.
     */
    suspend fun firstPersistedSecurity(): SecuritySlice = sharedPrefs
        .map { read(it) }
        .first()

    internal fun read(prefs: Preferences): SecuritySlice = SecuritySlice(
        pinLockEnabled = PreferenceCodec.readBool(prefs, Keys.PIN_LOCK_ENABLED, "pin_lock_enabled", false),
        pinHash = prefs[Keys.PIN_HASH],
        biometricLockEnabled = PreferenceCodec.readBool(prefs, Keys.BIOMETRIC_LOCK_ENABLED, "biometric_lock_enabled", false),
        usePinForPlayerLock = PreferenceCodec.readBool(prefs, Keys.USE_PIN_FOR_PLAYER_LOCK, "use_pin_for_player_lock", false),
        autoLockTimerMs = PreferenceCodec.readLong(prefs, Keys.AUTO_LOCK_TIMER_MS, "auto_lock_timer_ms", 30_000L),
        remoteControlEnabled = PreferenceCodec.readBool(prefs, Keys.REMOTE_CONTROL_ENABLED, "remote_control_enabled", true),
        remoteDisplayContentEnabled = PreferenceCodec.readBool(
            prefs, Keys.REMOTE_DISPLAY_CONTENT_ENABLED, "remote_display_content_enabled", false,
        ),
        deepLinksEnabled = prefs[Keys.DEEP_LINKS_ENABLED] ?: true,
        externalMetadataEnabled = prefs[Keys.EXTERNAL_METADATA] ?: false,
        automaticLyricsEnabled = prefs[Keys.AUTOMATIC_LYRICS] ?: false,
        externalWebDeepLinksEnabled = prefs[Keys.EXTERNAL_WEB_DEEP_LINKS_ENABLED] ?: false,
    )

    // ------------------------------------------------------------------
    // Setters — storage only; hashing/verification stay in PinHasher.
    // ------------------------------------------------------------------

    suspend fun setPinLockEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.PIN_LOCK_ENABLED] = enabled }
    }

    /**
     * Writes [hash] when non-null, otherwise removes the stored PIN hash. Callers
     * derive [hash] via `PinHasher.hash` before calling; passing `null` clears
     * the slot (e.g. on PIN removal).
     */
    suspend fun setPinHash(hash: String?) {
        dataStore.edit {
            if (hash != null) it[Keys.PIN_HASH] = hash
            else it.remove(Keys.PIN_HASH)
        }
    }

    /**
     * Sets a new PIN atomically: hashes [pin] and writes both the hash and
     * `pinLockEnabled = true` in a single DataStore transaction so a concurrent
     * reader can never observe `pinLockEnabled = true` with the previous hash.
     */
    suspend fun setPin(pin: String) {
        if (pin.isBlank()) return
        val hash = withContext(Dispatchers.Default) { PinHasher.hash(pin) }
        dataStore.edit { prefs ->
            prefs[Keys.PIN_HASH] = hash
            prefs[Keys.PIN_LOCK_ENABLED] = true
        }
    }

    /**
     * Clears the PIN atomically: disables the lock and removes the hash in a
     * single DataStore transaction.
     */
    suspend fun clearPin() {
        dataStore.edit { prefs ->
            prefs[Keys.PIN_LOCK_ENABLED] = false
            prefs.remove(Keys.PIN_HASH)
        }
    }

    /**
     * Silently upgrades a legacy (unsalted SHA-256) PIN hash to the v2 PBKDF2
     * format after the user has successfully unlocked with [pin]. No-op when
     * the stored hash is already v2 or when no PIN is set. Safe to call after
     * every successful [verifyPinOffMainThread] — callers do not need to gate
     * on [pinHashNeedsMigration] first.
     *
     * @return `true` if the hash was upgraded, `false` otherwise.
     */
    suspend fun upgradePinHashIfLegacy(pin: String): Boolean {
        if (pin.isBlank()) return false
        val current = security.value.pinHash ?: return false
        if (!pinHashNeedsMigration(current)) return false
        // Re-verify against the legacy hash before persisting — protects
        // against an inadvertent upgrade with the wrong PIN if the caller
        // invokes this without first verifying.
        if (!PinHasher.verify(pin, current)) return false
        val upgraded = hashPin(pin)
        // Persist only if the user hasn't cleared the PIN concurrently.
        dataStore.edit { prefs ->
            if (prefs[Keys.PIN_HASH] == current) {
                prefs[Keys.PIN_HASH] = upgraded
            }
        }
        return true
    }

    /**
     * Verifies [pin] against the stored hash, running the PBKDF2 derivation on
     * [Dispatchers.Default] so callers never block the UI thread. Returns `false`
     * when no PIN is set. On success with a legacy hash, the hash is silently
     * upgraded to PBKDF2 (v2).
     */
    suspend fun verifyPinOffMainThread(pin: String): Boolean {
        val storedHash = security.value.pinHash ?: return false
        val valid = withContext(Dispatchers.Default) { PinHasher.verify(pin, storedHash) }
        if (valid && pinHashNeedsMigration(storedHash)) {
            upgradePinHashIfLegacy(pin)
        }
        return valid
    }

    /** Constant-time comparison of [input] against a (v2 or legacy) [storedHash]. */
    fun verifyPin(input: String, storedHash: String?): Boolean = PinHasher.verify(input, storedHash)

    /** PBKDF2 derivation of [pin]. */
    fun hashPin(pin: String): String = PinHasher.hash(pin)

    /**
     * Returns `true` when [storedHash] is in the legacy unsalted-SHA-256
     * format and should be upgraded to PBKDF2 (v2) on the next successful
     * unlock. Callers with write access should re-hash the user's PIN with
     * [hashPin] after a successful [verifyPin] when this returns true.
     */
    fun pinHashNeedsMigration(storedHash: String?): Boolean = PinHasher.needsMigration(storedHash)

    suspend fun setBiometricLockEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.BIOMETRIC_LOCK_ENABLED] = enabled }
    }

    suspend fun setUsePinForPlayerLock(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_PIN_FOR_PLAYER_LOCK] = enabled }
    }

    suspend fun setAutoLockTimerMs(ms: Long) {
        dataStore.edit { it[Keys.AUTO_LOCK_TIMER_MS] = ms }
    }

    suspend fun setRemoteControlEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.REMOTE_CONTROL_ENABLED] = enabled }
    }

    /**
     * The remote "DisplayContent" opt-in (idle detail navigation from
     * another client's remote browse). Default false — unlike the master
     * remote-control switch this one changes on-screen content, so it ships
     * off until the user consents.
     */
    suspend fun setRemoteDisplayContentEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.REMOTE_DISPLAY_CONTENT_ENABLED] = enabled }
    }

    /** Master toggle for incoming external deep links (`jellyplay://`, web mirror, share). */
    suspend fun setDeepLinksEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.DEEP_LINKS_ENABLED] = enabled }
    }

    /** Opt-in toggle for resolving external web URLs (TMDB, configured Seerr/Jellyfin). */
    suspend fun setExternalWebDeepLinksEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.EXTERNAL_WEB_DEEP_LINKS_ENABLED] = enabled }
    }

    /**
     * Keys owned by this store, for factory-reset participation. Derived as the
     * union of the [resetKeysFor] category lists (in enum declaration order) —
     * those lists are what the facade actually resets, so deriving from them
     * (instead of maintaining a parallel hand-written union) keeps this list
     * from drifting out of sync. (PIN rate-limit counters live in
     * `PinRateLimiter` and are excluded from category reset.)
     */
    internal val resetKeys: List<Preferences.Key<*>> =
        PreferenceResetCategory.entries.flatMap(::resetKeysFor)

    /**
     * Category reset participation: the subset of [resetKeys] that belongs to
     * [category]. Every key owned here descends under
     * `PreferenceResetCategory.SECURITY`. PIN rate-limit counters live in
     * `PinRateLimiter`, not here, and are excluded from category reset.
     */
    internal fun resetKeysFor(category: PreferenceResetCategory): List<Preferences.Key<*>> = when (category) {
        PreferenceResetCategory.SECURITY -> listOf(
            Keys.PIN_LOCK_ENABLED, Keys.PIN_HASH, Keys.BIOMETRIC_LOCK_ENABLED,
            Keys.USE_PIN_FOR_PLAYER_LOCK, Keys.AUTO_LOCK_TIMER_MS,
            Keys.REMOTE_CONTROL_ENABLED, Keys.REMOTE_DISPLAY_CONTENT_ENABLED,
            Keys.DEEP_LINKS_ENABLED, Keys.EXTERNAL_WEB_DEEP_LINKS_ENABLED,
            Keys.EXTERNAL_METADATA, Keys.AUTOMATIC_LYRICS,
        )
        else -> emptyList()
    }

    /**
     * Slice inverse of [read] for the non-security-sensitive keys: writes the
     * two remote-control switches from [slice], mirroring [restorePreferences]
     * (both are independent of the lock config and restored unconditionally).
     */
    suspend fun restore(slice: SecuritySlice) {
        dataStore.edit { prefs ->
            prefs[Keys.REMOTE_CONTROL_ENABLED] = slice.remoteControlEnabled
            prefs[Keys.REMOTE_DISPLAY_CONTENT_ENABLED] = slice.remoteDisplayContentEnabled
            prefs[Keys.DEEP_LINKS_ENABLED] = slice.deepLinksEnabled
            prefs[Keys.EXTERNAL_WEB_DEEP_LINKS_ENABLED] = slice.externalWebDeepLinksEnabled
        }
    }

    /**
     * Slice inverse of [read] for the security-sensitive lock config: writes the
     * five lock keys from [slice], mirroring [restoreSecuritySensitive]
     * (PIN lock/hash, biometric, use-PIN-for-player-lock, auto-lock timer).
     * Kept separate so an imported backup never silently replaces the device's
     * lock config — only when the caller explicitly opts in.
     */
    suspend fun restoreSecuritySensitive(slice: SecuritySlice) {
        dataStore.edit { prefs ->
            prefs[Keys.PIN_LOCK_ENABLED] = slice.pinLockEnabled
            slice.pinHash?.let { prefs[Keys.PIN_HASH] = it }
            prefs[Keys.BIOMETRIC_LOCK_ENABLED] = slice.biometricLockEnabled
            prefs[Keys.USE_PIN_FOR_PLAYER_LOCK] = slice.usePinForPlayerLock
            prefs[Keys.AUTO_LOCK_TIMER_MS] = slice.autoLockTimerMs
        }
    }
}

/**
 * The security &amp; access-control preference slice. Plain data class.
 * Defaults mirror the projection defaults in [SecurityStore.read].
 */
@Immutable
@Serializable
data class SecuritySlice(
    val pinLockEnabled: Boolean = false,
    val pinHash: String? = null,
    val biometricLockEnabled: Boolean = false,
    val usePinForPlayerLock: Boolean = false,
    val autoLockTimerMs: Long = 30_000L,
    val remoteControlEnabled: Boolean = true,
    /** Opt-in for remote "DisplayContent" idle detail navigation. */
    val remoteDisplayContentEnabled: Boolean = false,
    /** Master switch for external incoming deep links and shared URLs. */
    val deepLinksEnabled: Boolean = true,
    /** Opt-in for opening external web URLs (TMDB, configured Seerr/Jellyfin URLs). */
    val externalWebDeepLinksEnabled: Boolean = false,
    @kotlinx.serialization.Transient val externalMetadataEnabled: Boolean = false,
    @kotlinx.serialization.Transient val automaticLyricsEnabled: Boolean = false,
)
