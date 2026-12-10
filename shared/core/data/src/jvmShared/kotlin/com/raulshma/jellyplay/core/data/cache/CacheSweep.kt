package com.raulshma.jellyplay.core.data.cache

import java.io.File

/**
 * Name of the audio byte cache subdirectory under `Context.cacheDir`.
 * Internal: no production consumer outside this module names the directory
 * directly — [PROTECTED_CACHE_DIRS] is the public exclusion seam.
 */
internal const val AUDIO_CACHE_DIR_NAME = "audio_cache"

/**
 * Name of the video byte cache subdirectory under `Context.cacheDir`. Public:
 * the video player module's `VideoStreamCache` opens the directory this name
 * points at.
 */
const val VIDEO_CACHE_DIR_NAME = "video_cache"

/**
 * Subdirectories of `Context.cacheDir` that must survive a cache sweep. The
 * audio and video byte caches hold in-flight data referenced by ExoPlayer;
 * sweeping them mid-playback would corrupt reads. Public because callers
 * outside this module (feature/settings' storage areas) must apply the same
 * exclusion set when they sweep `cacheDir`.
 */
val PROTECTED_CACHE_DIRS: Set<String> = setOf(AUDIO_CACHE_DIR_NAME, VIDEO_CACHE_DIR_NAME)

/**
 * The one "delete a directory's contents except a name set; sum sizes"
 * filesystem walk, shared by every cache clearer (this module's
 * `CacheManager` auto-delete sweep on Android, and feature/settings'
 * `AndroidStorageAreas` / `DesktopStorageAreas` clear-cache actuals on
 * Android + desktop). Lives in jvmShared (`java.io`) so both the androidMain
 * and jvmMain consumers reach it.
 *
 * Exclusions are *direct child directory* names only: a file that happens to
 * share an excluded name is still swept/counted, and [dir] itself is never
 * deleted (callers that need the root kept — e.g. a live OkHttp cache
 * directory on desktop — rely on that). A missing or non-directory [dir]
 * sweeps/measures as zero without creating anything.
 */
object CacheSweep {

    /**
     * Deletes the contents of [dir] except child directories named in
     * [excludedNames], returning the number of bytes reclaimed (measured
     * before each deletion).
     */
    fun sweepContents(dir: File, excludedNames: Set<String>): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        var total = 0L
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name in excludedNames) {
                return@forEach // preserve excluded subdirectories
            }
            total += if (child.isDirectory) {
                val sub = directorySize(child)
                child.deleteRecursively()
                sub
            } else {
                val len = child.length()
                child.delete()
                len
            }
        }
        return total
    }

    /**
     * Sums the file lengths under [dir] except child directories named in
     * [excludedNames]. Internal: the only production caller was this
     * module's own sweep accounting; the shared cross-module seam is
     * [sweepContents] + [PROTECTED_CACHE_DIRS].
     */
    internal fun sizeExcluding(dir: File, excludedNames: Set<String>): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        var size = 0L
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory && child.name in excludedNames) return@forEach
            if (child.isDirectory) size += directorySize(child)
            else if (child.isFile) size += child.length()
        }
        return size
    }

    private fun directorySize(dir: File): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        var size = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) size += file.length()
        }
        return size
    }
}
