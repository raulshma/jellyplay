package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.ui.settingssearch.SettingsSearchItem

/**
 * The single row-total derivation — the per-group `*ScreenRowTotal` functions
 * collapsed into one: a pure function of the catalog group declaration plus
 * the flag inputs that genuinely gate rows (advanced toggle, parent toggles,
 * platform visibility), so the `SettingsItemList(total = …)` a screen feeds
 * can never drift from the rows it actually emits. The per-row index is owned
 * by `SettingsItemList` itself (the core auto-indexing container), which leaves
 * the screens with no mutable counters at all.
 *
 * Every function here is pure (and internal) so
 * `SettingsCatalogScreenContractTest` can pin each gate against the
 * declaration.
 *
 * A gated row's admission is declared ONCE, ON the row
 * ([SettingsRow.gate] — decision Q11a: `SettingsSearchItem` in core/ui is
 * not widened): [rowTotalFor] and the screens' emission `if`s (via
 * `SettingsSearchItemGroup.rowAdmitted`) both read that one [RowAdmission]
 * value, derived per group from the rows' gates ([List.asRowGroup]).
 * Coverage is total: every id a group's screen feeds a total from declares
 * its gate (the strict unknown-id default counts nothing, so a missing
 * declaration fails the count loudly); [RowAdmission.ContentGated] rows
 * declare the exception the flags vocabulary does not carry, and the screens
 * add their counts explicitly.
 */

/**
 * One gated row's admission predicate — the single declaration both the
 * row-total derivation and the emission `if`s evaluate. Exactly today's gate
 * shapes, nothing speculative.
 */
internal sealed interface RowAdmission {
    /** Evaluates this gate against [RowAdmissionFlags]. */
    fun admitted(flags: RowAdmissionFlags): Boolean

    /** A [settingsCapabilities] platform-visibility gate (hidden = structurally absent). */
    data class Platform(val capability: RowAdmissionCapability) : RowAdmission {
        override fun admitted(flags: RowAdmissionFlags): Boolean = when (capability) {
            RowAdmissionCapability.ScreenOrientation -> flags.supportsScreenOrientation
            RowAdmissionCapability.TouchGestures -> flags.supportsTouchGestures
            RowAdmissionCapability.SystemNotificationSettings -> flags.supportsSystemNotificationSettings
            RowAdmissionCapability.AppLock -> flags.supportsAppLock
            RowAdmissionCapability.Biometric -> flags.supportsBiometric
            RowAdmissionCapability.AudioDeviceSelection -> flags.supportsAudioDeviceSelection
            RowAdmissionCapability.MpvRenderProfiles -> flags.supportsMpvRenderProfiles
            RowAdmissionCapability.VolumeMemory -> flags.supportsVolumeMemory
            RowAdmissionCapability.IdleAmbientScreen -> flags.supportsIdleAmbientScreen
            RowAdmissionCapability.AppLocaleOverride -> flags.supportsAppLocaleOverride
            RowAdmissionCapability.Pip -> flags.supportsPip
            RowAdmissionCapability.DesktopMiniPip -> flags.supportsDesktopMiniPip
        }
    }

    /** The TV form-factor gate (`LocalTvMode`). */
    data object Tv : RowAdmission {
        override fun admitted(flags: RowAdmissionFlags): Boolean = flags.isTv
    }

    /**
     * The touch/desktop form-factor gate — [Tv]'s mirror image: the rows that
     * render only off-TV (the appearance layout fork: the TV branch bypasses
     * the width-class fork entirely).
     */
    data object NotTv : RowAdmission {
        override fun admitted(flags: RowAdmissionFlags): Boolean = !flags.isTv
    }

    /** The advanced-toggle gate. */
    data object Advanced : RowAdmission {
        override fun admitted(flags: RowAdmissionFlags): Boolean = flags.showAdvanced
    }

    /**
     * The declared content-state exception: the row's visibility rides state
     * the [RowAdmissionFlags] vocabulary does not carry (theme variant,
     * active theme mode, parent toggle values the screen reads locally) — the
     * screen owns the gate in its emission `if` and adds the row's count term
     * explicitly. Counts NOTHING in [rowTotalFor] (the strict derivation) and
     * admits for emission ([SettingsSearchItemGroup.rowAdmitted]) — exactly
     * exactly the separate admissions maps' absent-entry semantics, promoted
     * to a declaration ON the row so the exception set is readable where the
     * rows are declared. Every domain has content-gated rows; per domain, the
     * exception lives on the row instead of a separate map.
     */
    data object ContentGated : RowAdmission {
        override fun admitted(flags: RowAdmissionFlags): Boolean = true
    }

    /** A parent toggle's on-state gate — [parentId] is the parent row's id. */
    data class WhenOn(val parentId: String) : RowAdmission {
        override fun admitted(flags: RowAdmissionFlags): Boolean = parentId in flags.parentsOn
    }

    /** Every gate must hold (an advanced strength row behind its parent toggle). */
    data class All(val gates: List<RowAdmission>) : RowAdmission {
        constructor(vararg gates: RowAdmission) : this(gates.toList())
        override fun admitted(flags: RowAdmissionFlags): Boolean = gates.all { it.admitted(flags) }
    }

    /**
     * Always admitted — the explicit "no gate": the declaration states the
     * row renders unconditionally instead of relying on any default.
     */
    data object Always : RowAdmission {
        override fun admitted(flags: RowAdmissionFlags): Boolean = true
    }
}

/** The [RowAdmission.Platform] capability vocabulary — one entry per gating flag. */
internal enum class RowAdmissionCapability { ScreenOrientation, TouchGestures, SystemNotificationSettings, AppLock, Biometric, AudioDeviceSelection, MpvRenderProfiles, VolumeMemory, IdleAmbientScreen, AppLocaleOverride, Pip, DesktopMiniPip }

/**
 * The inputs a [RowAdmission] evaluates against. The capability flags default
 * to this binary's seam so screen call sites stay small; the contract test
 * injects both sides.
 */
internal data class RowAdmissionFlags(
    val isTv: Boolean = false,
    val showAdvanced: Boolean = false,
    val supportsScreenOrientation: Boolean = settingsCapabilities.supportsScreenOrientation,
    val supportsTouchGestures: Boolean = settingsCapabilities.supportsTouchGestures,
    /** The system-notification-settings row's platform-intent capability. */
    val supportsSystemNotificationSettings: Boolean = settingsCapabilities.supportsSystemNotificationSettings,
    /** The PIN-lock rows' capability flag (the Android-only lock-gate stack). */
    val supportsAppLock: Boolean = settingsCapabilities.supportsAppLock,
    /** The biometric row's capability flag — the screen passes its gate-aware computed value. */
    val supportsBiometric: Boolean = settingsCapabilities.supportsBiometric,
    /** The desktop mpv audio-device rows' capability flag. */
    val supportsAudioDeviceSelection: Boolean = settingsCapabilities.supportsAudioDeviceSelection,
    /** The desktop mpv render rows' capability flag. */
    val supportsMpvRenderProfiles: Boolean = settingsCapabilities.supportsMpvRenderProfiles,
    /** The per-content-type volume-memory toggle's capability flag. */
    val supportsVolumeMemory: Boolean = settingsCapabilities.supportsVolumeMemory,
    /** The desktop idle ambient screen rows' capability flag. */
    val supportsIdleAmbientScreen: Boolean = settingsCapabilities.supportsIdleAmbientScreen,
    /** The per-app display-language row's capability flag (the `AppLocaleSetter` seam). */
    val supportsAppLocaleOverride: Boolean = settingsCapabilities.supportsAppLocaleOverride,
    /** The auto-PiP toggle's capability flag (Android's PlayerActivity PiP stack). */
    val supportsPip: Boolean = settingsCapabilities.supportsPip,
    /** Desktop floating mini-PiP window capability flag. */
    val supportsDesktopMiniPip: Boolean = settingsCapabilities.supportsDesktopMiniPip,
    /** Parent row ids whose toggle is currently on — [RowAdmission.WhenOn] resolution. */
    val parentsOn: Set<String> = emptySet(),
)

/** [RowAdmissionFlags.parentsOn] from parent-id → on-state pairs. */
internal fun rowParentsOn(vararg toggles: Pair<String, Boolean>): Set<String> =
    toggles.toMap().filterValues { it }.keys

/**
 * THE row-total derivation: how many of [SettingsSearchItemGroup.items] the
 * screen emits under [flags] — every included row's declared
 * [RowAdmission] evaluated, strict about ids that declare no gate (they are
 * NOT counted: a row added to a declaration without an admission fails the
 * count loudly instead of silently matching the rows that declare one).
 * Group-shaped rows whose screen renders only a subset pass an [include]
 * filter (the playback engine group's per-engine prefix).
 *
 * Screens whose group carries screen-local rows outside the declaration (the
 * storage cache-used info row, the confirm-library-reset action row) add the
 * `+ 1` explicitly at the call site, with a comment; rows gated by content
 * state with no admission vocabulary (the home display group's unhide row)
 * stay undeclared and ride the same explicit-term shape.
 */
internal fun rowTotalFor(
    group: SettingsSearchItemGroup,
    flags: RowAdmissionFlags,
    include: (SettingsSearchItem) -> Boolean = { true },
): Int = group.items.count { item -> include(item) && (group.admissionOf(item.id)?.admitted(flags) ?: false) }

/**
 * THE hidden-count derivation behind every screen's [HiddenSettingsHint]:
 * how many of [groups]' declared rows the advanced toggle REVEALS under
 * [flags] — each group's [rowTotalFor] with the advanced leg forced on minus
 * its [rowTotalFor] as [flags] carries it. The delta shape is what makes it
 * honest: rows hidden for other reasons (platform capability, parent toggle,
 * form factor) are hidden under BOTH evaluations and count nothing, and a
 * whole group whose rows ride an `All(Advanced, …)` gate collapses to zero
 * when its parent is off (the notifications `enabled`-off hint showing 0
 * falls out, no special case). Callers pass the same [RowAdmissionFlags]
 * their row totals and emission `if`s read — the hint only renders while
 * advanced is off, which is the state the count describes.
 *
 * Hand-written counts drift every time a gated row lands without the count
 * being re-run; the literals that encode state the flags genuinely cannot
 * express stay hand-written beside their screens, marked frozen (playback's
 * engine-dependent 9).
 *
 * Pure (and internal) so `FusedRowsRatchetTest` pins each screen's
 * derivation against the row declarations.
 */
internal fun hiddenRowsFor(
    groups: List<SettingsSearchItemGroup>,
    flags: RowAdmissionFlags,
): Int = groups.sumOf { group ->
    rowTotalFor(group, flags.copy(showAdvanced = true)) - rowTotalFor(group, flags)
}

// ── PlaybackSettingsScreen ──────────────────────────────────────────────

/**
 * The playback screen's engine-config branch for one engine: the branch's
 * declared rows (every id carrying [idPrefix], e.g. `"mpv_"`) that their
 * declared admissions admit — the desktop-gated mpv audio-device rows
 * drop where the platform has no enumerator; every engine row declares
 * [RowAdmission.Advanced] (the branch only composes behind the advanced
 * toggle, which the flags carry) — plus the one reset row (the declared
 * `reset_engine_defaults` item renders as that row in every engine branch,
 * a screen-local +1 like the storage cache-used info row).
 */
internal fun playbackEngineScreenRowTotal(
    idPrefix: String,
    supportsAudioDeviceSelection: Boolean = settingsCapabilities.supportsAudioDeviceSelection,
    supportsMpvRenderProfiles: Boolean = settingsCapabilities.supportsMpvRenderProfiles,
): Int {
    val flags = RowAdmissionFlags(
        showAdvanced = true,
        supportsAudioDeviceSelection = supportsAudioDeviceSelection,
        supportsMpvRenderProfiles = supportsMpvRenderProfiles,
    )
    return rowTotalFor(SettingsScreenGroups.playbackEngine, flags) { it.id.startsWith(idPrefix) } + 1
}

// ── The home domain's leaves + hub (ADR-0017's home split) ──────────────

/**
 * The cards group's `SettingsItemList(total = …)` row count: the
 * badge/spoiler/trickplay toggles plus the card-chrome trio.
 * Every row is declared [RowAdmission.Always] except the TV-only trickplay
 * pair ([RowAdmission.Tv]), so the strict derivation counts all rows on TV and
 * all but the trickplay pair off it.
 */
internal fun homeCardsScreenRowTotal(isTv: Boolean): Int =
    rowTotalFor(SettingsScreenGroups.homeCards, RowAdmissionFlags(isTv = isTv))

/**
 * The Home display leaf's group total: the declared mainstream rows — the
 * slideshow-interval row only while its WhenOn parent (style = slideshow) is
 * on (the screen feeds "style is slideshow" as that parent's on-state). Pure
 * (and internal) so the contract test pins every term.
 */
internal fun homeDisplayMainScreenRowTotal(heroSlideshowOn: Boolean): Int =
    rowTotalFor(
        SettingsScreenGroups.homeDisplayMain,
        RowAdmissionFlags(parentsOn = rowParentsOn(HomeRows.HomeHeroStyle.id to heroSlideshowOn)),
    )

/**
 * The Rows & layout leaf's curation-group total: the declared curation rows
 * plus the conditional unhide action row, which renders only while hidden
 * continue-watching items exist — a content-state condition with no admission
 * vocabulary ([HomeRows.UnhideCw] is declared [RowAdmission.ContentGated], so
 * the strict derivation excludes it) — the screen adds the +1 explicitly.
 */
internal fun homeCurationScreenRowTotal(hiddenCwItems: Int): Int =
    rowTotalFor(SettingsScreenGroups.homeCuration, RowAdmissionFlags()) +
        if (hiddenCwItems > 0) 1 else 0

/**
 * The home hub's Fine-tuning group total: the whole declared tuning set — the
 * group only composes behind the advanced toggle ([HomeSettingsScreenSlots]),
 * so the screen feeds the advanced leg directly.
 */
internal fun homeTuningScreenRowTotal(): Int =
    rowTotalFor(SettingsScreenGroups.homeTuning, RowAdmissionFlags(showAdvanced = true))

// ── The appearance domain's leaves (ADR-0017's appearance split) ────────

/**
 * The Library views leaf's group: the declared library rows — every one gated
 * [RowAdmission.Always] on its fused row (the shipped always-on rows; several
 * carry an advanced tag the screen never honored) — plus the
 * confirm-library-reset action row (a screen-local row with no search entry —
 * the explicit +1 term).
 */
internal fun appearanceLibraryViewsScreenRowTotal(): Int =
    rowTotalFor(SettingsScreenGroups.appearanceLibraryViews, RowAdmissionFlags()) + 1

/**
 * The Detail screen leaf's group: the declared detail_* rows (plus the
 * filmography pair) — every one gated [RowAdmission.Always] — plus the
 * section-order editor's reorderable rows (screen-local rows below the
 * declared `detail_section_order` header — the
 * [DETAIL_SECTION_ORDER_EDITOR_ROWS] explicit term).
 */
internal fun appearanceDetailScreenRowTotal(): Int =
    rowTotalFor(SettingsScreenGroups.appearanceDetail, RowAdmissionFlags()) +
        DETAIL_SECTION_ORDER_EDITOR_ROWS

/**
 * The section-order editor's reorderable row count — ALWAYS rendered (the
 * nav-customization precedent). Derived from the editor's own section
 * declaration ([DETAIL_SECTION_ORDER_SECTIONS]) instead of a hand-counted
 * literal, so the total cannot drift from the rendered rows.
 */
internal val DETAIL_SECTION_ORDER_EDITOR_ROWS: Int = DETAIL_SECTION_ORDER_SECTIONS.size
