package com.raulshma.jellyplay.core.ui.components

import com.raulshma.jellyplay.core.designsystem.theme.LocalThemeAppearance
import com.raulshma.jellyplay.core.designsystem.theme.groupedShape

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember

/**
 * Auto-indexing container for a vertical list of settings rows.
 *
 * **Why this is deep.** Every settings screen used to hand-roll the same
 * `var idx = 0; val total = run { var c = N; if (showAdvanced) c += M; … }`
 * stanza so each row could feed `LocalThemeAppearance.current.groupedShape(index, count)` via
 * `SettingListItem(index = idx++, count = total)`. Forgetting `idx++` (or
 * the count arithmetic after adding a conditional row) was the recurring
 * bug. This module owns the index increment: rows compose inside it, each
 * gets the next index through [LocalSettingsItemIndex], and the caller
 * supplies the [total] (which they already maintain and which is a pure
 * function of their conditionals).
 *
 * Usage:
 * ```
 * SettingsItemList(total = total) {
 *     SettingListItem(title = "...", onClick = { ... }) // index auto-filled
 *     if (showAdvanced) SettingListItem(...)
 * }
 * ```
 *
 * Why not auto-derive [total] too? Counting rows reliably needs a probe
 * composition, and the probe either pays the cost of composing each `ListItem`
 * or requires every row to early-return — both worse than letting the caller
 * state the count they already compute. The bug surface this kills is the
 * `idx++` omission and the index/total drift between sibling rows; the count
 * itself is already a single source of truth at the call site.
 *
 * Not a `LazyColumn`. It lives inside a `SettingsGroup { … }` content lambda
 * or a `Column`, where rows compose eagerly.
 *
 * @param total total number of rows that will compose in [content]. Feeds
 *   [LocalSettingsItemCount] for `LocalThemeAppearance.current.groupedShape(index, count)`.
 */
@Composable
fun SettingsItemList(
    total: Int,
    content: @Composable () -> Unit,
) {
    val indexHolder = remember { SettingsItemIndexHolder() }
    // Reset + generation bump run together whenever this body re-runs
    // (total or content changed). Rows capture their index via
    // `remember(holder, generation)` (see [rememberSettingsItemIndex]):
    // alone-recompositions of a single row (a subtitle/toggle state change
    // that skips this list) reuse the captured index instead of reading the
    // stale end-of-list counter, while a list-body pass renumbers every row
    // from zero in composition order.
    indexHolder.value = 0
    indexHolder.generation++
    CompositionLocalProvider(
        LocalSettingsItemIndex provides indexHolder,
        LocalSettingsItemCount provides total,
    ) {
        content()
    }
}

/**
 * The auto-index counter supplied by [SettingsItemList]. Deliberately PLAIN
 * fields, not snapshot state: a snapshot counter subscribes every row to
 * it — each bump invalidates its siblings, they recompose and bump again,
 * and the index climbs without bound whenever the list itself is skipped
 * (indices drift to middle/last shapes on screens that recompose often).
 *
 * [generation] bumps on every [SettingsItemList] body pass (with the reset
 * to zero): rows capture their index via [rememberSettingsItemIndex] keyed
 * on it, so a row recomposing alone reuses its captured index, while a
 * list pass renumbers from zero in composition order. `null` holder
 * outside a list — rows then use their `index` parameter default (0).
 */
class SettingsItemIndexHolder {
    var value: Int = 0
    var generation: Int = 0
}

/**
 * The row's slot index inside the enclosing [SettingsItemList]: captured
 * once per list generation (bumping the counter for the next row), reused
 * on alone-recompositions. Outside a list, falls back to [fallbackIndex]
 * (the row's explicit `index` parameter).
 */
@Composable
fun rememberSettingsItemIndex(fallbackIndex: Int): Int {
    val holder = LocalSettingsItemIndex.current
    return remember(holder, holder?.generation, fallbackIndex) {
        val captured = holder?.value ?: fallbackIndex
        if (holder != null) holder.value += 1
        captured
    }
}

val LocalSettingsItemIndex = compositionLocalOf<SettingsItemIndexHolder?> { null }

/** Total row count, supplied to [SettingsItemList] by the caller. */
val LocalSettingsItemCount = compositionLocalOf { 1 }

/**
 * Advances the [LocalSettingsItemIndex] counter by one, for rows that are part
 * of the [SettingsItemList] count but do not render a [SettingListItem] /
 * [SettingToggleItem] (which bump the counter themselves). Call this inside a
 * picker or custom row that occupies a slot, so subsequent list items get the
 * correct index for `LocalThemeAppearance.current.groupedShape(index, count)`.
 *
 * No-op outside a [SettingsItemList].
 */
@Composable
fun ConsumeSettingsItemIndex() {
    LocalSettingsItemIndex.current?.let { it.value += 1 }
}
