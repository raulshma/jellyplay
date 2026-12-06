package com.raulshma.jellyplay.core.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

/**
 * Result of an app self-update check against the GitHub Releases API.
 *
 * @property latestVersion The newest version on the checked release line,
 *   derived from the release tag with any leading `v` stripped — `1.2.3`, or
 *   `1.2.3-beta.2` when the beta channel is on and no newer stable is out.
 * @property htmlUrl Web URL of the release page.
 * @property releaseNotes The release body (GitHub-flavoured markdown) shown
 *   to the user as "what's new".
 * @property isUpdateAvailable True when [latestVersion] is newer than the
 *   currently installed version.
 * @property downloadAssetUrl `browser_download_url` of the APK asset chosen
 *   for this device's flavor + ABI, or null if no matching asset was found.
 * @property downloadAssetName File name of the chosen asset (for display).
 * @property releaseSize Total size of the chosen asset in bytes (best-effort;
 *   0 when unknown), used for the download progress indicator.
 */
@Immutable
data class AppUpdateInfo(
    val latestVersion: String,
    val htmlUrl: String,
    val releaseNotes: String,
    val isUpdateAvailable: Boolean,
    val downloadAssetUrl: String?,
    val downloadAssetName: String?,
    val releaseSize: Long,
)

/**
 * How long an update the user dismissed via "Later" stays hidden from the
 * launch-time auto-prompt for that same version. [NEVER] keeps that version
 * hidden until a newer release appears; manual checks always surface results.
 */
@Immutable
@Serializable
enum class UpdateDismissPeriod(
    val suppressMs: Long?,
) {
    HOURS_12(12L * 60 * 60 * 1000),
    HOURS_24(24L * 60 * 60 * 1000),
    DAYS_3(3L * 24 * 60 * 60 * 1000),
    WEEK_1(7L * 24 * 60 * 60 * 1000),
    NEVER(null),
    ;

    companion object {
        val DEFAULT = HOURS_24

        fun fromName(name: String?): UpdateDismissPeriod =
            name?.let { candidate -> entries.find { it.name == candidate } } ?: DEFAULT
    }
}

/**
 * Which release line the in-app updater follows.
 *
 * [STABLE] is every device's default: the stable line only. GitHub's
 * `/releases/latest` hides pre-releases, which is what keeps a beta away from
 * a device that never asked for one. [BETA] is the opt-in tester channel: it
 * follows the newest Android release overall, stables included, so a tester
 * rolls forward to the stable the moment it publishes.
 *
 * The choice is device-local (never synced, `self_update_channel`): it is a
 * tester's decision about one device, and a beta cannot install over a stable
 * that never opted in.
 */
@Immutable
@Serializable
enum class UpdateChannel {
    STABLE,
    BETA,
    ;

    companion object {
        val DEFAULT = STABLE

        fun fromName(name: String?): UpdateChannel =
            name?.let { candidate -> entries.find { it.name == candidate } } ?: DEFAULT
    }
}
