package com.raulshma.jellyplay.core.network.interceptor

import com.raulshma.jellyplay.core.network.cache.HttpCachePolicy
import com.raulshma.jellyplay.core.network.cache.StructureWriteFeed
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response

/**
 * The read-side half of [StructureWriteFeed]: while a structure write's
 * poison window is open, every cached browse list read
 * ([HttpCachePolicy.isBrowseListRead]) goes out with `Cache-Control:
 * no-cache` — OkHttp skips its fresh entry, refetches, and overwrites it.
 * The RANDOM-sort buster is the same lever for a different reason (a shuffle
 * must not replay); here the entry is simply known-stale. Reads outside the
 * window, and every non-browse read, pass through untouched.
 */
class BrowseCacheFreshnessInterceptor(
    private val feed: StructureWriteFeed,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request: Request = chain.request()
        if (!HttpCachePolicy.isBrowseListRead(request.url) || !feed.isBrowseCachePoisoned()) {
            return chain.proceed(request)
        }
        return chain.proceed(
            request.newBuilder()
                .header("Cache-Control", "no-cache")
                .build(),
        )
    }
}
