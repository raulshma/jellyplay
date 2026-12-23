package com.raulshma.jellyplay.feature.book

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.ui.components.TvSafeSheet
import com.raulshma.jellyplay.feature.book.epub.EpubEvent
import com.raulshma.jellyplay.feature.book.generated.resources.Res
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_footnote_dismiss
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_footnote_jump
import com.raulshma.jellyplay.feature.book.generated.resources.book_reader_footnote_title
import org.jetbrains.compose.resources.stringResource

/**
 * Compact footnote preview (`footnoteTap`): shows the extracted note text
 * without moving the page, with an explicit jump action. The caller clears
 * the sheet state BEFORE navigating so `sheets.open` releases the reader
 * (and desktop un-hides CEF) before `goTo` runs.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EpubFootnoteSheet(
    footnote: EpubEvent.FootnoteTap,
    onJump: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    TvSafeSheet(
        onDismissRequest = onDismiss,
        title = footnote.title.ifBlank { stringResource(Res.string.book_reader_footnote_title) },
        scrollable = true,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        ) {
            SelectionContainer {
                Text(
                    text = footnote.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDismiss) {
                    Text(stringResource(Res.string.book_reader_footnote_dismiss))
                }
                TextButton(
                    onClick = { onJump(footnote.href) },
                    modifier = Modifier.padding(start = 8.dp),
                ) {
                    Text(stringResource(Res.string.book_reader_footnote_jump))
                }
            }
        }
    }
}
