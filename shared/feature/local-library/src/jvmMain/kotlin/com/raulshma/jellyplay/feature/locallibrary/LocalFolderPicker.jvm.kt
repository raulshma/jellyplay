package com.raulshma.jellyplay.feature.locallibrary

import androidx.compose.runtime.Composable

@Composable
actual fun rememberLocalFolderPicker(
    onFolderPicked: (treeUri: String, displayName: String) -> Unit,
    onPermissionError: () -> Unit,
): LocalFolderPickerLauncher = LocalFolderPickerLauncher(
    isSupported = false,
    launchImpl = {},
)
