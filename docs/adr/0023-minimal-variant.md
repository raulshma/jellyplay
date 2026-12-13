# 0023 — Minimal: a tenth theme variant, not a second global mode

- **Status:** accepted (2026-12-13; design settled in a grill-with-docs session)
- **Scope:** `shared/core/designsystem` theme registry + theme root, the
  variant-gated component treatments across `core:ui` / `feature:*`, the
  appearance settings picker, the plugin settings-catalog artifact
- **Vocabulary:** `GLOSSARY.md` "Cross-feature" — **Minimal variant**,
  **Chrome floor**

## Context

The request was a "minimalistic mode" that reshapes whole-application screen
layout structure, components, elements and configurations, as a new minimal
theme derived from the T3 Code theme.

Two facts shaped the answer.

**The variant registry already exists and already carries structure.**
`ThemeVariant` (`core:designsystem/theme/ThemeVariant.kt`) is a nine-member
enum — STANDARD, SYNTHWAVE, SOOTHING, MONOCHROME, VIVID, AURORA, SAKURA,
VECTOR_POP, EXPRESSIVE — and `JellyPlayTheme` derives colour scheme, shapes,
typography, motion scheme and a family of variant helpers (`cardBorder`,
`detailCardBorder`, `containerTint`, `scaffoldContainerColor`,
`shadowElevation`, `tonalElevation`, `cardElevation`, `accentOptions`,
`backgroundBrush`) from it. EXPRESSIVE is the precedent that matters: a
fixed-palette **design-system** variant with variant-gated component
treatments (floating dual-pill nav, 16dp media cards, neutral Play pills,
player transport, spacing tokens at the seams) — not merely a colour swap.
A second, orthogonal "minimal mode" gate beside the registry would multiply
every treatment site by two axes and re-create the shape the glossary already
forbids for settings ("exactly one gate").

**A density/flatness pref cluster already exists.** `app_list_density`
(COMPACT/DEFAULT/ROOMY), `app_flat_cards`, `app_press_effect`,
`app_overscroll_style`, `colored_ratings_enabled`, `icon_style`,
`app_backdrop_dim`, `image_quality_preset`, `tv_ui_scale` are independent
appearance preferences, each already carrying a search face and a settings
row. A minimal variant that ignored them would make "minimal + ROOMY +
coloured rating pills + ripple" a representable contradiction.

**T3 Code's minimal look is its unthemed neutral default, not its brand
theme.** T3 Code (pingdotgg/t3code) ships `t3-chat` (pink/magenta — the brand
default, and explicitly NOT the source here) plus `grove`/`ocean`/`ember`/`iris`
and an unthemed neutral default. The neutral default is the flat, low-chrome
look, and it is the variant's source: canvas `#000000` / chrome `#0a0a0a` /
surface `#111111` / sidebar `#000000` / message surface `#1e1e1e` / input
`#1e1e1e` / text `#f5f5f5` / muted `#818181` / border `#191919` / sidebar
border `#141414` / accent `#346bf1` in dark, and canvas `#fcfcfc` / surface
`#ffffff` / sidebar `#fafafa` / message surface `#ebebed` / input `#d4d4d8` /
text `#27272a` / muted `#71717b` / border `#e4e4e7` / accent `#1b4ed8` in
light. (The default theme overrides its own role map's dark canvas with pure
black and lifts `messageSurface`; the variant carries the shipped default, not
the raw map.) No gradients, no elevation, solid 1px borders, a small literal
radius scale (`--radius: .5rem` → sm 4 / md 6 / lg 8 / xl 12 / 2xl 16), Inter
with a system fallback, a monospace for specs, Lucide icons, and panels that
open instantly by default (0–400 ms transitions are opt-in).

## Decision

**MINIMAL is a tenth `ThemeVariant`, on the one existing axis.** No new
global mode, no new preference key, no new settings gate, no new font slot.

1. **Fixed palette, no accent picker.** `accentOptions()` returns null, like
   STANDARD/MONOCHROME/EXPRESSIVE. The T3 neutral tokens map role-for-role
   onto MD3 (canvas→background, surface→surface, text→onSurface,
   muted→onSurfaceVariant, border→outline, sidebar border→outlineVariant,
   accent→primary), and the MD3 container ladder is T3's own surface order
   (sidebar / chrome / surface / accentSurface / messageSurface / input), so a
   call site asking for a higher container step lands on the colour T3 would
   paint. Both light and dark are first-class, so `isDarkLocked` is false.
   `allowsOled` is **true** — the variant is flat with no gradient or fixed
   tints, and T3's own dark sidebar is already `#000000`.
2. **Flat by construction.** `shadowElevation` and `tonalElevation` return
   `0.dp`; `cardElevation` returns `0.dp` off the pressed/TV-focus arms,
   which stay load-bearing. A **solid** `1.dp` border applies on **both**
   `cardBorder` and `detailCardBorder` — unlike EXPRESSIVE, whose detail
   surfaces are borderless. The stroke is not alpha'd: the scheme's `outline`
   already IS T3's border colour, so a copy with alpha would fade the one line
   the look depends on.
3. **Plain shapes.** `RoundedCornerShape` at 4/6/8/12/16 dp across the five
   MD3 slots — T3's own radius scale, not the `AbsoluteSmoothCornerShape` the
   other variants use.
4. **System type, no new font slot.** `FontFamily.Default` for display and
   body via the existing pure `variantTypography` builder, zero letter
   spacing, restrained display weights; `FontFamily.Monospace` for specs and
   timestamps. T3 itself renders Inter with a `-apple-system, …, system-ui`
   fallback; bundling Inter would mean a fifteenth expect/actual family slot
   plus statics for a variant whose identity is "use what the platform has".
5. **Instant motion.** `motionSchemeFor` returns the existing
   `ReducedMotionScheme` (snap spatial, zero-duration effects) for MINIMAL —
   T3 Code's default is that panels open immediately. Deliberate
   consequence: a MINIMAL user cannot opt back into motion; the variant *is*
   the instant look.
6. **Chrome floor, not ceiling.** MINIMAL sets the baseline; every existing
   appearance preference composes on top **unchanged**. No pref is
   overridden, suppressed or hidden. `app_flat_cards` becomes a no-op under
   MINIMAL (flat ∩ flat) — a redundancy, not a contradiction.
7. **Progressive disclosure, never removal.** Elements the variant drops from
   a screen's default composition move behind an affordance that already
   exists (⋮ overflow, long-press, an existing sheet). Nothing becomes
   unreachable, so no capability is forked and no settings row loses its
   meaning.
8. **Artwork stays.** Posters and backdrops are content, not chrome. Minimal
   removes containers, borders, badges, gradients and secondary labels around
   the same imagery. The mini player's artwork-tinted pill is chrome *derived
   from* artwork, not artwork: under MINIMAL the bar sits on the scheme's
   `surfaceContainerHigh` (T3's `accentSurface`) instead of the tinted
   `containerTint` value, so the hairline is the only chrome it carries.
9. **All three surfaces, one change set.** The registry is shared and both
   shells derive from it; partial support would need a capability gate on the
   variant that would then be deleted. TV keeps its focus and elevation
   feedback — D-pad focus is load-bearing, not decoration.
10. **Book reader stays out.** Its chrome is deliberately outside the player
    chrome module (ADR-0012 bar); force-fitting it would need new controller
    vocabulary first.
11. **Synced, by inheritance.** `theme_variant` already rides the `prefs`
    namespace of the plugin settings catalog, so MINIMAL follows the user
    across devices with no catalog schema change. The catalog's description
    is stale today (lists eight variants, omits EXPRESSIVE) and is refreshed
    as part of this work.
12. **Joins the daily rotation pool.** `dailyThemeVariant` iterates
    `ThemeVariant.entries`; MINIMAL is not special-cased. Accepted
    consequence: every device with `daily_theme_rotation_enabled` sees its
    deterministic day picks shift, because the pool grows from nine to ten.

## Consequences

- Every exhaustive `when (variant)` gains an arm: the colour-scheme, shapes
  and typography branches in `JellyPlayTheme`, `accentIdFor` in
  `ThemeSettingsScreen`, and the `motionSchemeFor` variant fold. The compiler
  makes the list total; nothing is silently missed.
- `ThemeVariantTest` pins exact sets that must be updated: the `allowsOled`
  set, the `accentOptions()` null group, and the per-variant `cardBorder`
  width table. Its "rotation covers every variant within a month" case must
  be re-based — with ten variants a 30-day window from the old base day
  covers only eight, so the pinned window widens to 40 days and
  `dailyThemeVariant`'s KDoc stops claiming a month.
- `PlayerDarkTheme` gains MINIMAL beside EXPRESSIVE: the minimal player
  chrome is the variant's own fixed dark scheme rather than the
  ambient-accent-carried build, so the transport keeps the T3 dark canvas
  and blue accent in both ambient modes.
- The variant-gated treatment sites that EXPRESSIVE already touches
  (`ExpressiveFloatingNavigationBar`, `MediaCardScaffold`, `HomeAppBar`,
  `HomeHero`, `HomeMediaRows`, `HomeContentSections`, the detail body and
  action buttons, `PlayerControls`) are where MINIMAL's structural work
  lands, one surface at a time. That slice is now in: opaque hairline chrome
  with no shadow/tonal (nav capsule + chips, dock capsules, expanded-search
  surface, mini player), the variant's plain radius at every one of those
  surfaces, `MinimalSpacing` at the seams (8dp dock clearance, 12dp carousel
  and discover gaps, 20dp home/detail section rhythm, 16dp player chrome
  insets), T3's 14/20 medium card title and a headline-large hero title,
  flat accent Play/transport with no gradient, `MinimalMonoStyle` on spec
  chips and timestamps, a hairline Direct Play badge and a flat `outline`
  seek track. `MinimalSpacing`'s remaining steps (`gutterXs`, `gutterXl`,
  `pageMargin`) stay declared as the variant's scale; nothing is expected to
  consume every step.
- **The look extends to the whole application, not just the registry's own
  sites.** A variant that only recolours the theme tokens reads as "a theme",
  not a look: every shared chrome seam MINIMAL touches now flattens —
  settings groups/rows (`SettingsGroup`, `SettingItems`, the hub banner,
  power-user card and category labels: plain 8dp groups with square inner
  joins via `minimalGroupedShape`, solid hairlines, mono trailing values,
  muted section labels), bottom sheets and dialogs (`SheetSection`/
  `SheetHeader`, `TvSafeSheet`/`PlayerModalBottomSheet` via
  `MinimalTopSheetShape`, `ConfirmDialog`), the shared chip system
  (`ExpressiveChipContainer` pinned to 6dp + hairline; `GlassFilterChip`/
  `FilterOptionChip`/`GlassPill` select with the lighter surface step, never
  a solid accent fill — the blue stays reserved for primary actions,
  progress and links), search fields (`SearchField`, home/settings/search
  bars), the library header + alphabet rail, the newsletter banner, hero
  meta chips, the ⋮ overflow dock (flat panels, instant appear — the
  cascade durations collapse), detail facet chips/info pills, the audio
  shell (transport panels, queue chips, mono timestamps) and music home
  (spotlight panel, quick-link tiles, play/shuffle split button, album
  cards lose their clover morph). Screen titles drop their Bold override
  to the variant's Medium (`ScreenTitle`, search/library headers, detail
  section titles).
- **Ambient schemes cannot recolour Minimal's accent.** Home/detail/audio
  subtrees run under an artwork-derived ambient colour scheme that settles
  ~1s after mount and replaces `colorScheme.primary` there (device-verified:
  the hero Play flips from T3 blue to the artwork's pale tint). Under
  MINIMAL the primary actions in those subtrees pin to the variant's own
  tokens (`getMinimalColorScheme`): hero Play + pulse halo, detail Play,
  audio play/pause, music spotlight/split/overlay Plays. The ambient
  backdrop itself (page tint bleeding from artwork) is preference-governed
  chrome and composes unchanged (chrome floor); only the accent is pinned.
- No new preference key means no new row in `AppearancePreferenceSpecs`, no
  spec-derivation change, no reset-review row, and no i18n strings beyond
  the variant's display name.
- Rejected shapes: a second global "minimal mode" gate; a per-element
  configurability matrix for what minimal strips; hiding settings rows under
  MINIMAL (power-user mode stays the one gate); a text-only no-artwork mode;
  a new bundled font family; removing capabilities outright.
