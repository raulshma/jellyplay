package com.raulshma.jellyplay.feature.player.video.engine

import android.content.Context
import android.view.View

/**
 * Android face of the common [NoOpMediaEngine]: the shared no-op body plus
 * the only Android residue — an empty [View] surface so the EXTERNAL pick
 * stays total in the Android surface-hosting paths (see [NoOpMediaEngine]'s
 * KDoc for why this class exists at all). The jvmMain twin is `JvmNoOpEngine`.
 */
internal class NoOpEngine : NoOpMediaEngine(), AndroidSurfaceProvider {

    // 6. UI binding
    override fun createSurfaceView(context: Context): View = View(context)
}
