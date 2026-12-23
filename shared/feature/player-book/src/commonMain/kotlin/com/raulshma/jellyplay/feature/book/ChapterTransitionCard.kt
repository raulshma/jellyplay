package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.designsystem.theme.ShapeCache
import com.raulshma.jellyplay.core.designsystem.theme.settingsGroupCardColors
import com.raulshma.jellyplay.core.ui.components.JellyPlayLinearProgressIndicator
import com.raulshma.jellyplay.feature.book.generated.resources.Res
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_chapter_continue
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_chapter_finished
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_chapter_preload_ready
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_chapter_preloading
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_next_chapter
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_previous_chapter
import org.jetbrains.compose.resources.stringResource

internal enum class ChapterPreloadState {
    IDLE,
    PRELOADING,
    READY,
}

/**
 * Mihon-style interstitial between chapters: finished chapter → next chapter,
 * next-chapter preload indicator, and an explicit Continue affordance (swipe
 * or scroll-through in the host pager/list also advances via [onContinue]).
 */
@Composable
internal fun ChapterTransitionCard(
    finishedTitle: String,
    nextTitle: String,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
    nextChapterLabel: String? = null,
    preloadState: ChapterPreloadState = ChapterPreloadState.IDLE,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = settingsGroupCardColors(),
        shape = ShapeCache.smooth24,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(Res.string.book_reader_chapter_finished),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = finishedTitle,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            Text(
                text = if (nextChapterLabel != null) {
                    "${stringResource(Res.string.book_reader_next_chapter)} · $nextChapterLabel"
                } else {
                    stringResource(Res.string.book_reader_next_chapter)
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = nextTitle,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )

            when (preloadState) {
                ChapterPreloadState.PRELOADING -> {
                    JellyPlayLinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(Res.string.book_reader_chapter_preloading),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ChapterPreloadState.READY -> {
                    JellyPlayLinearProgressIndicator(
                        progress = { 1f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(Res.string.book_reader_chapter_preload_ready),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ChapterPreloadState.IDLE -> Unit
            }

            FilledTonalButton(
                onClick = onContinue,
                modifier = Modifier.fillMaxWidth(),
                shape = ShapeCache.smoothPill,
            ) {
                Text(
                    text = stringResource(Res.string.book_reader_chapter_continue),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

/** Optional leading banner on Webtoon to step back into the previous chapter. */
@Composable
internal fun PreviousChapterBanner(
    previousTitle: String,
    onOpenPrevious: () -> Unit,
    modifier: Modifier = Modifier,
    previousChapterLabel: String? = null,
) {
    FilledTonalButton(
        onClick = onOpenPrevious,
        modifier = modifier.fillMaxWidth(),
        shape = ShapeCache.smoothPill,
    ) {
        val prefix = stringResource(Res.string.book_reader_previous_chapter)
        Text(
            text = if (previousChapterLabel != null) {
                "$prefix · $previousChapterLabel — $previousTitle"
            } else {
                "$prefix — $previousTitle"
            },
            style = MaterialTheme.typography.labelLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
