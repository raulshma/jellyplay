# 0022 — Every structure write poisons the HTTP browse cache and stale-marks the paged grids

- **Status:** accepted
- **Date:** 2026-12-06
- **Scope:** `shared/core/network` (`HttpCachePolicy`,
  `StructureWriteFeed`, `StructureWriteInterceptor`,
  `BrowseCacheFreshnessInterceptor`, `baseOkHttpClient`), `shared/core/data`
  (`CatalogChanges`, `CatalogChangesImpl`), `shared/core/ui`
  (`PagedMediaGridHost`, `DeferredUserDataRefresher`), `shared/feature/library`
  (the library, favorites and studio grids)

## Context

Two reports, one shape: a playlist created through "Add to playlist → Create"
was missing from the very next Add-to-Playlist picker, and a playlist deleted
from its detail screen still stood in the library's Playlists folder after
popping back — until "restarting the app" showed the truth.

The restart was never the fix; the 60-second window passing was. Jellyfin's
browse lists — `GET /Items?ParentId=…`, `GET /Items?includeItemTypes=
Playlist…` — are served from the OkHttp response cache: the base client's
network interceptor stamps every browse response with `Cache-Control:
max-age=60` (the per-path table in `baseOkHttpClient`), and the cache is on
by default. The writes reach the server through OTHER URIs (`POST
/Playlists`, `DELETE /Items/{id}`), and RFC 7234 §4.4 invalidation only
touches the write's own effective request URI. Nothing evicted the browse
entries, so `PlaylistRepository.getPlaylists` — whose picker KDoc promised
"fetched fresh each open" — answered from disk for a minute after the write
that changed its result.

A second layer held the library symptom: the library grid is a `cachedIn`
pager whose only regeneration trigger was the user-data stale mark
(`DeferredUserDataRefresher`). A playlist delete never marked it, so even
with the HTTP cache fixed, returning from the detail screen showed the
pre-write pages.

The same window applies to every write the cache cannot see: collections,
metadata renames, item deletion from any screen, played/favorite flips. The
`RandomSortCacheBusterInterceptor` already worked around the one case where
the cache replayed a visibly wrong answer (a dice re-roll).

## Decision

One write→read seam, owned where every write passes through — the base
client's interceptor chain — so no caller can forget it.

1. **`StructureWriteInterceptor`** (application interceptor, inside the
   failover interceptor so it sees the final URL): after a successful (2xx)
   non-idempotent request whose path is not session control
   (`/Sessions/*` playback telemetry, `/SyncPlay/*` group commands —
   per-second writes that change no list), it hands the written path to
   `StructureWriteFeed`.
2. **The feed has two consequences.**
   - *The poison*: for one browse max-age window after the write,
     `BrowseCacheFreshnessInterceptor` sends every cached browse list read
     (`HttpCachePolicy.isBrowseListRead`) with `Cache-Control: no-cache` —
     OkHttp refetches and overwrites the entry. Every entry a write can have
     left stale was stored at or before the write, so it expires on its own
     within the same window: a read past the window cannot meet a pre-write
     entry. Per-entry eviction is not available — OkHttp 5 keeps
     `Cache.remove` internal — and the window needs no OkHttp internals.
   - *The feed*: `changes` emits the written path; core:data re-exports it as
     `CatalogChanges` (the `UserDataAnnouncer` leaf-single shape), and
     `PagedMediaGridHost` merges it into the same deferred refresher as
     `userDataChanges`: a grid off-screen during the write regenerates on
     return, never mid-scroll.
3. **One table.** The per-path max-age `when` moved out of `baseOkHttpClient`
   into `HttpCachePolicy`, and the browse predicate derives from it — a URL
   is a browse list read iff the table hands it the browse max-age — so the
   caching policy and the invalidation policy cannot drift.

Writes counted: everything except session control — playlist and collection
create/update/delete, item add/remove/move, item deletion, metadata edits,
and played/favorite flips. Reads that simply re-fetch (the Add-to-Playlist
picker, the audio player's picker, the Music Playlists screen, the library
layout editor) need no subscription; the poison already sends their next read
past the response cache. `DeferredUserDataRefresher`'s trigger widened from
`Flow<UserDataChange>` to `Flow<*>` so the catalog feed rides it without a
fake `UserDataChange`.

## Considered options

- **Playlists only** — the playlist list reads bypass the cache and playlist
  writes mark grids stale. Smaller, but every other write path (collections,
  renames, deletions) keeps the 60 s window and the next report is the same
  bug under another name. Rejected for the structural fix.
- **Per-entry eviction** — iterate `Cache.urls()` and remove the browse
  entries on a write. OkHttp 5 made `Cache.remove` internal; the public
  surface offers only `evictAll()`, which would also drop every image and
  detail entry on each write. Rejected on the API, replaced by the window.
- **`evictAll()` on every write** — simplest, and wrong on desktop where the
  image client keeps the inherited HTTP cache: a write would re-download
  every visible poster.
- **Repository-level announce** (`PlaylistRepositoryImpl.editing` also calls
  an invalidator) — the data layer already self-invalidates the detail cache
  there, but a writer outside that repository (the editor's metadata update,
  the admin delete, the Music feature) would have to remember. The
  interceptor is the one choke point; a caller cannot forget it.
- **Dropping the browse max-age** — removes the cache's benefit for the
  library's own paging; the window keeps the cache and only pays after writes.
- **Server-side `LibraryChanged`** — the WebSocket client drops that event
  today. Edits from other devices/web are out of scope here: that is a
  realtime channel plus invalidation wiring of its own, recorded as the
  follow-up, not smuggled into this decision.

## Consequences

- After any non-telemetry write, browse list reads bypass the response cache
  for 60 s. The cost is a few network reads for repeated identical browse
  queries inside that window; everything else (images, detail-by-id, the
  next minute's fresh entries) is untouched.
- Playback telemetry and SyncPlay control stay off the path; a session in
  progress does not evict or announce.
- `Settings → Home layout` writes (`POST /DisplayPreferences/…`) count as
  structure writes under this rule — harmless: they poison a cache they do
  not read and stale-mark a grid that regenerates once on return.
- The grids regenerate on return only (the deferred idiom). A grid visible
  during a write made from another surface keeps its pages until re-entry —
  the same contract a user-data change has.
- Server-side changes from other clients still wait out the max-age; closing
  that is the `LibraryChanged` follow-up.
- Tests: `StructureWriteFeedTest` over a real OkHttp `Cache` and
  `MockWebServer` (hit inside the window, refetch after a write, overwrite of
  the stale entry, telemetry / SyncPlay / failed writes / non-browse reads
  left alone, the window's length, the table-derived predicate);
  `PagedMediaGridHostTest` and `LibraryViewModelTest` pin the catalog half of
  the deferred refresh.
