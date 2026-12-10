package com.raulshma.jellyplay.feature.player.video

/**
 * Android face of the common [PlayerKeyBridge] — a typealias, not a second
 * object: `PlayerActivity.dispatchKeyEvent` (app module) and the
 * [installPlayerKeySink] actual below keep consuming this name, and the
 * sink/counter state is the one common instance. See [PlayerKeyBridge]'s
 * KDoc for the full rationale (the deterministic null-focus delivery path).
 */
typealias AndroidPlayerKeyBridge = PlayerKeyBridge
