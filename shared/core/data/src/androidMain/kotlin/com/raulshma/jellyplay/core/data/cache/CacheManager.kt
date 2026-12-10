package com.raulshma.jellyplay.core.data.cache

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Manages the application's HTTP/image caches and honours the
 * `autoDeleteCache` preference: when enabled, caches are cleared when the app
 * goes to the background (process `ON_STOP`).
 *
 * The clear operation only deletes the contents of [Context.cacheDir] and
 * [Context.externalCacheDir] — both of which are private to the app and
 * safe to evict at any time (the HTTP stack and image loaders will simply
 * re-fetch on demand). Downloaded media lives under a separate directory
 * and is never touched here.
 *
 * The [AUDIO_CACHE_DIR_NAME] and [VIDEO_CACHE_DIR_NAME] subdirectories are
 * **excluded** from the sweep because they hold in-flight data referenced by
 * ExoPlayer; sweeping them mid-playback would corrupt reads. The exclusion
 * set is [PROTECTED_CACHE_DIRS] and the walk itself is [CacheSweep] (shared
 * with feature/settings' storage areas so the exclusion cannot drift).
 */
class CacheManager(
    private val context: Context,
    private val networkOfflineStore: com.raulshma.jellyplay.core.datastore.network.NetworkOfflineStore,
    private val appScope: CoroutineScope,
) : DefaultLifecycleObserver {

    init {
        runCatching {
            ProcessLifecycleOwner.get().lifecycle.addObserver(this)
        }
    }

    override fun onStop(owner: LifecycleOwner) {
        super.onStop(owner)
        val prefs = networkOfflineStore.networkOffline.value
        if (prefs.autoDeleteCache) {
            // Fire-and-forget on the application scope so the lifecycle
            // callback is not blocked while the cache directory walk runs.
            appScope.launch(Dispatchers.IO) { clearCacheInternal() }
        }
    }

    private fun clearCacheInternal(): Long {
        var reclaimed = CacheSweep.sweepContents(context.cacheDir, PROTECTED_CACHE_DIRS)
        context.externalCacheDir?.let { reclaimed += CacheSweep.sweepContents(it, PROTECTED_CACHE_DIRS) }
        return reclaimed
    }
}
