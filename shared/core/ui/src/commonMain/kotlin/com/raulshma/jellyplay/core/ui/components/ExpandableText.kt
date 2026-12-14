package com.raulshma.jellyplay.core.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raulshma.jellyplay.core.ui.generated.resources.Res
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_read_more
import com.raulshma.jellyplay.core.ui.generated.resources.core_ui_show_less
import org.jetbrains.compose.resources.stringResource

/**
 * A long [text] capped at [collapsedMaxLines] lines with a "Read more"/"Show less"
 * toggle, shown only when the collapsed text actually overflows. Extracted so
 * detail screens (MediaDetailBody, PersonDetailScreen) share
 * one implementation instead of repeating the expand toggle inline.
 *
 * @param text              the body content.
 * @param collapsedMaxLines lines shown before the user expands; expands to all lines.
 * @param style             text style for the body (e.g. bodyLarge/bodyMedium).
 * @param color             body text color; defaults to [MaterialTheme.colorScheme].onSurfaceVariant.
 * @param toggleColor       toggle text color; defaults to [MaterialTheme.colorScheme].primary.
 * @param modifier          applied to the wrapping [Column].
 */
@Composable
fun ExpandableText(
    text: String,
    modifier: Modifier = Modifier,
    collapsedMaxLines: Int = 4,
    style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    toggleColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primary,
    contentPadding: androidx.compose.foundation.layout.PaddingValues = androidx.compose.foundation.layout.PaddingValues(0.dp),
) {
    var expanded by remember(text) { mutableStateOf(false) }
    // Whether the collapsed layout actually clips the text. Decided from the
    // collapsed pass's text layout; frozen while expanded (an expanded text
    // always fits, so live updates would hide the "Show less" toggle).
    var collapsedOverflows by remember(text) { mutableStateOf(false) }
    Column(modifier = modifier.padding(contentPadding)) {
        Text(
            text = text,
            style = style,
            color = color,
            maxLines = if (expanded) Int.MAX_VALUE else collapsedMaxLines,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result ->
                if (!expanded) collapsedOverflows = result.hasVisualOverflow
            },
        )
        if (collapsedOverflows || expanded) {
            // A real button for assistive tech (TalkBack otherwise reads a
            // bare text label with no action), with the 48dp minimum touch
            // target the old ~32dp padding compromise fell short of.
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .focusIndicator()
                    .semantics { role = Role.Button }
                    .clickable { expanded = !expanded },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = if (expanded) stringResource(Res.string.core_ui_show_less)
                    else stringResource(Res.string.core_ui_read_more),
                    style = MaterialTheme.typography.labelMedium,
                    color = toggleColor,
                )
            }
        }
    }
}
