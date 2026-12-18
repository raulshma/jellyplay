package com.raulshma.jellyplay.core.model

/**
 * Artwork crossfade duration token (ADR-0025 decisions 10+17): the
 * RESTRAINED fast-effects duration. The Coil loader (core:data) is
 * process-fixed, so it carries this value as its default policy; the
 * level/posture fold lives in designsystem's `imageCrossfadeMillis`,
 * which resolves this same token per dial level at composable sites.
 */
object ImageCrossfadeTokens {
    const val RESTRAINED_MILLIS: Int = 250
}
