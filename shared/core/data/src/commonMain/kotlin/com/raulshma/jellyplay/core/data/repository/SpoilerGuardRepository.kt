package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.SpoilerGuardSnapshot
import com.raulshma.jellyplay.core.model.SpoilerOverrideCategory
import com.raulshma.jellyplay.core.model.SpoilerProtectionKind
import kotlinx.coroutines.flow.StateFlow

/**
 * Spoiler Guard state seam (Wave 3.1): the signed-in user's protections,
 * pending Seerr pre-arms, and category overrides — server-owned via the
 * plugin, mirrored locally so suppression folds work synchronously and
 * offline. Screens collect [snapshot] once at the root and pass the pure
 * [SpoilerGuardSnapshot.isProtected] verdict down (no per-card effects).
 */
interface SpoilerGuardRepository {
    /** The local mirror: last server snapshot (or the persisted offline copy). */
    val snapshot: StateFlow<SpoilerGuardSnapshot>

    /** Epoch-ms until which the "turn guard off?" confirmation stays snoozed (0 = never snoozed). */
    val disablePromptSnoozedUntilMs: StateFlow<Long>

    /** Pulls guard + pending + overrides from the plugin into the mirror (silent no-op when gated off). */
    suspend fun refresh()

    /** Protects (or re-enables) one item; optimistic local update, then the server row lands. */
    suspend fun protect(
        itemId: String,
        kind: SpoilerProtectionKind,
        tmdbId: String? = null,
        tvdbId: String? = null,
    )

    /** Per-title off switch: the row survives disabled (intent kept). */
    suspend fun setEnabled(itemId: String, enabled: Boolean)

    /** Removes one protection outright (local + server). */
    suspend fun unprotect(itemId: String)

    /** Records a Seerr-side pre-arm for a not-yet-arrived title. */
    suspend fun addPending(mediaType: String, tmdbId: String?, tvdbId: String?, title: String? = null)

    /** Drops one pending pre-arm by provider key. */
    suspend fun removePending(providerKey: String)

    /** Reveals/conceals one category (advanced mode rides [SpoilerOverrideCategory.ADVANCED_NEXT_EPISODE]). */
    suspend fun setOverride(category: SpoilerOverrideCategory, reveal: Boolean)

    /** Snoozes the disable confirmation for [SpoilerGuardRepositoryImpl.DISABLE_PROMPT_SNOOZE_MS]. */
    suspend fun snoozeDisablePrompt(nowMs: Long)

    /** Whether the disable confirmation should be suppressed at [nowMs] (snooze window still open). */
    fun isDisablePromptSnoozed(nowMs: Long): Boolean =
        disablePromptSnoozedUntilMs.value > nowMs
}

/** No-op seam for graphs constructed without the plugin routes (tests, desktop shells pre-wiring). */
object NoopSpoilerGuardRepository : SpoilerGuardRepository {
    override val snapshot: StateFlow<SpoilerGuardSnapshot> =
        kotlinx.coroutines.flow.MutableStateFlow(SpoilerGuardSnapshot())
    override val disablePromptSnoozedUntilMs: StateFlow<Long> = kotlinx.coroutines.flow.MutableStateFlow(0L)

    override suspend fun refresh() = Unit
    override suspend fun protect(itemId: String, kind: SpoilerProtectionKind, tmdbId: String?, tvdbId: String?) = Unit
    override suspend fun setEnabled(itemId: String, enabled: Boolean) = Unit
    override suspend fun unprotect(itemId: String) = Unit
    override suspend fun addPending(mediaType: String, tmdbId: String?, tvdbId: String?, title: String?) = Unit
    override suspend fun removePending(providerKey: String) = Unit
    override suspend fun setOverride(category: SpoilerOverrideCategory, reveal: Boolean) = Unit
    override suspend fun snoozeDisablePrompt(nowMs: Long) = Unit
}
