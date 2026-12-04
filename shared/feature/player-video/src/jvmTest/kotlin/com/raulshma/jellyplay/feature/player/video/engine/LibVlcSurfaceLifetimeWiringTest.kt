package com.raulshma.jellyplay.feature.player.video.engine

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail
import java.io.File

/**
 * Wiring guard for the libVLC surface lifetime: the seam-owned
 * `VLCVideoLayout` reference must SURVIVE a per-media reset (it dies only with
 * the engine), and [LibVlcPlayerEngine.load] must consume the deferred-play
 * latch inline when that layout already sits in a window.
 *
 * The screen seam creates ONE layout per ENGINE instance (`key(currentEngine)`
 * in VideoPlayerScreenSeams.android.kt — the factory never re-runs for a later
 * load on the same object), so the surface-attach listener fires at most once
 * per engine object. Any load that runs AFTER its layout attached — a binge
 * advance on the reused engine object ([PlayerSessionManager.initializeEngine]
 * reuses it for an unchanged player type), or a load that ran inside the seam
 * factory's suspension window — strands the deferred play forever once the
 * reference is dropped, and the deferred-play verifier surfaces its timeout
 * ("Playback failed to start" on every such LibVLC admission; the activity
 * resume hook is left with no layout to re-attach as well). ExoPlayer's
 * preserved-view rebuild path in `ExoPlayerEngine.load` documents the same
 * publication-before-load race for its PlayerView.
 *
 * The adapter cannot be instantiated in a unit lane (the native libVLC handle),
 * so the lifetime rule is pinned at the source — the
 * [com.raulshma.jellyplay.feature.player.video.SeekUserInitiatedWiringTest]
 * precedent. If a reformat trips a regex here, the assertion message names the
 * contract to restore — never delete an assertion to make a reformat pass.
 */
class LibVlcSurfaceLifetimeWiringTest {

    private fun moduleSource(relativePath: String): String {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        var moduleRoot: File? = null
        while (dir != null && moduleRoot == null) {
            if (File(dir, "src/commonMain/kotlin").isDirectory) moduleRoot = dir else dir = dir.parentFile
        }
        assertTrue(moduleRoot != null, "could not locate src/commonMain/kotlin from ${System.getProperty("user.dir")}")
        val file = File(moduleRoot, relativePath)
        assertTrue(file.isFile, "source file not found at ${file.path}")
        return file.readText()
    }

    /** Comment-stripped, so brace balancing (and the regexes) never trip on prose. */
    private val engineSource: String by lazy {
        moduleSource("src/androidMain/kotlin/com/raulshma/jellyplay/feature/player/video/engine/LibVlcPlayerEngine.kt")
            .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""//[^\n]*"""), "")
    }

    /** The balanced `{ … }` body of the function declared at [signature]. */
    private fun functionBody(source: String, signature: String): String {
        val open = source.indexOf(signature)
        assertTrue(open >= 0, "declaration not found: `$signature` — renamed?")
        val firstBrace = source.indexOf('{', open + signature.length)
        assertTrue(firstBrace >= 0, "no body brace after `$signature`")
        var depth = 0
        for (i in firstBrace until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(firstBrace + 1, i)
                }
            }
        }
        fail("unbalanced braces in the body of `$signature`")
    }

    @Test
    fun `the per-media reset keeps the seam-owned layout`() {
        val resetBody = functionBody(engineSource, "private fun resetForNextMedia()")
        assertFalse(
            Regex("""\bvideoLayout\s*=\s*null""").containsMatchIn(resetBody),
            "resetForNextMedia() must NOT drop videoLayout: it is shared by load() (every media) " +
                "and release(), and the screen seam never re-creates the layout for a reused " +
                "engine object — dropping it strands the next media's deferred play on an attach " +
                "event that never fires (the deferred-play timeout) and leaves onResumingNative() " +
                "nothing to re-attach. The layout dies with the engine, in release() only.",
        )
    }

    @Test
    fun `the terminal release drops the layout after the reset`() {
        val releaseBody = functionBody(engineSource, "override fun release()")
        assertTrue(
            Regex("""resetForNextMedia\(\)\s*videoLayout\s*=\s*null""").containsMatchIn(releaseBody),
            "release() must clear videoLayout right after the per-media reset: a released engine " +
                "must never re-attach a later surface view to a torn-down player",
        )
    }

    @Test
    fun `load consumes the deferred play inline when the layout is already attached`() {
        val loadBody = functionBody(engineSource, "override fun load(request: PlaybackRequest)")
        assertTrue(
            Regex(
                """videoLayout\s*\?\.takeIf \{ it\.isAttachedToWindow \}\s*\?\.let \{ layout ->""" +
                    """[\s\S]*?mp\.attachPreviewViews\(layout\)\s*mp\.play\(\)\s*pendingPlay = false""" +
                    """\s*deferredPlayVerifier\.consume\(\)""",
            ).containsMatchIn(loadBody),
            "load() must attach the new player to a layout that already sits in a window and " +
                "consume the latch there: that layout is attached for good (one per engine " +
                "instance), so its attach listener will not fire again. A layout that is not in " +
                "a window yet stays deferred for the listener — hence the isAttachedToWindow gate.",
        )
        assertTrue(
            Regex("""deferredPlayVerifier\.arm\(\)\s*videoLayout\s*\?\.takeIf""").containsMatchIn(loadBody),
            "the latch must arm (and its verify record open) BEFORE the inline consume arm — " +
                "consuming a record that was never armed would leave the load unverified",
        )
    }

    @Test
    fun `the surface-attach listener still replays the deferred play`() {
        assertTrue(
            Regex(
                """override fun onViewAttachedToWindow\(v: View\) \{[\s\S]*?mp\.attachPreviewViews\(layout\)""" +
                    """\s*if \(pendingPlay\) \{\s*pendingPlay = false\s*deferredPlayVerifier\.consume\(\)\s*mp\.play\(\)""",
            ).containsMatchIn(engineSource),
            "the attach listener is the deferred arm (a layout that was not in a window at " +
                "load time): it must attach the views and replay the play when the latch is armed",
        )
    }
}
