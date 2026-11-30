package com.raulshma.jellyplay.feature.onboarding

import androidx.compose.runtime.Immutable

/**
 * The wizard's coarse phases. These are DERIVED from [OnboardingStep] — never a
 * second step axis. Regrouping a step moves its chapter with it, so the header,
 * progress rail and pager cannot disagree about where the user is.
 */
@Immutable
enum class OnboardingChapter {
    INTRO,
    LOOK,
    PLAY,
    SAFETY,
    FINISH,
}

@Immutable
enum class OnboardingStep(val index: Int, val chapter: OnboardingChapter) {
    WELCOME(0, OnboardingChapter.INTRO),
    APPEARANCE(1, OnboardingChapter.LOOK),
    HOME_LAYOUT(2, OnboardingChapter.LOOK),
    PLAYBACK(3, OnboardingChapter.PLAY),
    SUBTITLES(4, OnboardingChapter.PLAY),
    DOWNLOADS(5, OnboardingChapter.PLAY),
    SECURITY(6, OnboardingChapter.SAFETY),
    SEERR(7, OnboardingChapter.SAFETY),
    REVIEW(8, OnboardingChapter.FINISH),
    COMPLETION(9, OnboardingChapter.FINISH);

    companion object {
        val entries get() = OnboardingStep.entries
        val count get() = entries.size

        /**
         * Wizard completion at [page], in `0f..1f`: one step is already done on
         * the first page, so the progress line starts at one step rather than
         * empty. Out-of-range pages are coerced to the wizard bounds.
         */
        fun progressFraction(page: Int): Float {
            val clamped = page.coerceIn(0, entries.lastIndex)
            return (clamped + 1).toFloat() / count
        }

        /** Chapter of [page], clamped to the wizard's first phase. */
        fun chapterAt(page: Int): OnboardingChapter =
            entries.getOrNull(page)?.chapter ?: OnboardingChapter.INTRO

        /** True where [page] opens a new chapter — the rail uses the gap. */
        fun startsChapter(page: Int): Boolean =
            page in entries.indices && (page == 0 || entries[page].chapter != entries[page - 1].chapter)

        /** The step the primary action will land on, or null at the last page. */
        fun nextStepAfter(page: Int): OnboardingStep? = entries.getOrNull(page + 1)
    }
}
