package com.raulshma.jellyplay.baselineprofile

import android.os.Bundle
import android.os.SystemClock
import android.widget.EditText
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2

/**
 * Opt-in signed-in media fixture for baseline-profile generation.
 *
 * Supplied as Android instrumentation arguments:
 *
 * ```
 * -Pandroid.testInstrumentationRunnerArguments.jellyplay.baseline.fixture.server=http://10.0.2.2:8096
 * -Pandroid.testInstrumentationRunnerArguments.jellyplay.baseline.fixture.username=...
 * -Pandroid.testInstrumentationRunnerArguments.jellyplay.baseline.fixture.password=...
 * -Pandroid.testInstrumentationRunnerArguments.jellyplay.baseline.fixture.itemId=...
 * ```
 *
 * When server, username and itemId are present, the feature passes sign in,
 * reach Home, open the fixture item's details, start playback and require a
 * PLAYING media session for the target app before finishing. Partial/absent arguments preserve
 * the guarded unsigned-emulator behavior.
 *
 * Credential values are never logged, and [toString] deliberately omits them.
 */
internal class BaselineProfileFixture(
    val serverAddress: String,
    val username: String,
    val password: String,
    val itemId: String,
) {
    override fun toString(): String = "BaselineProfileFixture(itemId=$itemId)"
}

internal const val ARG_FIXTURE_SERVER = "jellyplay.baseline.fixture.server"
internal const val ARG_FIXTURE_USERNAME = "jellyplay.baseline.fixture.username"
internal const val ARG_FIXTURE_PASSWORD = "jellyplay.baseline.fixture.password"
internal const val ARG_FIXTURE_ITEM_ID = "jellyplay.baseline.fixture.itemId"

internal fun readBaselineProfileFixture(
    args: Bundle = InstrumentationRegistry.getArguments(),
): BaselineProfileFixture? {
    val serverAddress = args.getString(ARG_FIXTURE_SERVER)?.trim().orEmpty()
    val username = args.getString(ARG_FIXTURE_USERNAME)?.trim().orEmpty()
    val itemId = args.getString(ARG_FIXTURE_ITEM_ID)?.trim().orEmpty()
    if (serverAddress.isEmpty() || username.isEmpty() || itemId.isEmpty()) return null
    return BaselineProfileFixture(
        serverAddress = serverAddress,
        username = username,
        // Passwords are not trimmed: surrounding spaces are significant.
        password = args.getString(ARG_FIXTURE_PASSWORD).orEmpty(),
        itemId = itemId,
    )
}

private const val FIXTURE_SIGN_IN_TIMEOUT_MS = 90_000L
private const val FIXTURE_DETAILS_TIMEOUT_MS = 25_000L
private const val FIXTURE_PLAYBACK_TIMEOUT_MS = 45_000L
private const val SUBMIT_RETRY_INTERVAL_MS = 8_000L

/**
 * Signs the app into [fixture] when it is not already signed in. Existing
 * sessions on subsequent passes return as soon as Home is on screen.
 *
 * Fails the pass when the fixture was explicitly configured but Home cannot
 * be reached, so a configured generation cannot silently omit signed-in
 * screens and playback.
 */
internal fun MacrobenchmarkScope.ensureFixtureSignedIn(fixture: BaselineProfileFixture) {
    val deadline = SystemClock.uptimeMillis() + FIXTURE_SIGN_IN_TIMEOUT_MS
    var lastServerSubmitAt = 0L
    var lastCredentialsSubmitAt = 0L

    while (SystemClock.uptimeMillis() < deadline) {
        dismissFixtureOverlays()

        if (device.isSignedInHome()) return

        val now = SystemClock.uptimeMillis()
        when {
            device.hasObject(By.text(serverAddressLabel)) -> {
                if (now - lastServerSubmitAt >= SUBMIT_RETRY_INTERVAL_MS) {
                    if (submitServerAddress(fixture.serverAddress)) {
                        lastServerSubmitAt = now
                    }
                }
            }

            device.hasObject(By.text(usernameLabel)) &&
                device.hasObject(By.text(signInLabel)) -> {
                if (now - lastCredentialsSubmitAt >= SUBMIT_RETRY_INTERVAL_MS) {
                    if (submitCredentials(fixture.username, fixture.password)) {
                        lastCredentialsSubmitAt = now
                    }
                }
            }

            device.hasObject(By.text(skipLabel)) -> tapText(skipLabel)
            device.hasObject(By.text(startWatchingLabel)) -> tapText(startWatchingLabel)
            device.hasObject(By.text(addServerLabel)) -> tapText(addServerLabel)
        }
        SystemClock.sleep(POLL_INTERVAL_MS)
    }

    throw AssertionError("Baseline profile fixture did not reach signed-in Home")
}

/**
 * Deep-links [fixture]'s item, waits for its details action, starts playback
 * and requires a verified PLAYING state inside PlayerActivity.
 */
internal fun MacrobenchmarkScope.openFixtureDetailsAndPlayback(fixture: BaselineProfileFixture) {
    startDeepLinkAndWait(mediaDetailDeepLink(fixture.itemId))
    if (!waitForAndTapPlay()) {
        throw AssertionError("Baseline profile fixture details did not expose a Play action")
    }
    if (!waitForVerifiedPlayback()) {
        throw AssertionError("Baseline profile fixture playback did not reach verified PLAYING state")
    }
}

private fun MacrobenchmarkScope.dismissFixtureOverlays() {
    // Notification permission prompt on API 33+ after first sign-in.
    tapFirstPresent(By.text(allowLabel))

    // Self-update and post-update What's New sheets can outrank Home on a
    // release build with network access. Dismiss them before onboarding/auth.
    val updateSheetVisible =
        device.hasObject(By.textStartsWith("Update available")) ||
            device.hasObject(By.textStartsWith("Ready to install")) ||
            device.hasObject(By.text("Update failed")) ||
            device.hasObject(By.text("You're up to date"))
    if (updateSheetVisible) {
        if (!tapText("Later") && !tapText("Close")) {
            runCatching { device.pressBack() }
        }
    }
    if (device.hasObject(By.text(whatsNewGotItLabel))) tapText(whatsNewGotItLabel)

    // Never approve an unknown server certificate before entering credentials.
    check(!device.hasObject(By.text(tlsTrustLabel))) {
        "Baseline fixture requires a server certificate trusted by the test device"
    }
}

private fun MacrobenchmarkScope.submitServerAddress(serverAddress: String): Boolean {
    val field = firstEditText() ?: return false
    if (!setText(field, serverAddress)) return false
    device.hideKeyboardIfShown()
    return tapText(connectLabel)
}

private fun MacrobenchmarkScope.submitCredentials(username: String, password: String): Boolean {
    val fields = device.findObjects(By.clazz(EditText::class.java))
        .sortedBy { it.visibleBounds.centerY() }
    if (fields.size < 2) return false
    if (!setText(fields[0], username)) return false
    if (!setText(fields[1], password)) return false
    device.hideKeyboardIfShown()
    return tapClickableLabel(signInLabel)
}

private fun MacrobenchmarkScope.firstEditText(): UiObject2? =
    device.findObjects(By.clazz(EditText::class.java))
        .minByOrNull { it.visibleBounds.centerY() }

private fun MacrobenchmarkScope.setText(field: UiObject2, value: String): Boolean =
    runCatching {
        field.text = value
        SystemClock.sleep(INPUT_SETTLE_MS)
        true
    }.getOrDefault(false)

private fun UiDevice.hideKeyboardIfShown() {
    val dump = runCatching { executeShellCommand("dumpsys input_method") }.getOrDefault("")
    if (dump.contains("mInputShown=true") || dump.contains("mIsInputViewShown=true")) {
        runCatching { pressBack() }
        SystemClock.sleep(INPUT_SETTLE_MS)
    }
}

private fun MacrobenchmarkScope.tapText(label: String): Boolean {
    val node = device.findObject(By.text(label)) ?: return false
    return clickNode(node)
}

private fun MacrobenchmarkScope.tapClickableLabel(label: String): Boolean {
    val nodes = device.findObjects(By.text(label))
    if (nodes.isEmpty()) return false
    val target = nodes.firstOrNull { it.isClickable }
        ?: nodes.maxByOrNull { it.visibleBounds.centerY() }
        ?: return false
    return clickNode(target)
}

private fun MacrobenchmarkScope.tapFirstPresent(vararg selectors: BySelector): Boolean {
    for (selector in selectors) {
        val node = device.findObject(selector) ?: continue
        if (clickNode(node)) return true
    }
    return false
}

private fun MacrobenchmarkScope.clickNode(node: UiObject2): Boolean =
    runCatching {
        node.click()
        SystemClock.sleep(INPUT_SETTLE_MS)
        true
    }.getOrDefault(false)

private fun UiDevice.isSignedInHome(): Boolean =
    hasObject(By.text("Home")) && hasObject(By.text("Library"))

private fun MacrobenchmarkScope.waitForAndTapPlay(): Boolean {
    val start = SystemClock.uptimeMillis()
    val deadline = start + FIXTURE_DETAILS_TIMEOUT_MS
    var lastSwipeAt = start

    while (SystemClock.uptimeMillis() < deadline) {
        val play = findDetailsPlayNode()
        if (play != null && clickNode(play)) return true

        val now = SystemClock.uptimeMillis()
        // Give the details screen time to load before revealing a below-fold
        // primary action, then scroll gradually rather than racing the header.
        if (now - lastSwipeAt >= DETAILS_SWIPE_INTERVAL_MS) {
            val w = device.displayWidth
            val h = device.displayHeight
            runCatching { device.swipe(w / 2, h * 3 / 4, w / 2, h / 2, scrollSteps) }
            lastSwipeAt = now
        }
        SystemClock.sleep(POLL_INTERVAL_MS)
    }
    return false
}

private fun MacrobenchmarkScope.findDetailsPlayNode(): UiObject2? {
    for (label in detailsPlayLabels) {
        val byText = device.findObjects(By.text(label))
        val byDesc = device.findObjects(By.desc(label))
        val target = (byText + byDesc).firstOrNull { it.isClickable }
            ?: byText.firstOrNull()
            ?: byDesc.firstOrNull()
        if (target != null) return target
    }
    return null
}

private fun MacrobenchmarkScope.waitForVerifiedPlayback(): Boolean {
    val deadline = SystemClock.uptimeMillis() + FIXTURE_PLAYBACK_TIMEOUT_MS
    while (SystemClock.uptimeMillis() < deadline) {
        if (device.hasObject(By.text("Playback Error")) ||
            device.hasObject(By.textContains("Playback failed"))
        ) {
            return false
        }
        if (device.isPlayerActivityResumed() && device.isMediaSessionPlaying()) {
            return true
        }
        SystemClock.sleep(POLL_INTERVAL_MS)
    }
    return false
}

private fun UiDevice.isPlayerActivityResumed(): Boolean =
    runCatching { executeShellCommand("dumpsys activity activities") }
        .getOrDefault("")
        .lineSequence()
        .any { line ->
            line.contains("topResumedActivity") &&
            line.contains("$TARGET_PACKAGE/") && line.contains("PlayerActivity")
        }

private fun UiDevice.isMediaSessionPlaying(): Boolean {
    val sessions = runCatching { executeShellCommand("dumpsys media_session") }.getOrNull() ?: return false
    // Each session record identifies its package before the playback state.
    // Background audio from another app must not pass this check.
    var targetSession = false
    for (line in sessions.lineSequence().map { it.trim() }) {
        when {
            line.startsWith("package=") -> targetSession = line.substringAfter('=') == TARGET_PACKAGE
            targetSession && line.startsWith("state=") && line.contains("state=PLAYING(3)") -> return true
        }
    }
    return false
}

private const val POLL_INTERVAL_MS = 400L
private const val INPUT_SETTLE_MS = 200L
private const val DETAILS_SWIPE_INTERVAL_MS = 2_500L

private const val addServerLabel = "Add Server"
private const val serverAddressLabel = "Server Address"
private const val connectLabel = "Connect"
private const val usernameLabel = "Username"
private const val signInLabel = "Sign In"
private const val skipLabel = "Skip"
private const val startWatchingLabel = "Start Watching"
private const val allowLabel = "Allow"
private const val whatsNewGotItLabel = "Got it"
private const val tlsTrustLabel = "Trust and connect"

private val detailsPlayLabels = listOf("Play", "Resume", "Replay")
