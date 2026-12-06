# 0020 — Projection-lane membership pin and per-leaf playback lanes

- **Status:** accepted and implemented (2026-12-05)
- **Scope:** `PreferenceProjections` / `DeclaredProjectionFields` /
  `PreferenceProjectionBundles` (core:datastore), the playback leaf read
  models (core:model), the eight playback leaf screens +
  `PlaybackSettingsViewModel` (feature:settings)
- **Extends:** ADR-0017's domain hub split — its playback leaves' read side
- **Vocabulary:** `GLOSSARY.md` "Cross-feature" section ("Projection lane",
  "Lane membership pin")

## Context

Every preference read model defaults all of its fields, because each
**projection lane** seeds its `stateIn` with `XPreferences()`. So a lane
assembly that forgets a field compiles, passes every other test, and leaves
the screen reading the seed value forever. Nothing looked at that gap:
`DeclaredProjectionFieldsTest` pins the shared field lists against explicit
construction and the `<Domain>SpecDerivationTest`s pin key identity —
neither sees a lane. The assemblies were inline lambdas inside the lanes'
combines, so no test could run the code a lane runs.

The playback hub was the widest instance. ADR-0017 split it into eight leaf
screens, but all eight leaves and the hub collected ONE 135-field
`PlaybackPreferences` aggregate subscribed to nine stores, and row admission
came from one fold over that aggregate: any write to any playback field
recomposed every open leaf, and a leaf read 135 fields to display a handful.

## Decision

1. **Every lane's combine ends in ONE assembly expression — the thing its
   pin row repeats.** Usually that is one named call over the lane's slices:
   a field list shared by more than one lane is declared once in
   `DeclaredProjectionFields.kt`; a list only one lane uses is a named
   `internal fun` beside the lanes in `PreferenceProjections.kt` (one,
   `mainScreenPreferences`, already lived in `DeclaredProjectionFields.kt`
   and stays). Where the shared part is a values holder, the lane chains it
   into its own extension
   (`audioSurfaceValues(audio, effects).toAudioPlayerPreferences()`); the
   notification lane reads the read-model property its slice already stores.
   The lane property keeps only the combine and `stateIn` plumbing. The lift
   is a pure move: every argument is the one the inline lambda had.
2. **`ProjectionLaneMembershipTest` pins each lane's membership from its
   read model.** A row names the lane and repeats the assembly expression
   that lane's combine ends in. The row runs it on two reflective input
   sets built so every field of every slice differs — a read-model field
   then differs iff the assembly fills it. A field left at its default must
   be declared `notCarried` with its reason; a stale exemption or an
   unknown name fails the same way. A third test pins the inputs' own
   premise (the two sets collide on nothing).
3. **Lane ↔ row totality runs both ways.** Reflection over
   `PreferenceProjections`'s non-static `StateFlow` fields: every lane has
   exactly one row, every row names a live lane — a new lane is red until
   it gets its row. Reflection is test-only (Java reflection over primary
   constructors, no kotlin-reflect; one hand-written `TwoPass` override for
   the sealed `InputPattern`); the production no-reflection rule holds.
4. **Exemptions name runtime-only state.** Day one the pin was red for
   exactly two fields, `MainPreferences.onboardingCompleted` and
   `pinLockoutUntilEpochMs`: no preference slice holds either —
   `MainViewModel` merges both in off the lane. They are declared
   `notCarried` with that reason; the lane is not widened to carry them.
5. **The playback leaves read their own lanes.** Each of the eight leaves
   gets a read model (`Playback<Leaf>Preferences`) carrying exactly the
   fields that leaf's body reads, a lane combining only the stores those
   fields live in, a view-model getter, and the screen collects that lane.
   Field names, types and defaults mirror the aggregate on purpose, so the
   group and row bodies kept reading `preferences.X` untouched — only
   their parameter type changed. The aggregate keeps its five other
   readers: the hub (its entrance summaries), the input-bindings editor,
   the language view-model (it reads `preferredPlayer`), `PlayerActivity`,
   and the settings root's browse pane.
6. **The leaf read model is the family holder — a slice → field mapping is
   written once.** Each leaf's builder (`toPlayback<Leaf>Preferences(slices…)`
   in `DeclaredProjectionFields.kt`) is that leaf lane's one call, and the
   aggregate spreads the same eight families: 129 of its 135 arguments read
   a family local. The six fields no leaf reads (the four ExoPlayer buffer
   knobs, frame-rate matching, the input bindings) stay inline. The families
   do not nest and none reads another; the one field two leaves display —
   `preferredPlayer`, on Basics and Player engines — is mapped by both.
7. **Row admission follows the leaf.** The one fold over the aggregate
   (`playbackRowAdmissionFlags`) splits into
   `playbackBasicsRowAdmissionFlags` and
   `playbackVideoQualityRowAdmissionFlags`, each over its leaf's read model
   and living in its leaf's screen file; the leaves with no WhenOn parent
   build the plain `RowAdmissionFlags`. The settings contract test reads
   each screen's builder from its source (the screen is located by the
   group it declares) and checks every WhenOn parent a leaf's groups declare
   against the flags that screen builds — the fold runs for real, never a
   hand-copy of the wiring.

## Rejected alternatives

- **A global "every slice field reaches some lane" guard** — stores
  legitimately hold fields no screen reads, and it says nothing about a
  lane leaving one of its own read model's fields at default.
- **An end-to-end pin (write each key through the DataStore, read the
  lane)** — one drive per field, 135 for playback alone, for the same
  verdict the two-pass row gives a plain accessor.
- **A declarative field-list DSL (each field declared with its source
  slice field, walked generically at test time)** — restructures every
  lane's assembly into a second vocabulary for the same coverage; the
  named-argument assembly stays.
- **kotlin-reflect for the input generator** — Java reflection over
  primary constructors covers every slice with one override.
- **Keep the leaves on the aggregate and narrow the composables'
  parameter lists instead** — rewrites every row body; the read-model type
  is what keeps `preferences.X` untouched.
- **Nest the families or let one read another's output** — hides which
  slice a field came from and couples one leaf's read model to another's.
- **A source-scan ratchet for a lane re-pointed at another assembly** —
  accepted as a residual (below) rather than pinned textually.

## Consequences

- 30 lanes are pinned: the 22 domain lanes plus the eight playback leaves.
  Adding a lane = lane + assembly + one row. Adding a read-model field =
  red on every lane carrying that type until it is filled or exempted with
  a reason.
- The aggregate's output did not move: 135 arguments in their historical
  order, each still reading the slice field it read before (checked
  argument-for-argument against the previous assembly) — and neither did
  its subscriptions. The leaf lanes are new state; the hub's and the other
  readers' semantics did not change.
- **Noted, not done:** `PlaybackCoreBundle` carries a `SubtitleSlice` no
  aggregate field reads. Dropping it changes which stores the aggregate
  subscribes to and how often its assembly re-runs — a behaviour change no
  settled decision asked for. The lane keeps its nine subscriptions and its
  pin row carries the slice.
- A later leaf takes the same path: read model type → family builder →
  lane → pin row → view-model getter → screen swap; the aggregate picks the
  family up by spreading it. Appearance's and Home's leaves still collect
  their screen-level lanes — recorded here as the path, not applied.
- `PreferenceSpec`'s "accepted residuals" note points at the pin for the
  projection side; the store-side write-through test line per new
  preference remains.
- **Not caught by the pin (accepted):** a slice field no read model
  declares; a lane re-pointed at another assembly without its row
  following; a same-typed misroute (field `a` filled from `b`). The pin
  asserts membership, not the emitted values at runtime.
