package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.HiddenContentEntry
import com.raulshma.jellyplay.core.model.HiddenContentSnapshot
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.model.HiddenTargetType
import kotlinx.coroutines.flow.StateFlow

/**
 * Hidden Content state seam (Wave 3.2): the signed-in user's global +
 * scoped suppressions — server-owned via the plugin, mirrored locally so
 * folds work synchronously and offline. One-time migration copies the
 * legacy client-local sets (`hidden_cw_item_ids`,
 * `next_up_excluded_series_ids`) into scoped rows; the legacy prefs stay
 * as the home rows' local cache (unhides mirror clears back into them).
 */
interface HiddenContentRepository {
    /** The local mirror: last server snapshot (or the persisted offline copy). */
    val snapshot: StateFlow<HiddenContentSnapshot>

    /** Epoch-ms until which the hide confirmation stays snoozed (0 = never snoozed). */
    val hidePromptSnoozedUntilMs: StateFlow<Long>

    /** Pulls the caller's rows from the plugin into the mirror (runs the legacy migration first). */
    suspend fun refresh()

    /** Hides one item (optimistic local first, then the gated server write). */
    suspend fun hide(
        itemId: String,
        targetType: HiddenTargetType,
        scope: HiddenScope = HiddenScope.GLOBAL,
        seriesId: String? = null,
    )

    /** Lifts a suppression (all scopes, or one when [scope] is set); mirrors legacy clears. */
    suspend fun unhide(itemId: String, scope: HiddenScope? = null)

    /** Clears the caller's rows (one scope, or everything when [scope] is null). */
    suspend fun clear(scope: HiddenScope? = null)

    /** Snoozes the hide confirmation for [HiddenContentRepositoryImpl.HIDE_PROMPT_SNOOZE_MS]. */
    suspend fun snoozeHidePrompt(nowMs: Long)

    /** Whether the hide confirmation is suppressed at [nowMs]. */
    fun isHidePromptSnoozed(nowMs: Long): Boolean = hidePromptSnoozedUntilMs.value > nowMs

    // ── Admin cross-user faces (null = gated off / old plugin — degrade quietly) ──

    /** Another account's hidden rows. */
    suspend fun adminList(userId: String): List<HiddenContentEntry>?

    /** Hides one item for another account. */
    suspend fun adminHide(
        userId: String,
        itemId: String,
        targetType: HiddenTargetType,
        scope: HiddenScope = HiddenScope.GLOBAL,
        seriesId: String? = null,
    )

    /** Lifts one suppression for another account. */
    suspend fun adminUnhide(userId: String, itemId: String, scope: HiddenScope? = null)

    /** Clears another account's rows (one scope, or everything). */
    suspend fun adminClear(userId: String, scope: HiddenScope? = null)
}

/** No-op seam for graphs constructed without the plugin routes. */
object NoopHiddenContentRepository : HiddenContentRepository {
    override val snapshot: StateFlow<HiddenContentSnapshot> =
        kotlinx.coroutines.flow.MutableStateFlow(HiddenContentSnapshot())
    override val hidePromptSnoozedUntilMs: StateFlow<Long> = kotlinx.coroutines.flow.MutableStateFlow(0L)

    override suspend fun refresh() = Unit
    override suspend fun hide(itemId: String, targetType: HiddenTargetType, scope: HiddenScope, seriesId: String?) = Unit
    override suspend fun unhide(itemId: String, scope: HiddenScope?) = Unit
    override suspend fun clear(scope: HiddenScope?) = Unit
    override suspend fun snoozeHidePrompt(nowMs: Long) = Unit
    override suspend fun adminList(userId: String): List<HiddenContentEntry>? = null
    override suspend fun adminHide(userId: String, itemId: String, targetType: HiddenTargetType, scope: HiddenScope, seriesId: String?) = Unit
    override suspend fun adminUnhide(userId: String, itemId: String, scope: HiddenScope?) = Unit
    override suspend fun adminClear(userId: String, scope: HiddenScope?) = Unit
}
