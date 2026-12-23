package com.raulshma.jellyplay.feature.book

import androidx.compose.ui.Modifier

internal actual fun Modifier.stylusPagingInput(
    invertTapZones: Boolean,
    onForward: () -> Unit,
    onBackward: () -> Unit,
): Modifier = this
