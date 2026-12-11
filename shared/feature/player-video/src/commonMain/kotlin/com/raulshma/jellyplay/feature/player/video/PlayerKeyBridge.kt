package com.raulshma.jellyplay.feature.player.video

import androidx.compose.ui.input.key.KeyEvent

/**
 * The ONE deterministic player-key bridge — the common body behind the
 * platform faces (`AndroidPlayerKeyBridge` in androidMain, consumed by
 * `PlayerActivity.dispatchKeyEvent`; `DesktopPlayerKeyBridge` in jvmMain,
 * consumed by the desktop shell's preview forward). The twins carried
 * identical sink/delivery/install logic; the platform files are now
 * typealiases onto this object, so there is exactly one sink and one
 * delivery counter per process.
 *
 * Why a bridge at all (both platform stories, one mechanism): focus-based
 * key delivery alone can never be deterministic. On Android the TV focus
 * grab recovers focus per loss, but races (hide-edge windows, overlay
 * unmounts, View-level focus outside Compose) can still leave a D-pad press
 * with no Compose focus target — and Compose's null-focus fallback has no
 * topmost key-input node above the player to catch it, so every remote key
 * died while Back survived (the back dispatcher needs no focus). On desktop
 * the AWT/Compose focus flaps in continuous focus-less gaps even while the
 * re-assert works per-loss, and a key inside a gap died the same way.
 *
 * The deterministic path: the commonMain player screen installs its key
 * handler here while composed (through the [installPlayerKeySink] seam
 * actuals), and each shell offers the keys ITS normal dispatch did not
 * consume — Android's `PlayerActivity` (every unconsumed key, the
 * null-focus case) and desktop's `DesktopNavScaffold.onPreviewKeyEvent`
 * (every key, with or without a Compose focus owner, while the player route
 * is current) — via [deliver]. One arm set, one interpretation, whichever
 * path the key arrived by: the screen's sink lambda declines while its own
 * subtree holds focus (the focused chain owns the key — no double
 * interpretation) and interprets otherwise.
 *
 * [deliveryCount] is the harness's "did the key reach AND get interpreted
 * by the player's handler" probe: only sink-ACCEPTED deliveries count — a
 * declined offer (focused subtree, sheet open, non-vocabulary key) is NOT
 * a delivery.
 *
 * Public because the shells (app module's `PlayerActivity`, the desktop
 * app module) consume [deliver]/[deliveryCount] across the module edge —
 * the platform typealiases keep those names working.
 */
object PlayerKeyBridge {

    @Volatile
    private var sink: ((KeyEvent) -> Boolean)? = null

    @Volatile
    private var deliveryCount: Int = 0

    /** Whether a player screen's handler is installed right now. */
    val isArmed: Boolean get() = sink != null

    /** Total sink invocations since process start (reach probe). */
    fun deliveryCount(): Int = deliveryCount

    /**
     * Install/remove the composing player screen's handler. Screens reach it
     * through the module's [installPlayerKeySink]/[uninstallPlayerKeySink]
     * seam actuals; every other consumer must treat this as the screens'
     * seam plumbing, not an app-level API.
     */
    internal fun install(sink: ((KeyEvent) -> Boolean)?) {
        this.sink = sink
    }

    /**
     * Offer one key event to the installed player handler. False when no
     * screen is composed (activity hosting browse, sheet open, route not
     * up) or when the handler declines — the shell then keeps its default
     * handling for the key (which for D-pad keys means nothing, exactly the
     * pre-fix behavior; for desktop, the event continues through Compose's
     * normal dispatch unchanged).
     */
    fun deliver(event: KeyEvent): Boolean {
        val current = sink ?: return false
        val handled = runCatching { current(event) }.getOrDefault(false)
        if (handled) deliveryCount += 1
        return handled
    }

    /**
     * [install]'s dispose twin, identity-guarded: the sink is cleared only
     * when it is still [expected] — a stacked player installed a newer sink
     * that the popped screen must not disarm (Android's singleTask
     * onNewIntent swaps VOD ↔ live screens without a pop; a player pushed
     * over a live one on desktop is the same shape).
     */
    internal fun uninstall(expected: ((KeyEvent) -> Boolean)?) {
        if (sink === expected) sink = null
    }
}
