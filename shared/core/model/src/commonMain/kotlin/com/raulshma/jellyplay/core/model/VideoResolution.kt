package com.raulshma.jellyplay.core.model

/**
 * Resolution tier label ("4K" / "1440p" / "1080p" / "720p" / "480p") for a
 * video frame, judged on WIDTH first so a letterboxed frame still lands in its
 * release tier: a 3840×1600 remux is 4K and a 1920×800 Blu-ray is 1080p,
 * though neither reaches the tier's full height. Frames below every tier fall
 * back to their raw height ("360p"); no frame size yields null.
 *
 * Pure → directly unit-testable. Single owner of the ladder: the player's
 * metadata row, [mediaQualityLabel]'s 4K/HD/SD bucket and [mediaSpecChips]
 * all read it, so a letterboxed frame is classified the same everywhere.
 */
fun resolutionLabelFor(width: Int?, height: Int?): String? = when {
    (width != null && width >= 3800) || (height != null && height >= 2000) -> "4K"
    (width != null && width >= 2500) || (height != null && height >= 1400) -> "1440p"
    (width != null && width >= 1800) || (height != null && height >= 900) -> "1080p"
    (width != null && width >= 1200) || (height != null && height >= 700) -> "720p"
    (width != null && width >= 700) || (height != null && height >= 460) -> "480p"
    height != null && height > 0 -> "${height}p"
    else -> null
}
