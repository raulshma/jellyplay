package com.raulshma.jellyplay.feature.player.video

/**
 * Desktop face of the common [PlayerKeyBridge] — a typealias, not a second
 * object: the desktop shell's preview forward, the session harness's
 * reach-probe and the [installPlayerKeySink] actual keep consuming this
 * name, and the sink/counter state is the one common instance. See
 * [PlayerKeyBridge]'s KDoc for the full rationale (the deterministic
 * focus-gap delivery path, the decline-while-focused double-interpretation
 * guard, and the accepted-only [PlayerKeyBridge.deliveryCount]).
 */
typealias DesktopPlayerKeyBridge = PlayerKeyBridge
