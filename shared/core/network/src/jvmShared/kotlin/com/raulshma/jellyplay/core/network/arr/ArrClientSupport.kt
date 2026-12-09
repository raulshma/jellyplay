package com.raulshma.jellyplay.core.network.arr

import com.raulshma.jellyplay.core.model.arr.ArrQueueDeleteOptions
import com.raulshma.jellyplay.core.model.arr.ArrServerConfig
import com.raulshma.jellyplay.core.network.api.HttpExecutor
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromStream
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * One seam for the request preamble the Radarr and Sonarr clients used to
 * hand-copy verbatim (the JellyfinRawRequester precedent): the /api/v3 URL
 * join, the `X-Api-Key` auth header, the raw-text [executeRequest], the
 * `*arr` [parseErrorMessage] shape, the per-service network-failure texts,
 * the [HttpExecutor] decode/execute bundle, the delete-options query fold,
 * and the two one-line status-only helpers ([deleteRequest], [postEmpty]).
 * Parameterized by `(okHttp, json, serviceName)` — the ONLY textual
 * difference between the two folded copies was the service name inside the
 * user-visible failure strings, so those strings are rebuilt here
 * byte-identically (they surface in user-facing messages and several tests
 * pin them).
 *
 * Deliberately a SIBLING of, not a replacement for, SeerrApiClientImpl: the
 * Seerr preamble LOOKS similar but its texts diverge structurally (generic
 * "server" phrasing with different sentence shapes, a message-field
 * `parseErrorMessage`, the cookie-carrying execution variant), so folding it
 * under a `serviceName` parameter would either change byte-level strings or
 * need a second parameterization axis for no gain. Both siblings now ride the
 * same [HttpExecutor] chassis — only their shaper lambdas differ.
 *
 * Retry rides the chassis ([HttpExecutor.Options.retryHttpCalls]): every
 * execution this support exposes retries at [HttpExecutor.MAX_RETRIES],
 * replacing the deleted `ResilientRadarrApiClient`/`ResilientSonarrApiClient`
 * DI wrappers.
 */
internal class ArrClientSupport(
    okHttpClient: OkHttpClient,
    internal val json: Json,
    private val serviceName: String,
    /** The plugin-broker routing context; null = every server addresses directly. */
    internal val bridge: ArrBridge? = null,
) {

    private val http = HttpExecutor(
        okHttpClient = okHttpClient,
        json = json,
        options = HttpExecutor.Options(
            parseErrorMessage = ::parseErrorMessage,
            formatNetworkError = ::formatNetworkError,
            retryHttpCalls = true,
        ),
    )

    fun buildUrl(baseUrl: String, path: String): HttpUrl {
        val base = baseUrl.trimEnd('/')
        // The *arr API root is /api/v3; the trailing path is appended as-is so
        // callers can pass query strings via [HttpUrl.Builder] after the fact.
        return "$base/api/v3$path".toHttpUrl()
    }

    /**
     * The server-aware URL join: a plugin-brokered server ([ArrBridge.routeFor]
     * non-null) addresses through the Jellyfin host's `jellyplay/arr/{id}`
     * proxy root — the path already carries the `/api/v3`-relative tail the
     * direct arm appends — and every other server keeps the direct join.
     */
    fun buildUrl(server: ArrServerConfig, path: String): HttpUrl {
        val route = bridge?.routeFor(server)
        return if (route != null) {
            "${route.baseUrl}/jellyplay/arr/${route.pluginServerId}$path".toHttpUrl()
        } else {
            buildUrl(server.baseUrl, path)
        }
    }

    suspend fun executeRequest(request: Request): Result<String> = http.executeForText(request)

    private fun parseErrorMessage(code: Int, body: String): String = try {
        val errorJson = json.parseToJsonElement(body)
        // *arr errors: [{ "errorMessage": "..." }] or { "message": "..." }
        val msg = errorJson.toString()
        if (msg.isNotBlank()) "HTTP $code: ${msg.take(200)}" else "HTTP $code"
    } catch (_: Exception) {
        "HTTP $code: ${body.take(200)}"
    }

    private fun formatNetworkError(e: Exception): String = when (e) {
        is UnknownHostException -> "Unable to reach $serviceName. Check the URL and your network connection."
        is ConnectException -> "Could not connect to $serviceName. Ensure the server is running and accessible."
        is SocketTimeoutException -> "Connection to $serviceName timed out. The server took too long to respond."
        is IOException -> "Network error reaching $serviceName: ${e.message ?: e.javaClass.simpleName}"
        else -> e.message ?: e.javaClass.simpleName
    }

    /** Stream-decoding request execution; see [HttpExecutor.parseJson]. */
    internal suspend inline fun <reified T> parseRequest(request: Request): Result<T> =
        http.parseJson(request)

    /**
     * Stream-decoding request execution with an explicit serializer — the
     * [parseRequest] arm for the [ArrV3Client] engine, whose envelope row
     * type is a per-service parameter rather than a reified call-site type.
     * Mirrors [HttpExecutor.parseJson] member-for-member: absent body → the
     * HTTP-status failure shape, decode failures surface raw via runCatching
     * (never wrapped in an ApiException, never retried), execution rides the
     * same retrying [HttpExecutor.apiResult] chassis.
     */
    internal suspend fun <T> parseRequest(request: Request, serializer: KSerializer<T>): Result<T> =
        http.apiResult {
            http.execute(request) { response ->
                val stream = response.body?.byteStream()
                if (stream == null) {
                    Result.failure<T>(http.httpEmptyBodyFailure(response.code))
                } else {
                    decodeStream(serializer, stream)
                }
            }
        }

    /**
     * The raw stream decode, in a NON-suspend fun so the bare [runCatching]
     * is cancellation-safe by construction (nothing suspend runs inside it —
     * the BareRunCatchingRatchet's documented escape for parse guards; same
     * shape as [HttpExecutor.parseJson]'s inline arm, which this mirrors
     * member-for-member: decode failures surface RAW, never wrapped in an
     * ApiException, never retried).
     */
    private fun <T> decodeStream(serializer: KSerializer<T>, stream: java.io.InputStream): Result<T> =
        runCatching { json.decodeFromStream(serializer, stream) }

    /** Status-only request execution; see [HttpExecutor.parseUnit]. */
    suspend fun parseUnit(request: Request): Result<Unit> = http.parseUnit(request)

    suspend fun deleteRequest(server: ArrServerConfig, path: String): Result<Unit> {
        val request = Request.Builder()
            .url(buildUrl(server, path))
            .withArrAuth(server, bridge)
            .delete()
            .build()
        return parseUnit(request)
    }

    suspend fun postEmpty(
        server: ArrServerConfig,
        path: String,
    ): Result<Unit> {
        val body = "{}".toRequestBody("application/json".toMediaType())
        val request = Request.Builder()
            .url(buildUrl(server, path))
            .withArrAuth(server, bridge)
            .post(body)
            .build()
        return parseUnit(request)
    }
}

/**
 * The *arr auth header for [server]: the Jellyfin token (MediaBrowser form)
 * when [bridge] routes the server through the plugin proxy, else the direct
 * `X-Api-Key` header — the same header name Seerr uses. Top-level so the
 * clients' request-builder chains read exactly as they did when each impl
 * hand-carried its private copy.
 */
internal fun Request.Builder.withArrAuth(server: ArrServerConfig, bridge: ArrBridge?): Request.Builder {
    val route = bridge?.routeFor(server)
    return if (route != null) {
        header("Authorization", "MediaBrowser Token=\"${route.token}\"")
    } else {
        header("X-Api-Key", server.apiKey)
    }
}

/**
 * Applies the [ArrQueueDeleteOptions] as query params on a DELETE URL.
 * Shared by single + bulk queue deletes.
 */
internal fun HttpUrl.Builder.withDeleteOptions(options: ArrQueueDeleteOptions): HttpUrl.Builder = apply {
    addQueryParameter("removeFromClient", options.removeFromClient.toString())
    addQueryParameter("blocklist", options.blocklist.toString())
    addQueryParameter("skipRedownload", options.skipRedownload.toString())
}
