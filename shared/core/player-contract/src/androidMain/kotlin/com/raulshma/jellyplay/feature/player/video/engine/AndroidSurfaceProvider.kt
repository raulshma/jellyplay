package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context
import android.view.View
import android.view.ViewGroup

/**
 * Android surface-binding half of the [MediaEngine] contract, split out of the
 * common interface because `View`/`ViewGroup` cannot cross into commonMain
 * (. Every Android engine implements this alongside
 * [MediaEngine]; the Android player surfaces reach it via
 * `engine as? AndroidSurfaceProvider` (VideoPlayerScreen, PreviewEngineHost).
 *
 * The desktop engine exposes no View surface at all — mpv embeds into the OS
 * window handle directly — which is exactly why these members are not on the
 * common contract.
 */
interface AndroidSurfaceProvider {

    /**
     * Creates the engine's native video surface (`PlayerView` / `MPVView` /
     * `VLCVideoLayout`). Callers attach it to the Compose tree via
     * `AndroidView`; the engine keeps no reference beyond what its native
     * backend needs.
     */
    fun createSurfaceView(context: Context): View

    /**
     * Optionally reparents the engine's native subtitle `View`(s) into an
     * app-supplied [host] pinned outside the pinch/crop transform (ExoPlayer's
     * zoom-safe NATIVE_PINNED strategy). The engine sizes the views to its
     * video rect inside the host (not full-host MATCH_PARENT) so their native
     * frame geometry — libass frame size, fractional positions — stays
     * identical to the unzoomed rendering. Pass `null` to revert to default
     * in-frame parenting. Engines without a reparentable subtitle view no-op.
     *
     * Host requirements: the engine adds views WITHOUT explicit layout
     * params (the host generates its own params type — a foreign
     * `FrameLayout.LayoutParams` handed to a non-FrameLayout parent would
     * fail its `onLayout` cast), then applies the video rect through
     * whatever the generated params support: size always; left/top margins
     * on any [ViewGroup.MarginLayoutParams] host (the screen composits a
     * `FrameLayout`, which also receives physical `Gravity.LEFT|TOP` for the
     * margin anchor); gravity only on `FrameLayout` params. A host whose
     * params are neither margin- nor gravity-bearing gets exact sizing
     * without the rect offset — pass a `FrameLayout` (the only implementation
     * today) for full rect pinning.
     */
    fun setExternalSubtitleHost(host: ViewGroup?) {}
}
