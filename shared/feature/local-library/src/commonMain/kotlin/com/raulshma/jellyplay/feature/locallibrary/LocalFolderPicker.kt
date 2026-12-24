package com.raulshma.jellyplay.feature.locallibrary

import androidx.compose.runtime.Composable

@Composable
expect fun rememberLocalFolderPicker(
    onFolderPicked: (treeUri: String, displayName: String) -> Unit,
    onPermissionError: () -> Unit = {},
): LocalFolderPickerLauncher

class LocalFolderPickerLauncher(
    val isSupported: Boolean,
    private val launchImpl: () -> Unit,
    private val launchWithInitialImpl: ((String?) -> Unit)? = null,
) {
    fun launch() = launchImpl()

    fun launch(initialTreeUri: String?) {
        val withInitial = launchWithInitialImpl
        if (withInitial != null) {
            withInitial(initialTreeUri)
        } else {
            launchImpl()
        }
    }
}
