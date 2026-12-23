package com.raulshma.jellyplay.feature.book.epub

import com.raulshma.jellyplay.core.datastore.reader.CustomEpubFont
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.FileSystem
import okio.IOException
import okio.Path
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * App-internal store for imported EPUB fonts (pure okio, no serialization
 * dependency): each font lives as `<rootDir>/<id>.(ttf|otf)` beside a plain
 * UTF-8 display-name sidecar `<rootDir>/<id>.name`. Every path handed to the
 * filesystem is re-derived from a validated alphanumeric/`-` id under
 * [rootDir] — never from caller-supplied paths — so traversal ids or file
 * names cannot read or delete outside the font directory.
 *
 * Disk-touching methods ([listFonts], [importFont], [deleteFont]) are `suspend`
 * and run on [ioDispatcher] so callers (settings UI, composition effects)
 * never perform blocking file IO on the main thread. [fileFor] is pure path
 * derivation with zero filesystem calls, safe to call during composition.
 */
class EpubCustomFontStore(
    private val rootDir: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
    private val idGenerator: () -> String = { defaultUuid() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    suspend fun listFonts(): List<CustomEpubFont> = withContext(ioDispatcher) {
        listFontsBlocking()
    }

    private fun listFontsBlocking(): List<CustomEpubFont> {
        val entries = fileSystem.listOrNull(rootDir) ?: return emptyList()
        val found = mutableListOf<CustomEpubFont>()
        for (entry in entries) {
            val name = entry.name
            if (!name.endsWith(NAME_SUFFIX)) continue
            val id = name.removeSuffix(NAME_SUFFIX)
            if (!ID_PATTERN.matches(id)) continue
            val displayName = runCatching { fileSystem.read(entry) { readUtf8() } }
                .getOrNull()
                ?.trim()
                .orEmpty()
                .ifBlank { id }
            for (format in SUPPORTED_FORMATS) {
                val candidate = CustomEpubFont(
                    id = id,
                    displayName = displayName,
                    fileName = "$id.$format",
                    format = format,
                )
                val path = fileFor(candidate)
                if (path != null && fileSystem.exists(path)) {
                    found.add(candidate)
                    break
                }
            }
        }
        return found.sortedBy { it.displayName.lowercase() }
    }

    /**
     * Pure path derivation for [font], or `null` when metadata is malformed or
     * outside [rootDir]. Performs NO filesystem calls (no `exists` stat), so
     * it is safe during composition; font loading / [listFonts] tolerates a
     * missing binary downstream. Callers needing existence must check
     * `FileSystem.exists` on an IO dispatcher or use [listFonts].
     */
    fun fileFor(font: CustomEpubFont): Path? {
        if (!ID_PATTERN.matches(font.id)) return null
        if (font.format !in SUPPORTED_FORMATS) return null
        if (font.fileName != "${font.id}.${font.format}") return null
        val canonicalRoot = rootDir.normalized()
        val file = (canonicalRoot / font.fileName).normalized()
        if (file.parent != canonicalRoot) return null
        return file
    }

    /**
     * Imports SFNT bytes whose header magic must match the resolved format
     * (`ttf` = `0x00010000` or `'true'`, `otf` = `'OTTO'`). A non-blank
     * [format] (extension or hint like `"ttf"`/`".otf"`) must match the
     * detected magic; blank [format] auto-detects from the header.
     */
    suspend fun importFont(displayName: String, format: String, bytes: ByteArray): CustomEpubFont? =
        withContext(ioDispatcher) {
            importFontBlocking(displayName, format, bytes)
        }

    private fun importFontBlocking(displayName: String, format: String, bytes: ByteArray): CustomEpubFont? {
        val detected = detectSfntFormat(bytes) ?: return null
        val requested = format.trim().removePrefix(".").lowercase()
        if (requested.isNotEmpty() && requested != detected) return null
        val id = idGenerator().trim()
        if (!ID_PATTERN.matches(id)) return null
        val cleanName = displayName.replace('\n', ' ').replace('\r', ' ').trim().take(MAX_NAME_LENGTH)
            .ifBlank { id }
        val font = CustomEpubFont(
            id = id,
            displayName = cleanName,
            fileName = "$id.$detected",
            format = detected,
        )
        val fontPath = rootDir / font.fileName
        val namePath = rootDir / "$id$NAME_SUFFIX"
        try {
            fileSystem.createDirectories(rootDir)
            fileSystem.write(fontPath) { write(bytes) }
            fileSystem.write(namePath) { writeUtf8(cleanName) }
        } catch (e: IOException) {
            runCatching { fileSystem.delete(fontPath, mustExist = false) }
            runCatching { fileSystem.delete(namePath, mustExist = false) }
            return null
        }
        return font
    }

    /** Deletes the font binary and its `.name` sidecar (path-traversal ids are ignored). */
    suspend fun deleteFont(id: String): Unit = withContext(ioDispatcher) {
        deleteFontBlocking(id)
    }

    private fun deleteFontBlocking(id: String) {
        if (!ID_PATTERN.matches(id)) return
        val canonicalRoot = rootDir.normalized()
        for (suffix in listOf(".ttf", ".otf", NAME_SUFFIX)) {
            val target = (canonicalRoot / "$id$suffix").normalized()
            if (target.parent != canonicalRoot) continue
            runCatching { fileSystem.delete(target, mustExist = false) }
        }
    }

    companion object {
        private const val NAME_SUFFIX = ".name"
        private const val MAX_NAME_LENGTH = 80
        private val ID_PATTERN = Regex("^[A-Za-z0-9-]+$")
        private val SUPPORTED_FORMATS = listOf(CustomEpubFont.FORMAT_TTF, CustomEpubFont.FORMAT_OTF)

        fun detectSfntFormat(bytes: ByteArray): String? {
            if (bytes.size < 12) return null
            return when {
                bytes[0] == 0x00.toByte() && bytes[1] == 0x01.toByte() &&
                    bytes[2] == 0x00.toByte() && bytes[3] == 0x00.toByte() -> CustomEpubFont.FORMAT_TTF
                bytes[0] == 't'.code.toByte() && bytes[1] == 'r'.code.toByte() &&
                    bytes[2] == 'u'.code.toByte() && bytes[3] == 'e'.code.toByte() -> CustomEpubFont.FORMAT_TTF
                bytes[0] == 'O'.code.toByte() && bytes[1] == 'T'.code.toByte() &&
                    bytes[2] == 'T'.code.toByte() && bytes[3] == 'O'.code.toByte() -> CustomEpubFont.FORMAT_OTF
                else -> null
            }
        }

        @OptIn(ExperimentalUuidApi::class)
        private fun defaultUuid(): String = Uuid.random().toString()
    }
}
