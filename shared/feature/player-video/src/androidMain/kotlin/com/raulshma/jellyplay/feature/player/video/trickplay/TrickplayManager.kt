package com.raulshma.jellyplay.feature.player.video.trickplay

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.collection.LruCache
import com.raulshma.jellyplay.core.concurrency.TaskBundle
import com.raulshma.jellyplay.core.data.repository.PlaybackRepository
import com.raulshma.jellyplay.core.model.TrickplayInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap

private const val PRELOAD = "TrickplayManager.preload"

class TrickplayManager(
    private val playbackRepository: PlaybackRepository,
    lowRamDevice: Boolean = false,
) : TrickplayController {

    private val maxThumbnailCacheBytes = if (lowRamDevice) LOW_RAM_THUMBNAIL_BYTES else MAX_THUMBNAIL_CACHE_BYTES
    private val maxSpriteSheetCacheBytes = if (lowRamDevice) LOW_RAM_SPRITE_SHEET_BYTES else MAX_SPRITE_SHEET_CACHE_BYTES

    private fun obtainTileBitmap(width: Int, height: Int): Bitmap {
        // NOTE: a bitmap pool previously fed by thumbnailCache.entryRemoved
        // was removed to fix the recycle-vs-Compose-use race and the
        // non-thread-safe ArrayDeque access. Thumbnails handed to the
        // UI are now dropped (never recycled) on eviction and left for GC.
        return Bitmap.createBitmap(width, height, Bitmap.Config.RGB_565)
    }

    private val thumbnailCache = object : LruCache<Int, Bitmap>((maxThumbnailCacheBytes / 1024).toInt()) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.allocationByteCount / 1024
        override fun entryRemoved(evictedBySize: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
            // Intentionally do NOT recycle. Thumbnails returned from
            // [getThumbnail] are held directly by TrickplayOverlay's
            // `remember(bitmap) { bitmap?.asImageBitmap() }`. Recycling an
            // evicted entry here used to race with Compose's draw pass and
            // threw IllegalStateException ("Cannot draw a recycled bitmap").
            // Let GC reclaim bitmaps once no caller (cache or UI) holds them.
        }
    }
    private val spriteSheetCache = object : LruCache<Int, Bitmap>((maxSpriteSheetCacheBytes / 1024).toInt()) {
        override fun sizeOf(key: Int, value: Bitmap): Int = value.allocationByteCount / 1024
        override fun entryRemoved(evictedBySize: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
            // Do NOT recycle sprite sheets here. extractTile /
            // extractTileRange / preloadNeighborTiles capture the sheet in a
            // local var on Dispatchers.Default and draw from it via Canvas;
            // a concurrent put() (which triggers this callback) would recycle
            // the bitmap out from under an in-progress draw, throwing
            // "Cannot draw a recycled bitmap". Matches the thumbnailCache
            // policy above. Let GC reclaim bitmaps.
        }
    }
    private val sheetMutexes = ConcurrentHashMap<Int, Mutex>()

    // `var` so [clear] can cancel the supervisor and its orphaned children
    // (fire-and-forget `scope.launch { persistDirectory…writeBytes }` and any
    // outstanding `preloadJob`). Without this the supervisor and pending IO
    // outlive `clear()` — the manager is held as a VM field so dies with the
    // VM, but per-item `clear()` on item switch leaked work from the previous
    // item. Recreated lazily, only when inactive (mirrors the engineScope
    // law in BasePlayerEngine: a cancelled scope is replaced before reuse).
    private var scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // The one preload slot: cancel-and-replace in [schedulePreload], cancelled
    // with the rest of the item state in [clear]. Recreated together with the
    // scope there; confined to the caller's thread like the plain var it
    // replaces.
    private var preloadTasks = TaskBundle(scope)
    private var info: TrickplayInfo? = null
    private var itemId: String? = null
    private var localCacheDir: File? = null
    private var persistDir: File? = null

    override fun initialize(itemId: String, trickplayInfo: TrickplayInfo) {
        clear()
        this.itemId = itemId
        this.info = trickplayInfo
        this.localCacheDir = null
        this.persistDir = null
        prefetchInitial(trickplayInfo)
    }

    override fun initializeWithCache(itemId: String, trickplayInfo: TrickplayInfo, cacheDir: File) {
        clear()
        this.itemId = itemId
        this.info = trickplayInfo
        this.localCacheDir = null
        this.persistDir = cacheDir
        prefetchInitial(trickplayInfo)
    }

    override fun initializeLocal(itemId: String, trickplayInfo: TrickplayInfo, cacheDir: File) {
        clear()
        this.itemId = itemId
        this.info = trickplayInfo
        this.localCacheDir = cacheDir
        prefetchInitial(trickplayInfo)
    }

    private fun prefetchInitial(trickplayInfo: TrickplayInfo) {
        val id = itemId ?: return
        scope.launch {
            loadSpriteSheet(id, 0, trickplayInfo) ?: return@launch
        }
    }

    override suspend fun getThumbnail(positionMs: Long): Bitmap? {
        val currentInfo = info ?: return null
        val id = itemId ?: return null

        // Guard against malformed TrickplayInfo (interval/tileWidth/tileHeight
        // == 0 from a stale meta.json or bad server payload). Division by zero
        // below would otherwise throw ArithmeticException on every seek.
        val interval = currentInfo.interval.coerceAtLeast(1)
        val tileWidth = currentInfo.tileWidth.coerceAtLeast(1)
        val tileHeight = currentInfo.tileHeight.coerceAtLeast(1)

        val thumbnailIndex = (positionMs / interval.toLong()).toInt()
            .coerceIn(0, currentInfo.thumbnailCount - 1)

        thumbnailCache.get(thumbnailIndex)?.let { return it }

        return withContext(Dispatchers.Default) {
            // clear()/initialize() for a different item may have run while
            // we were waiting for this dispatcher. Bail before decoding so we
            // don't write item N's tiles into item N+1's cache.
            if (itemId != id) return@withContext null
            try {
                val thumbnailsPerSheet = tileWidth * tileHeight
                val sheetIndex = thumbnailIndex / thumbnailsPerSheet

                val sheet = spriteSheetCache.get(sheetIndex)
                    ?: loadSpriteSheet(id, sheetIndex, currentInfo)
                    ?: return@withContext null

                val result = extractTile(sheet, thumbnailIndex, currentInfo)
                // Re-check after the (potentially suspending) decode —
                // item may have switched while we were waiting on I/O.
                if (result != null && itemId == id) {
                    thumbnailCache.put(thumbnailIndex, result)
                }

                schedulePreload(id, thumbnailIndex, sheetIndex, currentInfo)

                result
            } catch (_: Exception) {
                null
            }
        }
    }

    private fun extractTile(
        sheet: Bitmap,
        thumbnailIndex: Int,
        trickplayInfo: TrickplayInfo,
    ): Bitmap? {
        val thumbnailsPerSheet = trickplayInfo.tileWidth * trickplayInfo.tileHeight
        val sheetStartIndex = (thumbnailIndex / thumbnailsPerSheet) * thumbnailsPerSheet
        val tileIndex = thumbnailIndex - sheetStartIndex
        val tileCol = tileIndex % trickplayInfo.tileWidth
        val tileRow = tileIndex / trickplayInfo.tileWidth
        val offsetX = tileCol * trickplayInfo.width
        val offsetY = tileRow * trickplayInfo.height
        return try {
            val tile = obtainTileBitmap(trickplayInfo.width, trickplayInfo.height)
            val canvas = android.graphics.Canvas(tile)
            canvas.drawBitmap(sheet, android.graphics.Rect(offsetX, offsetY, offsetX + trickplayInfo.width, offsetY + trickplayInfo.height), android.graphics.Rect(0, 0, trickplayInfo.width, trickplayInfo.height), null)
            tile
        } catch (_: Exception) {
            null
        }
    }

    private fun extractTileRange(
        sheet: Bitmap,
        sheetIndex: Int,
        centerTileIndex: Int,
        range: Int,
        trickplayInfo: TrickplayInfo,
    ) {
        val thumbnailsPerSheet = trickplayInfo.tileWidth * trickplayInfo.tileHeight
        val startIndex = sheetIndex * thumbnailsPerSheet
        val localCenter = centerTileIndex - startIndex
        val localMin = (localCenter - range).coerceAtLeast(0)
        val localMax = (localCenter + range).coerceAtMost(thumbnailsPerSheet - 1)
        val w = trickplayInfo.width
        val h = trickplayInfo.height

        for (localIdx in localMin..localMax) {
            val globalIndex = startIndex + localIdx
            if (thumbnailCache.get(globalIndex) != null) continue
            val col = localIdx % trickplayInfo.tileWidth
            val row = localIdx / trickplayInfo.tileWidth
            try {
                val tile = obtainTileBitmap(w, h)
                val canvas = android.graphics.Canvas(tile)
                canvas.drawBitmap(sheet, android.graphics.Rect(col * w, row * h, col * w + w, row * h + h), android.graphics.Rect(0, 0, w, h), null)
                thumbnailCache.put(globalIndex, tile)
            } catch (_: Exception) { }
        }
    }

    private fun schedulePreload(
        id: String,
        currentIndex: Int,
        currentSheetIndex: Int,
        trickplayInfo: TrickplayInfo,
    ) {
        preloadTasks.replace(PRELOAD) {
            scope.launch {
                val currentSheet = spriteSheetCache.get(currentSheetIndex)
                if (currentSheet != null) {
                    extractTileRange(currentSheet, currentSheetIndex, currentIndex, PREFETCH_TILE_RANGE, trickplayInfo)
                }
                preloadAdjacentSheets(id, currentSheetIndex, trickplayInfo)
                preloadNeighborTiles(id, currentIndex, trickplayInfo)
            }
        }
    }

    private suspend fun preloadAdjacentSheets(
        id: String,
        currentSheetIndex: Int,
        trickplayInfo: TrickplayInfo,
    ) {
        val totalSheets = (trickplayInfo.thumbnailCount + trickplayInfo.tileWidth * trickplayInfo.tileHeight - 1) /
            (trickplayInfo.tileWidth * trickplayInfo.tileHeight)

        for (offset in 1..ADJACENT_SHEET_PRELOAD_COUNT) {
            for (sheetIdx in listOf(currentSheetIndex + offset, currentSheetIndex - offset)) {
                if (sheetIdx < 0 || sheetIdx >= totalSheets) continue
                if (spriteSheetCache.get(sheetIdx) != null) continue

                withTimeoutOrNull(SHEET_PRELOAD_TIMEOUT_MS) {
                    loadSpriteSheet(id, sheetIdx, trickplayInfo)
                }
            }
        }
    }

    private suspend fun preloadNeighborTiles(
        id: String,
        currentIndex: Int,
        trickplayInfo: TrickplayInfo,
    ) {
        val minIndex = (currentIndex - PRELOAD_NEIGHBOR_COUNT).coerceAtLeast(0)
        val maxIndex = (currentIndex + PRELOAD_NEIGHBOR_COUNT).coerceAtMost(trickplayInfo.thumbnailCount - 1)
        val thumbnailsPerSheet = trickplayInfo.tileWidth * trickplayInfo.tileHeight

        for (i in minIndex..maxIndex) {
            if (thumbnailCache.get(i) != null) continue

            val sheetIndex = i / thumbnailsPerSheet
            val sheet = spriteSheetCache.get(sheetIndex)
                ?: continue

            extractTile(sheet, i, trickplayInfo)?.let { tile ->
                thumbnailCache.put(i, tile)
            }
        }
    }

    private suspend fun loadSpriteSheet(
        id: String,
        sheetIndex: Int,
        trickplayInfo: TrickplayInfo,
    ): Bitmap? {
        val mutex = sheetMutexes.getOrPut(sheetIndex) { Mutex() }
        return mutex.withLock {
            spriteSheetCache.get(sheetIndex)?.let { return@withLock it }
            withContext(Dispatchers.IO) {
                val persistDirectory = persistDir
                val existingFile = (localCacheDir ?: persistDirectory)?.let {
                    File(it, "trickplay_${sheetIndex}.jpg")
                }
                if (existingFile != null && existingFile.exists()) {
                    // Decode directly from a stream so the compressed JPEG bytes
                    // never sit in heap alongside the decoded bitmap (which can
                    // reach MAX_SPRITE_SHEET_PIXELS × 2 bytes). A single
                    // FileInputStream is fed to BitmapFactory; the file pages in
                    // from disk instead of doubling the heap footprint.
                    FileInputStream(existingFile).use { fis ->
                        decodeSpriteSheetSafelyFromStream(fis, trickplayInfo)
                    }
                } else {
                    val fetched = playbackRepository.getTrickplayTileImage(id, trickplayInfo.width, sheetIndex)
                        ?: return@withContext null
                    if (persistDirectory != null) {
                        scope.launch(Dispatchers.IO) {
                            try {
                                persistDirectory.mkdirs()
                                File(persistDirectory, "trickplay_${sheetIndex}.jpg").writeBytes(fetched)
                            } catch (_: Exception) { }
                        }
                    }
                    decodeSpriteSheetSafely(fetched, trickplayInfo)
                }
            }.also { bitmap ->
                if (bitmap != null) {
                    spriteSheetCache.put(sheetIndex, bitmap)
                }
            }
        }
    }

    /**
     * Decodes a sprite-sheet JPEG with an explicit OOM guard. A malicious or
     * truncated payload can otherwise force [BitmapFactory.decodeByteArray]
     * to allocate a multi-GB bitmap; `OutOfMemoryError` extends `Error`, not
     * `Exception`, so the callers' `catch (_: Exception)` would not catch it
     * and the process would crash. We bounds-check first (rejecting anything
     * beyond 2x the expected sheet dimensions or an absolute pixel ceiling)
     * and catch [Throwable] as a last line of defence. No downsampling is
     * applied because [extractTile] assumes full-resolution sheets.
     */
    private fun decodeSpriteSheetSafely(data: ByteArray, trickplayInfo: TrickplayInfo): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        if (!isWithinBounds(bounds, trickplayInfo)) return null

        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
            inMutable = false
        }
        return try {
            BitmapFactory.decodeByteArray(data, 0, data.size, options)
        } catch (t: Throwable) {
            null
        }
    }

    /**
     * Stream-based twin of [decodeSpriteSheetSafely] for the local-cache path.
     * Decoding from an [InputStream] avoids holding the full compressed JPEG
     * [ByteArray] in heap alongside the decoded bitmap. Uses a marked stream
     * so the bounds-check pass can rewind before the real decode.
     */
    private fun decodeSpriteSheetSafelyFromStream(stream: InputStream, trickplayInfo: TrickplayInfo): Bitmap? {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            if (stream is FileInputStream) {
                // Rewind via FileChannel position(0) between the bounds pass and
                // real decode — zero intermediate byte[] buffer allocation.
                BitmapFactory.decodeStream(stream, null, bounds)
                if (!isWithinBounds(bounds, trickplayInfo)) return null
                stream.channel.position(0L)
                val options = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                    inMutable = false
                }
                BitmapFactory.decodeStream(stream, null, options)
            } else {
                val marked = if (stream.markSupported()) stream else BufferedInputStream(stream, FALLBACK_MARK_READLIMIT)
                marked.mark(FALLBACK_MARK_READLIMIT)
                BitmapFactory.decodeStream(marked, null, bounds)
                if (!isWithinBounds(bounds, trickplayInfo)) return null
                marked.reset()
                val options = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                    inMutable = false
                }
                BitmapFactory.decodeStream(marked, null, options)
            }
        } catch (t: Throwable) {
            null
        }
    }

    private fun isWithinBounds(bounds: BitmapFactory.Options, trickplayInfo: TrickplayInfo): Boolean {
        val expectedWidth = trickplayInfo.width * trickplayInfo.tileWidth
        val expectedHeight = trickplayInfo.height * trickplayInfo.tileHeight
        val widthCap = expectedWidth.coerceAtLeast(1) * 2
        val heightCap = expectedHeight.coerceAtLeast(1) * 2
        if (bounds.outWidth > widthCap || bounds.outHeight > heightCap) return false
        if (bounds.outWidth.toLong() * bounds.outHeight.toLong() > MAX_SPRITE_SHEET_PIXELS) return false
        return true
    }

    override fun clear() {
        preloadTasks.cancel(PRELOAD)

        thumbnailCache.evictAll()
        spriteSheetCache.evictAll()

        info = null
        itemId = null
        localCacheDir = null
        persistDir = null
        sheetMutexes.clear()

        // Cancel the supervisor and any in-flight children (preload, persist
        // writes) so work from the previous item does not leak into the next
        // session. A fresh scope is created for the next [initialize] call.
        // Guarded because clear() is idempotent and may be invoked twice
        // (once per initialize, once on VM release).
        if (scope.isActive) {
            scope.cancel()
        }
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        preloadTasks = TaskBundle(scope)
    }

    companion object {
        private const val MAX_THUMBNAIL_CACHE_BYTES = 24 * 1024 * 1024L
        private const val MAX_SPRITE_SHEET_CACHE_BYTES = 96 * 1024 * 1024L
        private const val LOW_RAM_THUMBNAIL_BYTES = 12 * 1024 * 1024L
        private const val LOW_RAM_SPRITE_SHEET_BYTES = 48 * 1024 * 1024L
        private const val PRELOAD_NEIGHBOR_COUNT = 5
        private const val PREFETCH_TILE_RANGE = 10
        private const val ADJACENT_SHEET_PRELOAD_COUNT = 1
        private const val SHEET_PRELOAD_TIMEOUT_MS = 3000L
        // Absolute pixel backstop for sprite-sheet decoding, guarding against
        // pathological payloads even when reported tile dimensions are huge.
        // ~40 MP fits well within the RGB_565 sprite-sheet cache budget.
        private const val MAX_SPRITE_SHEET_PIXELS = 40_000_000L
        // Fallback mark limit for non-FileInputStream callers (64 KB covers
        // JPEG SOF headers for inJustDecodeBounds = true).
        private const val FALLBACK_MARK_READLIMIT = 64 * 1024
    }
}
