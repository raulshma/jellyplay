package com.raulshma.jellyplay.core.datastore.reader

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Descriptor for a user-imported `.ttf`/`.otf` EPUB font (ADR-0027 Phase 5).
 * The bytes live in app-internal `<filesDir>/reader-fonts/[fileName]`; only the
 * metadata descriptor is persisted in [ReaderStore]. Install-local — never
 * synced to other devices (the font files do not roam with preferences).
 *
 * [format] is `"ttf"` or `"otf"` (drives the CSS `@font-face` `format(...)` hint
 * and the served MIME type).
 */
@Immutable
@Serializable
data class CustomEpubFont(
    val id: String,
    val displayName: String,
    val fileName: String,
    val format: String,
) {
    /** CSS `font-family` identifier for this font (no spaces, unique per id). */
    val cssFamilyName: String get() = "JPCustomFont-$id"

    companion object {
        const val FORMAT_TTF: String = "ttf"
        const val FORMAT_OTF: String = "otf"
    }
}
