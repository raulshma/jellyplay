# 0019 — Direct *arr is gated on configured servers, not on an experimental flag

- **Status:** accepted and implemented (2026-11-30)
- **Scope:** `ExperimentalFeature` + experimental store (core:model,
  core:datastore), ArrQueue / UpcomingCalendar / Requests / Home / Details
  view-models, `ArrAutoArmSync`, Storage settings rows
- **Supersedes:** ADR-0016 decisions 6 and 8 (the flag rung in the
  auto-arm gate ladder; the `ContentGated` admission of the auto-arm row)

## Context

The Direct *arr Integration experimental flag (`DIRECT_ARR_INTEGRATION`)
gated every *arr consumer: the Activity Queue returned before its first
load and rendered "Direct *arr Integration is off", the calendar, the
Requests enrichment, the Home "Recently Grabbed" row, series management on
Details and the arr auto-arm stage all short-circuited on it.

The flag added a second, invisible condition on top of the real one. A
user who had Sonarr and Radarr discovered through Seerr (or added by hand)
still saw the queue switched off; the Integrations hub that lists those
servers was never gated, and the disabled-state copy pointed at a screen
that holds no switch for the flag. The repository already degrades to a
no-op with zero servers (`refreshQueue` / `refreshCalendar` /
`refreshBlocklist` return success with no network call on an empty
summary), so the flag guarded nothing the servers did not already guard.

## Decision

1. **The flag is deleted everywhere.** No `ExperimentalFeature` entry, no
   spec, no settings search id, no strings, no `directArrEnabled`
   extensions. `ExperimentalFeatureGate` (the hot `.value` holder that
   existed for this one flag) is removed with its Koin single; it is
   reintroduced only if a future flag needs a hot read.
2. **Every *arr feature runs iff at least one Radarr or Sonarr server is
   configured**, whether Seerr-discovered or manual. The single source is
   `ArrRepository.resolveServers()`; no `ArrRepository` member was added.
   Gate sites that already no-op on an empty summary simply lost the flag
   check (Requests enrichment, Home calendar row, `ArrAutoArmSync`,
   Details series management, which stays server-resolved).
3. **Queue and calendar show a "no servers" state.** `refresh()` always
   runs; afterwards the view-model resolves servers (the 60 s TTL cache)
   and exposes `noServers = summary.isEmpty`. The screen renders
   `FeatureDisabledState` with new copy and the existing CTA to *arr
   settings. When server discovery itself fails, the same state is shown —
   *arr settings, which the CTA opens, displays the specific discovery
   error; the queue does not duplicate that copy. There is no cold-start
   flash: the state is only set after resolution.
4. **The auto-arm row is always admitted.** `AutoArmFromArr` is
   `RowAdmission.Always`; the stage stays opt-in through its pref and
   no-ops without a Sonarr server. The ladder is pref → configured Sonarr.
5. **Old backups restore tolerantly.** The backup slice decodes
   `enabledExperimentalFeatures` by name and drops unknown names, so a
   backup written before this change restores the rest of the Experimental
   slice (language, update prefs, remaining toggles) instead of failing it.

## Rejected alternatives

- **Keep the flag, default it on** — leaves the second condition in place
  and the wrong disabled-state copy one toggle away from returning.
- **Auto-enable the flag when servers are discovered** — two sources of
  truth for one fact; the flag would drift from the server list.
- **Hide the auto-arm row without a Sonarr server** — needs a servers
  signal in the downloads screen purely for admission; the stage already
  no-ops, and a visible inert row explains itself through its subtitle.
- **Show the discovery error on the queue** — duplicates Seerr's error copy
  and its resolution path; *arr settings already owns both.

## Consequences

- Settings → Experimental lists one fewer flag; the settings search id
  `DIRECT_ARR_INTEGRATION` is retired (stale ids are dropped at resolve,
  so old recents/deep links are harmless).
- ADR-0016's gate ladder and row admission read with this ADR.
- The plugin settings catalog artifact is regenerated.
- Users who had the flag off and servers configured now get queue,
  calendar, Requests progress and the Home row without doing anything.
