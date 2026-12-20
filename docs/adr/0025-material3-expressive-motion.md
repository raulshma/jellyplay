# ADR-0025: Material 3 Expressive motion — one system-wide design

Status: Accepted (design record — grill-with-docs session closed on explicit
user acceptance, Q21 = A; stages 1–4 implemented in-tree on the same
acceptance ("Implement complete")). "Context" is the verified
pre-implementation baseline at `dev/v0.12.0` (9efbf2559); the landed
state is recorded under "Implementation record" below. Amended
2026-12-20 for the video player (grill Q1–Q9 = A, explicitly accepted):
see "Amendment — Video player" below; implementation staged, not yet
landed.

## Context (baseline at acceptance, not decisions)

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
- **Staged implementation**: (1) tokens + navigation, (2) shared
  components, (3) per-feature audits, (4) player / TV / desktop passes —
  implemented in-tree on the same acceptance; see "Implementation
  record".

## Decision tree (settled in the grill, in dependency order)

1. Scope boundary and staging (decision 1).
2. Expressiveness philosophy (decision 2).
3. Token layer (decision 3).
4. Navigation and layout (decisions 4–5).
5. Shared-element / container-transform coverage (decision 6).
6. Component interactions (decisions 7–11).
7. Player surfaces (decisions 12–14).
8. TV and desktop divergence (decisions 15–16).
9. Accessibility and performance gates (decisions 17, 19).
10. Theme-variant interaction (decisions 2, 17–18).
11. Governance (decisions 19–20).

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

## Implementation record (current state)

Stages 1–4 landed in-tree; the dated stage/review/completeness records
that stood here were condensed 2026-12-20 into the current-state notes
below. Decision numbers cite "Settled decisions" above.

- **Levels and tokens (decisions 2–3, 18)**: `MotionLevel` { RESTRAINED,
  EXPRESSIVE, INSTANT } replaced `MotionKind` on the appearance row;
  customization gains EXPRESSIVE beside STANDARD/INSTANT (INSTANT rows
  stay locked instant). `RestrainedMotionScheme` preserves the former
  default character; `ExpressiveLevelMotionScheme` carries bounce
  springs + token-duration emphasized effects; the three level schemes
  share one `DelegatingMotionScheme`. Named role tokens live in
  designsystem `Motion.kt` (`sharedAxisSpec`, `modalSpringSpec`,
  `sharedElementBoundsSpec`, `contentSizeSpringSpec`, `modalSheetSpec`,
  loop specs in `LoopMotionTokens`, `FADE_THROUGH_SCALE` in
  `NavTransitionTokens`); `AnimationTokens` is designsystem-homed.
  `functionalTweenSpec` is the sole non-collapsing constructor, for
  decision-12 functional progress.
- **Navigation (decisions 4–5, 15–16)**: canonical kinds behind the pure
  policy fold; INSTANT snaps unconditionally in the mapper; predictive
  pop between tabs is plain FADE (non-hierarchical hosts never scrub);
  predictive pop returns the shared-axis pop transform and Nav3 scrubs
  it by gesture progress (the progress Int is unused, matching
  Nav3 1.2.2). All three NavDisplay hosts — phone/TV shell, desktop
  scaffold, signed-out auth host — funnel through the one
  `resolveNavTransition` in core:ui commonMain (`Scene` is in
  `androidx.navigation3.scene`; the metadata-empty package in
  `SharedTransition.kt` is `androidx.navigation3.ui`, whose rationale
  stands). TV tempers to fast tokens with no predictive pop; desktop
  commits back (no predictive pop). The phone shell runs ONE NavDisplay
  (full-screen routes inside `PhoneContent` with chrome folded off), so
  the decision-4 plain-fade kind actually runs there; desktop hosts
  `SharedTransitionLayout` likewise. A `NavEntryDecorator` provides the
  nav `AnimatedVisibilityScope` for every entry (phone + desktop) —
  shared-element morphs spanning hosts are impossible without it.
- **Hosts and census guard (decisions 17, 20)**: the signed-out host
  wires all three specs through the shared resolver (it previously ran
  Nav3 library defaults). `SignedOutAuthHostNavTransitionGuardTest`
  discovers the host census dynamically and asserts each spec funnels
  through the resolver (balanced per-spec extraction); new hosts join
  automatically.
- **Suppression (decisions 13–14, 17)**: one fold everywhere —
  `motionSchemeFor` at theme level, `isMotionSuppressed()` at call
  sites, `isInteractionScaleSuppressed()` (fold OR TV) for press/hover
  scales. Loop constructors take the scheme and collapse under
  `ReducedMotionScheme`; PauseIdle composes no transition under
  suppression. Functional progress and finger-tracked manipulation
  never suppress (decisions 12, 17).
- **Components (decisions 7, 15)**: tier-1 components keep Google motion
  dial-driven; tier-2 press/focus scales fold through
  `pressScaleValueForLogic` / `pressScaleTarget` with named
  `AnimationTokens` per surface class — no press scale on TV.
  `TvFocusState`'s scale arm is deliberately dead (`scale = 1f`;
  border/glow/breathing carry TV focus, inside decision 15's menu).
- **Entrances and seams (decisions 9–10)**: the one-scalar
  `detailEntrance` + `rememberDetailEntrance` (gated on data arrival)
  and pure `detailStaggerProgress` (capped offset, first batch only)
  cover first-mount reveals; paged ladders gate on settled refresh +
  first real item (`pagedEntranceReady`); where a chassis owns no
  per-item grain (preference inline path, bespoke bodies) the reveal is
  screen-level per `Motion.kt`'s `detailEntrance` KDoc.
  Loading→content swaps ride `FadeThroughAnimatedContent`
  (`UiStateAnimatedContent` delegates to it), branching on the
  AnimatedContent snapshot parameter — never live state re-derived
  inside the lambda — with sealed-state sites keyed by branch class.
  Exceptions: the RestoreWizard step seam stays a bare `when` (steps
  are `LazyListScope` emitters; collapsing them would lose lazy
  virtualization), and the phone lock/launch root gates swap instantly
  (fail-closed lock; no double-shell composition). The Downloads
  null-rows arm renders blank as pinned, never the empty state.
- **Morphs (decision 6)**: artwork morphs via `poster_<id>` shared
  elements + tap-time `SharedArtworkHandoff` (URL + decode size as the
  placeholder key) with ungated destination layers from the first
  frame: card→detail (incl. Home wide-card backdrop bounds, compact
  book-cover bounds, and dissolve-within-bounds when artwork differs —
  the 2026-12-17 follow-up superseding the wide/book-episode
  fallbacks there), search suggestions, LiveTV channel logo,
  grouped-library/offline rows, person-detail non-episode posters,
  Music album/artist/recent cards, photo album→viewer (key follows the
  current photo across sibling swipes), and mini-player ↔ audio-player
  bounds on `sharedElementBoundsSpec()`. Navigation artwork follows
  the shared-axis travel token on both legs; controls/labels/scrims
  stay in their screens. A restored Home skips its initial feed
  reveal. Fallback (no morph, never a wrong morph) where identity is
  unstable: backdrop thumbs / `WideMediaCard` (a backdrop morphing
  into a portrait poster would be wrong), 16:9 episode stills, and any
  source without a settled key/artwork. Music/photo destinations
  follow the detail shape (handoff placeholder, ungated hero
  crossfading to resolved artwork).
- **Players and loops (decisions 12–14)**: chrome on effects tokens;
  seek press/settle morph rides the fast-effects token
  (gesture-feedback precedent) while scrub position stays 1:1 direct
  tracking; gesture feedback scales ride the fast-effects tween, never
  the bouncy spring. The tier-2 player sheet enters on
  `modalSheetSpec()` with a tracking fade leg and exits on the
  fast-effects tween. All loops are `LoopMotionTokens` (decorative
  freeze / informational degrade / functional indicate under
  suppression); the audio waveform freezes at its last phase and
  marquee short-circuits under the fold. SyncPlay group switches fade
  through.
- **Exceptions to decision letters (current standing)**: decision 9 —
  admin log tail-follow lists carry no `animateItem` placement (poll
  appends pop in; placement fought tail-follow on thousand-line logs);
  the one-scalar draw-phase highlight keeps an `AlphaEasing`-shaped
  decay and sleeps to expiry under suppression. Decision 12 — see seek
  morph above. Decision 10 — RestoreWizard + phone root gates above.
- **Assessed, left standing**: per-role `when (level)` tables in
  `Motion.kt`; the resolver parameter tuple; library
  `entranceProgress` parameter threading (screen-owned scalar to the
  five view-mode contents, defaulted `{ 1f }` — a CompositionLocal
  would hide the same coupling).
- **Ratchet (decision 20)**: `MotionTokenRatchetTest` balanced-scans
  AnimatedVisibility (both legs), AnimatedContent (transitionSpec),
  animate*AsState (incl. generic constructors), Transition.animate*,
  animateContentSize, animateItem (placementSpec), and enter/exit
  primitives for top-level specs; line-bans Coil `crossfade(true)`,
  literal press/focus scales, and per-index stagger delays. Allowlist
  is empty and only shrinks; growing it requires amending this ADR.
  Pure pins cover level folds, token resolution, policy kinds, stagger,
  and the paged entrance gate. Verification lanes are enumerated in
  `AGENTS.md`, not pinned here.
- **Device QA (decision 19)**: POCO F1 passes — 2026-12-14 card→detail
  morph fix re-verified at intermediate bounds (cold/warm/back/
  landscape); 2026-12-16 photo album→viewer leg re-verified;
  2026-12-20 closure-build re-smoke (settings leaves rendered
  complete, pid stable, logcat clean;
  `docs/e2e/device-motion-pass.md`). Music leg (2026-12-19) is
  compile/unit-verified only. Still unverified: predictive scrub feel
  (3-button-nav device), TV pass, signed-out transitions on device,
  player surfaces on TV/desktop (phone leg verified 2026-12-20 — see
  the video-player amendment's implementation status), and on-device
  reach of the activity feed and admin logs.
- **Risks carried knowingly**: canonical navigation replacement
  (decision 4) is a visible behaviour change on every journey;
  container morphs (decision 6) are the highest-fragility surface
  (lazy recycling, image identity), guarded by the fallback rule.

## Amendment — Video player (2026-12-20, grill Q1–Q9 accepted)

Scope: **player-video only**. Decisions 12–14 stand unchanged for the
audio, live, and book players. Verified baseline at acceptance:
zero `tween(`/`spring(` spec literals in player-video (ratchet-enforced),
chrome/sheets/loops already on tokens, exactly three infinite loops
(cast pulse, pause-idle, seek ripple, all `LoopMotionTokens`), and the
player/TV device-QA items still open above. JellyPlay's EXPRESSIVE
level stays custom (LowBouncy spatial springs + emphasized tween
effects) — Google's all-spring `MotionScheme.expressive()` (spatial
damping 0.8/0.6/0.8 · stiffness 380/800/200; effects springs damping
1.0 · stiffness 1600/3800/800) was considered and rejected app-wide
(P3).

- **P1 (Q1 = A) — amendment vehicle**: this section is the single
  motion authority's player extension; no standalone ADR, no
  close-out-only pass. Implementation lands in separately approved
  stages (P9); acceptance of this amendment approves no stage.
- **P2 (Q2 = A) — hybrid expressiveness**: supersedes decision 12's
  blanket tempering *for the video player* while keeping its
  functional core. Under EXPRESSIVE, chrome entrances/exits, sheet
  settles, the play/pause morph, and overlay entrances carry visible
  spring character; transport press, seek-bar press/settle, and
  gesture feedback stay on fast effects and never bounce; scrub
  tracking stays 1:1 while touching. RESTRAINED/INSTANT rows are
  unaffected (dial-gated).
- **P3 (Q3 = A) — custom level retained**: the player consumes
  `ExpressiveLevelMotionScheme` through named player role tokens in
  designsystem `Motion.kt` resolved from the level (the
  `modalSheetSpec(level)` shape). No scheme swap, no player-subtree
  scheme override (second scheme authority).
- **P4 (Q4 = A) — fade entry/exit stands**: navigation into/out of the
  player stays plain fade; no artwork→video container morph (the
  surface is not presenting frames at tap time — decision 6's
  wrong-morph fallback); PiP stays platform-owned (decision 14);
  video mini-player reclaim stays a session handoff, no visual morph.
- **P5 (Q5 = A) — full per-surface contract codified**: chrome fade ±
  slide with expressive spatial settle and fast-effects auto-hide
  exit; transport/seek fast-effects (no bounce); gestures unchanged
  (fast-effects tweens, draw-phase glow, 1:1); sheets
  `modalSheetSpec()` in / fast-effects out, bespoke sheets aligned to
  the same tokens; overlays fade ± scale with expressive settle,
  exits faster than entrances, countdowns/functional progress never
  suppressed; TV (decision 15) and desktop (decision 16) shapes stand.
- **P6 (Q6 = A) — loop classes stand**: cast pulse informational,
  pause-idle + seek ripple decorative, buffering functional
  (decision 13 classes for the player's three loops). Expressive
  enrichment stays within existing loop tokens; no new loops; nothing
  un-freezes under suppression.
- **P7 (Q7 = A) — one fold stands**: decision 17 precedence restated
  for the player; expressive settles collapse through token
  resolution, no call-site guards, no player motion preference, no
  exemption from the performance/reduce-motion leg.
- **P8 (Q8 = A) — three-layer verification**: ratchet over the new
  tokens (designsystem home), pure pins for every new level→token
  fold, and a device pass per `docs/e2e/device-qa-protocol.md`
  (phone EXPRESSIVE on/off, scrub/gesture feel, sheets/overlays; TV
  pass; desktop smoke) with qualitative jank in `docs/e2e/` — closing
  the open player/TV items above. Highest-risk check: scrub/gesture
  feel and chrome settle on low-end/TV hardware. Decision 19 stands
  (no numeric fps budget).
- **P9 (Q9 = A) — staging/rollout**: (1) player role tokens + pure
  pins (no visible change); (2) player consumption + player lanes
  green, implementation record above updated; (3) device QA + report.
  Each stage separately approved; rollback is a token revert per
  stage; the variant dial is the gate (no feature flag). Concrete
  per-role values are stage-1 implementation detail under P2/P3,
  pinned by tests where they are pure folds.

*Implementation status (2026-12-20)*: stages 1–2 implemented in-tree —
`playerSettleSpec`/`playerPressSpec` role tokens in designsystem
`Motion.kt` pinned by `PlayerMotionTokensTest`; core:ui chrome/play
entrances and the still-watching enter scale ride the settle token;
`playerButtonPressSpec` rides the press token (fast-effects, never
bouncy). Verified green: designsystem + core:ui (ratchet) `jvmTest`,
player-video `jvmTest` + `testAndroidHostTest` (plus player-live
`jvmTest` and `:apps:desktop:test` green as continuation lanes).
Stage 3 phone leg executed 2026-12-20 on a POCO F1 (Standard +
Expressive chrome reveal recordings, scrub, volume gesture, overflow
menu, subtitles sheet — all settle clean; see
`docs/e2e/device-motion-player-pass.md`). TV pass and desktop visual
smoke remain pending, so the TV and desktop items in the
Implementation record above stay open for those legs. Audited and left unchanged as already compliant: next-episode
/ segment-skip / buffering-pill spatial legs, gesture feedback, the
sheets chassis (incl. SyncPlay + playback-info mounts), and the
lock/loading/error instant functional mounts.
