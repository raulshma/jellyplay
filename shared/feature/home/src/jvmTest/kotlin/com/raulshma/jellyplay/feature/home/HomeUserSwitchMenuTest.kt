package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.model.UserInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins the pure avatar URL helper of [HomeUserSwitchMenu] — the seam both the
 * app-bar chip and the quick user-switcher share:
 *
 * [userAvatarUrl] emits the bearer-less `/Users/{id}/Images/Primary` URL
 * with the SDK param order (maxWidth then tag), normalizes compact 32-hex
 * ids to dashed, trims a trailing server slash, and collapses the builder's
 * "" refusals (no address / non-GUID id) to null so the initials avatar
 * renders.
 *
 * The palette pairing (`avatarColorsFor` / `avatarColorPair`) moved with the
 * `UserAvatar` composable to core:ui — pinned there by `UserAvatarPaletteTest`.
 */
class HomeUserSwitchMenuTest {

    private val dashedGuid = "d27f3684-c285-863a-c935-d847f16548d1"
    private val compactGuid = "d27f3684c285863ac935d847f16548d1"

    private fun user(
        id: String = dashedGuid,
        serverAddress: String = "http://server",
        primaryImageTag: String? = null,
    ) = UserInfo(
        id = id,
        name = "Tester",
        serverAddress = serverAddress,
        accessToken = "token",
        primaryImageTag = primaryImageTag,
    )

    // ── userAvatarUrl ───────────────────────────────────────────────────────

    @Test
    fun userAvatarUrl_dashedGuid_buildsBearinglessPrimaryUrlWithParamsInSdkOrder() {
        val url = userAvatarUrl(user(primaryImageTag = "tag1"))
        assertEquals(
            "http://server/Users/$dashedGuid/Images/Primary?maxWidth=96&tag=tag1",
            url,
        )
    }

    @Test
    fun userAvatarUrl_compactHexId_isNormalizedToDashed() {
        val url = userAvatarUrl(user(id = compactGuid))
        assertEquals(
            "http://server/Users/$dashedGuid/Images/Primary?maxWidth=96",
            url,
        )
    }

    @Test
    fun userAvatarUrl_taglessUser_omitsTagParam() {
        val url = userAvatarUrl(user())
        // A tag-less URL is fully valid (cache-busting only) — no empty tag param.
        assertEquals("http://server/Users/$dashedGuid/Images/Primary?maxWidth=96", url)
    }

    @Test
    fun userAvatarUrl_trailingSlashOnServer_isTrimmed() {
        val url = userAvatarUrl(user(serverAddress = "http://server/"))
        assertEquals("http://server/Users/$dashedGuid/Images/Primary?maxWidth=96", url)
    }

    @Test
    fun userAvatarUrl_customMaxWidth_isPassedThrough() {
        val url = userAvatarUrl(user(), maxWidth = 256)
        assertEquals("http://server/Users/$dashedGuid/Images/Primary?maxWidth=256", url)
    }

    @Test
    fun userAvatarUrl_blankServerAddress_collapsesToNull() {
        // "" → the initials avatar must render instead of a dead URL.
        assertNull(userAvatarUrl(user(serverAddress = "")))
        assertNull(userAvatarUrl(user(serverAddress = "   ")))
    }

    @Test
    fun userAvatarUrl_nonGuidId_collapsesToNull() {
        assertNull(userAvatarUrl(user(id = "local-user-1")))
    }
}
