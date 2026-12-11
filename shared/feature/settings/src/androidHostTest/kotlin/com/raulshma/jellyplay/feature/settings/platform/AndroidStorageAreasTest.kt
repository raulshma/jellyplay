package com.raulshma.jellyplay.feature.settings.platform

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.raulshma.jellyplay.core.model.ImageCache
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Pins the Android settings clear-cache behaviour: sweeping `cacheDir` from
 * Settings -> Clear cache preserves the protected media byte caches
 * (`audio_cache` / `video_cache` — in-flight ExoPlayer reads, e.g. a
 * background audio session) and the Coil image cache, and deletes everything
 * else. Before the shared [com.raulshma.jellyplay.core.data.cache.CacheSweep]
 * seam this actual excluded only `image_cache`, so a settings clear deleted
 * the media byte caches mid-playback.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AndroidStorageAreasTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test
    fun `clearCache preserves audio video and image caches and deletes other contents`() = runTest {
        val cacheDir = context.cacheDir.apply { mkdirs() }
        val audioCacheDir = File(cacheDir, "audio_cache").apply { mkdirs() }
        File(audioCacheDir, "track.bin").writeBytes(ByteArray(1024))
        val videoCacheDir = File(cacheDir, "video_cache").apply { mkdirs() }
        File(videoCacheDir, "segment.bin").writeBytes(ByteArray(2048))
        val imageCacheDir = File(cacheDir, ImageCache.DIR).apply { mkdirs() }
        File(imageCacheDir, "art.bin").writeBytes(ByteArray(512))
        val junkFile = File(cacheDir, "http_junk.bin").apply { writeBytes(ByteArray(64)) }
        val junkDir = File(cacheDir, "junk_dir").apply { mkdirs() }
        File(junkDir, "junk.bin").writeBytes(ByteArray(32))

        AndroidStorageAreas(context).clearCache()

        assertTrue("audio_cache must survive a settings cache clear", File(audioCacheDir, "track.bin").exists())
        assertTrue("video_cache must survive a settings cache clear", File(videoCacheDir, "segment.bin").exists())
        assertTrue("image_cache must survive a settings cache clear", File(imageCacheDir, "art.bin").exists())
        assertFalse("unprotected files must be deleted", junkFile.exists())
        assertFalse("unprotected subdirectories must be deleted", junkDir.exists())
        assertTrue("the cache root itself must survive", cacheDir.isDirectory)
    }
}
