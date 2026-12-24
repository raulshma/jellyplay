package com.raulshma.jellyplay.core.data.local

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * WebP series-cover cache at `<cacheDir>/local-covers/<seriesId>.webp`
 * (ADR-0027 D8): max edge ≤ 600 px, atomic `.tmp` → `Files.move(REPLACE_EXISTING)`,
 * sized to the cover cache directory (never unbounded memory cache).
 */
class AndroidLocalCoverCache(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : LocalCoverCache {

    private val cacheDir: File by lazy { File(context.cacheDir, COVER_DIR_NAME) }

    override suspend fun storeCover(seriesId: String, fingerprint: String, rawBytes: ByteArray): String? =
        withContext(ioDispatcher) { writeCover(seriesId, rawBytes) }

    override suspend fun deleteCover(seriesId: String) {
        withContext(ioDispatcher) { deleteCoverFiles(seriesId) }
    }

    override suspend fun clearAll() {
        withContext(ioDispatcher) { clearCoverFiles() }
    }

    override suspend fun cacheSizeBytes(): Long = withContext(ioDispatcher) {
        computeCacheSizeBytes()
    }

    override fun coverFilePath(coverCacheKey: String): String? {
        if (coverCacheKey.isBlank() || File(coverCacheKey).name != coverCacheKey) return null
        return File(cacheDir, coverCacheKey).absolutePath
    }

    override suspend fun coverExists(coverCacheKey: String): Boolean = withContext(ioDispatcher) {
        coverCacheKey.isNotBlank() &&
            File(coverCacheKey).name == coverCacheKey &&
            File(cacheDir, coverCacheKey).isFile
    }

    private fun writeCover(seriesId: String, rawBytes: ByteArray): String? = runCatching {
        if (seriesId.isBlank() || rawBytes.isEmpty()) return@runCatching null
        if (!cacheDir.exists() && !cacheDir.mkdirs()) return@runCatching null

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > MAX_EDGE_PX * 2) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, opts) ?: return@runCatching null

        var working = decoded
        val w = working.width
        val h = working.height
        if (max(w, h) > MAX_EDGE_PX) {
            val scale = MAX_EDGE_PX.toFloat() / max(w, h).toFloat()
            val targetW = (w * scale).roundToInt().coerceAtLeast(1)
            val targetH = (h * scale).roundToInt().coerceAtLeast(1)
            val scaled = Bitmap.createScaledBitmap(working, targetW, targetH, true)
            if (scaled !== working) {
                if (!working.isRecycled) working.recycle()
                working = scaled
            }
        }

        val target = File(cacheDir, "$seriesId$COVER_EXT")
        val tmp = File(cacheDir, "$seriesId$TMP_EXT")
        try {
            FileOutputStream(tmp).use { out ->
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    @Suppress("DEPRECATION")
                    Bitmap.CompressFormat.WEBP
                }
                if (!working.compress(format, WEBP_QUALITY, out)) return@runCatching null
                out.fd.sync()
            }
            moveAtomically(tmp, target)
            target.name
        } finally {
            if (tmp.exists()) runCatching { tmp.delete() }
            if (!working.isRecycled) working.recycle()
        }
    }.getOrNull()

    private fun deleteCoverFiles(seriesId: String) {
        runCatching {
            File(cacheDir, "$seriesId$COVER_EXT").delete()
            File(cacheDir, "$seriesId$TMP_EXT").delete()
        }
    }

    private fun clearCoverFiles() {
        runCatching {
            cacheDir.listFiles()?.forEach { file -> runCatching { file.delete() } }
        }
    }

    private fun computeCacheSizeBytes(): Long = runCatching {
        cacheDir.listFiles()?.sumOf { file -> if (file.isFile) file.length() else 0L } ?: 0L
    }.getOrDefault(0L)

    private fun moveAtomically(tmp: File, target: File) {
        runCatching {
            Files.move(
                tmp.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.getOrElse {
            if (target.exists()) target.delete()
            check(tmp.renameTo(target)) { "Failed to promote cover temp file" }
        }
    }

    private companion object {
        const val COVER_DIR_NAME = "local-covers"
        const val COVER_EXT = ".webp"
        const val TMP_EXT = ".webp.tmp"
        const val MAX_EDGE_PX = 600
        const val WEBP_QUALITY = 85
    }
}
