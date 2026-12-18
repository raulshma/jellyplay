package com.raulshma.jellyplay.feature.settings

/**
 * Fake renderer for [SettingsSummaryPart]: literals pass through, resources
 * render as their stable `key` label. Shared by the commonTest appearance fold
 * and the jvmTest landing-page folds, so the lane split never duplicates it.
 */
internal fun fakeRenderPart(part: SettingsSummaryPart): String = when (part) {
    is SettingsSummaryPart.Literal -> part.text
    is SettingsSummaryPart.Token -> part.resource.key
    is SettingsSummaryPart.Formatted -> "${part.resource.key}(${part.arg})"
    is SettingsSummaryPart.Formatted2 -> "${part.resource.key}(${part.arg1}, ${part.arg2})"
    is SettingsSummaryPart.Plural -> "${part.resource.key}:${part.count}"
}

internal fun renderSummary(parts: List<SettingsSummaryPart>): String =
    joinSummaryTokens(parts.map(::fakeRenderPart))
