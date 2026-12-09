package com.raulshma.jellyplay.core.ui.components.seerr

import com.raulshma.jellyplay.core.model.seerr.SeerrRadarrServiceDetail
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceProfile
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceRootFolder
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceServerDefaults
import com.raulshma.jellyplay.core.model.seerr.SeerrServiceTag
import com.raulshma.jellyplay.core.model.seerr.SeerrSonarrServiceDetail
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins the approve-with-options rungs of [SeerrRequestDefaults] and the
 * [ApproveServer] mapping the sheet reads them over: the candidate column,
 * every picker's own-then-default opening entry, the tags a server offers,
 * and — the reason the sheet lives beside the request sheet — that a
 * server's defaults are the request sheet's own resolution (nested /service/
 * fields outrank top-level ones), never a second read of that rule.
 */
class SeerrApproveDefaultsTest {

    private fun profile(id: Int) = SeerrServiceProfile(id = id, name = "Profile $id")

    private fun folder(id: Int, path: String) = SeerrServiceRootFolder(id = id, path = path)

    private fun tag(id: Int) = SeerrServiceTag(id = id, label = "tag-$id")

    private fun server(
        id: Int,
        isDefault: Boolean = false,
        is4k: Boolean = false,
        profiles: List<SeerrServiceProfile> = emptyList(),
        rootFolders: List<SeerrServiceRootFolder> = emptyList(),
        tags: List<SeerrServiceTag> = emptyList(),
        defaultProfileIndex: Int = 0,
        defaultRootFolderIndex: Int = 0,
    ) = ApproveServer(
        id = id,
        name = "Server $id",
        isDefault = isDefault,
        is4k = is4k,
        profiles = profiles,
        rootFolders = rootFolders,
        tags = tags,
        defaultProfileIndex = defaultProfileIndex,
        defaultRootFolderIndex = defaultRootFolderIndex,
    )

    private fun radarr(
        id: Int,
        name: String = "radarr-$id",
        isDefault: Boolean = false,
        activeProfileId: Int? = null,
        activeDirectory: String? = null,
        profiles: List<SeerrServiceProfile> = emptyList(),
        rootFolders: List<SeerrServiceRootFolder> = emptyList(),
        nested: SeerrServiceServerDefaults? = null,
    ) = SeerrRadarrServiceDetail(
        id = id,
        name = name,
        isDefault = isDefault,
        activeProfileId = activeProfileId,
        activeDirectory = activeDirectory,
        profiles = profiles,
        rootFolders = rootFolders,
        server = nested,
    )

    private fun nested(
        name: String = "Nested",
        isDefault: Boolean = false,
        activeProfileId: Int? = null,
        activeAnimeProfileId: Int? = null,
        activeDirectory: String? = null,
        activeAnimeDirectory: String? = null,
    ) = SeerrServiceServerDefaults(
        name = name,
        isDefault = isDefault,
        activeProfileId = activeProfileId,
        activeAnimeProfileId = activeAnimeProfileId,
        activeDirectory = activeDirectory,
        activeAnimeDirectory = activeAnimeDirectory,
    )

    // ── candidate column ──────────────────────────────────────────────────────

    @Test
    fun `a request is offered its own column`() {
        val regular = server(1)
        val fourK = server(2, is4k = true)

        assertEquals(listOf(regular), SeerrRequestDefaults.approveServers(listOf(regular, fourK), is4k = false))
        assertEquals(listOf(fourK), SeerrRequestDefaults.approveServers(listOf(regular, fourK), is4k = true))
    }

    @Test
    fun `every server is offered when none serves the request's column`() {
        val regular = server(1)
        val other = server(2)

        val offered = SeerrRequestDefaults.approveServers(listOf(regular, other), is4k = true)

        assertEquals(listOf(regular, other), offered)
        assertEquals(emptyList(), SeerrRequestDefaults.approveServers(emptyList(), is4k = false))
    }

    // ── opening entries ───────────────────────────────────────────────────────

    @Test
    fun `the server picker opens on the request's own server`() {
        val servers = listOf(server(1, isDefault = true), server(2), server(3))

        assertEquals(2, SeerrRequestDefaults.approveServerIndex(servers, requestId = 3))
    }

    @Test
    fun `an unlisted server id falls back to the default, then the first`() {
        val defaultSecond = listOf(server(1), server(2, isDefault = true), server(3))

        assertEquals(1, SeerrRequestDefaults.approveServerIndex(defaultSecond, requestId = 9))
        assertEquals(1, SeerrRequestDefaults.approveServerIndex(defaultSecond, requestId = null))
        assertEquals(0, SeerrRequestDefaults.approveServerIndex(listOf(server(1), server(2)), requestId = 9))
    }

    @Test
    fun `the profile and folder pickers open on the request's own entry, else the server default`() {
        val server = server(
            id = 1,
            profiles = listOf(profile(10), profile(11), profile(12)),
            rootFolders = listOf(folder(20, "/a"), folder(21, "/b")),
            defaultProfileIndex = 2,
            defaultRootFolderIndex = 1,
        )

        assertEquals(1, SeerrRequestDefaults.approveProfileIndex(server, requestProfileId = 11))
        assertEquals(2, SeerrRequestDefaults.approveProfileIndex(server, requestProfileId = 99))
        assertEquals(2, SeerrRequestDefaults.approveProfileIndex(server, requestProfileId = null))
        assertEquals(0, SeerrRequestDefaults.approveRootFolderIndex(server, requestRootFolder = "/a"))
        assertEquals(1, SeerrRequestDefaults.approveRootFolderIndex(server, requestRootFolder = "/zzz"))
        assertEquals(1, SeerrRequestDefaults.approveRootFolderIndex(server, requestRootFolder = null))
    }

    @Test
    fun `only the request's tags the server knows are offered`() {
        val server = server(1, tags = listOf(tag(1), tag(2), tag(3)))

        assertEquals(setOf(1, 3), SeerrRequestDefaults.approveTagIds(server, requestTags = listOf(3, 1, 7)))
        assertEquals(emptySet(), SeerrRequestDefaults.approveTagIds(server, requestTags = emptyList()))
        assertEquals(emptySet(), SeerrRequestDefaults.approveTagIds(server, requestTags = null))
        assertEquals(emptySet(), SeerrRequestDefaults.approveTagIds(server(2), requestTags = listOf(1)))
    }

    // ── the server mapping rides the request sheet's rule ────────────────────

    @Test
    fun `a radarr server maps with the request sheet's defaults and its nested identity`() {
        val mapped = radarr(
            id = 4,
            name = "top-level",
            isDefault = false,
            activeProfileId = 10,
            activeDirectory = "/top",
            profiles = listOf(profile(10), profile(11)),
            rootFolders = listOf(folder(20, "/top"), folder(21, "/nested")),
            nested = nested(name = "nested", isDefault = true, activeProfileId = 11, activeDirectory = "/nested"),
        ).toApproveServer()

        assertEquals("nested", mapped.name)
        assertTrue(mapped.isDefault)
        assertFalse(mapped.is4k)
        // Nested /service/ defaults outrank the top-level fields.
        assertEquals(1, mapped.defaultProfileIndex)
        assertEquals(1, mapped.defaultRootFolderIndex)
    }

    @Test
    fun `an unmatched or absent default opens a radarr server's pickers on the first entry`() {
        val unmatched = radarr(
            id = 1,
            activeProfileId = 99,
            profiles = listOf(profile(10), profile(11)),
            rootFolders = listOf(folder(20, "/a"), folder(21, "/b")),
        ).toApproveServer()
        assertEquals(0, unmatched.defaultProfileIndex)
        assertEquals(0, unmatched.defaultRootFolderIndex)

        val bare = radarr(id = 2).toApproveServer()
        assertEquals(0, bare.defaultProfileIndex)
        assertEquals(0, bare.defaultRootFolderIndex)
        assertEquals(emptyList(), bare.profiles)
    }

    @Test
    fun `a sonarr server maps onto its regular defaults - the request carries no anime flag`() {
        val mapped = SeerrSonarrServiceDetail(
            id = 7,
            name = "sonarr",
            is4k = true,
            profiles = listOf(profile(10), profile(11), profile(12)),
            rootFolders = listOf(folder(20, "/regular"), folder(21, "/anime")),
            server = nested(
                activeProfileId = 11,
                activeAnimeProfileId = 12,
                activeDirectory = "/regular",
                activeAnimeDirectory = "/anime",
            ),
        ).toApproveServer()

        assertTrue(mapped.is4k)
        assertEquals(1, mapped.defaultProfileIndex)
        assertEquals(0, mapped.defaultRootFolderIndex)
    }

    @Test
    fun `the mapped defaults feed the approve rung end to end`() {
        val service = radarr(
            id = 4,
            activeProfileId = 10,
            profiles = listOf(profile(10), profile(11)),
            rootFolders = listOf(folder(20, "/a"), folder(21, "/b")),
            nested = nested(activeProfileId = 11, activeDirectory = "/b"),
        )
        val servers = SeerrRequestDefaults.approveServers(
            all = listOf(service.toApproveServer(), service.copy(id = 5, is4k = true).toApproveServer()),
            is4k = false,
        )

        assertEquals(listOf(4), servers.map { it.id })
        assertEquals(0, SeerrRequestDefaults.approveServerIndex(servers, requestId = 5))
        assertEquals(1, SeerrRequestDefaults.approveProfileIndex(servers.single(), requestProfileId = null))
        assertEquals(1, SeerrRequestDefaults.approveRootFolderIndex(servers.single(), requestRootFolder = null))
    }
}
