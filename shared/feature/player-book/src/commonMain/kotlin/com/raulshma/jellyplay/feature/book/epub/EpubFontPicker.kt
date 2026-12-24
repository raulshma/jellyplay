package com.raulshma.jellyplay.feature.book.epub

import androidx.compose.runtime.Composable

@Composable
expect fun rememberEpubFontPicker(
    onFontPicked: (displayName: String, bytes: ByteArray) -> Unit,
): EpubFontPickerLauncher

class EpubFontPickerLauncher(
    val isSupported: Boolean,
    private val launchImpl: () -> Unit,
) {
    fun launch() = launchImpl()
}
