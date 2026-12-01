package com.raulshma.jellyplay.core.ui.viewmodel

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Zero-tolerance ratchet against unremembered Compose state allocations
 * (`mutableStateOf`, `mutableIntStateOf`, `mutableLongStateOf`,
 * `mutableFloatStateOf`, `mutableDoubleStateOf`, `mutableStateListOf`,
 * `mutableStateMapOf`) directly inside `@Composable` functions.
 *
 * Allocating a `MutableState` in composition without wrapping it in
 * `remember` / `rememberSaveable` recreates a fresh state holder on every
 * recomposition, dropping user input or churning allocations on every frame
 * (caught in `ChannelDetailContent.kt` and `HomeHero.kt` during the
 * 2026-12-01 audit).
 *
 * Like [ImplicitStateRatchetTest], this suite:
 *  - strips comments and string/char literal contents before scanning;
 *  - scans production Kotlin sources across both `shared/` and `app/src/` with
 *    a file-count floor so a broken walk cannot pass vacuously;
 *  - pairs its zero ceiling with [detectorPositiveAndNegativeControls] so a
 *    rotted detector fails immediately.
 */
class UnrememberedComposeStateRatchetTest {

    /** Floor: production Kotlin files scanned under shared/ + app/src/. */
    private val minScannedProductionFiles = 1_000

    private val stateFactoryRegex = Regex(
        """\bmutable(?:Int|Long|Float|Double)?State(?:Of|ListOf|MapOf)\s*(?:<[^>\n]+>)?\s*\(""",
    )

    private val productionSourceRegex = Regex("""(?:^|/)src/(?:main|commonMain|jvmShared|jvmMain|androidMain|phone|tv|store|fdroid|phoneStore|phoneFdroid|tvStore|tvFdroid)/kotlin/""")
    private val appProductionSourceRegex = Regex("""^app/src/(?:main|phone|tv|store|fdroid|phoneStore|phoneFdroid|tvStore|tvFdroid)/(?:java|kotlin)/""")

    private data class Violation(val path: String, val line: Int, val snippet: String)

    @Test
    fun noUnrememberedMutableStateAllocationsInComposables() {
        val root = repoRoot()
        val sources = productionKotlinSources(root)
        assertTrue(
            sources.size >= minScannedProductionFiles,
            "scanned only ${sources.size} production Kotlin files (expected >= $minScannedProductionFiles) — " +
                "source layout changed? Fix the scan in ${javaClass.simpleName} so it cannot pass vacuously.",
        )

        val violations = mutableListOf<Violation>()
        for (file in sources) {
            val rel = file.relativeTo(root).invariantSeparatorsPath
            val text = file.readText(Charsets.UTF_8)
            if ("@Composable" !in text || !stateFactoryRegex.containsMatchIn(text)) continue
            violations += findViolations(rel, text)
        }

        if (violations.isNotEmpty()) {
            val formatted = violations.joinToString(separator = "\n  ") { "${it.path}:${it.line}: ${it.snippet}" }
            fail(
                "Found ${violations.size} unremembered Compose state allocation(s) inside @Composable functions:\n  $formatted\n" +
                    "Wrap in `remember { … }` / `rememberSaveable { … }` or use a plain value when reactivity is not needed.",
            )
        }
    }

    /**
     * Shape-level rot guard (the ImplicitStateRatchetTest R4 idiom): a 0-ceiling
     * scan can pass vacuously if the parser stops recognizing bad shapes.
     */
    @Test
    fun detectorPositiveAndNegativeControls() {
        val sample = """
            package test

            class StateHolder {
                val okClassField = mutableStateOf(false)
            }

            @Composable
            fun GoodRemembered(start: String) {
                val a = remember { mutableStateOf(0) }
                val b = remember(start) {
                    mutableIntStateOf(1)
                }
                val c = rememberSaveable(
                    saver = Saver(
                        save = { it.value },
                        restore = { saved ->
                            mutableStateOf(saved)
                        },
                    ),
                ) {
                    mutableStateOf(start)
                }
                // mutableStateOf("commented out")
                val note = "mutableStateOf(0)"
            }

            @Composable
            fun BadDirect(reducedMotion: Boolean) {
                val initOnly = rememberSaveable(init = { mutableStateOf(0) })
                val leaked = mutableStateOf(0)
                val qualified = if (reducedMotion) {
                    androidx.compose.runtime.mutableStateOf(1f)
                } else {
                    remember { mutableFloatStateOf(0.5f) }
                }
                val list = mutableStateListOf<String>()
                val map = mutableStateMapOf<String, Int>()
            }
        """.trimIndent()

        val hits = findViolations("Sample.kt", sample)
        assertEquals(
            4,
            hits.size,
            "Expected exactly 4 violations in positive/negative control fixture, got: $hits",
        )
        assertTrue(hits.any { "mutableStateOf(0)" in it.snippet })
        assertTrue(hits.any { "mutableStateOf(1f)" in it.snippet })
        assertTrue(hits.any { "mutableStateListOf" in it.snippet })
        assertTrue(hits.any { "mutableStateMapOf" in it.snippet })
    }

    private fun findViolations(path: String, rawSource: String): List<Violation> {
        val stripped = rawSource.stripCommentsAndStrings()
        val rawLines = rawSource.lines()
        val strippedLines = stripped.lines()

        val violations = mutableListOf<Violation>()

        // Track brace-delimited scopes: each entry marks whether it is a
        // @Composable function body, a `remember*` expression scope, or a
        // nested class/object/non-composable scope.
        var pendingComposable = false
        var waitingForComposableBody = false
        val composableBodyDepths = ArrayDeque<Int>()
        val nonComposableTypeDepths = ArrayDeque<Int>()
        val rememberBraceDepths = ArrayDeque<Int>()
        val rememberParenDepths = ArrayDeque<Int>()

        var braceDepth = 0
        var parenDepth = 0
        var awaitingRememberCallTarget = false
        var awaitingRememberTrailingLambda = false
        var rememberAngleDepth = 0
        var waitingForTypeBody = false

        for (lineIdx in strippedLines.indices) {
            val line = strippedLines[lineIdx]
            var col = 0
            while (col < line.length) {
                val c = line[col]

                if (rememberAngleDepth > 0) {
                    if (c == '<') rememberAngleDepth++
                    else if (c == '>') rememberAngleDepth--
                    col++
                    continue
                }

                if (!c.isWhitespace()) {
                    if (awaitingRememberCallTarget && c != '<' && c != '(' && c != '{') {
                        awaitingRememberCallTarget = false
                    }
                    if (awaitingRememberTrailingLambda && c != '{') {
                        awaitingRememberTrailingLambda = false
                    }
                }

                // Detect `@Composable` only at declaration level (not inside
                // parameter lists like `content: @Composable () -> Unit`).
                if (c == '@' && parenDepth == 0 && line.startsWith("@Composable", col) &&
                    !line.isIdentCharAt(col + "@Composable".length)
                ) {
                    pendingComposable = true
                    col += "@Composable".length
                    continue
                }

                if (c.isJavaIdentifierStart() && !line.isIdentCharAt(col - 1)) {
                    val end = line.identEnd(col)
                    val ident = line.substring(col, end)

                    if (pendingComposable && ident == "fun") {
                        pendingComposable = false
                        waitingForComposableBody = true
                    } else if (ident == "class" || ident == "object" || ident == "interface") {
                        // A nested class/object inside a composable owns its own
                        // instance fields rather than composition-scoped calls.
                        if (composableBodyDepths.isNotEmpty()) {
                            waitingForTypeBody = true
                        }
                        pendingComposable = false
                        waitingForComposableBody = false
                    } else if (ident == "remember" || ident == "rememberSaveable") {
                        awaitingRememberCallTarget = true
                    } else if (
                        composableBodyDepths.isNotEmpty() &&
                        nonComposableTypeDepths.isEmpty() &&
                        rememberBraceDepths.isEmpty() &&
                        rememberParenDepths.isEmpty() &&
                        stateFactoryRegex.matchAt(line, col) != null
                    ) {
                        val snippet = rawLines.getOrElse(lineIdx) { "" }.trim()
                        violations += Violation(path, lineIdx + 1, snippet)
                    }

                    col = end
                    continue
                }

                if (c == '=' && waitingForComposableBody && parenDepth == 0) {
                    val prev = if (col > 0) line[col - 1] else ' '
                    val next = if (col + 1 < line.length) line[col + 1] else ' '
                    if (prev !in charArrayOf('=', '!', '<', '>') && next != '=') {
                        // Expression-bodied @Composable fun (no `{ ... }` block).
                        waitingForComposableBody = false
                    }
                }

                when (c) {
                    '<' -> {
                        if (awaitingRememberCallTarget) {
                            rememberAngleDepth = 1
                        }
                    }
                    '(' -> {
                        parenDepth++
                        if (awaitingRememberCallTarget) {
                            awaitingRememberCallTarget = false
                            rememberParenDepths.addLast(parenDepth)
                        }
                    }
                    ')' -> {
                        if (rememberParenDepths.lastOrNull() == parenDepth) {
                            rememberParenDepths.removeLast()
                            awaitingRememberTrailingLambda = true
                        }
                        parenDepth = (parenDepth - 1).coerceAtLeast(0)
                    }
                    '{' -> {
                        braceDepth++
                        when {
                            waitingForComposableBody && parenDepth == 0 -> {
                                waitingForComposableBody = false
                                composableBodyDepths.addLast(braceDepth)
                            }
                            waitingForTypeBody -> {
                                waitingForTypeBody = false
                                nonComposableTypeDepths.addLast(braceDepth)
                            }
                            awaitingRememberCallTarget -> {
                                awaitingRememberCallTarget = false
                                rememberBraceDepths.addLast(braceDepth)
                            }
                            awaitingRememberTrailingLambda -> {
                                awaitingRememberTrailingLambda = false
                                rememberBraceDepths.addLast(braceDepth)
                            }
                        }
                    }
                    '}' -> {
                        if (rememberBraceDepths.lastOrNull() == braceDepth) {
                            rememberBraceDepths.removeLast()
                        }
                        if (nonComposableTypeDepths.lastOrNull() == braceDepth) {
                            nonComposableTypeDepths.removeLast()
                        }
                        if (composableBodyDepths.lastOrNull() == braceDepth) {
                            composableBodyDepths.removeLast()
                        }
                        braceDepth = (braceDepth - 1).coerceAtLeast(0)
                    }
                }
                col++
            }
        }

        return violations
    }

    private fun String.isIdentCharAt(index: Int): Boolean =
        index in indices && (this[index].isLetterOrDigit() || this[index] == '_')

    private fun String.identEnd(start: Int): Int {
        var i = start
        while (i < length && (this[i].isLetterOrDigit() || this[i] == '_')) i++
        return i
    }

    private fun productionKotlinSources(root: File): List<File> {
        val result = mutableListOf<File>()
        val shared = File(root, "shared")
        if (shared.isDirectory) {
            shared.walkTopDown()
                .onEnter { it.name != "build" }
                .filter { it.isFile && it.extension == "kt" }
                .filter { productionSourceRegex.containsMatchIn(it.relativeTo(root).invariantSeparatorsPath) }
                .forEach(result::add)
        }
        val appSrc = File(root, "app/src")
        if (appSrc.isDirectory) {
            appSrc.walkTopDown()
                .onEnter { it.name != "build" }
                .filter { it.isFile && it.extension == "kt" }
                .filter { appProductionSourceRegex.containsMatchIn(it.relativeTo(root).invariantSeparatorsPath) }
                .forEach(result::add)
        }
        return result
    }

    private fun repoRoot(): File {
        var dir: File? = File(System.getProperty("user.dir")).absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        fail("could not locate repo root (no settings.gradle.kts walking up from ${System.getProperty("user.dir")})")
    }

    private fun String.stripCommentsAndStrings(): String {
        val out = StringBuilder(length)
        var i = 0
        var inLine = false
        var inBlock = false
        var inString = false
        var inRawString = false
        var inChar = false
        while (i < length) {
            val c = this[i]
            val next = if (i + 1 < length) this[i + 1] else ' '
            val tripleQuote = c == '"' && next == '"' && i + 2 < length && this[i + 2] == '"'
            when {
                inLine -> if (c == '\n') { inLine = false; out.append(c) }
                inBlock -> if (c == '*' && next == '/') { inBlock = false; i++ } else if (c == '\n') out.append(c)
                inRawString -> when {
                    tripleQuote -> { inRawString = false; out.append("\"\"\""); i += 2 }
                    c == '\n' -> out.append(c)
                    else -> out.append(' ')
                }
                inString -> when {
                    c == '\\' -> { out.append(' '); i++ }
                    c == '\n' -> { inString = false; out.append(c) }
                    c == '"' -> { inString = false; out.append(c) }
                    else -> out.append(' ')
                }
                inChar -> when {
                    c == '\\' -> { out.append(' '); i++ }
                    c == '\'' -> { inChar = false; out.append(c) }
                    else -> out.append(' ')
                }
                else -> when {
                    c == '/' && next == '/' -> inLine = true
                    c == '/' && next == '*' -> inBlock = true
                    tripleQuote -> { inRawString = true; out.append("\"\"\""); i += 2 }
                    c == '"' -> { inString = true; out.append(c) }
                    c == '\'' -> { inChar = true; out.append(c) }
                    else -> out.append(c)
                }
            }
            i++
        }
        return out.toString()
    }
}
