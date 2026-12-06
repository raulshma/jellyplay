package com.raulshma.jellyplay.desktop

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * CI lane-coverage guard (the TestFixturesScopeGuardTest idiom, pointed at
 * the workflow instead of the build graph).
 *
 * The lanes are DERIVED: a workflow step scans settings.gradle.kts for
 * include(":shared:…") and expands every hit into jvmJar +
 * compileAndroidMain (build lane) and jvmTest (test lane), so a new include
 * joins coverage by construction. A hand-enumerated list is the failure
 * mode: a module whose tasks are listed partially or not at all runs its
 * suite in no CI lane, and nothing compile-side can catch the omission —
 * the omission is a missing *invocation*, not missing code. The steps
 * therefore hold the derivation itself:
 *
 *  1. settings.gradle.kts still contains the shared includes the scan
 *     expects (floor — keeps the scan from passing vacuously);
 *  2. the workflow still contains the derivation step (the include-scan
 *     regex + the two lane-step interpolations);
 *  3. NO hand-enumerated `:shared:…:{jvmJar,compileAndroidMain,jvmTest,testAndroidHostTest}`
 *     task literal appears in the workflow — a partial hand list beside the
 *     derivation creates two mechanisms that drift apart. A genuine one-off
 *     special case must consciously update this test.
 *  4. androidHostTest lanes are ALSO derived (in the android-app job) by
 *     scanning each included `:shared:…` module's `build.gradle.kts` for
 *     `withHostTest {`, and every module with Kotlin files under
 *     `src/androidHostTest/` must declare `withHostTest {` so no host-test
 *     suite can go dark (the hand list previously missed feature:admin,
 *     feature:player-live, and feature:settings).
 */
class SharedModuleCiLaneGuardTest {

    /** Floor: the shared includes this guard expects. */
    private val minSharedModuleCount = 36

    /** Floor: the shared modules declaring `withHostTest {` this guard expects. */
    private val minAndroidHostTestModuleCount = 8

    private val sharedInclude = Regex("""include\("(:shared:[^"]+)"\)""")

    /** Matches a `withHostTest {` DSL block in a shared module's build.gradle.kts. */
    private val withHostTestDecl = Regex("""(?m)^\s*withHostTest\s*\{""")

    /** The derivation step's include-scan, as written in kmp-build.yml. */
    private val derivationScan =
        """grep -oE 'include\("(:shared:[^"]+)"\)' settings.gradle.kts"""

    /** The androidHostTest derivation scan, as written in kmp-build.yml. */
    private val hostTestDerivationScan =
        """grep -qE '^\s*withHostTest\s*\{' "${"$"}dir/build.gradle.kts""""

    /** The lane steps must interpolate the derived outputs. */
    private val buildLaneUsage = "steps.shared-modules.outputs.build_tasks"
    private val testLaneUsage = "steps.shared-modules.outputs.test_tasks"
    private val hostTestLaneUsage = "steps.android-host-tests.outputs.tasks"

    /** A hand-written shared task invocation — forbidden inside the workflow. */
    private val handListedTask =
        Regex(""":shared:[a-z0-9-]+(?::[a-z0-9-]+)*:(?:jvmJar|compileAndroidMain|jvmTest|testAndroidHostTest)""")

    @Test
    fun sharedLanesAreDerivedFromSettingsNotHandListed() {
        val root = repoRoot()
        val settings = root.resolve("settings.gradle.kts")
        assertTrue(settings.isFile, "missing settings.gradle.kts — repo layout changed?")

        val included = sharedInclude.findAll(settings.readText())
            .map { it.groupValues[1] }
            .toSortedSet()
        assertTrue(
            included.size >= minSharedModuleCount,
            "discovered only ${included.size} shared includes, expected >= " +
                "$minSharedModuleCount — settings.gradle.kts include style changed? Fix the " +
                "scan in ${javaClass.simpleName} (it must not pass vacuously).",
        )

        val workflowFile = root.resolve(".github/workflows/kmp-build.yml")
        assertTrue(workflowFile.isFile, "missing kmp-build.yml — CI restructured?")
        val workflow = workflowFile.readText()

        assertTrue(
            workflow.contains(derivationScan),
            "kmp-build.yml no longer scans settings.gradle.kts for shared includes — the " +
                "derive step was renamed/rewritten? The lanes must stay DERIVED (the hand " +
                "list is what let photos/shell/player-book/test-fixtures run in no lane).",
        )
        for (usage in listOf(buildLaneUsage, testLaneUsage, hostTestLaneUsage)) {
            assertTrue(
                workflow.contains(usage),
                "kmp-build.yml lane step no longer interpolates '$usage' — a lane stopped " +
                    "consuming the derived task list (back to a hand list?).",
            )
        }
        assertTrue(
            workflow.contains(hostTestDerivationScan),
            "kmp-build.yml no longer scans shared build.gradle.kts for withHostTest — " +
                "the androidHostTest derive step was renamed/rewritten?",
        )

        val handListed = handListedTask.findAll(workflow).map { it.value }.toSortedSet()
        if (handListed.isNotEmpty()) {
            fail(
                "hand-enumerated shared task literal(s) back in kmp-build.yml: $handListed — " +
                    "hand lists drift (that is how shared suites went dark); extend the " +
                    "derivation step instead, or update ${javaClass.simpleName} if a literal " +
                    "is genuinely required.",
            )
        }
    }

    /**
     * Replays the workflow's OWN derivation pipeline against the real
     * settings.gradle.kts: the grep pattern is lifted out of the workflow
     * text (so editing the scan there re-tests here), expanded with the
     * sed-style normalization, and compared against this guard's independent
     * capture-group extraction — a workflow-side scan edit that stops
     * recovering the full include set fails here, before CI runs a truncated
     * lane.
     */
    @Test
    fun workflowScanRecoversTheSameModuleSetAsThisGuard() {
        val root = repoRoot()
        val settingsText = root.resolve("settings.gradle.kts").readText()
        val workflowText = root.resolve(".github/workflows/kmp-build.yml").readText()

        val scanRegexText = Regex(
            """grep -oE '([^']+)' settings\.gradle\.kts""",
        ).find(workflowText)?.groupValues?.get(1)
            ?: fail("derive step's grep pattern not found in kmp-build.yml — derivation restructured?")
        val scan = Regex(scanRegexText)

        val fromWorkflowPipeline = scan.findAll(settingsText)
            .map { it.value }
            // The workflow's sed: strip include(" prefix and ") suffix.
            .map { it.removePrefix("include(\"").removeSuffix("\")") }
            .toSortedSet()
        val expected = sharedInclude.findAll(settingsText)
            .map { it.groupValues[1] }
            .toSortedSet()

        assertEquals(expected, fromWorkflowPipeline)
        assertTrue(
            fromWorkflowPipeline.size >= minSharedModuleCount,
            "workflow scan recovered only ${fromWorkflowPipeline.size} modules — regex rot.",
        )
    }

    /**
     * Replays the androidHostTest derivation against every included shared
     * module's build.gradle.kts and checks that no module owns Kotlin tests
     * under `src/androidHostTest/` without declaring `withHostTest {` (so a
     * host-test suite can never silently go dark in CI).
     */
    @Test
    fun androidHostTestLanesAreDerivedAndCoverEveryHostTestSourceSet() {
        val root = repoRoot()
        val settingsText = root.resolve("settings.gradle.kts").readText()
        val workflowText = root.resolve(".github/workflows/kmp-build.yml").readText()

        val hostScanRegexText = Regex(
            """grep -qE '([^']+)' "\$\{?dir\}?/build\.gradle\.kts"""",
        ).find(workflowText)?.groupValues?.get(1)
            ?: fail("androidHostTest derive step's grep pattern not found in kmp-build.yml")
        val workflowHostScan = Regex(hostScanRegexText, RegexOption.MULTILINE)

        val included = sharedInclude.findAll(settingsText)
            .map { it.groupValues[1] }
            .toSortedSet()

        val fromWorkflow = sortedSetOf<String>()
        val fromGuard = sortedSetOf<String>()
        val orphanHostTestSources = sortedSetOf<String>()

        for (module in included) {
            val moduleDir = root.resolve(module.removePrefix(":").replace(':', '/'))
            val buildFile = moduleDir.resolve("build.gradle.kts")
            assertTrue(buildFile.isFile, "missing build.gradle.kts for included module $module")
            val buildText = buildFile.readText()

            if (workflowHostScan.containsMatchIn(buildText)) fromWorkflow += module
            if (withHostTestDecl.containsMatchIn(buildText)) fromGuard += module

            val hostTestDir = moduleDir.resolve("src/androidHostTest")
            val hasHostTestKotlin = hostTestDir.isDirectory &&
                hostTestDir.walkTopDown().any { it.isFile && it.extension == "kt" }
            if (hasHostTestKotlin && module !in fromGuard) {
                orphanHostTestSources += module
            }
        }

        assertEquals(fromGuard, fromWorkflow)
        assertTrue(
            fromWorkflow.size >= minAndroidHostTestModuleCount,
            "androidHostTest derivation recovered only ${fromWorkflow.size} modules " +
                "(expected >= $minAndroidHostTestModuleCount) — regex rot?",
        )
        assertTrue(
            orphanHostTestSources.isEmpty(),
            "shared module(s) have src/androidHostTest Kotlin files without `withHostTest {` " +
                "in build.gradle.kts: $orphanHostTestSources — wire withHostTest so CI executes them.",
        )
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
