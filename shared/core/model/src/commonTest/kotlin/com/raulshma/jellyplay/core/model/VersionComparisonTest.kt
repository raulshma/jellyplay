package com.raulshma.jellyplay.core.model

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.Test

class VersionComparisonTest {

    @Test
    fun `compareVersions returns positive when first is newer`() {
        assertTrue(compareVersions("1.2.4", "1.2.3") > 0)
        assertTrue(compareVersions("2.0.0", "1.9.9") > 0)
        assertTrue(compareVersions("1.2", "1.1.9") > 0)
    }

    @Test
    fun `compareVersions returns negative when first is older`() {
        assertTrue(compareVersions("1.2.2", "1.2.3") < 0)
        assertTrue(compareVersions("1.9.9", "2.0.0") < 0)
    }

    @Test
    fun `compareVersions returns zero when equal`() {
        assertEquals(0, compareVersions("1.2.3", "1.2.3"))
        assertEquals(0, compareVersions("1.2", "1.2.0"))
    }

    @Test
    fun `compareVersions treats non-numeric segments as zero`() {
        assertEquals(0, compareVersions("1.2.x", "1.2.0"))
        assertTrue(compareVersions("1.2.1", "1.2.x") > 0)
    }

    @Test
    fun `compareVersions sorts pre-releases below their release`() {
        assertTrue(compareVersions("0.11.0-alpha.1", "0.11.0") < 0)
        assertTrue(compareVersions("0.11.0", "0.11.0-alpha.1") > 0)
    }

    @Test
    fun `compareVersions orders pre-release numbers numerically`() {
        assertTrue(compareVersions("0.11.0-alpha.2", "0.11.0-alpha.1") > 0)
        assertTrue(compareVersions("0.11.0-alpha.10", "0.11.0-alpha.9") > 0)
        assertEquals(0, compareVersions("0.11.0-alpha.1", "0.11.0-alpha.1"))
    }

    @Test
    fun `compareVersions orders pre-release channels lexically`() {
        // "alpha" < "beta" < "rc" per semver lexical identifier ordering.
        assertTrue(compareVersions("0.11.0-beta.1", "0.11.0-alpha.1") > 0)
        assertTrue(compareVersions("0.11.0-rc", "0.11.0-beta.1") > 0)
    }

    @Test
    fun `compareVersions still prefers newer numeric core across pre-releases`() {
        assertTrue(compareVersions("0.11.0-alpha.1", "0.10.7") > 0)
        assertTrue(compareVersions("0.12.0", "0.11.0-alpha.9") > 0)
    }

    // The beta channel's pick rides on this ordering: a tester moves from
    // beta to beta, and from the last beta to the stable.
    @Test
    fun `compareVersions orders Android beta ordinals then the stable`() {
        assertTrue(compareVersions("0.11.18-beta.2", "0.11.18-beta.1") > 0)
        assertTrue(compareVersions("0.11.18-beta.10", "0.11.18-beta.9") > 0)
        assertTrue(compareVersions("0.11.18", "0.11.18-beta.7") > 0)
        assertTrue(compareVersions("0.11.18-beta.1", "0.11.17") > 0)
    }

    @Test
    fun `isPreReleaseVersion is true for any hyphenated suffix`() {
        assertTrue(isPreReleaseVersion("0.11.18-beta.1"))
        assertTrue(isPreReleaseVersion("0.11.0-alpha.7"))
        assertTrue(isPreReleaseVersion("1.2.3-rc"))
    }

    @Test
    fun `isPreReleaseVersion is false for a stable name`() {
        assertFalse(isPreReleaseVersion("0.11.18"))
        assertFalse(isPreReleaseVersion("1.2"))
        assertFalse(isPreReleaseVersion(""))
    }

    @Test
    fun `isAndroidReleaseVersion accepts stables and betas only`() {
        assertTrue(isAndroidReleaseVersion("0.11.18"))
        assertTrue(isAndroidReleaseVersion("0.11.18-beta.1"))
        assertTrue(isAndroidReleaseVersion("0.11.18-beta.10"))
    }

    @Test
    fun `isAndroidReleaseVersion rejects everything else`() {
        // The desktop alpha lane's tags, a would-be rc, two-segment names,
        // and the raw GitHub tag (callers strip the leading `v` first).
        assertFalse(isAndroidReleaseVersion("0.11.0-alpha.1"))
        assertFalse(isAndroidReleaseVersion("0.11.18-rc.1"))
        assertFalse(isAndroidReleaseVersion("0.11.18-beta"))
        assertFalse(isAndroidReleaseVersion("0.11"))
        assertFalse(isAndroidReleaseVersion("v0.11.18"))
        assertFalse(isAndroidReleaseVersion(""))
    }
}
