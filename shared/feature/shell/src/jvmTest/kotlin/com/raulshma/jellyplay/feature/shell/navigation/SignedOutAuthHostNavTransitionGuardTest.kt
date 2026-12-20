package com.raulshma.jellyplay.feature.shell.navigation

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Nav-transition seam guard (source-scan, plain text — balanced-extraction
 * shape as the settings scaffold wiring guard).
 *
 * Every NavDisplay host must funnel EACH of its three transition specs
 * (forward, pop, predictive pop) through the ONE shared resolver
 * (`resolveNavTransition` in :shared:core:ui): the signed-in phone/TV
 * shell, the desktop scaffold, and this module's [SignedOutAuthHost].
 * The signed-out host previously composed NavDisplay with NO specs at
 * all — Nav3 library defaults, an untokenized second motion path outside
 * the MotionTokenRatchet's reach (ADR-0025 d17/d20). Compile gates cannot
 * see a missing or defaulted transitionSpec; this scan is the gate.
 *
 * The host census is discovered, not hardcoded: every production Kotlin
 * file composing a `NavDisplay(` call is a host and must pass. The three
 * known hosts are asserted as a floor so a broken scan (moved root,
 * renamed layout) fails loudly instead of passing vacuously — a future
 * fourth host joins the census automatically and is held to the same
 * funnel. Known limitation, accepted fail-closed: a spec passed by
 * variable reference (`transitionSpec = mySpec`) does not contain the
 * resolver call textually and fails here — inline the funnel call.
 */
class SignedOutAuthHostNavTransitionGuardTest {

    private val knownHostPaths = listOf(
        "shared/feature/shell/src/jvmShared/kotlin/com/raulshma/jellyplay/feature/shell/navigation/SignedOutAuthHost.kt",
        "app/src/main/java/com/raulshma/jellyplay/navigation/MainNavDisplay.kt",
        "apps/desktop/src/main/kotlin/com/raulshma/jellyplay/desktop/DesktopNavScaffold.kt",
    )

    private val specNames = listOf(
        "transitionSpec",
        "popTransitionSpec",
        "predictivePopTransitionSpec",
    )

    private val navDisplayCall = Regex("""\bNavDisplay\s*\(""")
    private val testSourceDir = Regex("""/src/(test|androidHostTest|commonTest|jvmTest|androidTest)/""")

    @Test
    fun everyNavDisplayHost_wiresAllThreeSpecsThroughSharedResolver() {
        val root = repoRoot()
        val hosts = navDisplayHosts(root)
        assertTrue(hosts.isNotEmpty(), "NavDisplay census is empty — scan roots/layout changed?")
        for (known in knownHostPaths) {
            assertTrue(
                known in hosts,
                "known NavDisplay host $known missing from the census — layout changed?",
            )
        }
        for (path in hosts) {
            val text = stripComments(root.resolve(path).readText())
            val match = navDisplayCall.find(text)
            assertTrue(match != null, "$path: census matched without a NavDisplay call?")
            val args = extractCallArgs(text, match!!.range.last)
            for (spec in specNames) {
                val segment = topLevelArg(args, spec)
                assertTrue(
                    segment != null,
                    "$path: NavDisplay is missing `$spec` — every host must wire " +
                        "all three specs through resolveNavTransition",
                )
                assertTrue(
                    segment!!.contains("resolveNavTransition("),
                    "$path: `$spec` does not funnel through the ONE shared " +
                        "resolveNavTransition seam (core:ui) — per-host copies and " +
                        "library defaults are retired (ADR-0025 d17/d20)",
                )
            }
        }
    }

    @Test
    fun noHost_keepsAPerHostResolverCopy() {
        val root = repoRoot()
        for (path in navDisplayHosts(root)) {
            val text = stripComments(root.resolve(path).readText())
            assertTrue(
                !text.contains("fun AnimatedContentTransitionScope"),
                "$path: per-host resolver copies are retired — use the shared " +
                    "resolveNavTransition in core:ui",
            )
        }
    }
    /**
     * Production files composing a `NavDisplay(` call, repo-relative.
     * Test source sets (which legitimately quote the call in scans like
     * this one) and build outputs are excluded; `MainNavDisplay(` never
     * matches (`\b` before `NavDisplay` — the wrapper's own hosts are
     * found at their inner NavDisplay call).
     */
    private fun navDisplayHosts(root: File): List<String> =
        root.walkTopDown()
            .onEnter { dir -> dir.name !in setOf("build", ".git", ".gradle") }
            .filter { file ->
                file.isFile &&
                    file.extension == "kt" &&
                    !file.name.contains("Test") &&
                    !testSourceDir.containsMatchIn("/" + root.toPath().relativize(file.toPath()).toString())
            }
            .filter { file -> navDisplayCall.containsMatchIn(stripComments(file.readText())) }
            .map { file -> root.toPath().relativize(file.toPath()).toString().replace(File.separatorChar, '/') }
            .sorted()
            .toList()

    /** The balanced-paren argument block starting at the call's `(`. */
    private fun extractCallArgs(text: String, openParenIndex: Int): String {
        var depth = 0
        var inString = false
        var i = openParenIndex
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                if (c == '\\') i++
                else if (c == '"') inString = false
            } else {
                when (c) {
                    '"' -> inString = true
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return text.substring(openParenIndex + 1, i)
                    }
                }
            }
            i++
        }
        error("unbalanced NavDisplay call at index $openParenIndex")
    }

    /** The top-level named argument [name]'s full `name = value` segment, or null. */
    private fun topLevelArg(args: String, name: String): String? =
        splitTopLevel(args).firstOrNull { segment ->
            val trimmed = segment.trimStart()
            trimmed.startsWith(name) && trimmed.substring(name.length).trimStart().startsWith("=")
        }

    /** Splits on commas at paren/brace/bracket depth zero (string-aware). */
    private fun splitTopLevel(args: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var inString = false
        var start = 0
        var i = 0
        while (i < args.length) {
            val c = args[i]
            if (inString) {
                if (c == '\\') i++
                else if (c == '"') inString = false
            } else {
                when (c) {
                    '"' -> inString = true
                    '(', '{', '[' -> depth++
                    ')', '}', ']' -> depth--
                    ',' -> if (depth == 0) {
                        parts += args.substring(start, i)
                        start = i + 1
                    }
                }
            }
            i++
        }
        parts += args.substring(start)
        return parts
    }

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("could not locate repo root (no settings.gradle.kts walking up from ${System.getProperty("user.dir")})")
    }

    private fun stripComments(text: String): String = text
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""//[^\n]*"""), "")
}
