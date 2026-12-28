# Book reader

JellyPlay isn't just for video — your Jellyfin **books library** and
folders on your device (**Local Library**) read in-app: comic archives,
raw image folders, PDFs, and EPUBs. Jellyfin reading positions sync back
to the server so you can pick up on any device; Local Library progress
stays on your device.

> This document covers what JellyPlay reads and how resume, offline, and
> sync behave. The reading-experience 2.0 waves (navigation,
> study tools, comfort, listening) and their wave log were
> retired with completion; the marks-storage decision is
> [ADR 0003](./adr/0003-local-first-reader-marks.md).

## Feature overview

- 📖 **Read in-app** — CBZ, CBR, CB7, CBT, PDF, and EPUB books open in the
  built-in reader straight from a book's detail screen (**Read** /
  **Continue**). The **Local Library** also opens raw image folders
  directly without packing them into an archive.
- ⏸️ **Download-only formats** — `azw`, `azw3`, and `mobi` items have no
  in-app reader today; the detail screen offers the download action
  instead of Read.
- 🔖 **Bookmarks** — save any position (page or exact EPUB spot) from the
  top bar; the bookmarks sheet lists and jumps to them. Local-first (see
  ADR 0003); with companion-plugin profile sync on, bookmarks roam across
  devices via the `books` namespace, and annotations back up only if you
  enable the default-off `reader` namespace.
- 🖍️ **Highlights & notes** — select text in an EPUB to highlight in four
  colors (or underline) and attach a note; the annotations sheet lists,
  edits, and jumps, and exports everything to Markdown or JSON via the
  clipboard.
- 🔎 **Search in book** — EPUBs are full-text searchable with jump-to-hit
  and a flash highlight; PDFs expose their outline (table of contents)
  with page jumps.
- 📍 **Chapter tick rail** — an opt-in stack of side ticks on the reader's
  edge shows where the current chapter sits in the table of contents (two
  neighbors out on each side); press-drag scrubs chapter titles and
  release jumps. Off by default; enable it in the reader settings'
  behavior section.
- 🎛️ **Reading direction toggle** — comic pages can be flipped
  left-to-right or right-to-left (manga) per book.
- 📖 **Double-page (spread) mode** — paged books (comics/PDF) can show two
  pages side by side, per book, persisted like the direction. The cover
  renders alone, then pages pair up manga-style (1,2), (3,4), …; one turn
  steps a whole spread, and progress, bookmarks, and TOC/page jumps stay
  page-indexed underneath.
- 🎨 **EPUB typography** — reflowable books offer light/sepia/dark themes
  (sepia is a true paper tone), adjustable type size, font family
  (system/serif/sans/mono), line height, page margins, justification, and
  a continuous-scroll mode, all applied live. Theme and type size can be
  set per book ("use for this book only"); the other typography axes are
  global.
- ⏱️ **Time remaining** — the reflowable bottom chrome estimates minutes
  left (whole book and current chapter) from your reading-speed
  preference; paged books show pages left.
- 🔍 **Paged zoom & fit** — PDF and comic pages pinch-zoom with pan,
  double-tap to toggle zoom, and a fit mode (fit width / fit page /
  original); zoomed PDF pages re-raster sharply (up to 3×). Comic pages
  decode sharp viewport-width regions on demand from the original scan
  (so tall strips and zoomed pages stay sharp without holding a huge
  bitmap) inside a memory-budgeted tile cache that protects the pages
  currently on screen; only formats that cannot region-decode fall back
  to a full-page decode capped at 4000 px.
- ☀️ **Brightness** — an in-reader dim slider lives in the bottom chrome of
  both readers.
- 🔊 **Read aloud (Android + Windows)** — EPUBs can be spoken aloud:
  Android uses the system TTS voice, Windows speaks through SAPI. The
  current paragraph is highlighted, pages follow along, and chapters
  advance automatically, with sentence-level skip forward/back. Speed and
  pitch are adjustable (pitch applies on Android; SAPI has no pitch
  property and accepts-but-ignores it). macOS/Linux report the feature as
  unavailable (no bundled engine).
- 🌙 **Sleep timer & auto-scroll** — stop read-aloud/auto-scroll after
  5–60 minutes or at the end of the chapter; scroll-mode EPUBs gain
  auto-scroll with a persisted speed slider and tap-to-pause.
- 🖼️ **Book-aware detail screen** — a book's detail page shows its cover
  as a blurred hero, the author, the file format (EPUB / PDF / Comic), a
  reading-progress card (percent or page N of M, plus local bookmark and
  highlight counts), a **Contents** row that deep-links into the reader at
  a chapter, and a "Mark as finished" action. Video-only sections (cast,
  studios, skip chips) stay hidden for books.
- 📚 **Offline reading** — books download like any other media and open
  from the offline library with no network; positions made offline are
  queued and synced to the server on reconnect.
- 🖥️ **TV & desktop** — the reader ships on Android/Android TV and desktop.
  TV remotes page with the D-pad arrows; D-pad center, Enter, or Menu
  toggles the reader chrome, whose settings gear opens direction,
  typography, behavior, and TOC. On non-TV keyboards Enter pages forward;
  stylus barrel buttons page back/forward and stylus wheel-scroll turns
  pages on supported Android devices.

## How resume works

Jellyfin has no book-specific progress endpoints: readers report plain
`PlaybackPositionTicks` via the standard UserData progress API, and each
client agrees on what the ticks mean. JellyPlay uses the same encodings as
jellyfin-web:

| Format | Ticks mean | Example |
|---|---|---|
| CBZ / CBR / CB7 / CBT / PDF | `pageIndex × 10,000` (0-based) | 12th page (index 11) → 110,000 |
| EPUB | `percent × 10,000,000` | 34% (0.34) → 3,400,000 |

Local Library chapters (including raw image folders) use the same page
encoding in the on-device local library database rather than reporting
progress ticks to Jellyfin.

On the same install, EPUB resume is exact: the reader also stores the
last position's CFI (character-fragment identifier) locally and prefers it
over the percent; the percent still syncs to the server so other clients
stay compatible. Bookmarks use the same encoding plus the CFI.

The server never auto-completes a book from progress ticks. EPUBs, PDFs,
and standalone (non-series) Jellyfin books are only marked read when you
ask (for example **Mark as finished** on the detail screen). **Comics**
(CBZ, CBR, CB7, CBT, and raw image folders) also have **Auto-mark as read**
switched on by default: reaching the last page, passing the threshold
(95% progress by default, adjustable with the **Auto-mark read threshold**
slider in the comic settings sheet), or tapping **Continue** on the chapter
transition card marks the book read — on the server for Jellyfin series
books, or on this device only for Local Library chapters. Turn **Auto-mark
as read** off in the comic settings sheet if you prefer manual marking;
each book auto-marks at most once per reader session.

## The detail screen's Contents

The detail screen never parses a book file itself. The reader write-throughs
what each open makes known — EPUB table of contents, PDF outline, paged page
count — into a local `book_toc_cache` table (added in schema v56; current
Room schema is v67), and the detail screen reads that. A book that has never been opened
but **is downloaded** gets one fallback parse of the local file (same parsers
as the reader: PDFBox outline, container NCX/nav, comic page count — except
CBR and CB7, whose page counts only arrive from the Local Library scanner
or `book_toc_cache` on first read; CBT likewise is never re-read from a
remote detail screen for a speculative count); a remote never-downloaded
book simply hides the Contents section rather than fetching the whole
file for a speculative parse.

## Comic containers, extraction cache, and raw folders

- **Jellyfin & Local Library coverage** — CB7 (7z) and CBT (tar) comics open
  both from Jellyfin book libraries and from Local Library roots; CBZ and
  CBR open as before (CBR on store builds and desktop — see F-Droid note
  under Limitations). Chapter chaining to previous/next siblings and comic
  features (spread/double-page, reading direction, fit modes, comic
  auto-mark-read) apply to every comic container.
- **One-time extraction for CB7 & CBT** — 7z blocks are solid and tar is a
  sequential stream, so on first open the archive is streamed **once**
  into a bounded **512 MB** extraction cache in the app's cache directory.
  Pages are staged in a temporary `.tmp` directory, renamed to flat
  numbered files (`00000.jpg`, `00001.png`, …) in natural entry order, and
  promoted atomically with a `manifest.json` and `.complete` marker — entry
  names never become filesystem paths (zip-slip and nested paths are
  flattened safely). Later opens reuse the extracted files with zero
  re-decompression and instant page access.
- **LRU eviction & open-chapter protection** — least-recently-used complete
  chapters are evicted when the cache exceeds 512 MB, but the currently open
  chapter is pinned and never evicted out from under the reader (even if
  its pages exceed the budget). Local Library **Settings → Clear caches**
  clears cover images, cached page dimensions / border-crop boxes, and
  this extraction cache (and resets stored cover references so covers
  regenerate on the next scan); chapters open in a reader stay on disk
  until closed, and reading progress, bookmarks, and reading stats are
  untouched. Scanner page counts and covers for
  CB7/CBT are peeked in memory without extracting pages to disk.
- **Zero-copy raw image folders** — raw folders in Local Library (and local
  folder opens on desktop) stream page files directly with no extraction
  and no copy. Listing is non-recursive (only direct child images in the
  folder, subfolders ignored), ordered by natural filename order (`2`
  before `10`), and a case-insensitive `ComicInfo.xml` sitting beside the
  images is read as metadata (nested `sub/ComicInfo.xml` is ignored).

## Local Library (folders on your device)

**Local Library** indexes folders of comics and books on your device so you
can read them offline — even signed out of Jellyfin — without importing or
copying them.

- **Adding folders is Android-only and read-only** — pick a folder with
  Android's system folder picker in the **Add local folder** dialog (or from
  **Settings → Local Library**, or **Browse local files** on the signed-out
  screen). JellyPlay only reads your files and never modifies or deletes
  them. On other platforms the dialog shows a note that folder picking is
  Android-only for now.
- **Folder layout** — choose `Folder layout` before indexing (the dialog
  shows `Detected: …` when auto-detect recognises a layout):
  - **Auto-detect** — detects downloads-by-source, local series, or generic series
    folders automatically.
  - **Downloads by source** — `downloads/Source/Series/Chapter` files with source
    names (trailing `_hash` suffixes are stripped for display).
  - **Local series folders** — `local/Series/Chapter` folders without source grouping.
  - **Generic** — series folders containing CBZ, CBR, CB7, CBT, PDF, EPUB, or
    image files (raw image folders open directly with no packing).
  - Folders marked `_tmp` or `.nomedia` are skipped. Same-title series from
    different download sources stay separate: source appears as a badge and a
    source filter, never an automatic merge.
- **Where the tab lives** — the **Local Library** tab stays hidden until at
  least one folder is configured; add folders from **Settings → Local
  Library** or the signed-out screen's **Browse local files**. Once a folder
  exists, the tab works signed out and across Jellyfin sign-outs or server
  switches: local folders, progress, bookmarks, and settings are stored on
  this device, not tied to a Jellyfin account.
- **Browsing, sorting & bulk marks** — **Continue Reading** sits at the top.
  Filter by **All**, **Unread**, **In progress**, **Completed**, or by source
  (`All sources` / a specific source), search by title, and sort by **Title**,
  **Recently added**, **Recently read**, or **Unread count** with an
  ascending/descending toggle. Multi-select entries to **Mark read** or
  **Mark unread**, or mark everything (un)read from the menu. On wide tablet
  screens library and detail can sit side by side.
- **Series detail** — chapter list with ascending/descending toggle, bulk
  mark read/unread, **Re-index**, and a **Reading mode** shortcut (`Default`,
  `Manga (RTL)`, `Manhwa (Webtoon)`, `Comics (LTR)`): it sets the series-wide
  reading mode shared by its chapters (`Default` clears the override back to
  auto-detection).
- **Unavailable folders & Re-link** — incremental scans run on app
  launch/resume and pull-to-refresh. If permission is revoked or storage is
  unmounted, the folder is marked **Permission revoked** or **Unavailable**
  with a banner and **Re-link** / **Re-index** / **Re-index all** actions —
  your reading history is never wiped just because a folder disappeared.
- **Removing a folder (never deletes files)** — **Remove** asks
  `Remove <name>?` with two choices, both reminding you that files on your
  device are never modified or deleted:
  - **Remove folder (keep reading history)** — hides the folder; adding it
    again later restores your progress and bookmarks.
  - **Also delete progress & bookmarks** — also deletes on-device progress,
    bookmarks, highlights/notes, cached page metrics/TOC and per-book reader
    settings for that folder's chapters. Jellyfin-side marks on other items
    and your Reading Stats history stay intact.

## Manga & manhwa reading

Comics and manga open in the comic reader with settings organised by scope
and tuned for paged manga as well as long vertical webtoon strips.

- **Reading modes** — choose under **Comic mode**:
  - **Left to right** — paged LTR (comics).
  - **Right to left** — paged RTL (manga).
  - **Vertical pages** — swipe up or down to turn one page at a time.
  - **Webtoon** — seamless vertical strip with zero spacing between pages
    (`Webtoon` mode always uses 0 px gap).
  - **Webtoon with page gaps** — vertical strip with adjustable **Page spacing**
    (default 8 dp) from the **Webtoon** section.
- **Automatic mode detection** — when no override applies, embedded
  `ComicInfo.xml` metadata is read first (`<Web>Yes</Web>` → Webtoon;
  `<Manga>YesAndRightToLeft</Manga>` → Right to left; `<Manga>YesAndLeftToRight</Manga>`
  → Left to right). Plain `<Manga>Yes</Manga>` or missing metadata falls back
  to page shape (very tall pages, median height/width above 2.0, suggest
  Webtoon), then your global default.
- **Scoped inheritance** — the top of the comic settings sheet has scope
  chips: **This chapter**, **This series**, and **Global default**. A setting
  on a narrower scope wins over the broader scope (chapter override → series
  profile → metadata/aspect hint for mode → global default). **This series**
  changes follow the chapter into the next chapter of that series.
  **Clear overrides** restores inherited settings for the selected scope.
  Device controls such as screen brightness and auto-scroll speed apply across comics.
- **Page fit** — fit the page, width, or height, keep its native dimensions,
  stretch to fill the screen, or fit without enlarging small originals.
  Choose the starting edge for oversized pages. With **Pan before turning
  pages**, navigation moves through the image before advancing.
- **Page actions** — long-press a page or open the action menu from the
  bottom controls. Save or copy the original image, share it on Android,
  or reveal a temporary copy on desktop. On Android, choose a local series
  cover from a page. A rescan preserves that cover while its cached file
  exists. Clearing the cover cache restores automatic selection on rescan.
  The reader never writes into the source folder.
- **Hands-free reading** — choose an interval of 1 to 30 seconds and tap
  **Start auto-scroll**. In paged mode the interval controls page turns.
  In strip mode it sets how long one screen of continuous motion takes.
  Touch the reader to stop. Opening a sheet, leaving the
  foreground, or reaching the end of the series also stops automatic turns.
- **On this device** — show a page counter, an opening mode or tap-zone
  guide, or a vertical page slider. Choose a slider edge separately for
  each mode. The tap guide appears automatically on first use. Adjust the
  strip width, let double pages extend under camera cutouts, or keep the
  current image resolution when zooming to reduce decoding work.
  Optional refresh flashes support black, white, or white followed by black.
  Adjust the flash duration and the number of page changes between flashes.
- **Spreads, wide pages & cropping** — in paged modes, **Page spread** offers
  **Single page**, **Double page**, and **Auto landscape** (single in
  portrait, double in landscape on tablets/foldables), plus **Cover offset**
  (shift pairing by one so covers sit alone) and **Gutter shadow** between
  paired pages. **Split wide pages** splits landscape double-page scans on
  portrait phones while keeping them whole in double-page spreads, and
  **Crop borders** trims white/black margins (scanned near the current page
  and cached per book version so reopening doesn't jump).
- **Comfort & color** — **Background color** (`Black`, `Dark gray`, `White`,
  `Auto`) and **Color filter** (`None`, `Grayscale`, `Sepia`, `Invert`,
  `Custom` with **Warmth** and **Contrast** sliders) are applied on the GPU,
  so pages keep full quality without re-encoding bitmaps. **Screen
  orientation** offers sensor, fixed and reverse portrait choices.
  Combine grayscale and inversion with a tint, opacity, and blend mode.
- **Webtoon ergonomics** — pinch to zoom the whole continuous strip (panels
  zoom together across boundaries, not per item), drag to pan,
  **Side padding** centers and bounds strip width on wide screens, and
  **Disable zoom out** prevents zooming out past fit width.
- **Tap zones & controls** — **Tap zones** presets (`L-shaped`, `Edge`,
  `Kindle`, `Left-handed`, `Off`) with **Invert tap zones** and **Pan to turn**
  (swipe while zoomed turns pages), plus **Volume keys**, **Animated page
  turns**, and stylus barrel-button / wheel-scroll paging. Zoomed pages keep
  their detail because tiles decode at the resolution you view them (see
  *Paged zoom & fit* above). Pager and strip modes have separate tap layouts,
  mirror settings, wide-page splitting, rotation, and cropping. For paged
  reading, pick separate transition effects for single and double pages.
  **Skip read chapters** and **Skip duplicate chapters** apply to local
  chapter navigation. Duplicates share a volume and chapter number.
  **Bookmark chapter** adds a named link to the chapter start in the bookmarks
  sheet. It stays separate from a bookmark on the first page.
  Use **N** and **P** to switch chapters with a keyboard. **Ctrl+Right**
  and **Ctrl+Left** move forward and back regardless of reading direction.
- **Chapter chaining & transitions** — swipe past either end of a paged
  chapter to reach the adjacent chapter. With **Chapter transition card**
  enabled, swipe once more or tap the button to confirm. Advancing marks
  the finished chapter read when auto-mark is on. Going back leaves its
  read status unchanged. **Chapter transition card** and **Preload next
  chapter** switches control the card and background preloading (starts once
  you pass 80% of the chapter, at most once per next chapter). Local Library
  chapters chain within their local series; Jellyfin books chain when the
  server exposes a series (Jellyfin 12+, ordered by chapter/index number
  then natural title order, with paginated loading so long series aren't cut
  off at one page). Flat Jellyfin 10.x libraries and standalone books simply
  stop cleanly at the end without guessing filenames.

## PDF view modes, crop & night filters

Open the PDF settings sheet from the reader's settings gear:

- **View mode** — **Paged** (classic pages) or **Continuous scroll**
  (vertical scrolling through the document, saved globally for PDFs). In
  paged mode you also get **Direction** (`Left to right` / `Right to left`),
  **Layout** (`Single page` / `Double page`), and **Fit mode** (`Fit width` /
  `Fit page` / `Original size`).
- **Crop borders** — under **Behavior**, trims uniform white/black margins
  from pages. Cropping scans pages near the one you're reading outward,
  caches results per book and file version, and re-anchors as you turn pages
  without evicting the pages you're viewing from memory.
- **Night reading via Background & Color filter** — there is no separate
  "night mode" toggle: combine **Background color** (`Black`, `Dark gray`,
  `White`, `Auto`) with **Color filter** (`None`, `Invert`, `Sepia`,
  `Grayscale`, or `Custom` with **Warmth** and **Contrast** sliders) — for
  example `Invert` on a `Black` background for dark-mode PDF reading.
- **Outlines & page load** — PDF outlines (where present) populate the TOC
  sheet and the optional chapter tick rail, including PDFs opened from SAF
  folders. Pages open immediately and fill in page aspect ratios in small
  background batches rather than blocking first render.

## EPUB illustrations, footnotes & custom fonts

- **Tap-to-zoom illustrations** — tap an illustration inside an EPUB to open
  it in a full-screen viewer with pinch-zoom, pan, double-tap zoom toggle,
  and a close button. Images that act as links still follow their link
  instead of opening the viewer.
- **Footnote preview sheet** — tapping a footnote reference (semantic
  `noteref` links or note-numbered internal anchors) opens a small sheet
  with the note's selectable text and **Close** / **Jump to footnote**
  buttons (**Jump to footnote** closes the sheet and navigates to the note). Notes in the same section
  preview without moving your page; cross-chapter notes are loaded briefly
  to preview and fall back to normal navigation if preview text can't be
  shown. External URLs and ordinary links (including chapter files named
  `notes.xhtml`) always navigate normally — never swallowed by a dead popup.
- **Custom fonts** — in the reflowable (EPUB) settings sheet's **Custom
  fonts** section, tap **Import font (.ttf, .otf)** to add `.ttf` or `.otf`
  files from the system file picker, then
  select an imported font like any other font family or delete it from the
  list. Font files are checked by their TrueType/OpenType header bytes (an
  extension alone isn't trusted), display names are cleaned and capped at 80
  characters, and fonts live in app-private storage served to the EPUB
  WebView from an app-local origin on Android. **Custom font import is
  Android-only**: on desktop the Import button is disabled and an
  explanatory note is shown (bundled font families still work everywhere).

## Reading Stats & streaks

JellyPlay tracks reading time and habits for **both** Local Library books and
Jellyfin books in one local database:

- **Active reading only** — time counts while you're reading in the
  foreground and pauses when you leave the app or stop interacting for
  **2 minutes**. It also tracks pages turned and chapters completed
  (chapters count once each).
- **Streaks** — a day counts toward your reading streak once you've read
  **at least 1 minute (60 seconds)** actively that day, with current and
  longest streaks tracked separately. Streaks and "today" badges update at
  local midnight even while the screen stays open.
- **Where to view** — open the full **Reading Stats** screen from the
  **Insights** screen (watch-progress heatmap): tap the books icon
  (`Reading stats`) in its top bar — this works even if you have zero local
  folders — or tap the **Reading Stats** summary card in Local Library
  (today's time, streak, chapters). The full screen shows **Today**,
  **This Week**, **This Month**, and **All Time** time cards, current and
  longest streaks, pages-turned and chapters-completed totals, and an
  activity calendar grid.
- **Never synced, never deleted with folders** — reading-session history is
  stored only on this device: it is never sent to Jellyfin or the companion
  plugin, and removing a Local Library folder (either removal option) leaves
  it intact. Clear app storage to reset it.

## The chapter tick rail

While a book with a table of contents is open **and the rail is enabled**
(off by default — the settings sheet's behavior section has a "Chapter
tick rail" switch), the reader keeps a compact stack of ticks on the start
edge: two TOC entries before the current chapter, the current one (widest,
accent-tinted), and two after. It is an orientation and jump affordance,
not a second TOC sheet:

- **Tap a tick** to jump to that chapter; the title bubble flashes what you
  tapped.
- **Press-drag** scrubs like the library screen's alphabet rail — the title
  bubble tracks the finger showing only the chapter title, and dragging past
  either end of the stack keeps stepping one chapter per row through the
  whole TOC. The jump commits on release (an EPUB chapter jump rebuilds the
  WebView section, so it does not live-jump mid-drag).

TOC jumps (rail, TOC sheet, and the detail screen's Contents row) resolve
nav-relative hrefs to spine hrefs inside reader.js — epub.js keys its spine
map by the raw OPF hrefs while TOC hrefs are relative to the nav document,
so a nav doc in a subdirectory (`../Text/ch1.xhtml`) would otherwise be a
silent no-op.

The rail never appears for books without a TOC — comics, TOC-less EPUBs,
PDFs without an outline. The current entry comes from the relocation
event's spine href (EPUB) or the outline page (PDF); the tick window, drag
math, and fisheye lens live in the same compose-free geometry pattern as
the library rail (`TocRailGeometry` in the book feature).

## Server versions

- **Jellyfin 12.0** servers probe book files: page counts for PDF and comic
  archives land in the server's own metadata, and comic series/volumes are
  parsed from filenames, so series grouping works.
- **Jellyfin 10.x** servers expose neither — books render as a flat list.

Reading and resume behave identically on both server lines: JellyPlay does
not rely on server metadata for reading — it always opens the book file and
discovers the page count locally when the book opens. Only library-level
series grouping differs.

## Desktop EPUB first run

On desktop, EPUB renders inside a Chromium runtime (KCEF). The first time
you open an EPUB, JellyPlay downloads that runtime (~200 MB) and caches it
under the app data dir; later EPUBs open instantly. Comic and PDF reading
does not need it.

If that viewer setup fails (no network mid-download, blocked install), the
reader shows its "cannot open" error instead of loading forever — closing
and reopening the book retries the setup.

Desktop EPUB chrome lays out around the page (top bar / content / bottom
bar) instead of floating over it: the Chromium view paints above
app-drawn overlays, so floating controls would hide behind it. Sheets and
dialogs are no exception — while one is open the Chromium view is hidden
so the sheet shows cleanly, and it comes back on dismiss. Everything
else works the same — auto-hide collapses the bars for fullscreen reading,
the chapter rail docks beside the page. The
brightness slider is hidden there (there is no dim layer that can cover
the native view — use the system brightness).

## Limitations

- **Read aloud is Android + Windows only** — Android uses the system TTS,
  Windows speaks through SAPI; macOS/Linux have no bundled engine, so the
  controls report the feature as unavailable there instead of failing
  mid-book.
- **Marks are local-first** — bookmarks, highlights, and notes live on the
  device first (Jellyfin has no fields for them). With companion-plugin
  profile sync enabled, bookmarks roam via the `books` namespace and
  annotations back up only with the default-off `reader` namespace on;
  the Markdown/JSON export from the annotations sheet remains the
  portable escape hatch.
- **No mobi/azw/azw3 rendering** — those formats remain download-only
  (skipped by the Local Library scanner).
- **Android-only local folder picking & custom font import** — adding SAF
  Local Library folders and importing custom EPUB `.ttf`/`.otf` fonts use
  Android system pickers today; desktop shows the corresponding disabled
  controls / explanatory notes (existing local database rows and bundled
  font families still display).
- **CBR is extraction-only** — RAR decoding uses junrar, which is licensed
  under the UnRAR freeware license (declared in its POM); it can never
  *create* RAR archives. No code from RAR source is used.
- **F-Droid format coverage** — F-Droid builds ship without junrar, so CBR
  comics are unsupported there while CBZ, CB7, CBT, raw image folders
  (Local Library), PDF, and EPUB all work. CB7/CBT support uses Apache
  Commons Compress (Apache-2.0) for 7z/tar containers and
  `org.tukaani:xz` (0BSD) for 7z LZMA/LZMA2 decompression — all
  permissive free-software licenses.
- **Vendored web assets** — the EPUB reader embeds epub.js **0.3.93**
  (BSD-2-Clause) and JSZip **3.10.1** (MIT); both licenses are permissive
  and credited here. The reader engine script (`reader.js`) is original
  JellyPlay code driving epub.js through its public APIs.
