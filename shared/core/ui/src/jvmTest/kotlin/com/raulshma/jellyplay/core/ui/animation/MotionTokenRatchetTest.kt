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

    // Generic spellings (`tween<Float>(`, `spring<IntSize>(`,
    // `keyframes(`, and the trailing-lambda `keyframes {`) must match
    // too — they were the holes the first census passed through. This
    // test is the ONLY motion-spec guard (the theme-token ratchet
    // deliberately does not duplicate it). `snap()` stays legal: it is
    // the instant constructor core-ui's own motion folds branch on
    // (`else snap()` in PlayerMotion), not a duration literal.
    private val specConstructors = Regex("""\b(tween|spring|keyframes)\s*(<[^>]*>)?\s*(\(|\{)""")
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

    /**
     * Second guard (landed with the ADR-0025 completeness pass): library
     * defaults are the quieter hole — a spec-less `fadeIn()`,
     * `expandVertically()`, `animateFloatAsState(target)` without
     * `animationSpec`, an `AnimatedVisibility` missing its exit leg, or a
     * Coil `crossfade(true)` all animate on library defaults that never
     * consult the motion scheme, so none of them collapse under the
     * reduced posture (decisions 10+17). This scan extracts every such
     * call's balanced argument list (comments/strings stripped) and
     * requires an explicit scheme spec, plus line bans for the literal
     * press/focus scales and per-index stagger delays that bypass the
     * tier-2 tokens (decisions 7+9).
     */
    @Test
    fun everyAnimationCallSiteCarriesASchemeSpec() {
        val root = repoRoot()
        val violations = sortedSetOf<String>()
        var scanned = 0
        val scannedByRoot = mutableMapOf<String, Int>()
        val counts = mutableMapOf<String, Int>()

        fun check(category: String, args: String, ok: Boolean, where: String) {
            counts[category] = (counts[category] ?: 0) + 1
            if (!ok) violations += "$where — $category"
        }

        val asStateCall = Regex(
            """\b(animate\w+AsState)\s*(<[^>]*>)?\s*\(""",
        )
        // Transition.animate* (infiniteTransition.animateFloat(...)): the
        // receiver-chained spelling the *AsState scan cannot see.
        val transitionAnimateCall = Regex(
            """\.animate(Float|Dp|Color|Int|IntOffset|Size|Rect|Value)\s*(<[^>]*>)?\s*\(""",
        )
        val enterPrimitive = Regex(
            """\b(fadeIn|fadeOut|expandVertically|expandHorizontally|expandIn|shrinkVertically|shrinkHorizontally|shrinkOut|scaleIn|scaleOut|slideInVertically|slideOutVertically|slideInHorizontally|slideOutHorizontally)\s*\(""",
        )
        val namedArg = Regex("""^[A-Za-z_]\w*\s*=""")

        // Line-level bans: literal scale targets and stagger delays.
        val lineBans = listOf(
            "coil crossfade(true)" to Regex("""\.crossfade\(\s*true\s*\)"""),
            "literal pressScale defaultScale" to Regex("""defaultScale\s*=\s*0\."""),
            "literal TV focusedScale" to Regex("""focusedScale\s*=\s*(?!1(?:\.0)?f\b)\d"""),
            "literal pressScaleValue" to Regex("""pressScaleValue\s*=\s*\d"""),
            "ungated literal press target" to
                Regex("""targetValue\s*=\s*if\s*\([^)]*[Pp]ressed[^)]*\)\s*0\.\d+f\s+else\s+1(?:\.0)?f"""),
            "per-index stagger delay" to Regex("""delay\(\s*\w*[Ii]ndex\w*\s*\*\s*[\d_]+L"""),
        )

        for (relativeRoot in roots) {
            val dir = root.resolve(relativeRoot)
            dir.walkTopDown().forEach { file ->
                if (!file.isFile || file.extension != "kt") return@forEach
                val relative = file.absoluteFile.relativeTo(root).path.replace(File.separatorChar, '/')
                if (relative.contains("Test.kt") || excludedFragments.any { relative.contains(it) }) {
                    return@forEach
                }
                scanned++
                scannedByRoot[relativeRoot] = (scannedByRoot[relativeRoot] ?: 0) + 1
                if (relative == tokenHome) return@forEach
                val text = stripCommentsAndStrings(file.readText())
                fun where(line: Int) = "$relative:$line"

                for ((line, args) in callArgs(text, Regex("""\bAnimatedVisibility\s*\("""))) {
                    val parts = topLevelParts(args)
                    val positional = parts.size >= 4 && parts[2].trim() == "enter" && parts[3].trim() == "exit"
                    val ok = positional ||
                        (parts.any { it.trim().startsWith("enter") } && parts.any { it.trim().startsWith("exit") })
                    check("AnimatedVisibility missing enter/exit", args, ok, where(line))
                }
                fun hasNamedSpec(args: String, names: Set<String>): Boolean =
                    topLevelParts(args).any { part -> names.any { part.trim().startsWith(it) } }
                for ((line, args) in callArgs(text, Regex("""\bAnimatedContent\s*\("""))) {
                    check(
                        "AnimatedContent missing transitionSpec", args,
                        hasNamedSpec(args, setOf("transitionSpec")), where(line),
                    )
                }
                for ((line, args) in callArgs(text, asStateCall)) {
                    check(
                        "animate*AsState missing animationSpec", args,
                        hasNamedSpec(args, setOf("animationSpec")), where(line),
                    )
                }
                for ((line, args) in callArgs(text, transitionAnimateCall)) {
                    check(
                        "Transition.animate* missing animationSpec", args,
                        hasNamedSpec(args, setOf("animationSpec")), where(line),
                    )
                }
                for ((line, args) in callArgs(text, Regex("""\banimateContentSize\s*\("""))) {
                    check(
                        "animateContentSize missing animationSpec", args,
                        hasNamedSpec(args, setOf("animationSpec")), where(line),
                    )
                }
                for ((line, args) in callArgs(text, Regex("""\banimateItem\s*\("""))) {
                    val ok = hasNamedSpec(args, setOf("placementSpec", "animationSpec"))
                    check("animateItem missing placementSpec", args, ok, where(line))
                }
                for ((line, args) in callArgs(text, enterPrimitive)) {
                    // Passes only with an explicit animationSpec (named, at
                    // the top level) or a POSITIONAL spec as first arg. Any
                    // named-first-arg call without animationSpec (offset/alpha/
                    // scale/clip only) rides library defaults — violation.
                    val parts = topLevelParts(args)
                    val first = parts.first().trim()
                    val ok = hasNamedSpec(args, setOf("animationSpec")) ||
                        (first.isNotEmpty() && !namedArg.containsMatchIn(first))
                    check("enter/exit primitive without scheme spec", args, ok, where(line))
                }
                text.lineSequence().forEachIndexed { index, lineText ->
                    for ((label, regex) in lineBans) {
                        if (regex.containsMatchIn(lineText)) {
                            violations += "${where(index + 1)} — $label"
                        }
                    }
                }
            }
        }

        // Floors against a vacuous pass (the scan-roots idiom above).
        val floors = mapOf(
            "AnimatedVisibility missing enter/exit" to 100,
            "AnimatedContent missing transitionSpec" to 8,
            "animate*AsState missing animationSpec" to 100,
            "animateContentSize missing animationSpec" to 8,
            "animateItem missing placementSpec" to 10,
            "enter/exit primitive without scheme spec" to 200,
            "Transition.animate* missing animationSpec" to 5,
        )
        for ((category, floor) in floors) {
            assertTrue(
                (counts[category] ?: 0) >= floor,
                "only ${counts[category] ?: 0} $category call sites scanned (floor $floor) — " +
                    "the extraction changed; fix ${javaClass.simpleName} instead of passing vacuously.",
            )
        }
        assertTrue(scanned >= 500, "scanned only $scanned Kotlin files — scan roots changed")
        for (relativeRoot in roots) {
            assertTrue(
                (scannedByRoot[relativeRoot] ?: 0) >= 50,
                "scan root $relativeRoot contributed only ${scannedByRoot[relativeRoot] ?: 0} files " +
                    "(floor 50) — the scan silently shrank; fix ${javaClass.simpleName}.",
            )
        }

        if (violations.isNotEmpty()) {
            fail(
                "animation call site(s) riding library defaults or literal interaction values " +
                    "(ADR-0025 decisions 3/7/9/10/17): $violations — pass an explicit " +
                    "MaterialTheme.motionScheme spec (both AnimatedVisibility legs), a named " +
                    "AnimationTokens value, or pressScaleTarget instead; growing this " +
                    "list requires amending ADR-0025.",
            )
        }
    }

    /** Balanced-paren argument extraction over comment/string-stripped text. */
    private fun callArgs(text: String, regex: Regex): List<Pair<Int, String>> {
        val out = mutableListOf<Pair<Int, String>>()
        for (m in regex.findAll(text)) {
            val open = m.range.last
            if (open >= text.length || text[open] != '(') continue
            var depth = 0
            var i = open
            var close = -1
            while (i < text.length) {
                when (text[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) {
                            close = i
                            break
                        }
                    }
                }
                i++
            }
            if (close < 0) continue
            val line = text.subSequence(0, m.range.first).count { it == '\n' } + 1
            out += line to text.substring(open + 1, close)
        }
        return out
    }

    /** Top-level comma split of an argument list (depth over (){}[]). */
    private fun topLevelParts(args: String): List<String> {
        val parts = mutableListOf<String>()
        var depth = 0
        var start = 0
        for (i in args.indices) {
            when (args[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> depth--
                ',' -> if (depth == 0) {
                    parts += args.substring(start, i)
                    start = i + 1
                }
            }
        }
        parts += args.substring(start)
        return parts
    }

    /** Blanks comments and string/char literal contents (shape preserved). */
    private fun stripCommentsAndStrings(text: String): String {
        val out = text.toCharArray()
        var i = 0
        val n = text.length
        fun blank(from: Int, until: Int) {
            for (k in from until minOf(until, n)) {
                if (out[k] != '\n') out[k] = ' '
            }
        }
        while (i < n) {
            when {
                text[i] == '/' && i + 1 < n && text[i + 1] == '/' -> {
                    var j = text.indexOf('\n', i)
                    if (j < 0) j = n
                    blank(i, j)
                    i = j
                }
                text[i] == '/' && i + 1 < n && text[i + 1] == '*' -> {
                    var j = text.indexOf("*/", i)
                    if (j < 0) j = n - 2
                    blank(i, j + 2)
                    i = j + 2
                }
                text[i] == '"' && text.startsWith("\"\"\"", i) -> {
                    var j = text.indexOf("\"\"\"", i + 3)
                    if (j < 0) j = n - 3
                    blank(i, j + 3)
                    i = j + 3
                }
                text[i] == '"' -> {
                    var j = i + 1
                    while (j < n) {
                        if (text[j] == '\\') {
                            j += 2
                            continue
                        }
                        if (text[j] == '"') break
                        j++
                    }
                    blank(i, j + 1)
                    i = j + 1
                }
                text[i] == '\'' -> {
                    // Char literal ('(' / '\'' etc.): blank it so a paren
                    // inside cannot truncate balanced-paren extraction.
                    var j = i + 1
                    if (j < n && text[j] == '\\') j++
                    if (j + 1 < n && text[j + 1] == '\'') {
                        blank(i, j + 2)
                        i = j + 2
                    } else {
                        i++
                    }
                }
                else -> i++
            }
        }
        return String(out)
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
