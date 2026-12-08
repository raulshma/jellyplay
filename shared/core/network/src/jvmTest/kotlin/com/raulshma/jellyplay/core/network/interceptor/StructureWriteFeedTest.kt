package com.raulshma.jellyplay.core.network.interceptor

import com.raulshma.jellyplay.core.network.cache.HttpCachePolicy
import com.raulshma.jellyplay.core.network.cache.StructureWriteFeed
import com.raulshma.jellyplay.core.testfixtures.FakeTimeSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Cache
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins the write→read seam over a REAL OkHttp response cache: a browse list
 * read is served from the cache inside the browse max-age (the cache stays
 * the point), a confirmed structure write sends the next browse read to the
 * network (the entry the write left stale is refetched and overwritten), and
 * session-control writes, failed writes and non-browse reads leave the cache
 * alone. The server stamps `max-age` itself here — production's network
 * interceptor rewrites the header through the same [HttpCachePolicy] table
 * the predicate below is derived from.
 */
class StructureWriteFeedTest {

    private lateinit var server: MockWebServer
    private lateinit var cache: Cache
    private lateinit var feed: StructureWriteFeed
    private lateinit var client: OkHttpClient
    private val time = FakeTimeSource(nowMs = 100_000L)

    private val browseUrl: String get() = server.url("/Items?ParentId=playlists&Limit=50").toString()
    private val playlistPickerUrl: String get() = server.url("/Items?IncludeItemTypes=Playlist&Limit=100&Recursive=true").toString()

    @BeforeTest
    fun setUp() {
        server = MockWebServer()
        server.start()
        cache = Cache(createTempDirectory("jellyplay-http-cache").toFile(), 10L * 1024 * 1024)
        feed = StructureWriteFeed(time)
        client = OkHttpClient.Builder()
            .cache(cache)
            .addInterceptor(BrowseCacheFreshnessInterceptor(feed))
            .addInterceptor(StructureWriteInterceptor(feed))
            .build()
    }

    @AfterTest
    fun tearDown() {
        server.shutdown()
        cache.delete()
    }

    private fun enqueueCached(body: String = "[]") {
        server.enqueue(MockResponse().setBody(body).addHeader("Cache-Control", "max-age=60"))
    }

    private fun get(url: String): String {
        enqueueCached()
        return client.newCall(Request.Builder().url(url).build()).execute().use { it.body.string() }
    }

    private fun post(path: String, code: Int = 200) {
        server.enqueue(MockResponse().setResponseCode(code))
        client.newCall(Request.Builder().url(server.url(path)).post("{}".toRequestBody()).build()).execute().close()
    }

    @Test
    fun `browse read is served from the response cache inside the max-age`() {
        get(browseUrl)
        get(browseUrl)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun `a structure write sends the next browse read to the network and announces`() = runBlocking {
        val announced = CompletableDeferred<String>()
        // Subscribed before the write: the feed has no replay (a grid alive
        // at the write is what needs the tick), and the writes below block
        // this thread, so the collector must reach its first suspension —
        // the subscription — synchronously.
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { announced.complete(feed.changes.first()) }
        get(browseUrl)
        post("/Playlists")
        get(browseUrl)
        assertEquals(3, server.requestCount)
        assertEquals("/Playlists", withTimeout(1_000) { announced.await() })
        collector.cancel()
    }

    @Test
    fun `the picker's playlist list refetches after a playlist was created`() {
        get(playlistPickerUrl)
        post("/Playlists", code = 201)
        get(playlistPickerUrl)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `the poisoned browse read overwrites the stale entry`() {
        get(browseUrl)
        post("/Playlists")
        // The refetch lands a different body; the read after the window
        // closes must serve THAT, not the pre-write body.
        server.enqueue(MockResponse().setBody("""[{"name":"new"}]""").addHeader("Cache-Control", "max-age=60"))
        client.newCall(Request.Builder().url(browseUrl).build()).execute().use { it.body.string() }
        time.nowMs += 61_000L
        assertEquals("""[{"name":"new"}]""", get(browseUrl))
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `playback telemetry writes do not poison or announce`() {
        get(browseUrl)
        post("/Sessions/Playing/Progress")
        get(browseUrl)
        assertEquals(2, server.requestCount)
        assertFalse(feed.isBrowseCachePoisoned())
    }

    @Test
    fun `sync play group commands do not poison`() {
        get(browseUrl)
        post("/SyncPlay/abc/Unpause")
        get(browseUrl)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `failed writes do not poison`() {
        get(browseUrl)
        post("/Playlists", code = 500)
        get(browseUrl)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `non-browse reads keep the cache while poisoned`() {
        val detailUrl = server.url("/Items?Ids=abc").toString()
        post("/Playlists")
        get(detailUrl)
        get(detailUrl)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun `the poison window is one browse max-age`() {
        get(browseUrl)
        post("/Playlists")
        time.nowMs += 59_000L
        assertTrue(feed.isBrowseCachePoisoned())
        get(browseUrl)
        assertEquals(3, server.requestCount)
        time.nowMs += 2_000L
        assertFalse(feed.isBrowseCachePoisoned())
        // OkHttp's own freshness clock (wall time) still calls the entry
        // fresh here, so a cache hit proves the bypass stopped.
        get(browseUrl)
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `browse predicate derives from the max-age table`() {
        fun url(path: String): HttpUrl = server.url(path)
        assertTrue(HttpCachePolicy.isBrowseListRead(url("/Items?ParentId=x")))
        assertTrue(HttpCachePolicy.isBrowseListRead(url("/Items?IncludeItemTypes=Playlist&Recursive=true")))
        assertFalse(HttpCachePolicy.isBrowseListRead(url("/Items?Ids=abc")))
        assertFalse(HttpCachePolicy.isBrowseListRead(url("/Items?resume=true")))
        assertFalse(HttpCachePolicy.isBrowseListRead(url("/Playlists/abc/Items")))
        assertEquals(60, HttpCachePolicy.responseMaxAgeSeconds(url("/Items?ParentId=x")))
        assertEquals(120, HttpCachePolicy.responseMaxAgeSeconds(url("/Items?resume=true")))
        assertEquals(null, HttpCachePolicy.responseMaxAgeSeconds(url("/Items?Ids=abc")))
    }
}
