package com.raulshma.jellyplay.feature.player.video.subtitle

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import com.raulshma.jellyplay.core.datastore.subtitle.SubtitleLanguageStore
import com.raulshma.jellyplay.core.model.SubtitleStyle
import com.raulshma.jellyplay.core.model.lruMapOf
import com.yubyf.truetypeparser.TTFFile
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Shared font infrastructure for libass-based subtitle rendering on both the
 * ExoPlayer (ass-media) and mpv backends.
 *
 * (renamed from `FontProvider` — the commonMain [FontProvider] seam
 * interface took the old name; this class is its Android actual and keeps the
 * Android-only surface: Typeface cache, libass fonts dir, TTF parsing.) Ensures a fonts directory containing
 * the bundled fallback [subfont.ttf] exists, and optionally installs a
 * user-picked font (copied from a SAF uri) so ASS files referencing a specific
 * font family can resolve it.
 *
 * The fonts directory holds ONLY `.ttf` files: libass scans `sub-fonts-dir` and
 * treats every file there as a font, so a non-font file (a `fonts.conf`) makes
 * libass emit "Error opening memory font 'fonts.conf'" and can fail font-provider
 * init on some builds (every subtitle then rasterizes to an empty bitmap). A
 * stale `fonts.conf` left by older app versions is removed on sight.
 */
class AndroidFontProvider(
    private val context: Context,
    /**
     * When wired, [prewarm] also rewrites the persisted selected-font paths
     * out of the legacy cache location — the store half of the fonts-dir move
     * below. Optional so tests can construct the provider without Koin.
     */
    private val subtitleStore: SubtitleLanguageStore? = null,
) : FontProvider {
    private val fontsDir: File by lazy {
        // Persistent home (filesDir), not the cache: the fonts dir is ASSETS —
        // the settings "Clear cache" button, the auto-delete-on-background
        // sweep and the cache-disabled setting all sweep cacheDir, and with
        // `sub-font-provider=none` an emptied dir means NO subtitles render
        // at all. One-time content migration from the legacy cacheDir
        // location carries installed user fonts across the move; the
        // persisted selected-font paths are rewritten in
        // [migratePersistedFontPaths].
        val legacy = File(context.cacheDir, "subtitle-fonts")
        val dir = File(context.filesDir, "subtitle-fonts").apply { mkdirs() }
        if (legacy.isDirectory && dir.list().isNullOrEmpty()) {
            runCatching {
                legacy.listFiles()?.forEach { f ->
                    runCatching { f.copyTo(File(dir, f.name), overwrite = false) }
                }
            }
        }
        dir
    }

    /**
     * Bundled fallback font, always present in the fonts dir. Locale-scoped
     * subset (en,de,es,fr,it,pt,ja,ko,zh) of "Droid Sans Fallback", regenerated
     * via tools/font/subset_subfont.py.
     */
    private val bundledFallback: File by lazy { File(fontsDir, "subfont.ttf") }

    @Volatile
    private var bundledFallbackVerified: Boolean = false

    @Volatile
    private var legacyFontsConfCleaned: Boolean = false

    @Volatile
    private var cachedFontBytesSnapshot: Map<String, ByteArray>? = null

    /**
     * Copies the bundled fallback in when missing. Re-checked once per process
     * until verified present (reset only if a user font install fails to find
     * the dir), avoiding per-cue `File.exists()`/`length()` StrictMode disk
     * reads on the main thread inside `publishResolvedCuesToView`.
     */
    private fun ensureBundledFallback() {
        if (bundledFallbackVerified) return
        val f = bundledFallback
        if (!f.exists() || f.length() == 0L) {
            runCatching {
                context.assets.open("subfont.ttf").use { inp ->
                    f.outputStream().use { out -> inp.copyTo(out) }
                }
            }
        }
        if (f.exists() && f.length() > 0L) {
            bundledFallbackVerified = true
        }
    }

    /**
     * Cached font file bytes, keyed by file name with a `(length, lastModified)`
     * stamp so a re-installed user font (same deterministic name, new content)
     * is re-read. Populated from [Dispatchers.IO] by [prewarm]; engine `load()`
     * reads from this cache so every ASS session start (each track change) stops
     * re-reading multi-MB .ttf files from disk on the Main thread.
     */
    private class FontBytes(val length: Long, val lastModified: Long, val bytes: ByteArray)

    private val fontBytesCache = java.util.concurrent.ConcurrentHashMap<String, FontBytes>()

    /**
     * Ensures the fonts dir + bundled fallback exist and loads every installed
     * `.ttf`'s bytes into the cache, off the caller's dispatcher. Idempotent;
     * safe to call repeatedly (cached stamps short-circuit unchanged files).
     */
    override suspend fun prewarm() {
        withContext(Dispatchers.IO) {
            loadFontBytesInternal()
            // Parse the bundled TTF family name off Main so the first MPV
            // initOptions() call never triggers synchronous TTFFile.open().
            bundledFallbackFamily
            migratePersistedFontPaths()
        }
    }

    /**
     * Triggers the store-side half of the fonts-dir move: the persisted
     * selected-font paths are rewritten by [SubtitleLanguageStore.migrateLegacyFontPaths]
     * (one DataStore transaction, persisted one-shot gate — this provider
     * only supplies the legacy/new prefix pair). Runs after
     * [loadFontBytesInternal], so the files exist before a rewritten path is
     * first resolved. A concurrent user style-write in the same window is
     * last-writer-wins on the single DataStore — an acceptable race for a
     * one-time rename.
     */
    private suspend fun migratePersistedFontPaths() {
        subtitleStore?.migrateLegacyFontPaths(
            legacyPathPrefix = File(context.cacheDir, "subtitle-fonts").absolutePath,
            newPathPrefix = fontsDir.absolutePath,
        )
    }

    /** Cache-populating read of every font file's bytes; runs on IO. */
    private fun loadFontBytesInternal(): Map<String, ByteArray> {
        val dir = provideFontsDir()
        val result = LinkedHashMap<String, ByteArray>()
        dir.listFiles { file -> file.isFile && file.extension.equals("ttf", ignoreCase = true) }
            ?.forEach { ttf ->
                readFontBytes(ttf)?.takeIf { it.isNotEmpty() }?.let { bytes ->
                    result[ttf.nameWithoutExtension] = bytes
                }
            }
        cachedFontBytesSnapshot = result
        return result
    }

    /** Cache hit (stamp-validated) or disk read; stores the result. */
    private fun readFontBytes(file: File): ByteArray? {
        val cached = fontBytesCache[file.name]
        val length = file.length()
        val lastModified = file.lastModified()
        if (cached != null && cached.length == length && cached.lastModified == lastModified) {
            return cached.bytes
        }
        return runCatching { file.readBytes() }
            .getOrNull()
            ?.also { fontBytesCache[file.name] = FontBytes(length, lastModified, it) }
    }

    /**
     * Font bytes for the ass-media `AssHandler.addFont(name, bytes)` API, as a
     * `(familyName, bytes)` map. Cache-first — returns the prewarmed snapshot
     * with zero disk I/O on Main once [prewarm] has run; on a cold cache it
     * falls back to a disk read.
     */
    fun cachedFontBytes(): Map<String, ByteArray> =
        cachedFontBytesSnapshot ?: loadFontBytesInternal()

    /**
     * Returns the selected font with the requested synthetic weight and slant.
     *
     * Android's native subtitle renderer only accepts a single [Typeface].  In
     * particular, passing the regular bundled face alone silently drops the
     * bold/italic toggles, so apply the requested style after loading the font.
     *
     * Memoized per `(path, bold, italic)` — [Typeface] is immutable and this
     * is called from `applySubtitleStyle` on every style diff / track toggle,
     * which previously re-parsed the TTF from disk each time.
     */
    fun typefaceFor(style: SubtitleStyle): Typeface {
        ensureBundledFallback()
        val typefaceStyle = when {
            style.bold && style.italic -> Typeface.BOLD_ITALIC
            style.bold -> Typeface.BOLD
            style.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }
        val requestedPath = style.fontFamilyPath ?: bundledFallback.absolutePath
        val requestedKey = "$requestedPath|${style.bold}|${style.italic}|$typefaceStyle"
        // Check the cache BEFORE calling File.isFile so hot Main-thread calls
        // avoid synchronous stat() syscalls; installUserFont evicts stale keys.
        synchronized(typefaceCache) {
            typefaceCache[requestedKey]?.let { return it }
        }
        val fontFile = style.fontFamilyPath
            ?.let(::File)
            ?.takeIf(File::isFile)
            ?: bundledFallback
        val key = "${fontFile.absolutePath}|${style.bold}|${style.italic}|$typefaceStyle"
        if (key != requestedKey) {
            synchronized(typefaceCache) {
                typefaceCache[key]?.let { return it }
            }
        }
        val base = runCatching { Typeface.createFromFile(fontFile) }
            .getOrDefault(Typeface.SANS_SERIF)
        val typeface = Typeface.create(base, typefaceStyle)
        synchronized(typefaceCache) {
            return typefaceCache.getOrPut(key) { typeface }
        }
    }

    private val typefaceCache = lruMapOf<String, Typeface>(MAX_TYPEFACES)

    /**
     * Ensures the fonts directory and bundled fallback are ready. Returns the
     * directory both engines point libass at (mpv `sub-fonts-dir`, ass-media
     * `AssHandler` font config). Idempotent.
     *
     * The directory holds ONLY `.ttf` files: libass enumerates `sub-fonts-dir`
     * and tries every file as a font, so a non-font file (a `fonts.conf`) here
     * makes libass emit "Error opening memory font 'fonts.conf'" and can fail
     * font-provider init on some builds. Older app versions wrote a `fonts.conf`
     * into this dir; delete it on sight so existing installs pick up the fix on
     * upgrade without a data clear. No replacement `fonts.conf` is written —
     * libass uses the system fontconfig by default (matching mpvkt).
     */
    fun provideFontsDir(): File {
        ensureBundledFallback()
        if (!legacyFontsConfCleaned) {
            runCatching { File(fontsDir, "fonts.conf").delete() }
            legacyFontsConfCleaned = true
        }
        return fontsDir
    }

    /** Absolute path to the bundled fallback, for engines that accept a font file. */
    fun bundledFallbackPath(): String {
        ensureBundledFallback()
        return bundledFallback.absolutePath
    }

    /**
     * The font family name parsed from the bundled fallback [subfont.ttf], e.g.
     * "Droid Sans Fallback". Used as mpv's `sub-font` default so that with
     * `sub-font-provider=none` (required on devices where libass's fontconfig
     * provider fails to init — every subtitle else rasterizes empty) libass
     * resolves the requested family to the one font it has loaded from
     * `sub-fonts-dir`. Cached; null if the bundled font failed to parse.
     */
    private val bundledFallbackFamily: String? by lazy {
        ensureBundledFallback()
        parseFontFamily(bundledFallback)
    }

    /** The bundled fallback font family name, or null if unparseable. */
    fun bundledFallbackFamilyName(): String? = bundledFallbackFamily

    /**
     * Copies a user-picked font (from a SAF uri) into the fonts dir and parses
     * its family name. Returns null on copy/parse failure (caller keeps the
     * bundled fallback). The copied file is named deterministically from the
     * family name so repeated installs overwrite rather than accumulate.
     */
    override suspend fun installUserFont(uri: String): InstalledFont? = withContext(Dispatchers.IO) {
        try {
            val tempFile = File(fontsDir, "user-${System.currentTimeMillis()}.ttf")
            context.contentResolver.openInputStream(Uri.parse(uri))?.use { inp ->
                tempFile.outputStream().use { out -> inp.copyTo(out) }
            } ?: return@withContext null
            val family = parseFontFamily(tempFile)
            val finalName = family?.let { sanitizeFileName(it) + ".ttf" } ?: tempFile.name
            val finalFile = File(fontsDir, finalName)
            if (finalFile != tempFile) {
                tempFile.renameTo(finalFile)
            }
            // New content under a deterministic name: drop the stale byte-cache
            // entry and any memoized typeface for that path (stamps also guard
            // this, but evicting keeps the cache from serving a renamed file).
            fontBytesCache.remove(finalName)
            synchronized(typefaceCache) { typefaceCache.keys.removeIf { it.startsWith(finalFile.absolutePath + "|") } }
            // Rebuild the prewarmed snapshot on IO so Main-thread cachedFontBytes()
            // picks up the newly installed font without a Main-thread scan.
            cachedFontBytesSnapshot = null
            loadFontBytesInternal()
            InstalledFont(finalFile, family ?: finalFile.nameWithoutExtension)
        } catch (e: Exception) {
            null
        }
    }

    private fun sanitizeFileName(name: String): String =
        name.lowercase().replace(FILENAME_NON_ALPHANUM_REGEX, "-").trim('-').ifEmpty { "user" }

    companion object {
        /** Fonts installed are few (bundled + one per family); cap defensively. */
        private const val MAX_TYPEFACES = 16

        /** Precompiled once — the runs [sanitizeFileName] collapses to dashes. */
        private val FILENAME_NON_ALPHANUM_REGEX = Regex("[^a-z0-9]+")

        /**
         * Extracts the font family name from a .ttf/.otf file's name table via
         * the truetypeparser lib. Returns null on any parse failure (corrupt
         * file, non-font, IO error) — callers fall back to the filename.
         *
         * Uses the `TTFFile.open(InputStream)` overload (the form mpvkt uses on
         * the identical `io.github.yubyf:truetypeparser-light` dependency) and
         * reads the `.families` map — the `-light` variant exposes only
         * `families` (no `familyName`), matching mpvkt's
         * `TTFFile.open(...).families.values.first()` usage.
         *
         * Internal so the null-on-failure contract is unit-testable without a
         * Context.
         */
        internal fun parseFontFamily(file: File): String? = runCatching {
            file.inputStream().use { stream ->
                TTFFile.open(stream).families.values.firstOrNull { it.isNotBlank() }
            }
        }.getOrNull()
    }
}
