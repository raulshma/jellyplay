package com.raulshma.jellyplay.feature.book

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalArchiveExtractionCacheControl
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App-cache store for fully extracted CBT / CB7 chapters (ADR-0027 D4).
 *
 * Layout:
 * - `<rootDir>/<slotKey>/` where `slotKey = sha256("$key|$fingerprint").take(24)`.
 * - Flat numbered page files (`00000.jpg`, `00001.webp`, …) — never archive
 *   entry names on disk, so zip-slip (`../evil.jpg`), nested directories and
 *   Unicode/path-length limits cannot touch the filesystem layout.
 * - Optional `comicinfo.xml` (root `ComicInfo.xml` bytes).
 * - `manifest.json` (`originalNames` aligned 1:1 with `fileNames`, plus
 *   `hasComicInfo`) and an empty `.complete` marker written last.
 *
 * Atomic write protocol: [beginWrite] stages into `<slotKey>.tmp/`;
 * [WriteSession.promote] writes manifest + `.complete` inside `.tmp` and moves
 * the directory to `<slotKey>` (or discards `.tmp` if an equivalent complete
 * slot already won a race). Failures call [WriteSession.abort] which deletes
 * only `.tmp`.
 *
 * Pinning: every open handle (`openExisting` / `promote`) increments a
 * per-slot pin count released by [ExtractionHandle.close]. Pruning and
 * [clearAllBlocking] never delete pinned slots — an open chapter survives
 * eviction pressure and cache clears, even if pinned bytes exceed [maxBytes].
 * This class never locks files or reads archive bytes on page reads.
 */
class ArchiveExtractionCache(
    val rootDir: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    /** Per-entry extraction ceiling; rejected before any bytes hit disk. */
    private val maxEntryBytes: Long = DEFAULT_MAX_ENTRY_BYTES,
    /** Per-session staged byte ceiling; distinct from the [maxBytes] eviction target. */
    private val maxSessionBytes: Long = DEFAULT_MAX_SESSION_BYTES,
) : LocalArchiveExtractionCacheControl {

    private val stateLock = Any()
    private val pruneLock = Any()
    private val activePins = ConcurrentHashMap<String, AtomicInteger>()
    private val slotLocks = ConcurrentHashMap<String, Any>()

    /** Slot dirs claimed for out-of-lock eviction; guarded by [stateLock]. Blocks new pins until delete finishes. */
    private val evictingSlots = HashSet<String>()

    class ExtractionManifest(
        val originalNames: List<String>,
        val fileNames: List<String>,
        val hasComicInfo: Boolean,
    )

    class ExtractionHandle internal constructor(
        val directory: File,
        val manifest: ExtractionManifest,
        private val onRelease: () -> Unit,
    ) : AutoCloseable {
        private val released = AtomicBoolean(false)

        val pageCount: Int get() = manifest.fileNames.size

        fun pageFile(pageIndex: Int): File? =
            manifest.fileNames.getOrNull(pageIndex)?.let { File(directory, it) }

        override fun close() {
            if (released.compareAndSet(false, true)) onRelease()
        }
    }

    class WriteSession internal constructor(
        internal val slotKey: String,
        val tmpDir: File,
        private val cache: ArchiveExtractionCache,
    ) {
        private var partCounter = 0
        private val stagedImages = ArrayList<Pair<String, File>>()
        private var stagedBytes = 0L
        private var comicInfoWritten = false
        private val finished = AtomicBoolean(false)

        fun hasComicInfo(): Boolean = comicInfoWritten

        /**
         * Copies one image entry into a temporary part file in `.tmp` and
         * records it for the post-pass natural sort. Enforces per-entry and
         * per-session safety limits before touching disk. Returns false on
         * limit rejection, short read, or I/O failure (caller aborts the
         * session).
         */
        fun addImage(originalName: String, input: InputStream, expectedSize: Long): Boolean {
            if (finished.get() || expectedSize < 0L) return false
            if (expectedSize > cache.maxEntryBytes) return false
            val sessionLimit = cache.maxSessionBytes
            if (stagedBytes > sessionLimit - expectedSize) return false
            val partFile = File(tmpDir, "part_${partCounter++}.${safeExtension(originalName)}")
            return try {
                var written = 0L
                partFile.outputStream().buffered().use { out ->
                    val buffer = ByteArray(COPY_BUFFER_BYTES)
                    while (written < expectedSize) {
                        val toRead = minOf(buffer.size.toLong(), expectedSize - written).toInt()
                        val read = input.read(buffer, 0, toRead)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        written += read
                    }
                }
                if (written != expectedSize) {
                    partFile.delete()
                    return false
                }
                stagedBytes += written
                stagedImages.add(originalName to partFile)
                true
            } catch (_: IOException) {
                partFile.delete()
                false
            } catch (_: SecurityException) {
                partFile.delete()
                false
            }
        }

        fun addImageBytes(originalName: String, bytes: ByteArray): Boolean =
            addImage(originalName, ByteArrayInputStream(bytes), bytes.size.toLong())

        /** Writes root `ComicInfo.xml` (≤ [MAX_COMIC_INFO_BYTES]); first one wins; oversized XML is skipped. */
        fun addComicInfo(input: InputStream, expectedSize: Long): Boolean {
            if (finished.get() || comicInfoWritten) return true
            if (expectedSize < 0L || expectedSize > MAX_COMIC_INFO_BYTES) return true
            return try {
                val bytes = ByteArray(expectedSize.toInt())
                var offset = 0
                while (offset < bytes.size) {
                    val read = input.read(bytes, offset, bytes.size - offset)
                    if (read < 0) return false
                    offset += read
                }
                File(tmpDir, COMIC_INFO_FILE).writeBytes(bytes)
                comicInfoWritten = true
                true
            } catch (_: IOException) {
                false
            } catch (_: SecurityException) {
                false
            }
        }

        /** Sorts staged images naturally, renames them to flat numbered names, writes manifest + `.complete`, promotes atomically. */
        fun promote(): ExtractionHandle {
            if (!finished.compareAndSet(false, true)) throw IOException("Extraction session already finished")
            try {
                val sorted = stagedImages.sortedWith { a, b -> ComicArchiveDocument.naturalCompare(a.first, b.first) }
                val width = maxOf(PAGE_NUMBER_MIN_WIDTH, sorted.size.toString().length)
                val originalNames = ArrayList<String>(sorted.size)
                val fileNames = ArrayList<String>(sorted.size)
                sorted.forEachIndexed { index, (originalName, partFile) ->
                    val targetName = index.toString().padStart(width, '0') + "." + partFile.extension
                    val target = File(tmpDir, targetName)
                    if (!partFile.renameTo(target)) {
                        throw IOException("Failed to stage extracted page $index")
                    }
                    originalNames.add(originalName)
                    fileNames.add(targetName)
                }
                val manifest = ExtractionManifest(originalNames, fileNames, comicInfoWritten)
                File(tmpDir, MANIFEST_FILE).writeText(ManifestJson.encode(manifest), Charsets.UTF_8)
                File(tmpDir, COMPLETE_MARKER).writeBytes(ByteArray(0))
                return cache.promoteSlot(slotKey, tmpDir, manifest)
            } catch (t: Throwable) {
                runCatching { tmpDir.deleteRecursively() }
                throw t
            }
        }

        fun abort() {
            if (finished.getAndSet(true)) {
                runCatching { tmpDir.deleteRecursively() }
                return
            }
            runCatching { tmpDir.deleteRecursively() }
        }
    }

    /** Runs [block] under the per-slot extraction lock so two concurrent opens never extract the same slot twice. */
    fun <T> withExtractionLock(key: String, fingerprint: String, block: () -> T): T {
        val slotKey = slotKeyFor(key, fingerprint)
        val lock = slotLocks.computeIfAbsent(slotKey) { Any() }
        return synchronized(lock) { block() }
    }

    /** Opens an already-promoted complete slot, touching its mtime and pinning it against eviction until closed. */
    fun openExisting(key: String, fingerprint: String): ExtractionHandle? {
        val slotKey = slotKeyFor(key, fingerprint)
        val slotDir = File(rootDir, slotKey)
        synchronized(stateLock) {
            if (slotKey in evictingSlots) return null
            val manifest = loadValidManifestLocked(slotDir) ?: return null
            slotDir.setLastModified(System.currentTimeMillis())
            return pinLocked(slotKey, slotDir, manifest)
        }
    }

    /** Creates a fresh `.tmp` staging directory for `key`/`fingerprint`; any orphan `.tmp` from a prior crash is wiped first. */
    fun beginWrite(key: String, fingerprint: String): WriteSession {
        val slotKey = slotKeyFor(key, fingerprint)
        val tmpDir = File(rootDir, "$slotKey$TMP_SUFFIX")
        synchronized(stateLock) {
            if (!rootDir.exists() && !rootDir.mkdirs()) throw IOException("Cannot create extraction cache root")
            if (tmpDir.exists() && !tmpDir.deleteRecursively()) throw IOException("Cannot clear stale extraction temp dir")
            if (!tmpDir.mkdirs()) throw IOException("Cannot create extraction temp dir")
            tmpDir.setLastModified(System.currentTimeMillis())
        }
        return WriteSession(slotKey, tmpDir, this)
    }

    fun abort(session: WriteSession) {
        session.abort()
    }

    override suspend fun clearAll(): Unit = withContext(ioDispatcher) { clearAllBlocking() }

    override suspend fun cacheSizeBytes(): Long = withContext(ioDispatcher) { cacheSizeBytesBlocking() }

    fun clearAllBlocking() {
        synchronized(pruneLock) {
            val children = rootDir.listFiles() ?: return
            for (child in children) {
                if (!child.isDirectory) continue
                if (child.name.endsWith(TMP_SUFFIX)) {
                    child.deleteRecursively()
                    continue
                }
                val claimed = synchronized(stateLock) {
                    if ((activePins[child.name]?.get() ?: 0) > 0 || !evictingSlots.add(child.name)) {
                        false
                    } else {
                        true
                    }
                }
                if (claimed) {
                    try {
                        child.deleteRecursively()
                    } finally {
                        synchronized(stateLock) { evictingSlots.remove(child.name) }
                    }
                }
            }
        }
    }

    fun cacheSizeBytesBlocking(): Long = dirSizeBytes(rootDir)

    private fun pinLocked(slotKey: String, slotDir: File, manifest: ExtractionManifest): ExtractionHandle {
        activePins.compute(slotKey) { _, existing -> AtomicInteger((existing?.get() ?: 0) + 1) }
        return ExtractionHandle(slotDir, manifest) { releasePin(slotKey) }
    }

    private fun releasePin(slotKey: String) {
        val shouldPrune = synchronized(stateLock) {
            var prune = false
            activePins.compute(slotKey) { _, existing ->
                val remaining = (existing?.get() ?: 1) - 1
                if (remaining <= 0) {
                    prune = true
                    null
                } else {
                    AtomicInteger(remaining)
                }
            }
            prune
        }
        // Close() can run on the main thread (reload/teardown), so budget cleanup
        // hops to the injected I/O dispatcher; NonCancellable keeps the fire-and-
        // forget prune alive even when captured from a cancelled scope.
        if (shouldPrune) {
            CoroutineScope(ioDispatcher + NonCancellable).launch {
                runCatchingRethrowingCancellation { prune(protectedSlot = null) }.getOrNull()
            }
        }
    }

    private fun promoteSlot(slotKey: String, tmpDir: File, manifest: ExtractionManifest): ExtractionHandle {
        val slotDir = File(rootDir, slotKey)
        val handle = try {
            synchronized(pruneLock) {
                synchronized(stateLock) {
                    if (!rootDir.exists()) rootDir.mkdirs()
                    val existing = loadValidManifestLocked(slotDir)
                    if (existing != null) {
                        tmpDir.deleteRecursively()
                        slotDir.setLastModified(System.currentTimeMillis())
                        pinLocked(slotKey, slotDir, existing)
                    } else {
                        if (slotDir.exists()) slotDir.deleteRecursively()
                        moveDir(tmpDir, slotDir)
                        slotDir.setLastModified(System.currentTimeMillis())
                        pinLocked(slotKey, slotDir, manifest)
                    }
                }
            }
        } catch (t: Throwable) {
            tmpDir.deleteRecursively()
            throw t
        }
        prune(protectedSlot = slotKey)
        return handle
    }

    private fun loadValidManifestLocked(slotDir: File): ExtractionManifest? {
        if (!File(slotDir, COMPLETE_MARKER).isFile) return null
        val manifestFile = File(slotDir, MANIFEST_FILE)
        if (!manifestFile.isFile || manifestFile.length() > MAX_MANIFEST_BYTES) return null
        val manifest = try {
            ManifestJson.decode(manifestFile.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        } ?: return null
        if (manifest.fileNames.isEmpty()) return null
        for (name in manifest.fileNames) {
            if (name.isBlank() || '/' in name || '\\' in name || name == "." || name == "..") return null
            if (!File(slotDir, name).isFile) return null
        }
        return manifest
    }

    /**
     * Evicts oldest unpinned complete slots until total bytes ≤ [maxBytes]; never evicts
     * pinned or [protectedSlot] slots. Recursive size/delete I/O runs outside [stateLock]:
     * candidates are claimed atomically in [evictingSlots] so two prunes cannot delete the
     * same dir and `openExisting` cannot pin a slot mid-delete. [promoteSlot] and [clearAllBlocking]
     * also hold [pruneLock], so promotion cannot race an in-progress slot deletion.
     */
    private fun prune(protectedSlot: String?) {
        synchronized(pruneLock) {
            val children = rootDir.listFiles() ?: return
            val now = System.currentTimeMillis()
            var total = 0L
            val candidates = ArrayList<SlotUsage>()
            val staleTmpSizes = ArrayList<Pair<File, Long>>()
            for (child in children) {
                if (child.isFile) {
                    total += child.length()
                    continue
                }
                if (!child.isDirectory) continue
                val size = dirSizeBytes(child)
                if (child.name.endsWith(TMP_SUFFIX)) {
                    total += size
                    if (now - child.lastModified() > STALE_TMP_MS) staleTmpSizes.add(child to size)
                    continue
                }
                total += size
                candidates.add(SlotUsage(child, child.name, child.lastModified(), size))
            }
            for ((tmpDir, size) in staleTmpSizes) {
                if (tmpDir.deleteRecursively()) total -= size
            }
            if (total <= maxBytes) return
            candidates.sortBy { it.lastModified }
            for (candidate in candidates) {
                if (total <= maxBytes) break
                if (candidate.slotKey == protectedSlot) continue
                val claimed = synchronized(stateLock) {
                    if (candidate.slotKey == protectedSlot ||
                        (activePins[candidate.slotKey]?.get() ?: 0) > 0 ||
                        !evictingSlots.add(candidate.slotKey)
                    ) {
                        false
                    } else {
                        true
                    }
                }
                if (!claimed) continue
                try {
                    candidate.dir.deleteRecursively()
                    total -= (candidate.sizeBytes - dirSizeBytes(candidate.dir)).coerceAtLeast(0L)
                } finally {
                    synchronized(stateLock) { evictingSlots.remove(candidate.slotKey) }
                }
            }
        }
    }

    private data class SlotUsage(
        val dir: File,
        val slotKey: String,
        val lastModified: Long,
        val sizeBytes: Long,
    )

    private fun moveDir(src: File, dst: File) {
        try {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.ATOMIC_MOVE)
            return
        } catch (_: IOException) {
        } catch (_: SecurityException) {
        } catch (_: UnsupportedOperationException) {
        }
        try {
            Files.move(src.toPath(), dst.toPath(), StandardCopyOption.REPLACE_EXISTING)
            return
        } catch (_: IOException) {
        } catch (_: SecurityException) {
        }
        if (!src.renameTo(dst)) {
            src.copyRecursively(dst, overwrite = true)
            src.deleteRecursively()
        }
    }

    companion object {
        /**
         * Extension for a staged part file, chosen ONLY from a fixed literal
         * set — never a substring carved out of the archive entry name. The
         * staged file name is an internal temp name (the manifest keeps the
         * original entry name separately); breaking the data flow from an
         * untrusted entry name to the filesystem path also closes the
         * archive-extraction trail into `partFile.outputStream()`/`delete()`.
         */
        private fun safeExtension(originalName: String): String {
            val ext = originalName.substringAfterLast('.', "").lowercase()
            return when (ext) {
                "jpg" -> "jpg"
                "jpeg" -> "jpeg"
                "png" -> "png"
                "gif" -> "gif"
                "bmp" -> "bmp"
                "webp" -> "webp"
                else -> "img"
            }
        }

        const val DEFAULT_MAX_BYTES: Long = 512L * 1024L * 1024L
        const val DEFAULT_MAX_ENTRY_BYTES: Long = 64L * 1024L * 1024L
        const val DEFAULT_MAX_SESSION_BYTES: Long = 1024L * 1024L * 1024L
        const val MAX_COMIC_INFO_BYTES: Long = 4L * 1024L * 1024L
        internal const val COMIC_INFO_FILE: String = "comicinfo.xml"
        internal const val MANIFEST_FILE: String = "manifest.json"
        internal const val COMPLETE_MARKER: String = ".complete"
        private const val TMP_SUFFIX = ".tmp"
        private const val SLOT_HEX_LEN = 24
        private const val PAGE_NUMBER_MIN_WIDTH = 5
        private const val COPY_BUFFER_BYTES = 64 * 1024
        private const val STALE_TMP_MS = 60L * 60L * 1000L
        private const val MAX_MANIFEST_BYTES = 64L * 1024L * 1024L
        private const val HEX_CHARS = "0123456789abcdef"

        fun slotKeyFor(key: String, fingerprint: String): String =
            sha256Hex("$key|$fingerprint").take(SLOT_HEX_LEN)

        private fun sha256Hex(text: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            return buildString(digest.size * 2) {
                for (b in digest) {
                    val v = b.toInt() and 0xFF
                    append(HEX_CHARS[v ushr 4])
                    append(HEX_CHARS[v and 0x0F])
                }
            }
        }

        private fun dirSizeBytes(dir: File): Long {
            val files = dir.listFiles() ?: return 0L
            var total = 0L
            for (f in files) {
                total += if (f.isDirectory) dirSizeBytes(f) else f.length()
            }
            return total
        }
    }
}

/** Shared `PageSource` over an [ArchiveExtractionCache] slot directory. Closing releases the pin; never deletes extracted files. */
internal class ExtractedDirPageSource(
    private val handle: ArchiveExtractionCache.ExtractionHandle,
) : PageSource {

    override val pageCount: Int get() = handle.pageCount

    /** Original archive entry names (carry real extensions for region-decoder eligibility checks). */
    override val pageEntryNames: List<String> get() = handle.manifest.originalNames

    override fun readBytes(pageIndex: Int): ByteArray? {
        val file = handle.pageFile(pageIndex) ?: return null
        return runCatching { if (file.isFile) file.readBytes() else null }.getOrNull()
    }

    override fun openEntryStream(pageIndex: Int): InputStream? {
        val file = handle.pageFile(pageIndex) ?: return null
        return runCatching { if (file.isFile) FileInputStream(file) else null }.getOrNull()
    }

    override fun readComicInfoXml(): ByteArray? {
        if (!handle.manifest.hasComicInfo) return null
        val file = File(handle.directory, ArchiveExtractionCache.COMIC_INFO_FILE)
        if (!file.isFile || file.length() > ArchiveExtractionCache.MAX_COMIC_INFO_BYTES) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    override fun close() {
        handle.close()
    }
}

/** Minimal JSON codec for `manifest.json` (player-book intentionally has no kotlinx-serialization dependency). */
private object ManifestJson {

    fun encode(manifest: ArchiveExtractionCache.ExtractionManifest): String = buildString {
        append("{\"originalNames\":")
        appendArray(manifest.originalNames)
        append(",\"fileNames\":")
        appendArray(manifest.fileNames)
        append(",\"hasComicInfo\":")
        append(if (manifest.hasComicInfo) "true" else "false")
        append('}')
    }

    private fun StringBuilder.appendArray(values: List<String>) {
        append('[')
        values.forEachIndexed { index, value ->
            if (index > 0) append(',')
            appendString(value)
        }
        append(']')
    }

    private fun StringBuilder.appendString(value: String) {
        append('"')
        for (c in value) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
            }
        }
        append('"')
    }

    fun decode(text: String): ArchiveExtractionCache.ExtractionManifest? {
        val parser = Parser(text)
        return runCatching { parser.parseManifest() }.getOrNull()
    }

    private class Parser(private val s: String) {
        private var pos = 0

        fun parseManifest(): ArchiveExtractionCache.ExtractionManifest? {
            skipWs()
            expect('{')
            var originalNames: List<String>? = null
            var fileNames: List<String>? = null
            var hasComicInfo = false
            skipWs()
            if (tryConsume('}')) return null
            while (true) {
                skipWs()
                val key = parseString() ?: return null
                skipWs()
                expect(':')
                skipWs()
                when (key) {
                    "originalNames" -> originalNames = parseStringArray() ?: return null
                    "fileNames" -> fileNames = parseStringArray() ?: return null
                    "hasComicInfo" -> hasComicInfo = parseBoolean() ?: return null
                    else -> skipValue() ?: return null
                }
                skipWs()
                if (tryConsume('}')) break
                expect(',')
            }
            skipWs()
            if (pos != s.length) return null
            val originals = originalNames ?: return null
            val files = fileNames ?: return null
            if (originals.size != files.size) return null
            return ArchiveExtractionCache.ExtractionManifest(originals, files, hasComicInfo)
        }

        private fun parseStringArray(): List<String>? {
            expect('[')
            val out = ArrayList<String>()
            skipWs()
            if (tryConsume(']')) return out
            while (true) {
                skipWs()
                out.add(parseString() ?: return null)
                skipWs()
                if (tryConsume(']')) return out
                expect(',')
            }
        }

        private fun parseBoolean(): Boolean? = when {
            s.startsWith("true", pos) -> {
                pos += 4
                true
            }
            s.startsWith("false", pos) -> {
                pos += 5
                false
            }
            else -> null
        }

        private fun parseString(): String? {
            if (pos >= s.length || s[pos] != '"') return null
            pos++
            val sb = StringBuilder()
            while (pos < s.length) {
                val c = s[pos++]
                when {
                    c == '"' -> return sb.toString()
                    c == '\\' -> {
                        if (pos >= s.length) return null
                        when (val esc = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) return null
                                val hex = s.substring(pos, pos + 4).toIntOrNull(16) ?: return null
                                sb.append(hex.toChar())
                                pos += 4
                            }
                            else -> return null
                        }
                    }
                    c.code < 0x20 -> return null
                    else -> sb.append(c)
                }
            }
            return null
        }

        private fun skipValue(): Boolean? {
            skipWs()
            if (pos >= s.length) return null
            return when (val c = s[pos]) {
                '"' -> {
                    parseString() != null
                }
                '{' -> {
                    pos++
                    skipWs()
                    if (tryConsume('}')) return true
                    while (true) {
                        skipWs()
                        if (parseString() == null) return null
                        skipWs()
                        expect(':')
                        if (skipValue() != true) return null
                        skipWs()
                        if (tryConsume('}')) return true
                        expect(',')
                    }
                    true
                }
                '[' -> {
                    pos++
                    skipWs()
                    if (tryConsume(']')) return true
                    while (true) {
                        if (skipValue() != true) return null
                        skipWs()
                        if (tryConsume(']')) return true
                        expect(',')
                    }
                    true
                }
                't' -> parseBoolean() != null
                'f' -> parseBoolean() != null
                'n' -> {
                    if (!s.startsWith("null", pos)) return null
                    pos += 4
                    true
                }
                else -> {
                    val start = pos
                    while (pos < s.length && (s[pos].isDigit() || s[pos] in "-+.eE")) pos++
                    pos > start && c in "-0123456789"
                }
            }
        }

        private fun expect(ch: Char) {
            if (pos >= s.length || s[pos] != ch) throw IllegalArgumentException("Expected $ch at $pos")
            pos++
        }

        private fun tryConsume(ch: Char): Boolean {
            if (pos < s.length && s[pos] == ch) {
                pos++
                return true
            }
            return false
        }

        private fun skipWs() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
    }
}
