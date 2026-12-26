package com.raulshma.jellyplay.core.network.failover

import com.raulshma.jellyplay.core.model.ServerInfo
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerAddressRouterTest {

    private lateinit var router: ServerAddressRouter

    /** Addresses reported reachable by the injected prober; everything else is down. */
    private val reachable = mutableSetOf<String>()
    private val probeCalls = mutableListOf<String>()

    private val primary = "https://home.example.com"
    private val alternate = "https://outside.example.com"

    private val server = ServerInfo(
        id = "server-1",
        name = "Test Server",
        address = primary,
        alternateAddresses = listOf(alternate),
    )

    @BeforeTest
    fun setup() {
        reachable.clear()
        probeCalls.clear()
        router = ServerAddressRouter()
        router.prober = { address ->
            probeCalls.add(address)
            AddressProbeResult(reachable = address in reachable, serverId = "server-1", serverName = "Test")
        }
    }

    @Test
    fun `configure selects the primary as active`() {
        router.configure(server)

        assertEquals(primary, router.activeAddress.value)
        assertTrue(router.hasAlternates)
        assertEquals(listOf(primary, alternate), router.preferenceOrder)
    }

    @Test
    fun `configure without alternates has no failover`() {
        router.configure(server.copy(alternateAddresses = emptyList()))

        assertFalse(router.hasAlternates)
        assertEquals(listOf(primary), router.preferenceOrder)
    }

    @Test
    fun `clear resets routing`() {
        router.configure(server)
        router.clear()

        assertNull(router.activeAddress.value)
        assertFalse(router.hasAlternates)
    }

    @Test
    fun `reselect moves to alternate when primary is unreachable`() = runTest {
        router.configure(server)
        reachable += alternate

        val changed = router.reselectActiveEndpoint()

        assertTrue(changed)
        assertEquals(alternate, router.activeAddress.value)
        // Probed in preference order and stopped at the first success.
        assertEquals(listOf(primary, alternate), probeCalls)
    }

    @Test
    fun `reselect keeps primary when it is reachable`() = runTest {
        router.configure(server)
        reachable += primary
        reachable += alternate

        val changed = router.reselectActiveEndpoint()

        assertFalse(changed)
        assertEquals(primary, router.activeAddress.value)
    }

    @Test
    fun `reselect switches back to primary once it answers again`() = runTest {
        router.configure(server)
        reachable += alternate
        router.reselectActiveEndpoint()
        assertEquals(alternate, router.activeAddress.value)

        // Arriving home: the primary answers again.
        reachable += primary
        val changed = router.reselectActiveEndpoint()

        assertTrue(changed)
        assertEquals(primary, router.activeAddress.value)
    }

    @Test
    fun `reselect keeps the current address when everything is unreachable`() = runTest {
        router.configure(server)
        reachable += alternate
        router.reselectActiveEndpoint()

        // Going fully offline.
        reachable.clear()
        val changed = router.reselectActiveEndpoint()

        assertFalse(changed)
        assertEquals(alternate, router.activeAddress.value)
    }

    @Test
    fun `reselect throttles repeated calls`() = runTest {
        router.configure(server)
        reachable += primary

        router.reselectActiveEndpoint(minIntervalMs = 60_000)
        router.reselectActiveEndpoint(minIntervalMs = 60_000)

        // The second call fell inside the throttle window and never probed.
        assertEquals(1, probeCalls.size)
    }

    @Test
    fun `reselect is a no-op when no server is configured`() = runTest {
        assertFalse(router.reselectActiveEndpoint())
        assertNull(router.activeAddress.value)
    }

    @Test
    fun `configure with changed primary resets active to the new primary`() = runTest {
        router.configure(server)
        reachable += alternate
        router.reselectActiveEndpoint()
        assertEquals(alternate, router.activeAddress.value)

        // Manual primary/alternate swap in Server Management.
        router.configure(
            server.copy(
                address = alternate,
                alternateAddresses = listOf(primary),
            )
        )

        assertEquals(alternate, router.activeAddress.value)
        assertEquals(listOf(alternate, primary), router.preferenceOrder)
    }

    @Test
    fun `configure preserves active across same-endpoint republish`() = runTest {
        router.configure(server)
        reachable += alternate
        router.reselectActiveEndpoint()

        // Engine re-publishes the same server with auth state attached.
        router.configure(server.copy(userId = "user-1", isConnected = true))

        assertEquals(alternate, router.activeAddress.value)
    }

    @Test
    fun `markActive ignores unknown addresses`() {
        router.configure(server)

        router.markActive("https://evil.example.com")

        assertEquals(primary, router.activeAddress.value)
    }

    @Test
    fun `rewriteToActive retargets a primary URL onto the active alternate`() {
        val portedPrimary = "https://home.example.com:8920"
        router.configure(server.copy(address = portedPrimary))
        router.markActive(alternate)

        val url = "$portedPrimary/Sessions?api_key=x".toHttpUrl()
        val rewritten = router.rewriteToActive(url)!!

        assertEquals("outside.example.com", rewritten.host)
        assertEquals(443, rewritten.port)
        assertEquals("/Sessions", rewritten.encodedPath)
        assertEquals("x", rewritten.queryParameter("api_key"))
    }

    @Test
    fun `rewriteToActive returns null for foreign hosts`() {
        router.configure(server)

        assertNull(router.rewriteToActive("https://github.com/releases".toHttpUrl()))
    }

    @Test
    fun `rewriteToActive returns null when already targeting active`() {
        router.configure(server)

        assertNull(router.rewriteToActive("$primary/System/Info".toHttpUrl()))
    }

    @Test
    fun `failoverCandidates puts active first then primary then alternates`() {
        router.configure(server)
        router.markActive(alternate)

        val url = "$primary/Items".toHttpUrl()
        val candidates = router.failoverCandidates(url)

        assertEquals(2, candidates.size)
        assertEquals("$alternate/Items".toHttpUrl(), candidates[0])
        assertEquals(url, candidates[1])
        // Path and query survive the rewrite.
        assertEquals("/Items", candidates[0].encodedPath)
    }

    @Test
    fun `failoverCandidates is empty for foreign hosts`() {
        router.configure(server)

        assertTrue(router.failoverCandidates("https://api.github.com/x".toHttpUrl()).isEmpty())
    }

    @Test
    fun `failoverCandidates single endpoint fast path returns the url itself`() {
        router.configure(server.copy(alternateAddresses = emptyList()))

        val url = "$primary/Items?api_key=x".toHttpUrl()
        val candidates = router.failoverCandidates(url)

        // The general path maps its lone candidate to the original instance,
        // not a retarget clone — the fast path must hand back that instance too.
        assertEquals(listOf(url), candidates)
        assertTrue(candidates[0] === url)
    }

    @Test
    fun `a successful request keeps the configured base and produces one candidate`() {
        val based = "https://[::1]:8920/stable"
        router.configure(server.copy(address = "$based/", alternateAddresses = emptyList()))
        assertEquals(based, router.activeAddress.value)
        val url = "$based/Items?api_key=x".toHttpUrl()
        assertEquals(listOf(url), router.failoverCandidates(url))
        router.markActive(url)
        assertEquals(based, router.activeAddress.value)
        assertNull(router.rewriteToActive(url))
    }

    @Test
    fun `probes and sticky routing use complete endpoints across different prefixes`() = runTest {
        val local = "$primary/jelly%20fin"
        val remote = "$alternate/proxy/stable"
        val config = server.copy(address = local, alternateAddresses = listOf(remote))
        router.configure(config)
        reachable += remote
        assertTrue(router.reselectActiveEndpoint())
        assertEquals(listOf(local, remote), probeCalls)
        val tail = "/Items/a%2Fb?fields=x%2By&fields=z"
        val request = "$local$tail".toHttpUrl()
        val routed = "$remote$tail".toHttpUrl()
        assertEquals(routed, router.rewriteToActive(request))
        assertEquals(listOf(routed, request), router.failoverCandidates(request))
        router.markActive(routed)
        router.configure(config.copy(userId = "signed-in"))
        assertEquals(remote, router.activeAddress.value)
        router.markActive(request)
        assertEquals(request, router.rewriteToActive(routed))
    }

    @Test
    fun `same origin routes by longest whole path and ignores sibling services`() {
        val base = "$primary/jelly"
        val nested = "$base/proxy"
        router.configure(server.copy(address = base, alternateAddresses = listOf(nested)))
        for (other in listOf("$primary/seerr", "$primary/jellyfin/Items")) {
            assertTrue(router.failoverCandidates(other.toHttpUrl()).isEmpty())
        }
        router.markActive("$nested/Items".toHttpUrl())
        assertEquals(nested, router.activeAddress.value)
        assertEquals("$nested/Items".toHttpUrl(), router.rewriteToActive("$base/Items".toHttpUrl()))
    }

    @Test
    fun `failover between root and subpath preserves the resource path`() {
        val based = "$alternate/stable"
        router.configure(server.copy(alternateAddresses = listOf(based)))
        val rootItem = "$primary/Items".toHttpUrl()
        val basedItem = "$based/Items".toHttpUrl()
        assertEquals(rootItem, router.rewriteToActive(basedItem))
        router.markActive(basedItem)
        assertEquals(basedItem, router.rewriteToActive(rootItem))
    }

    @Test
    fun `failoverCandidates single endpoint is empty for foreign hosts`() {
        router.configure(server.copy(alternateAddresses = emptyList()))

        assertTrue(router.failoverCandidates("https://api.github.com/x".toHttpUrl()).isEmpty())
    }

    @Test
    fun `addressString keeps explicit ports and drops default ports`() {
        assertEquals(
            "http://192.168.1.10:8096",
            router.addressString("http://192.168.1.10:8096/".toHttpUrl()),
        )
        assertEquals(
            "https://jelly.example.com",
            router.addressString("https://jelly.example.com:443/".toHttpUrl()),
        )
    }

    @Test
    fun `probe normalizes the address before probing`() = runTest {
        router.prober = { address ->
            assertEquals("https://outside.example.com", address)
            AddressProbeResult(reachable = true)
        }

        val result = router.probe("https://outside.example.com/")

        assertTrue(result.reachable)
    }

    @Test
    fun `probe adopts the bare address when a legacy emby suffix stops answering`() = runTest {
        // Jellyfin 12 removed the /emby route prefix: the suffixed probe
        // 404s — any HTTP response still counts "reachable", but no server
        // identity comes back.
        router.prober = { address ->
            if (address == "https://outside.example.com/emby") {
                AddressProbeResult(reachable = true)
            } else {
                AddressProbeResult(reachable = true, serverId = "server-1", serverName = "Test")
            }
        }

        val result = router.probe("https://outside.example.com/emby")

        assertTrue(result.reachable)
        assertEquals("server-1", result.serverId)
        assertEquals("https://outside.example.com", result.resolvedAddress)
    }

    @Test
    fun `probe keeps a legacy suffix address that still answers with an identity`() = runTest {
        // Reverse-proxy /emby deployments keep working — no rewrite.
        router.prober = { AddressProbeResult(reachable = true, serverId = "server-1", serverName = "Test") }

        val result = router.probe("https://outside.example.com/emby")

        assertTrue(result.reachable)
        assertNull(result.resolvedAddress)
    }

    @Test
    fun `probe leaves a legacy suffix address alone when the bare address is dead too`() = runTest {
        router.prober = { _ ->
            AddressProbeResult(reachable = false, error = java.io.IOException("down"))
        }

        val result = router.probe("https://outside.example.com/emby")

        assertFalse(result.reachable)
        assertNull(result.resolvedAddress)
    }
}
