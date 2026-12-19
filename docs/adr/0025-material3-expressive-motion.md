# ADR-0025: Material 3 Expressive motion — one system-wide design

Status: Accepted (design record — grill-with-docs session closed on explicit
user acceptance, Q21 = A; stages 1–4 implemented in-tree on the same
acceptance ("Implement complete"), see "Implementation record"). Facts in
"Context" were verified against the tree at `dev/v0.12.0` (9efbf2559).

## Context (verified current state, not decisions)

JellyPlay already runs a Material 3 motion scheme; this effort completes and
unifies it rather than introducing it.

- **Scheme**: `JellyPlayTheme` provides `MaterialExpressiveTheme` with a
  custom `ExpressiveMotionScheme` (`Motion.kt`): spatial springs
  `DampingRatioNoBouncy` × Medium/High/MediumLow stiffness; effects tweens
  350/250/500 ms (`FancyTransitionEasing` / `FastInvokeEasing`).
  `ReducedMotionScheme` is snap spatial + 0 ms effects. The EXPRESSIVE
  variant paints its own `DesignSystemMotionScheme` (token durations).
- **Variant axis**: `MotionKind { DEFAULT, DESIGN_SYSTEM, INSTANT }` is a
  token on the `ThemeAppearance` row (ADR-0024). MINIMAL is INSTANT by
  identity (ADR-0023) — its user cannot opt back into motion. Advanced
  customization adds user `MotionStylePreference` STANDARD/INSTANT over the
  row. Ten theme variants share this one axis.
- **ONE flag fold**: `LocalPerformanceConfig` (resolved posture:
  `suppressAnimations` + reduce-motion accessibility flag) derives both the
  scheme (`motionSchemeFor`) and the `LocalReducedMotion` compat guard, so
  scheme-reading sites and guarded sites cannot disagree
  (`LocalMotionFlags.kt`).
- **Navigation**: phone/TV `NavDisplay` funnels all three specs (forward,
  pop, predictive pop) through `DefaultNavTransitionPolicy`
  (`NavTransitionPolicy.kt`): FADE (ambient/fullscreen), DETAIL_PUSH/POP
  (slide 1/12 width), MODAL_PUSH/POP (slide 1/6 height, medium-bouncy
  spring), TAB_SWITCH (200 ms fade), DEFAULT_PUSH/POP (1/8–1/18 slides).
  Desktop shell has its own scaffold — not yet audited here.
- **Adoption census** (`app/src` + `shared` + `apps/desktop/src`, grep):
  `MaterialTheme.motionScheme` 138 files / 448 hits;
  `AnimatedContent|AnimatedVisibility` 114 files / 326;
  `animate*AsState|animateContentSize` 105 files / 322;
  reduced-motion guards 80 files / 360;
  shared-element (`sharedElement(`/`animateBounds`) 9 files (mini-player ↔
  audio player, library → detail artwork threading, `MediaCardScaffold`).
- **Residue (hand-rolled motion outside the scheme)**: `tween(`/`spring(`
  literals 35 files / 84 hits; `durationMillis` literals 14 files / 22 hits
  (concentrated in player overlays, home, onboarding);
  `rememberInfiniteTransition` 18 files; `Animatable` 17 files / 62 hits.
  Some of this is legitimate bespoke motion (gesture overlays, Ken Burns,
  vinyl peek); the line between legitimate bespoke and drift is undecided.
- **Surface area**: 26 feature modules (`shared/feature/*`: home, details,
  library, search, music, livetv, player-video/audio/live/book, downloads,
  settings, admin, editor, auth, onboarding, photos, requests, arrqueue,
  calendar, insights, newsletter, shortcuts, subtitle-tester, syncplay,
  shell) across phone, TV, and desktop shells.

## Scope contract

Settled by Q1 (user answer "A", this grill session):

- **Artifact boundary (this grill)**: this ADR as the complete motion
  design, flipped Draft → Final only on explicit user acceptance, with
  pointers added at Final to `CONTEXT.md` (index), `GLOSSARY.md` (motion
  vocabulary/defect rule), and `CODING_STANDARDS.md` (review-stage rules)
  as those files require. No runtime code, tests, or device-QA execution
  belongs to this grill.
- **Done means (this grill)**: every branch of the decision tree below is
  settled in writing here, the scope contract is accepted verbatim, and
  the user explicitly accepts the Final text. Nothing outside that
  checklist is a completion dependency. **Accepted** — Q21 = A (this
  grill session); this record is Final, with pointers landed in
  `CONTEXT.md`, `GLOSSARY.md`, and `CODING_STANDARDS.md`.
- **Staged implementation (deferred proposals, NOT approved by accepting
  this ADR)**: (1) tokens + navigation, (2) shared components,
  (3) per-feature audits, (4) player / TV / desktop passes. Each stage
  returns for its own approval before any code work starts. Accepting
  this record never approves a later stage.

## Decision tree (open branches, in dependency order)

1. Scope boundary and staging (Q1).
2. Expressiveness philosophy — SETTLED (decision 2): expressiveness is a
   variant-dialed appearance token, not one global baseline.
3. Token layer — SETTLED (decision 3): named motion tokens, one home in
   designsystem; features/core:ui consume, never declare.
4. Navigation and layout — PARTLY SETTLED (decisions 4–5): canonical M3
   transition vocabulary + progress-driven predictive pop. Open
   sub-decisions: sheet/dialog entrances (with branch 6), desktop window
   transitions (branch 8). Sheet/dialog entrances settled (decision 8).
5. Shared-element / container-transform coverage — SETTLED (decision 6).
6. Component interactions — SETTLED (decisions 7–11).
7. Player surfaces — SETTLED (decisions 12–14).
8. TV and desktop divergence — SETTLED (decisions 15–16).
9. Accessibility and performance gates — SETTLED (decisions 17, 19).
10. Theme-variant interaction — SETTLED (decisions 2, 17–18): discrete
    three-level dial on the appearance row; EXPRESSIVE row = expressive,
    MINIMAL = instant, other eight rows = restrained.
11. Governance — SETTLED (decisions 19–20): shrinking-allowlist ratchet,
   pure test pins, document pointers at Final, device-QA pass in stage 4.

## Settled decisions

1. **Scope/staging (Q1 = A)**: spec-first grill producing this ADR;
   implementation, if pursued, lands in four separately approved stages
   (tokens+navigation → shared components → per-feature audits →
   player/TV/desktop). See "Scope contract".
2. **Variant-dialed expressiveness (Q2 = C)**: there is no single global
   expressiveness baseline. Expressiveness level is an appearance token on
   the `ThemeAppearance` row (ADR-0024): restrained rows (STANDARD and
   friends) keep today's calm `NoBouncy` character, the EXPRESSIVE variant
   goes fully expressive (bounce-capable springs, morphs, stagger where
   they carry meaning), and Advanced customization can move the dial like
   the other nine bundle characteristics. Existing overrides still win
   over the dial: MINIMAL/INSTANT rows, reduce-motion, and performance
   suppression force instant motion regardless of level. Token shape
   (levels vs the current 3-value `MotionKind`) is settled at branch 10.
3. **Named motion tokens, one home (Q3 = A)**: the fixed 6-slot
   `MotionScheme` stays as the coarse default/fast/slow × spatial/effects
   roles. Finer roles (slide, modal, shared-element bounds, emphasis, …)
   are named tokens declared once in designsystem (`Motion.kt` is today's
   seed: `expressiveSlideSpec`, `modalSpringSpec`,
   `sharedElementBoundsSpec`), each resolving its restrained ↔ expressive
   parameters from the decision-2 dial. Core:ui policies and features
   consume tokens; declaring `tween`/`spring`/duration literals at a call
   site is the defect this ADR exists to prevent (the residue census in
   Context is the cleanup list; legitimate bespoke loops are re-homed as
   named tokens, not exempted by convention). Concrete easing/spring/
   duration values per role are stage-1 implementation detail under this
   rule, pinned by tests where they are pure folds.
4. **Canonical Material 3 navigation vocabulary (Q4 = B)**: the bespoke
   fraction set (detail 1/12, modal 1/6, default 1/8–1/18, tab 200 ms fade)
   is replaced by Google's canonical transitions, parameterized by the
   decision-2 dial through decision-3 tokens: hierarchical push/pop uses
   emphasized shared-axis X (slide + fade); tab switches and other
   non-hierarchical destination changes use fade-through; modals use
   vertical shared-axis; ambient/fullscreen immersive hosts keep plain
   fade. The pure policy fold may survive as the classifier that picks a
   canonical kind — the bespoke kinds/fractions do not. This is a
   deliberate behaviour change on every journey, not a retune.
5. **Progress-driven predictive pop (Q5 = A)**: for hierarchical pushes
   the back gesture scrubs the shared-axis X exit (underlying screen in
   parallax/fade); release past threshold commits, early release reverses.
   Tabs, ambient, and fullscreen hosts do not scrub (fade/fade-through).
   Reduced-motion/performance suppression forces instant pops with no
   scrub. Stage 1 verifies `NavDisplay` progress support; the behaviour
   contract above is the spec regardless of the mechanism found.
6. **Container transform as the card → detail default (Q6 = A)**: where a
   tapped card and its detail destination share a stable artwork identity,
   the artwork morphs via the shared-element bounds token (decision 3)
   while the remainder follows shared-axis/fade-through; the mini-player
   ↔ player morph extends on the same terms. Where no stable identity
   exists (recycled lazy items without a settled key, missing artwork,
   TV focus paths that cannot hold the element),
   the journey falls back to shared-axis/fade-through — never a wrong
   morph. Conversely, a morph never runs under reduced-motion/performance
   suppression or an INSTANT row: the theme scheme/token collapse covers
   it, no call-site guard.
7. **Two-tier component interaction contract (Q7 = A)**: Tier 1 — Material 3
   built-in components (buttons, switches, sliders, navigation indicators,
   sheets/dialogs/menus when built-in) are never overridden; their motion
   follows the dial-parameterized scheme. Tier 2 — custom components
   (cards, rows, custom chips, navigation pills, list items) consume
   named interaction tokens (press scale/alpha, selected-state morph)
   through one chrome implementation per component class, generalizing
   `CardChrome`. Per-site values (0.96 episode card vs 0.98 compact row vs
   static Seerr row) survive only as declared token parameters with a
   stated reason. Hover is desktop's tier-2 concern (branch 8).
8. **Canonical overlay entrances per surface (Q8 = A)**: tier-1 built-ins
   keep Google's shapes, dial-driven — bottom sheets slide up + fade,
   dialogs fade + slight scale-in, menus fade/scale from anchor, snackbars
   slide up + fade. Tier-2 custom sheets/docks/peek consume named
   entrance tokens in the same shapes (slide along entry axis + fade,
   scrim on fast effects, exit faster than entrance). The dial moves
   travel and bounce (restrained: calm modal settle; expressive: visible
   medium-bouncy settle). INSTANT rows/reduced motion flatten all of it
   via the scheme collapse.
9. **List/grid entrances: one-scalar reveal, capped stagger (Q9 = A)**: the
   `detailEntrance`/`rememberDetailEntrance` pattern (one shared scalar,
   alpha + rise, gated on data arrival) generalizes as the token-driven
   entrance for first mount. Restrained dial = synchronous reveal;
   expressive dial = capped per-index stagger on the same scalar, first
   batch only. Scrolled-in/recycled items appear settled, never
   re-animated. Post-arrival placement (insert/remove/reorder) uses
   `animateItem` on the spatial token.
10. **In-screen state transitions fade through (Q10 = A)**: state changes
    with no spatial hierarchy (loading/skeleton → content, content →
    empty/error, tab/segment/filter switches, artwork placeholder →
    loaded) use `AnimatedContent` fade-through on the effects tokens —
    never slides. The content-wins rule stands: refresh/append over
    existing content never replays the loading entrance. Skeleton and
    image swaps crossfade on the fast effects token.
11. **Size changes morph by default (Q11 = A)**: containers whose size
    changes in place (pills, bars, chip rows, cards, expand/collapse
    regions) animate via `animateContentSize` on the spatial token, with
    axis expand + fade for expand/collapse. The no-clip variant is used
    only where a token declares overflow-safe resizing. Lazy-list reflow
    stays `animateItem` (decision 9). The dial sets settle character.
12. **Players are a tempered-motion zone (Q12 = A)**: chrome enters/exits
    on fade ± small slide via effects tokens; the expressive dial may
    spring chrome settle slightly but never bounces transport or seek
    feedback. Gesture-driven feedback (seek scrub, volume/brightness,
    drags) follows the pointer 1:1 with no spring lag while touching and
    settles on the spatial token on release. Functional progress
    (countdowns, buffering, seek position) moves under every dial — it
    carries information. Navigation into players stays plain fade
    (decision 4); the mini-player morph is decision 6.
13. **Loops are named tokens with static fallbacks (Q13 = A)**: every
    `rememberInfiniteTransition` becomes a named loop token classified
    decorative (Ken Burns, vinyl rotation, hero drift, shimmer — freezes
    to a static frame under suppression; skeleton flattens), informational
    (cast pulse, pause-idle — degrades to static state, information
    intact), or functional (loading/buffering — tier-1 built-in behaviour).
    The dial may enrich decorative loops but never un-freezes them under
    reduce-motion/performance/INSTANT.
14. **No in-app exemptions (Q14 = A)**: PiP window motion is platform-owned
    (app supplies source-rect hint; in-window state swaps are instant) and
    is documented as outside app control, not an exemption. The dream
    screensaver follows decisions 12–13 fully — under suppression Ken
    Burns freezes and slideshow transitions snap via scheme collapse. No
    future ambient surface opts out by declaring itself ambient.
15. **TV: same system, tempered execution (Q15 = A)**: canonical kinds
    (decision 4) on fast tokens; no stagger, no container morph, no press
    scale on TV. Focus feedback is a fast non-layout token (scale/border/
    glow, generalizing `FocusIndicator` + card focus 1.03). Drawer slides
    canonically and rigidly. No predictive pop — remote back is a commit.
16. **Desktop: same kinds, desktop chrome (Q16 = A)**: decision-4 kinds map
    onto the desktop rail scaffold seams (stage 4); rail selection morphs
    on the size token; hover is a tier-2 interaction token (decision 7);
    window placement/maximize stays functional and instant (window
    manager owns that surface); no predictive pop (Esc/Alt+Left commit);
    desktop video follows decision 12.
17. **One suppression fold is the sole authority (Q17 = A)**: precedence
    INSTANT row → user INSTANT customization → resolved posture
    (performance suppression OR reduce-motion accessibility) →
    expressiveness dial. All motion classes collapse through this fold.
    Declared non-suppressions: functional progress keeps indicating, and
    direct-manipulation tracking (finger-followed scrub/drag) still tracks.
    Granular performance overrides are inputs to the fold, never parallel
    call-site gates.
18. **Three discrete levels replace `MotionKind` semantics (Q18 = A)**:
    RESTRAINED (today's DEFAULT character) / EXPRESSIVE (bounce-capable
    spatial springs, emphasized effects; the EXPRESSIVE variant's token
    durations fold into this level's definition) / INSTANT (snap + 0 ms).
    One axis drives tier-1 scheme selection and tier-2 role tokens alike.
    Variant mapping: EXPRESSIVE row → EXPRESSIVE, MINIMAL → INSTANT, the
    other eight rows → RESTRAINED. Customization gains an EXPRESSIVE
    choice beside STANDARD/INSTANT; an INSTANT row cannot be customized
    out of instant (decision 17 precedence, ADR-0023).
19. **Frame/composition budget = structural constraints + device QA
    (Q19 = A)**: no per-item animation state in lazy lists (one scalar per
    screen/list); continuous values read in draw phase where the pattern
    allows; caps live in tokens pinned by pure tests; infinite loops only
    as decision-13 tokens, paused when their surface is not visible.
    Stage 4 runs a phone + TV device pass per
    `docs/e2e/device-qa-protocol.md` reporting jank qualitatively — no
    numeric fps budget in this ADR.
20. **Ratchet governance (Q20 = A)**: a source-scan guard test (stage 1)
    bans new `tween`/`spring`/duration literals outside the designsystem
    token home, against an allowlist seeded from today's residue census
    that only shrinks across stages; growing it requires amending this
    ADR. Pure tests pin level folds, token resolution, and policy kinds.
    At Final: `CONTEXT.md`, `GLOSSARY.md`, and `CODING_STANDARDS.md`
    pointers land per the scope contract.

## Implementation record (stages 1–4, landed in-tree)

- **Stage 1 (tokens + navigation)**: `MotionLevel` { RESTRAINED,
  EXPRESSIVE, INSTANT } replaces `MotionKind`; `RestrainedMotionScheme`
  preserves the former default character byte-for-byte,
  `ExpressiveLevelMotionScheme` carries bounce springs + token-duration
  emphasized effects; named role tokens `sharedAxisSpec(level)`,
  `modalSpringSpec(level)`, `sharedElementBoundsSpec(level)` in
  `Motion.kt`; customization gains EXPRESSIVE (spec row, settings label
  in 9 locales, catalog regenerated); canonical nav kinds (shared-axis X,
  fade-through, vertical modal, fade) behind the same pure policy fold;
  TV tempers via fast tokens; predictive pop returns the shared-axis pop
  transform — Nav3 scrubs it by gesture progress (verified against the
  1.2.2 default spec, which ignores the progress Int the same way).
- **Stage 2 (components)**: `AnimationTokens` moved to designsystem (one
  home); lazy placement spec resolves through the scheme; TV focus
  scales are class tokens (`TvFocusScale*`) at all ~100 former literal
  sites; `CardChrome` already defaults to token + scheme.
- **Stage 3 (per-feature morphs)**: detail-bound `PosterCard` hosts that
  lacked keys (CatchUp, LeavingSoon, Favorites, StudioDetail, franchise,
  related/similar/collection rows, newsletter) now pass
  `poster_<id>`, matching `DetailBody`. TV scope is null by construction.
  Music album/artist and photo journeys keep the decision-6 fallback:
  their destinations have no plumbed shared element, so no stable
  identity exists to morph — recorded here, not silently dropped.
  (Superseded for both legs — photo 2026-12-16, music 2026-12-19 — by
  the dated updates under "Still deferred" below.)
  PersonDetail mixed-aspect cards likewise stay fallback.
- **Stage 4 (players/TV/desktop)**: every player/home/onboarding/
  overflow/screensaver loop and chrome spec re-homed to tokens
  (`loopTweenSpec`/`fadeTweenSpec`/`delayedTweenSpec` +
  `LoopMotionTokens`); PauseIdle no longer composes its transition under
  suppression; desktop NavDisplay wired to the same policy/mapper plus a
  `SharedTransitionLayout`; screensaver follows decisions 13–14.
- **Governance**: `MotionTokenRatchetTest` (core:ui jvmTest) — zero
  spec literals outside `Motion.kt` as landed; the allowlist is empty,
  so any future literal fails CI with no seeded residue to hide behind.
- **Still deferred, honestly**: the stage-4 device-QA pass (decision 19)
  initially had NOT run — no device in the implementing session;
  predictive scrub and container morphs were compile/unit-verified
  only. **Update 2026-12-14**: the pass ran on a POCO F1 —
  headline result at capture time: the card → detail morph did
  **not** run (destination entry never provided the nav
  `AnimatedVisibilityScope`; the library source registered under
  its inner view-mode scope; the destination poster's entrance
  started after the nav transition). **Fixed the same evening and
  re-verified on device**: a `NavEntryDecorator`
  now provides the nav scope for every entry (phone + desktop),
  the library re-provides it over its view-mode switcher (instant
  mode swap while shared elements are live), both detail posters
  render ungated from the first frame, and a tap-time artwork
  handoff (`SharedArtworkHandoff`) carries the tile's exact URL +
  decode size into the destination placeholder key. Cold/warm
  forward, back pop (4× slow-motion capture), and the landscape
  rail morph all show intermediate-bounds flight frames; tab
  fade-through, push shared-axis, and the wide-card fallback PASS;
  predictive scrub remains unverified (3-button nav device).
  Music/photo morph plumbing (above) remains future work under the
  fallback rule. **Update 2026-12-16**: the photo leg landed and was
  re-verified on the POCO F1 — album tile → photo viewer now flies at
  intermediate bounds. It took more than the detail pattern: both
  sides registered the same key in the same `SharedTransitionLayout`
  yet `boundsTransform` never fired, because the phone shell hosted
  full-screen routes in a separate `FullScreenContent` NavDisplay —
  the push was an instant host swap across two `NavDisplay`s, which
  no shared-element transition can span. The phone shell now runs
  ONE NavDisplay (full-screen routes render inside `PhoneContent`
  with chrome folded off; TV keeps the bare host, desktop was already
  single-host), which also makes the decision-4 plain-fade kind for
  full-screen hosts actually run. The viewer destination follows the
  detail shape (ungated shared layer from the first frame, tap-time
  handoff as the placeholder key, shared key following the current
  photo across sibling swipes); the album `PhotoGridCard` is the
  source half, and library poster sources pair through the same key.
  The viewer's chrome also moved out of its `FadeThroughAnimatedContent`
  branch (the filmstrip's `BottomCenter` resolved at the top of the
  screen inside the branch). **Update 2026-12-19**: the music leg landed
  in-tree, compile- and unit-verified only — no device pass is recorded
  for it yet. The album, artist, clover-album, heart-artist and
  recent-track cards, and the artist-detail album card, are the source
  half: each registers `poster_<id>` through the feature's one
  `rememberMusicCardArtwork` assembly over `rememberCardArtwork` (the
  key only while artwork transitions are allowed and the URL is
  non-blank) and hands off the tapped URL + decode size at tap time
  (`CROSSFADE_POSTER` target). `AlbumDetailScreen` and
  `ArtistDetailScreen` follow the detail shape on the destination side:
  the handoff is the placeholder key, the shared hero layer is ungated
  from the first frame and crossfades to the resolved backdrop/poster,
  and the returning tile shows its handoff placeholder on pop. The
  recent-track card pairs with the generic detail poster it already
  navigated to. Music home's artist row now opens `Route.ArtistDetail`
  through `MusicNavActions.onArtistClick` (it used to open the generic
  `Route.MediaDetail`), so the artist card has a morph destination of
  its own.
- Risks carried knowingly: canonical navigation replacement (decision 4)
  is a visible behaviour change on every journey; container morphs
  (decision 6) are the highest-fragility surface (lazy recycling, image
  identity) and are guarded by the fallback rule.

## Post-landing review fixes (two-axis code review of ee0a6e4e2)

A Standards + Spec review of the landing commit found real defects;
all confirmed below are fixed in-tree (no decision changes):

- **Suppression bypass (decisions 13/14/17)**: `fadeTweenSpec`/
  `delayedTweenSpec` took bare durations and never consulted the
  scheme, silently dropping the onboarding `snap()` guards and the
  overflow-menu/dream-scrim collapse. Both constructors now take the
  `MotionScheme` and collapse under `ReducedMotionScheme`; the timed
  skip countdown moved to the new `functionalTweenSpec` — the sole
  non-collapsing constructor, for decision-12 functional progress.
- **INSTANT override leg (decision 5)**: the policy's INSTANT kind
  routed through scheme specs, so `navTransitionsInstant`-only users
  (scheme not reduced) got animated fades. INSTANT now snaps
  unconditionally in the mapper.
- **Predictive tabs (decision 5)**: `PREDICTIVE_POP` between tabs
  returned fade-through; it now returns plain FADE (non-hierarchical
  hosts do not scrub). Pinned in `NavTransitionPolicyTest`.
- **Bounds token unwired (decision 6)**: `MediaCardScaffold`,
  `DetailBody`, and `rememberSharedElementModifier` passed no
  `boundsTransform`, so card→detail morphs ran the library default
  under suppression. All three now pass
  `sharedElementBoundsSpec(level)` collapsed via `LocalReducedMotion`.
- **Stagger (decision 9)**: implemented as the pure
  `detailStaggerProgress` remap of the shared scalar (capped offset,
  first batch only), `@Composable detailEntrance` reading the dial,
  `itemIndex` plumbed at the collection grid, downloads rows, and
  syncplay groups. Pinned in `DetailEntranceStaggerTest`.
- **No-clip default (decision 11)**: `contentSizeSpringSpec(level)`
  resolves the dial; `animateContentSizeNoClip`'s default follows it.
- **Ratchet hole (decisions 3/20)**: the guard missed generic
  `tween<Float>(`/`spring<IntSize>(` constructors and conditional
  durations — the "zero literals" claim above was false as landed.
  Regex widened; residue migrated (HomeHero ×2, HeaderStatusIndicator,
  HorizontalEdgePullRefresh ×3, MediaPreviewOverlay peek).
  `FADE_THROUGH_SCALE` moved to designsystem (`NavTransitionTokens`);
  the three level schemes now share one `DelegatingMotionScheme`.
- Assessed and left standing (judgement calls, no defect): the
  shell/desktop resolver duplication (per-shell seam — `Scene`/`NavKey`
  types cannot move into core:ui commonMain under the metadata
  constraint documented in `SharedTransition.kt`, and the `temperFast`
  fork differs); the per-role `when (level)` tables in `Motion.kt`;
  the resolver parameter tuple. The staged single-commit shape is
  endorsed by decision 1's scope contract.
- Verification: designsystem and core:ui `jvmTest` (incl. widened
  ratchet, stagger and predictive pins), core:ui `testAndroidHostTest`,
  home/onboarding/details/downloads/syncplay/library/player-book/
  player-video `jvmTest`, and app phone + TV unit tests all pass.
  The stage-4 device-QA deferral above is unchanged.

## Completeness pass (post-audit gap closure)

A deep all-screen audit after the review fixes found the seam/entrance/
scale/morph leftovers below; all are now closed in-tree (no decision
changes — every item is an existing decision applied at a missed site):

- **Library-default specs (decisions 3/10/17)**: every spec-less
  `fadeIn()`/`expandVertically()`/slide/scale call (~63 sites), every
  `AnimatedVisibility` missing its exit leg (37 sites), the 7 spec-less
  `animate*AsState` calls, the one spec-less `animateItem()`
  (DownloadsScreen), and Coil crossfades now carry explicit scheme specs.
  The loader's process-fixed default is the named
  `ImageCrossfadeTokens.RESTRAINED_MILLIS` (core:model — the loader's
  layer); composable sites pass the level-folded `imageCrossfadeMillis()`
  per request, gated on the resolved posture's image-crossfade row
  (`rememberArtworkRequest` for direct-`AsyncImage` sites that observe
  load state). `MediaImage`'s boolean `crossfade` intent param stays —
  the gate lives inside it, as before.
- **Loading→content seams (decision 10)**: new shared
  `FadeThroughAnimatedContent` (the `UiStateAnimatedContent` profile,
  generalized to any derived face; `UiStateAnimatedContent` delegates to
  it) adopted at ~50 seams: the paged-collection chassis (covers
  Favorites/Studio/Genre/MusicBrowse/PhotoAlbum), both LiveTV tab
  scaffolds, library outer+inner rungs, the detail overlay, home
  surface/content, search surface (via its existing chassis), and the
  per-screen loading/empty/error guards across details (cast/reviews/
  collection/seerr/manage×2/media-info), music (album/artist/mood/
  smart/home/playlists — refresh now keeps content visible instead of
  blanking to the spinner), livetv detail/EPG, downloads (the null-rows
  arm is a real loading face), arrqueue, calendar, requests, newsletter,
  insights heatmap, settings (licenses/users), the admin family
  (gate, dashboard, devices, backups, tasks, users, transcodes,
  analytics incl. its inner face, user detail/statistics, plugins
  incl. tab loading and the catalog/repositories early-return faces),
  auth (server list, user selection), photo viewer, book search sheet,
  app-update sheet, SyncPlay (outer error/content face, groups face,
  and the in-group switch), CatchUp (incl. deck-card advance), the
  admin Logs/MediaCleanup tab seams, and the desktop phase gate. The
  phone root gates (lock gate, launch-phase gate) deliberately swap
  instantly instead: the lock gate must fail closed with no browse
  content composed while locked, and a launch-phase fade would compose
  two whole shells (auth host + main content) simultaneously. Every
  adopted seam branches on the AnimatedContent snapshot parameter
  (never re-derives the face from live state inside the lambda — that
  renders the new face in both slots), with sealed-state sites keyed
  by branch class so payload refreshes never replay the transition.
  In-list empty states (shortcuts, admin catch-up) fade on insert.
  **Structural exception**: the RestoreWizard step seam stays a bare
  `when` — its steps are `LazyListScope` emitters (multi-item emission
  cannot live inside `AnimatedContent`), so fade-through there would
  require collapsing each step into a single eager item and losing
  lazy virtualization on long diffs. Its apply-error item fades in.
- **Entrances (decision 9)**: settings root + Seerr settings, server/
  user management rows, auth server/user rows, admin `StaggeredSection`
  (deleted), welcome tiles, search cells (per-generation scalar), and
  person-detail filmography cells (seen-set observer deleted) all ride
  the one-scalar `detailEntrance`. MediaDetail's local driver is
  replaced by designsystem's scalar; the `detail_stagger_style`
  preference now rides as the fold's `stepFraction` input (expressive
  dial only — restrained stays synchronous per decision 9), with the
  capped offset unchanged. (The DownloadsScreen null-rows arm renders
  blank as originally pinned — never the empty state — rather than a
  spinner; the fade still covers empty→content.)
- **Press/focus scales (decisions 7/15/17)**: ~50 hand-rolled press
  targets now fold through `pressScaleValueForLogic` with named
  `AnimationTokens` values (Row/CompactRow/Icon/SmallControl/
  IconButton/PressExpand/EpisodeCard/Micro press scales added);
  `pressScale(defaultScale = literal)` sites tokenized; selected-icon
  and drawer scales gated. All hand-rolled targets fold through the
  one composable `pressScaleTarget` helper gated on
  `isMotionSuppressed()` (reduced posture OR INSTANT level — decision
  17's fold; an INSTANT row previously still popped to the pressed
  endpoint). **Update 2026-12-19**: the press/hover-scale helpers,
  CardChrome's press arm and the swatch scale now gate on
  `isInteractionScaleSuppressed()` — the decision-17 fold OR TV mode
  (decision 15: no press scale on TV), folded once in core:ui instead
  of `|| LocalTvMode.current` at each call site; focus feedback and the
  restored indication keep the decision-17 fold alone. Focus-scale
  tokens preserve each site's former declared
  value exactly (Emphasis/Close/OverlayButton/Compact/Fine tokens
  added for the 1.15/1.2/1.06/1.03/1.025 sites). The two explicit
  reduced-motion opt-outs are
  removed per decision 17 (EpisodeCard's
  `pressScaleOverridesReducedMotion` + hard-null indication, ThumbCard's
  hard-null indication) — taps keep feedback via the scheme-flattened
  scale and the restored indication. Remaining `focusedScale=` literals
  are tokenized to their surface class with values preserved; note
  `TvFocusState`'s scale arm
  is deliberately dead (`scale = 1f` in its impl — border/glow/breathing
  carry TV focus, inside decision 15's scale/border/glow menu), so
  tokenizing them is consistency, not a behaviour change.
- **Loops (decision 13)**: the audio waveform's hand-rolled phase loop
  freezes at its last phase under the full suppression fold
  (`isMotionSuppressed()`: reduced posture OR INSTANT level; seek/drag
  progress untouched, decision 12), and `enableMarqueeOnFocus`
  short-circuits under the same fold at the helper with unconditional
  hook order (all 18 call sites).
- **Morph/shape leftovers (decisions 6/8/11/12)**: the portrait detail
  poster now carries the `poster_<id>` shared element (phone morphs were
  dead); search suggestions use `poster_<id>` (was the unmatched
  `suggestion_`); the LiveTV channel logo morphs card→detail (the
  destination header gained the logo slot it lacked); grouped-library
  list rows and offline cards (library + search) pass their keys;
  person-detail posters key non-episode items (16:9 episode stills keep
  the decision-6 fallback); ThumbCard keys only its poster-artwork case
  (backdrop thumbs keep the fallback — a backdrop morphing into the
  portrait poster would be a wrong morph; `WideMediaCard` is keyless
  for the same reason); all six mini-player↔audio-player element sites
  plus both container bounds now ride `sharedElementBoundsSpec()`
  (composable fold, snapping under suppression); player gesture
  feedback scales ride the fast effects tween, never the bouncy spatial
  spring (decision 12 tempered zone); SyncPlay group switches
  fade through (was slide); the tier-2 player sheet enters on the new
  `modalSheetSpec()` token with a fade leg tracking its travel, exits
  on the fast effects tween (decision 8).
- **Ratchet extended (decision 20)**: `MotionTokenRatchetTest` now also
  balanced-scans every `AnimatedVisibility` (both legs),
  `AnimatedContent` (transitionSpec), `animate*AsState` (incl. generic
  `animateFloatAsState<Float>(` and `animateValueAsState`) /
  `Transition.animate*` / `animateContentSize` (animationSpec),
  `animateItem` (placementSpec), and enter/exit primitive (top-level
  animationSpec or positional spec — named-arg-only calls such as a
  bare `slideInVertically(initialOffsetY = ...)` are violations), and
  line-bans Coil `crossfade(true)`, literal press/focus scale targets,
  and per-index stagger delays. Spec checks read top-level argument
  parts (never substring search), char literals are stripped before
  balanced extraction, and scan floors are per-root. Pure pins added
  for `imageCrossfadeMillis` and the `stepFraction` stagger input.
- Verification: designsystem, core:ui (jvmTest incl. extended ratchet +
  `testAndroidHostTest`), core:data, home, music, onboarding, details
  (+`compileAndroidMain`), library, search, livetv, photos, downloads,
  arrqueue, calendar, requests, settings, admin (+`compileAndroidMain`),
  insights, auth, syncplay, editor, shortcuts, player-audio,
  player-book, player-live, player-video `jvmTest`, app phone + TV unit
  tests, and desktop tests all pass. The stage-4 device-QA pass ran
  2026-12-14 on a POCO F1: it caught
  the card → detail morph not running (entry-scope wiring + destination
  gating); the fix (nav-scope decorator, ungated detail posters, tap
  artwork handoff) landed the same evening and re-verified on device —
  cold/warm/back/landscape flights all captured at intermediate bounds.
  Predictive scrub still unverified (3-button nav device).

## Home artwork follow-up (2026-12-17)

A Home section and item together identify the tapped card. A matching
poster shares its image with the detail poster. Wide cards now share bounds
with the backdrop, and compact book covers share bounds with the full-bleed
cover. When the artwork differs, as with a series poster and an episode
still, the two images dissolve within those moving bounds. This supersedes
the earlier wide-card and episode fallback for these rows. Without a stable
source the normal screen transition still applies.

Navigation artwork follows the shared-axis travel token on both legs, so
its overlay settles with the screen. Only the artwork changes bounds.
Controls, labels and scrims stay in their respective screens. A restored
Home skips its initial feed reveal so the target row stays in place.
