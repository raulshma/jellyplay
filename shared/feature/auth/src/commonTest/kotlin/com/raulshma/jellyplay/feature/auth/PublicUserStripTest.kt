package com.raulshma.jellyplay.feature.auth

import com.raulshma.jellyplay.core.model.PublicUser
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the pure helpers behind the login screen's public-user avatars
 * ([PublicUserStrip] and the header's matched profile picture):
 *
 * 1. [publicUserAvatarUrl] emits the bearer-less `/Users/{id}/Images/Primary`
 *    URL with the stored image tag, normalizes compact 32-hex ids, trims a
 *    trailing server slash, and answers null whenever there is no picture to
 *    load — a tag-less user (never a doomed 404 round-trip) or an unusable
 *    address/id (the builder's "" refusals).
 * 2. [matchedPublicUser] is an exact, case-insensitive, whitespace-trimmed
 *    match; a blank username and an unknown name match nothing.
 */
class PublicUserStripTest {

    private val dashedGuid = "d27f3684-c285-863a-c935-d847f16548d1"
    private val compactGuid = "d27f3684c285863ac935d847f16548d1"

    private fun user(
        id: String = dashedGuid,
        name: String = "alice",
        primaryImageTag: String? = "tag1",
    ) = PublicUser(id = id, name = name, primaryImageTag = primaryImageTag, hasPassword = true)

    // ── publicUserAvatarUrl ─────────────────────────────────────────────────

    @Test
    fun avatarUrl_carriesTheTagAsCacheBuster() {
        assertEquals(
            "http://server/Users/$dashedGuid/Images/Primary?maxWidth=192&tag=tag1",
            publicUserAvatarUrl("http://server", user()),
        )
    }

    @Test
    fun avatarUrl_compactHexId_isNormalizedToDashed() {
        assertEquals(
            "http://server/Users/$dashedGuid/Images/Primary?maxWidth=192&tag=tag1",
            publicUserAvatarUrl("http://server", user(id = compactGuid)),
        )
    }

    @Test
    fun avatarUrl_trailingSlashOnServer_isTrimmed() {
        assertEquals(
            "http://server/Users/$dashedGuid/Images/Primary?maxWidth=192&tag=tag1",
            publicUserAvatarUrl("http://server/", user()),
        )
    }

    @Test
    fun avatarUrl_taglessUser_hasNoPictureToLoad() {
        // The directory only tags users who have a picture: null, so the
        // initials circle (or the header's generic icon) renders instead.
        assertNull(publicUserAvatarUrl("http://server", user(primaryImageTag = null)))
    }

    @Test
    fun avatarUrl_unusableAddressOrId_collapsesToNull() {
        assertNull(publicUserAvatarUrl("", user()))
        assertNull(publicUserAvatarUrl("http://server", user(id = "local-user-1")))
    }

    // ── matchedPublicUser ───────────────────────────────────────────────────

    @Test
    fun match_isExactAndCaseInsensitive() {
        val alice = user(name = "Alice")
        val users = listOf(alice, user(id = "u-2", name = "Bob"))

        assertEquals(alice, matchedPublicUser("Alice", users))
        assertEquals(alice, matchedPublicUser("aLiCe", users))
        assertEquals(users[1], matchedPublicUser("BOB", users))
    }

    @Test
    fun match_ignoresSurroundingWhitespace() {
        val alice = user(name = "Alice")

        assertEquals(alice, matchedPublicUser("  Alice ", listOf(alice)))
    }

    @Test
    fun match_neverMatchesASubstringOrBlank() {
        val users = listOf(user(name = "Alice"))

        // Typing "Ali" is on the way to a name — it must not borrow the avatar.
        assertNull(matchedPublicUser("Ali", users))
        assertNull(matchedPublicUser("Alice Smith", users))
        assertNull(matchedPublicUser("", users))
        assertNull(matchedPublicUser("   ", users))
        assertNull(matchedPublicUser("Alice", emptyList()))
    }
}
