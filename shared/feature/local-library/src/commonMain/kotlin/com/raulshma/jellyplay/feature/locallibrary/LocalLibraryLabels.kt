package com.raulshma.jellyplay.feature.locallibrary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import com.composables.icons.tabler.Tabler
import com.composables.icons.tabler.outline.Book
import com.raulshma.jellyplay.core.data.local.LocalScanState
import com.raulshma.jellyplay.core.model.LocalRootStatus
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.Res
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_chapter_short
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_filter_all
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_filter_completed
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_filter_in_progress
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_filter_unread
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_last_indexed_days
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_last_indexed_hours
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_last_indexed_just_now
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_last_indexed_minutes
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_last_indexed_never
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_auto
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_auto_desc
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_generic
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_generic_desc
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_source_downloads
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_source_downloads_desc
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_series_folders
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_layout_series_folders_desc
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_status_available
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_status_permission_revoked
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_scan_failed
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_scanning_all
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_scanning_progress
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_recently_added
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_recently_read
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_title
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_sort_unread_count
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_unavailable
import com.raulshma.jellyplay.feature.locallibrary.generated.resources.local_library_volume_short
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun layoutModeLabel(mode: RootLayoutMode): String = when (mode) {
    RootLayoutMode.AUTO -> stringResource(Res.string.local_library_layout_auto)
    RootLayoutMode.SOURCE_DOWNLOADS -> stringResource(Res.string.local_library_layout_source_downloads)
    RootLayoutMode.SERIES_FOLDERS -> stringResource(Res.string.local_library_layout_series_folders)
    RootLayoutMode.GENERIC -> stringResource(Res.string.local_library_layout_generic)
}

@Composable
internal fun layoutModeDescription(mode: RootLayoutMode): String = when (mode) {
    RootLayoutMode.AUTO -> stringResource(Res.string.local_library_layout_auto_desc)
    RootLayoutMode.SOURCE_DOWNLOADS -> stringResource(Res.string.local_library_layout_source_downloads_desc)
    RootLayoutMode.SERIES_FOLDERS -> stringResource(Res.string.local_library_layout_series_folders_desc)
    RootLayoutMode.GENERIC -> stringResource(Res.string.local_library_layout_generic_desc)
}

@Composable
internal fun rootStatusLabel(status: LocalRootStatus): String = when (status) {
    LocalRootStatus.AVAILABLE -> stringResource(Res.string.local_library_status_available)
    LocalRootStatus.UNAVAILABLE -> stringResource(Res.string.local_library_unavailable)
    LocalRootStatus.PERMISSION_REVOKED -> stringResource(Res.string.local_library_status_permission_revoked)
}

@Composable
internal fun readingStatusLabel(filter: LocalReadingStatusFilter): String = when (filter) {
    LocalReadingStatusFilter.ALL -> stringResource(Res.string.local_library_filter_all)
    LocalReadingStatusFilter.UNREAD -> stringResource(Res.string.local_library_filter_unread)
    LocalReadingStatusFilter.IN_PROGRESS -> stringResource(Res.string.local_library_filter_in_progress)
    LocalReadingStatusFilter.COMPLETED -> stringResource(Res.string.local_library_filter_completed)
}

@Composable
internal fun librarySortLabel(sort: LocalLibrarySort): String = when (sort) {
    LocalLibrarySort.TITLE -> stringResource(Res.string.local_library_sort_title)
    LocalLibrarySort.RECENTLY_READ -> stringResource(Res.string.local_library_sort_recently_read)
    LocalLibrarySort.RECENTLY_ADDED -> stringResource(Res.string.local_library_sort_recently_added)
    LocalLibrarySort.UNREAD_COUNT -> stringResource(Res.string.local_library_sort_unread_count)
}

@Composable
internal fun chapterVolumeLabel(volume: Double?, chapter: Double?): String? {
    if (volume == null && chapter == null) return null
    val volumePart = volume?.let {
        stringResource(Res.string.local_library_volume_short, LocalLibraryFilterPolicy.formatDecimalCompact(it))
    }
    val chapterPart = chapter?.let {
        stringResource(Res.string.local_library_chapter_short, LocalLibraryFilterPolicy.formatDecimalCompact(it))
    }
    return listOfNotNull(volumePart, chapterPart).joinToString(" · ")
}

@Composable
internal fun lastIndexedLabel(lastIndexedAtMs: Long?, nowMs: Long): String {
    if (lastIndexedAtMs == null) return stringResource(Res.string.local_library_last_indexed_never)
    val elapsedMs = (nowMs - lastIndexedAtMs).coerceAtLeast(0L)
    val minutes = elapsedMs / 60_000L
    return when {
        minutes < 1L -> stringResource(Res.string.local_library_last_indexed_just_now)
        minutes < 60L -> stringResource(Res.string.local_library_last_indexed_minutes, minutes.toInt())
        minutes < 2_880L -> stringResource(Res.string.local_library_last_indexed_hours, (minutes / 60L).toInt())
        else -> stringResource(Res.string.local_library_last_indexed_days, (minutes / 1_440L).toInt())
    }
}

@Composable
internal fun LocalCoverBox(
    coverPath: String?,
    coverFingerprint: String?,
    contentDescription: String?,
    shape: Shape,
    modifier: Modifier = Modifier,
    fallbackIcon: ImageVector = Tabler.Outline.Book,
) {
    val context = LocalPlatformContext.current
    val request = remember(coverPath, coverFingerprint) {
        if (coverPath.isNullOrBlank()) {
            null
        } else {
            ImageRequest.Builder(context)
                .data(coverPath)
                .memoryCacheKey("$coverPath#${coverFingerprint.orEmpty()}")
                .diskCacheKey("$coverPath#${coverFingerprint.orEmpty()}")
                .build()
        }
    }
    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = fallbackIcon,
            contentDescription = null,
            modifier = Modifier.size(36.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (request != null) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
internal fun LocalBadge(
    text: String,
    modifier: Modifier = Modifier,
    warning: Boolean = false,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = if (warning) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        contentColor = if (warning) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
internal fun LocalScanStateBanner(
    scanState: LocalScanState,
    modifier: Modifier = Modifier,
) {
    when (scanState) {
        is LocalScanState.Scanning -> Column(modifier = modifier.fillMaxWidth()) {
            Text(
                text = if (scanState.totalSeries > 0) {
                    stringResource(
                        Res.string.local_library_scanning_progress,
                        scanState.rootDisplayName,
                        scanState.processedSeries,
                        scanState.totalSeries,
                    )
                } else {
                    stringResource(Res.string.local_library_scanning_all)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            JellyPlayLinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
            )
        }

        is LocalScanState.Error -> Text(
            text = stringResource(Res.string.local_library_scan_failed, scanState.message),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = modifier.fillMaxWidth(),
        )

        LocalScanState.Idle -> Unit
    }
}
