# ADR-0024: Appearance tokens — one registry row per variant

Status: Accepted (implemented with the Minimal whole-application pass).

## Context

After ADR-0023, Minimal's look was declared in ~114 `LocalThemeVariant.current == MINIMAL/EXPRESSIVE` branches spread across core:ui, nine feature modules, and the app shell. Every branch was a *characteristic* — a corner radius, a hairline border, a spacing step, a chip selection fill, a title weight, a dock alpha — encoded as a comparison against the variant enum at the call site. Two costs followed. Tuning one characteristic (Minimal's border width, radius scale, section spacing) meant hunting every site that mentioned it, and the same decision was hand-folded at multiple sites (chip selection in three files, section spacing in three files, the ambient-primary pin in six). Adding an eleventh variant would have meant editing every file that spelled a variant name, and the compiler could not tell you which sites you missed — an unhandled site silently rendered the legacy look.

## Decision

1. **Every appearance characteristic is a named token on one immutable
   `ThemeAppearance` row per variant** (`ThemeAppearance.kt`): corners
   (style, radii, shape-scale opt-in), borders (card/detail specs, panel
   hairline, field borders), elevation, spacing (scale + role overrides),
   chips (selection fill, bold-emphasis, padding, text slot), floating
   chrome (alpha, border kind, active container/content, icon size, label
   weights, capsule flatness), typography extras (mono kind, title
   weights, hero/card/section-header kinds), primary actions (fill kind,
   button heights, flat gradient, label kind), player chrome (transport,
   seek, Direct Play badge), chrome extras (mini-player kind, spotlight
   decorations, accent banner, album clover), motion kind, backdrop/tint
   kinds, registry facts, and the scheme-level builders (colour scheme,
   typography, fixed dark scheme, pinned scheme, OLED eligibility).

2. **The registry is the single extension point.** `ThemeVariant.appearance`
   is an exhaustive `when` in `AppearanceRegistry.kt`; each arm is a
   process-lifetime singleton row. Adding a variant = adding its enum
   entry, its colour-scheme/typography builders, and ONE row. The compiler
   refuses the build until the row exists. Components never read the enum:
   they read tokens or the resolvers beside them (`AppearanceResolvers.kt`)
   through `LocalThemeAppearance`, provided once by `JellyPlayTheme`.
   The only remaining `LocalThemeVariant` readers are the theme picker
   itself (it switches on the persisted variant) and the registry/plumbing.

3. **Defaults reproduce STANDARD's legacy behaviour.** Token classes default
   to the pre-token `else` branches, and nullable overrides mean "the site's
   legacy value applies" (resolvers take it as a parameter). A variant row
   therefore declares only its deltas — Synthwave is corners + borders +
   facts; Minimal declares its full flat look. `ThemeVariant`'s existing
   helper extensions (`cardBorder`, `detailCardBorder`, elevations,
   `containerTint`, `backgroundBrush`, facts) delegate to the rows, so
   their pinned contracts (and tests) are unchanged.

4. **Resolvers own each fold once.** `shape(slot, fallback)`,
   `groupedShape`, `topSheetShape`, chip/tile/chrome colour resolvers,
   `primaryActionColor` / `pinnedOrSchemePrimary`, `monoStyleOr`,
   title-style resolvers, `transportShape`, `seekTrackColor`,
   `panelHairline` — the duplicated per-site `when`s are deleted in favour
   of one read each. Two fill resolvers exist because the legacy sites
   split: hero/detail Play took Expressive's neutral CTA, while
   music/audio sites read the scheme primary for every non-Minimal row.

5. **Elevation tokens serve the helpers only.** Ad-hoc site literals whose
   legacy arms cover Expressive differently from its helper elevations
   (dialog/dock 0-vs-literal) read the `flatPanels` / `flatCapsules`
   predicates instead — using the helper tokens there would silently
   re-skin Expressive/Soothing. This split is documented on
   `ElevationTokens`.

6. **ShapeCache's synthwave boolean generalises to corner style.**
   `_activeCornerStyle` (mirrored by JellyPlayTheme) squares every cached
   smooth corner under SQUARE rows; a future square variant needs no new
   flag.

## Consequences

- Tuning a characteristic is editing one field in one row (or the
  `MinimalSpacing`/`ExpressiveSpacing` constants the rows reference).
  Adding a variant touches zero component files; the exhaustive `when`
  is the checklist.
- This is code-level configurability, not user preference: variants stay
  fixed designs on the one axis (ADR-0023), no persisted key per
  characteristic is added, and the chrome-floor rule is unchanged —
  appearance prefs still compose on top of whatever row is active.
- `LocalThemeVariant` remains provided for the picker and for
  `motionSchemeFor`'s signature; new component code must read
  `LocalThemeAppearance`. A `when` on `ThemeVariant` outside
  designsystem/picker is the defect this ADR exists to prevent.
- Behaviour preservation is pinned by `ThemeAppearanceTest` (full token
  table per variant + pure resolver folds) on top of the existing
  per-variant suites, which now pass through the delegating helpers.

## Amendment: user customization over the row

Status: Accepted (implemented). Supersedes decision 3's "no persisted key"
for the ten bundle-level characteristics named below, at the user's
explicit request: the user configures appearance characteristics through
Settings → Appearance → Theme & display → Advanced customization
(Power User gated, like the leaf's other advanced groups).

- `AppearanceCustomization` (core:model) carries ten fields — corner
  radius, border style, panel style, spacing scale, elevation, chip
  selection, motion style, mono values, title weight, primary fill —
  each defaulting to `VARIANT_DEFAULT` (the shipped row). Persisted as
  ten enum spec rows in the Appearance store (`appearance_*` keys,
  APPEARANCE reset category, advanced search faces on the Theme leaf),
  projected through MainPreferences + AppearanceScreenPreferences.
- `ThemeAppearance.applyCustomization` folds a non-default bundle over
  the active registry row (borders → elevation → explicit panel style;
  spacing multiplies every spacing token). All-default returns the row
  by identity, so untouched users render the shipped variants exactly.
  `JellyPlayTheme` takes the customization and provides the APPLIED row
  via `LocalThemeAppearance`; shape/scheme/motion reads all follow it.
- The border bundle spans every border token group, not just card specs:
  card/detail/auth specs, the panel hairline (NONE sets
  `panelHairlineExplicitNone`, resolving to a zero-width stroke so
  legacy-fallback sites honour it), floating-chrome border kind + width
  (dock/nav), and the unfocused field border. Every remaining decorative
  site — hero legibility chips, on-scrim player chrome, status/selection
  rings, misc panels — folds through `bundleBorder`: presence and width
  follow the bundle (NONE removes, HAIRLINE_SOLID rows normalize to the
  chrome width, so Minimal is hairline-width everywhere by default) while
  the site's colour/brush (state semantics, on-scrim legibility) is
  preserved. TV focus indicators stay outside the bundle. Border COLOURS
  resolve through `borderScheme()` — the variant's pinned scheme when the
  row declares one — so artwork-ambient subtrees (home hero, detail
  backdrop) cannot tint hairlines with the artwork's outline colour.
- Chrome-floor reading updated: the variant sets the baseline, the
  customization prefs restyle it on explicit request, and "Variant
  default" per characteristic always returns to the row. Customization
  composes across variant switches (it is not per-variant storage) and
  resets with the APPEARANCE category. Everything finer than these ten
  bundles (individual radii, per-site treatments, colours beyond chip/
  primary fill kind) stays code-level tokens, per the original decision.
- Pinned by `AppearanceCustomizationApplyTest` (bundle folds + identity),
  the store write-through test, and the spec/catalog/membership guards.

## Amendment: bare-default folds and the retired primary split

Status: Accepted (implemented with the theme-token ratchet pass,
`ThemeTokenRatchetTest` in designsystem `jvmTest`). Records two
deliberate departures from decisions 3 and 4 above:

- **Decision 3 carve-out.** A bare component with no
  `colors=`/`containerColor=` argument no longer takes the M3 default
  on STANDARD. Bare primary `Button`s, `Card`s, `FilterChip`s,
  top-app-bar containers, date-picker containers and sheet paints
  resolve through the house folds (`primaryButtonColors()`,
  `settingsGroupCardColors()`, `houseFilterChipColors()`, …), so
  STANDARD itself restyles from stock M3 paints to house paints at
  those sites. Sites with an explicit legacy value keep it through
  resolver legacy parameters (including
  `chipContentColor`'s `legacyUnselectedContent`) — only
  previously-bare, default-inheriting sites move. One further restyle
  rides the direct-sheet arm definition: canonical sheet hosts (and
  the sanctioned direct `ModalBottomSheet` implementations censused
  beside them, the Seerr request sheet included) paint at `surface`
  with the variant top shape, so an explicit `surfaceContainer`
  restatement of the M3 sheet default canonicalises to `surface`
  there — matching the TV-safe sibling branch of the same dialog; the
  heatmap's direct sheet also takes the house `SheetDragHandle()` its
  canonical siblings carry (was M3's default handle). One explicit-paint
  site canonicalises with the bare folds: PlaybackRecoveryBanner's
  pill, which spelled the raw scheme primary pair in its own Surface
  paint, now reads `primaryActionColor()` /
  `primaryActionContentColor()` (the raw-primary arm censuses
  `containerColor=` sites only, so this one rides this bullet).
- **Decision 4 split retired.** Button-paint Play sites (the music
  home spotlight, both PlayShuffleSplitButton halves, and the live
  seek-to-edge buttons) now read `primaryButtonColors()` like every
  other primary `Button`; on Expressive they take NEUTRAL_CTA instead
  of the scheme primary decision 4 documented.
  `pinnedOrSchemePrimary`/`pinnedOrSchemeOnPrimary` remain for the two
  own-paint sites that build a paint instead of carrying a `Button`'s
  (the clover play badge, the audio play/pause box).
- **Elevation gating.** Elevations resolve through
  `flatPanelElevation()` (and `lightModePanelShadow()` for panel
  shadows): 0.dp on flat-panel rows, the site's legacy elevation
  elsewhere. Sites whose elevation was previously unconditional now
  also flatten on Minimal — and on any customized row whose border
  bundle sets a panel hairline, since `flatPanels` derives from
  `panelHairlineWidth != null`. The one site whose flat condition
  combines with other state spells the combined condition explicitly
  as a censused residue (EpisodePickerSheet's selection-OR elevation,
  created by this pass — the legacy spelling gated on selection
  alone). Panel `Modifier.shadow` literals at card/preview sites
  (the trickplay seek-preview, the audio up-next card) gate through
  `flatPanelElevation()` likewise; decorative glow shadows are not
  panel elevations and stay.
- **Partial-paint switches.** Switches that specified only
  `checkedTrackColor` canonicalise to the house unchecked palette
  (`settingsSwitchColors()`: onSurfaceVariant thumb, outlineVariant
  border) instead of M3's unchecked defaults; the switch arm admits
  no screen-level `SwitchDefaults.colors(` to preserve them with.
  `settingsSwitchColors()` also gained disabled unchecked thumb/track
  parameters so the onboarding display-only switch routes its
  deliberate disabled palette through the fold instead of restating
  `SwitchDefaults` at the screen (values preserved exactly).
- **On-artwork ink.** `backdropInkColor()` (ExtendedColors) is the one
  fold for ink drawn directly on artwork/backdrop gradients
  (CompanionDashboard, PlayOnCompanionScreen) — a legibility fix for
  light-theme fallback gradients, documented in the ratchet header
  rather than censused.
- **Motion ratchet hardening (test-only).** `MotionTokenRatchetTest`'s
  spec-constructor regex also matches `keyframes` spellings (call and
  trailing-lambda forms) — it is the only motion-spec guard, so this
  pass's census sweep folds the strengthening in here rather than
  leaving the hole ADR-0025's arm already documented. No runtime
  change.
- **Pending.** The ADR-0025 player-amendment device pass for the
  player rows (transport folds) has not landed with this pass; the
  ratchet censuses and the pure-fold pins in `ThemeAppearanceTest`
  cover the folds until the device leg runs.
