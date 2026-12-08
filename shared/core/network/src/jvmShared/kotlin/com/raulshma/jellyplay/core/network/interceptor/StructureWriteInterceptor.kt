package com.raulshma.jellyplay.core.network.interceptor

import com.raulshma.jellyplay.core.network.cache.StructureWriteFeed
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Flags every confirmed structure write for [StructureWriteFeed]: a
 * successful (2xx) non-idempotent request whose path is not session control.
 * The feed poisons the browse response-cache window and announces the write
 * to the paged grids — both read-side consequences of "the server's lists
 * changed", owned at the one choke point every write passes through, so no
 * caller can forget them. See [StructureWriteFeed] for why the write's own
 * URI never invalidates the cached list reads.
 */
class StructureWriteInterceptor(
    private val feed: StructureWriteFeed,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())
        val request = response.request
        if (response.isSuccessful && request.method !in IDEMPOTENT_METHODS && !isSessionControlPath(request.url.encodedPath)) {
            feed.onStructureWrite(request.url.encodedPath)
        }
        return response
    }

    internal companion object {
        private val IDEMPOTENT_METHODS = setOf("GET", "HEAD", "OPTIONS")

        /**
         * Playback telemetry (`/Sessions/Playing[/Progress|/Stopped]`,
         * capability posts) and SyncPlay group commands: per-second writes
         * that change no list, so they neither poison the browse cache nor
         * announce.
         */
        fun isSessionControlPath(path: String): Boolean =
            path.startsWith("/Sessions/") || path.startsWith("/SyncPlay/")
    }
}
