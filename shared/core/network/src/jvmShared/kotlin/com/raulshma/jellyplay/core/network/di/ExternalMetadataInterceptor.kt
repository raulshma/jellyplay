package com.raulshma.jellyplay.core.network.di

import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/** Enforce the same opt-in for API calls and Coil artwork before DNS or retries. */
internal class ExternalMetadataInterceptor(private val allowed: () -> Boolean) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        when (request.url.host) {
            "api.themoviedb.org", "image.tmdb.org", "img.youtube.com" -> if (!allowed()) {
                return Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(403)
                    .message("External metadata disabled")
                    .body("".toResponseBody())
                    .build()
            }
        }
        return chain.proceed(request)
    }
}
