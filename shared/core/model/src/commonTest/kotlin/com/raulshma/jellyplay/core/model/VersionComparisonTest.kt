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

    // The release ordering rides on this comparison: a beta sorts below its
    // own stable (the shared version-code space), and beta ordinals order
    // within a release; the beta line only ever compares betas against betas.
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
    fun `isAndroidStableVersion requires X Y Z and nothing else`() {
        // The desktop alpha lane's tags, a would-be rc, two-segment names,
        // and the raw GitHub tag (callers strip the leading `v` first) are
        // not Android stables.
        assertTrue(isAndroidStableVersion("0.11.18"))
        assertFalse(isAndroidStableVersion("0.11.18-beta.1"))
        assertFalse(isAndroidStableVersion("0.11.0-alpha.1"))
        assertFalse(isAndroidStableVersion("0.11.18-rc.1"))
        assertFalse(isAndroidStableVersion("0.11"))
        assertFalse(isAndroidStableVersion("v0.11.18"))
        assertFalse(isAndroidStableVersion(""))
    }

    @Test
    fun `isAndroidBetaVersion requires a beta ordinal in 1 through 97`() {
        assertTrue(isAndroidBetaVersion("0.12.1-beta.1"))
        assertTrue(isAndroidBetaVersion("0.12.1-beta.97"))
        assertFalse(isAndroidBetaVersion("0.12.1-beta.0"))
        assertFalse(isAndroidBetaVersion("0.12.1-beta.98"))
        assertFalse(isAndroidBetaVersion("0.12.1"))
        assertFalse(isAndroidBetaVersion("0.12.1-alpha.1"))
        assertFalse(isAndroidBetaVersion("0.11.18-beta"))
    }
}
