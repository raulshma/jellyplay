package com.raulshma.jellyplay.feature.locallibrary

import com.raulshma.jellyplay.core.concurrency.runCatchingRethrowingCancellation
import com.raulshma.jellyplay.core.data.local.LocalArchiveExtractionCacheControl
import com.raulshma.jellyplay.core.data.local.LocalCoverCache
import com.raulshma.jellyplay.core.data.local.LocalLibraryRepository
import com.raulshma.jellyplay.core.data.local.LocalLibraryScanner
import com.raulshma.jellyplay.core.data.local.LocalPageMetricsRepository
import com.raulshma.jellyplay.core.data.local.LocalScanState
import com.raulshma.jellyplay.core.model.LocalLibraryRoot
import com.raulshma.jellyplay.core.model.RootLayoutMode
import com.raulshma.jellyplay.core.ui.viewmodel.JellyPlayViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LocalLibrarySettingsViewModel(
    private val repository: LocalLibraryRepository,
    private val scanner: LocalLibraryScanner,
    private val coverCache: LocalCoverCache? = null,
    private val metricsRepository: LocalPageMetricsRepository? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val extractionCache: LocalArchiveExtractionCacheControl? = null,
) : JellyPlayViewModel() {

    private val cacheSizeBytesState = MutableStateFlow(0L)
    private val extractionCacheBytesState = MutableStateFlow(0L)
    private val removeTargetState = MutableStateFlow<LocalLibraryRoot?>(null)

    val uiState: StateFlow<LocalLibrarySettingsUiState> = stateIn(
        initial = LocalLibrarySettingsUiState(),
        started = SharingStarted.Eagerly,
        flow = combine(
            repository.observeRoots(),
            scanner.scanState,
            cacheSizeBytesState,
            extractionCacheBytesState,
            removeTargetState,
        ) { roots, scanState, cacheBytes, extractionBytes, removeTarget ->
            LocalLibrarySettingsUiState(
                roots = roots,
                scanState = scanState,
                cacheSummary = RootCacheSummary(
                    coverCacheBytes = cacheBytes,
                    extractionCacheBytes = extractionBytes,
                ),
                pendingRemoveRoot = removeTarget,
            )
        },
    )

    init {
        launch {
            scanner.scanState.collect { state ->
                if (state !is LocalScanState.Scanning) refreshCacheSizeInternal()
            }
        }
    }

    fun addOrRelinkRoot(treeUri: String, displayName: String, layoutMode: RootLayoutMode) {
        if (treeUri.isBlank()) return
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation {
                    val root = repository.addOrRelinkRoot(treeUri, displayName, layoutMode)
                    scanner.scanRoot(root.id)
                }
            }
            refreshCacheSizeInternal()
        }
    }

    fun updateLayoutMode(rootId: String, mode: RootLayoutMode) {
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation {
                    repository.updateRootLayoutMode(rootId, mode)
                    scanner.scanRoot(rootId)
                }
            }
        }
    }

    fun reindexRoot(rootId: String) {
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation { scanner.scanRoot(rootId) }
            }
        }
    }

    fun reindexAll() {
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation { scanner.scanAllRoots() }
            }
        }
    }

    fun requestRemoveRoot(root: LocalLibraryRoot) {
        removeTargetState.value = root
    }

    fun dismissRemoveRoot() {
        removeTargetState.value = null
    }

    fun confirmRemoveRoot(deleteProgressAndBookmarks: Boolean) {
        val rootId = removeTargetState.value?.id ?: return
        removeTargetState.value = null
        removeRoot(rootId, deleteProgressAndBookmarks)
    }

    fun removeRoot(rootId: String, deleteProgressAndBookmarks: Boolean) {
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation {
                    repository.removeRoot(rootId, deleteProgressAndBookmarks)
                }
            }
            refreshCacheSizeInternal()
        }
    }

    fun clearCaches() {
        launch {
            withContext(ioDispatcher) {
                runCatchingRethrowingCancellation { coverCache?.clearAll() }
                runCatchingRethrowingCancellation { repository.clearAllCoverRefs() }
                runCatchingRethrowingCancellation { metricsRepository?.clear() }
                runCatchingRethrowingCancellation { extractionCache?.clearAll() }
            }
            refreshCacheSizeInternal()
        }
    }

    private suspend fun refreshCacheSizeInternal() {
        val bytes = withContext(ioDispatcher) {
            runCatchingRethrowingCancellation { coverCache?.cacheSizeBytes() ?: 0L }
                .getOrDefault(0L)
        }
        val extractionBytes = withContext(ioDispatcher) {
            runCatchingRethrowingCancellation { extractionCache?.cacheSizeBytes() ?: 0L }
                .getOrDefault(0L)
        }
        cacheSizeBytesState.value = bytes
        extractionCacheBytesState.value = extractionBytes
    }
}
