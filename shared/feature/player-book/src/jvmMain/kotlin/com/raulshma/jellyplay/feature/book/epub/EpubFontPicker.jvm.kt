package com.raulshma.jellyplay.feature.book.epub

import androidx.compose.runtime.Composable

@Composable
actual fun rememberEpubFontPicker(
    onFontPicked: (displayName: String, bytes: ByteArray) -> Unit,
): EpubFontPickerLauncher = EpubFontPickerLauncher(
    isSupported = false,
    launchImpl = {},
)
