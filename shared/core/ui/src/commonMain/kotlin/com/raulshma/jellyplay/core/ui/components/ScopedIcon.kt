package com.raulshma.jellyplay.core.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import com.raulshma.jellyplay.core.model.IconStyle

/**
 * One glyph of the scoped icon set — tags, badges, detail chips, activity
 * icons — rendered in the user's [IconStyle] (the `icon_style` pref via
 * [LocalIconStyle]): LUCIDE draws the outline vector, MATERIAL the solid
 * filled counterpart of the same glyph, EMOJI a text emoji in place of the
 * vector. The three faces are the same concept, so a call site names them
 * together and nothing downstream branches on the style — **a call site
 * hand-switching on [LocalIconStyle] for an icon this composable can render
 * is the defect**. Chrome and navigation icons stay on plain [Icon] on
 * purpose: the style is scoped to metadata decoration, never to the shell.
 *
 * [tint] applies to the two vector faces only (an emoji keeps its own
 * colors); the EMOJI face centers the glyph inside the caller's size box.
 */
@Composable
fun ScopedIcon(
    lucide: ImageVector,
    material: ImageVector,
    emoji: String,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    tint: Color = LocalContentColor.current,
) {
    when (LocalIconStyle.current) {
        IconStyle.LUCIDE -> Icon(lucide, contentDescription, modifier, tint)
        IconStyle.MATERIAL -> Icon(material, contentDescription, modifier, tint)
        IconStyle.EMOJI -> Box(modifier, contentAlignment = Alignment.Center) {
            Text(
                text = emoji,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
        }
    }
}
