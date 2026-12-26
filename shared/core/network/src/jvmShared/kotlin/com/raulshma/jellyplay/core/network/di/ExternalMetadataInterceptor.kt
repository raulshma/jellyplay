package com.raulshma.jellyplay.core.network.di

import java.io.IOException
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * OkHttp interceptors are synchronous. Await the persisted choice on the request
 * thread only for third-party hosts, before DNS, without relying on a flow seed.
 */
internal class ExternalMetadataInterceptor(private val allowed: suspend () -> Boolean) : Interceptor {
    private fun hasConsent(): Boolean = try {
        runBlocking { allowed() }
    } catch (_: IOException) {
        false
    } catch (_: InterruptedException) {
        Thread.currentThread().interrupt()
        false
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        when (request.url.host) {
            "api.themoviedb.org", "image.tmdb.org", "img.youtube.com" -> if (!hasConsent()) {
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
