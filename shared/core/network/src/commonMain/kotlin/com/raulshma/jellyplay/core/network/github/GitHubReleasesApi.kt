package com.raulshma.jellyplay.core.network.github

import com.raulshma.jellyplay.core.model.AppUpdateInfo
import com.raulshma.jellyplay.core.model.UpdateChannel

/**
 * One published release's notes metadata — the remote source of the What's
 * New feed. [version] is the tag minus any leading `v`; [date] is the
 * `published_at` timestamp reduced to `YYYY-MM-DD`; [title] is the
 * human-authored release name; [body] is the release-notes markdown (the
 * single authoring artifact behind both the update sheet's notes and the
 * What's New cards).
 */
data class GitHubReleaseNotes(
    val version: String,
    val date: String? = null,
    val title: String? = null,
    val body: String = "",
)

/**
 * Fetches JellyPlay release metadata from the GitHub Releases API and selects
 * the APK asset appropriate for the running flavor + ABI.
 */
interface GitHubReleasesApi {

    /**
     * Fetches the newest release on [channel], compares it to
     * [currentVersionName], and resolves the best-matching APK asset (flavor
     * + ABI, falling back to the universal build).
     *
     * @param currentVersionName The installed version name (e.g. `1.2.3`).
     * @param flavor The running product flavor: `phone` or `tv`
     *   (from the `app_platform` resValue; `Build.FLAVOR` is empty outside
     *   `:app`).
     * @param supportedAbis The device's preferred ABIs (from
     *   `Build.SUPPORTED_ABIS`), ordered most-preferred first.
     * @param channel Which release line to follow. [UpdateChannel.STABLE]
     *   reads `/releases/latest`, which never answers a pre-release.
     *   [UpdateChannel.BETA] reads the recent-releases list and takes the
     *   newest Android beta tag (`X.Y.Z-beta.N`, N in 1..97) — stable and
     *   non-beta pre-releases are passed over — behind the same allow-list
     *   gates.
     * @return Resolved update info, or failure on network/parse error.
     */
    suspend fun fetchLatestUpdate(
        currentVersionName: String,
        flavor: String,
        supportedAbis: Array<String>,
        channel: UpdateChannel = UpdateChannel.STABLE,
    ): Result<AppUpdateInfo>

    /**
     * Fetches the recent published STABLE releases (newest first, as GitHub
     * orders them) with their notes bodies — the What's New feed's remote
     * refresh. Pre-release entries (a desktop `-alpha.N`, an Android
     * `-beta.N`) are dropped: What's New is the history of shipped releases.
     * Same allow-list gates as [fetchLatestUpdate].
     *
     * @return The releases' notes metadata, or failure on network/parse
     *   error. An empty list is a legitimate (if unlikely) success.
     */
    suspend fun fetchReleaseNotes(): Result<List<GitHubReleaseNotes>>
}
