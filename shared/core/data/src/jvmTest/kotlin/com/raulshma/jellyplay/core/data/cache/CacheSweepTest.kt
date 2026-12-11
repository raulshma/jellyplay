package com.raulshma.jellyplay.core.data.cache

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins the shared cache sweep ([CacheSweep], jvmShared `java.io` — retargeted
 * from the former Robolectric `CacheManagerAudioCacheExclusionTest`, whose
 * subject was the now-deleted dead `CacheManager.clearCache()` /
 * `cacheSizeBytes()` members; the live auto-delete sweep delegates here).
 *
 * Invariants: excluded child directories (the [PROTECTED_CACHE_DIRS] media
 * byte caches by default) survive with their contents, everything else is
 * deleted/counted, the root itself is never deleted, and a missing or
 * non-directory root sweeps/measures as zero without creating anything.
 * Plain temp dirs via `createTempDirectory` (kotlin.test), cleaned up in
 * [tearDown].
 */
class CacheSweepTest {

    private val tempRoots = mutableListOf<File>()

    @AfterTest
    fun tearDown() {
        tempRoots.forEach { it.deleteRecursively() }
    }

    private fun newTempDir(prefix: String): File =
        createTempDirectory(prefix).toFile().also { tempRoots.add(it) }

    @Test
    fun `protected set names the audio and video byte caches`() {
        assertEquals(setOf("audio_cache", "video_cache"), PROTECTED_CACHE_DIRS)
        assertEquals("audio_cache", AUDIO_CACHE_DIR_NAME)
        assertEquals("video_cache", VIDEO_CACHE_DIR_NAME)
    }

    @Test
    fun `sweepContents preserves protected directories and deletes everything else`() {
        val cacheDir = newTempDir("jp-sweep")
        val audioCacheDir = File(cacheDir, AUDIO_CACHE_DIR_NAME).apply { mkdirs() }
        File(audioCacheDir, "track.bin").writeBytes(ByteArray(1024))
        val videoCacheDir = File(cacheDir, VIDEO_CACHE_DIR_NAME).apply { mkdirs() }
        File(videoCacheDir, "segment.bin").writeBytes(ByteArray(2048))
        File(cacheDir, "http_cache.bin").writeBytes(ByteArray(512))
        val strayDir = File(cacheDir, "stray").apply { mkdirs() }
        File(strayDir, "junk.bin").writeBytes(ByteArray(100))

        val reclaimed = CacheSweep.sweepContents(cacheDir, PROTECTED_CACHE_DIRS)

        assertEquals(612L, reclaimed, "only the swept bytes are reported reclaimed")
        assertTrue(cacheDir.isDirectory, "the root itself is never deleted")
        assertTrue(audioCacheDir.exists(), "audio_cache must survive the sweep")
        assertTrue(File(audioCacheDir, "track.bin").exists(), "audio_cache contents must survive")
        assertTrue(videoCacheDir.exists(), "video_cache must survive the sweep")
        assertTrue(File(videoCacheDir, "segment.bin").exists(), "video_cache contents must survive")
        assertFalse(File(cacheDir, "http_cache.bin").exists(), "http_cache should be deleted")
        assertFalse(strayDir.exists(), "unprotected subdirectories should be deleted")
    }

    @Test
    fun `sizeExcluding excludes protected directories`() {
        val cacheDir = newTempDir("jp-sweep-size")
        val audioCacheDir = File(cacheDir, AUDIO_CACHE_DIR_NAME).apply { mkdirs() }
        File(audioCacheDir, "track.bin").writeBytes(ByteArray(2048))
        File(cacheDir, "http_cache.bin").writeBytes(ByteArray(512))
        val subDir = File(cacheDir, "sub").apply { mkdirs() }
        File(subDir, "nested.bin").writeBytes(ByteArray(88))

        // Only http_cache.bin (512) + nested.bin (88) counted; audio_cache excluded.
        assertEquals(600L, CacheSweep.sizeExcluding(cacheDir, PROTECTED_CACHE_DIRS))
    }

    @Test
    fun `empty exclusion set sweeps every child but keeps the root`() {
        // The desktop actual's semantics: no exclusions, root kept for the
        // live OkHttp Cache instance.
        val cacheDir = newTempDir("jp-sweep-all")
        File(cacheDir, "journal").writeBytes(ByteArray(10))
        val responses = File(cacheDir, "responses").apply { mkdirs() }
        File(responses, "body-1").writeBytes(ByteArray(10))

        val reclaimed = CacheSweep.sweepContents(cacheDir, emptySet())

        assertEquals(20L, reclaimed)
        assertTrue(cacheDir.isDirectory, "the root must survive an empty-set sweep")
        assertFalse(File(cacheDir, "journal").exists())
        assertFalse(responses.exists())
    }

    @Test
    fun `custom exclusion set is honoured by both walks`() {
        val cacheDir = newTempDir("jp-sweep-custom")
        val keepDir = File(cacheDir, "keep").apply { mkdirs() }
        File(keepDir, "pinned.bin").writeBytes(ByteArray(300))
        File(cacheDir, "gone.bin").writeBytes(ByteArray(200))

        assertEquals(200L, CacheSweep.sizeExcluding(cacheDir, setOf("keep")))

        CacheSweep.sweepContents(cacheDir, setOf("keep"))

        assertTrue(File(keepDir, "pinned.bin").exists(), "custom-excluded contents must survive")
        assertFalse(File(cacheDir, "gone.bin").exists())
    }

    @Test
    fun `missing or non-directory roots sweep and measure as zero`() {
        val base = newTempDir("jp-sweep-missing")
        val missing = File(base, "not-created")
        val plainFile = File(base, "plain.bin").apply { writeBytes(ByteArray(42)) }

        assertEquals(0L, CacheSweep.sweepContents(missing, PROTECTED_CACHE_DIRS))
        assertEquals(0L, CacheSweep.sizeExcluding(missing, PROTECTED_CACHE_DIRS))
        assertFalse(missing.exists(), "a missing root must not be created")
        assertEquals(0L, CacheSweep.sweepContents(plainFile, PROTECTED_CACHE_DIRS))
        assertEquals(0L, CacheSweep.sizeExcluding(plainFile, PROTECTED_CACHE_DIRS))
        assertTrue(plainFile.exists(), "a non-directory root is left untouched")
    }
}
