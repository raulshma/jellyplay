package com.raulshma.jellyplay.core.ui.animation

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Motion-token ratchet (ADR-0025 decisions 3+20): animation specs are
 * declared ONCE in the designsystem token home (`Motion.kt`); every other
 * main-source file consumes `MaterialTheme.motionScheme` or a named token
 * constructor (`fadeTweenSpec`/`delayedTweenSpec`/`loopTweenSpec`/
 * `functionalTweenSpec` for the value-driven, loop, and
 * functional-progress cases). A spec constructor — including the generic
 * `tween<Float>(`/`spring<IntSize>(` spellings — or a conditional/literal
 * `durationMillis =` outside the token home is the defect this guard
 * exists to prevent.
 *
 * The guard is a ratchet, not a freeze: it failed on today's residue
 * census when landed (the allowlist seeded from that census has since
 * burned down to empty as stages 1–4 re-homed every site). If a future
 * site genuinely cannot route through a token, the fix is a named token
 * in `Motion.kt` — growing an allowlist here requires amending ADR-0025.
 */
class MotionTokenRatchetTest {

    /** The one file allowed to construct specs. */
    private val tokenHome =
        "shared/core/designsystem/src/commonMain/kotlin/com/raulshma/jellyplay/core/designsystem/theme/Motion.kt"

    // Generic spellings (`tween<Float>(`, `spring<IntSize>(`) must match
    // too — they were the hole the first census passed through.
    private val specConstructors = Regex("""\b(tween|spring)\s*(<[^>]*>)?\s*\(""")
    // Literal AND conditional durations (`= if (reduced) 0 else …`): a
    // hand-rolled suppression ternary at a call site is a spec literal
    // wearing a guard. Token values and vars pass.
    private val durationLiteral = Regex("""durationMillis\s*=\s*(\d|if\b)""")

    /** Roots scanned for main-source Kotlin. */
    private val roots = listOf("app/src", "shared", "apps/desktop/src")

    /** Path fragments that mark test/generated trees (specs are free there). */
    private val excludedFragments = listOf(
        "/test/", "androidHostTest", "commonTest", "jvmTest", "/generated/", "/build/",
    )

    @Test
    fun noSpecLiteralsOutsideTheTokenHome() {
        val root = repoRoot()
        val offenders = sortedSetOf<String>()
        var scanned = 0
        var tokenHomeHits = 0

        for (relativeRoot in roots) {
            val dir = root.resolve(relativeRoot)
            assertTrue(dir.isDirectory, "missing scan root $relativeRoot — repo layout changed?")
            dir.walkTopDown().forEach { file ->
                if (!file.isFile || file.extension != "kt") return@forEach
                val relative = file.absoluteFile.relativeTo(root).path.replace(File.separatorChar, '/')
                if (relative.contains("Test.kt") ||
                    excludedFragments.any { relative.contains(it) }
                ) {
                    return@forEach
                }
                scanned++
                val hits = file.readLines().count { line ->
                    specConstructors.containsMatchIn(line) || durationLiteral.containsMatchIn(line)
                }
                if (hits > 0) {
                    if (relative == tokenHome) {
                        tokenHomeHits += hits
                    } else {
                        offenders += relative
                    }
                }
            }
        }

        // Floors keep the scan from passing vacuously (the
        // SharedModuleCiLaneGuardTest idiom): a real tree was walked, and
        // the token home really does declare the tree's specs.
        assertTrue(
            scanned >= 500,
            "scanned only $scanned Kotlin files — the scan roots or exclusions changed; " +
                "fix ${javaClass.simpleName} instead of letting it pass vacuously.",
        )
        assertTrue(
            tokenHomeHits >= 10,
            "token home declares only $tokenHomeHits specs — specs may have moved " +
                "somewhere this guard does not exempt; re-home them in Motion.kt.",
        )

        if (offenders.isNotEmpty()) {
            fail(
                "spec literal(s) outside the designsystem token home (ADR-0025): " +
                    "$offenders — route through MaterialTheme.motionScheme or a named " +
                    "token (fadeTweenSpec/delayedTweenSpec/loopTweenSpec/functionalTweenSpec) instead; " +
                    "growing this list requires amending ADR-0025.",
            )
        }
    }

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        fail("could not locate repo root (no settings.gradle.kts walking up from ${System.getProperty("user.dir")})")
    }
}
