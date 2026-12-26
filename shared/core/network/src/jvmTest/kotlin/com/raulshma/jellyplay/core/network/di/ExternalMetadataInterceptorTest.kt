package com.raulshma.jellyplay.core.network.di

import java.io.IOException
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Protocol
import okhttp3.ResponseBody.Companion.toResponseBody

class ExternalMetadataInterceptorTest {
    @Test
    fun unavailableConsentBlocksExternalRequestBeforeTransport() {
        val client = OkHttpClient.Builder()
            .addInterceptor(ExternalMetadataInterceptor { throw IOException("unavailable") })
            .addInterceptor { error("must not reach transport") }
            .build()
        val request = Request.Builder().url("https://image.tmdb.org/").build()
        client.newCall(request).execute().use { assertEquals(403, it.code) }
    }

    @Test
    fun consentChangesApplyToExistingClientsBeforeTransport() {
        var enabled = false
        val sent = mutableListOf<String>()
        val client = OkHttpClient.Builder()
            .addInterceptor(ExternalMetadataInterceptor {
                yield() // Hydration may suspend on the first request.
                enabled
            })
            .addInterceptor { chain ->
                sent += chain.request().url.host
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body("".toResponseBody()).build()
            }.build()
        fun fetch(host: String) = client.newCall(Request.Builder().url("https://$host/").build())
            .execute().use { it.code }
        val hosts = listOf("api.themoviedb.org", "image.tmdb.org", "img.youtube.com")
        hosts.forEach { assertEquals(403, fetch(it)) }
        assertEquals(200, fetch("jellyfin.local"))
        assertEquals(listOf("jellyfin.local"), sent)
        enabled = true
        hosts.forEach { assertEquals(200, fetch(it)) }
        enabled = false
        assertEquals(403, fetch(hosts.first()))
        assertEquals(listOf("jellyfin.local") + hosts, sent)
    }
}
