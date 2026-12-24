package com.raulshma.jellyplay.core.network.github

import com.raulshma.jellyplay.core.model.AppUpdateInfo
import com.raulshma.jellyplay.core.model.UpdateChannel
import com.raulshma.jellyplay.core.model.compareVersions
import com.raulshma.jellyplay.core.model.isAndroidBetaVersion
import com.raulshma.jellyplay.core.model.isPreReleaseVersion
import com.raulshma.jellyplay.core.network.NetworkLog
import com.raulshma.jellyplay.core.network.api.ApiException
import com.raulshma.jellyplay.core.network.api.HttpExecutor
import com.raulshma.jellyplay.core.network.api.fromNetwork
import com.raulshma.jellyplay.core.network.seerr.SeerrApiClientImpl
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * A single downloadable asset attached to a GitHub release. Public so the
 * asset-selection logic in [GitHubReleasesApiImpl.selectAsset] can be unit
 * tested; it is also the wire shape of `assets[]` on both release endpoints.
 */
@Serializable
data class GitHubReleaseAsset(
    val name: String? = null,
    @SerialName("browser_download_url") val browserDownloadUrl: String? = null,
    val size: Long = 0,
)

/**
 * One entry of the GitHub releases wire shape: `/releases/latest`, and every
 * item of the `/releases` list the beta channel reads. Public so the beta
 * channel's release picker
 * ([GitHubReleasesApiImpl.selectBetaChannelRelease]) is unit-testable, the
 * [GitHubReleaseAsset] precedent.
 */
@Serializable
data class GitHubRelease(
    @SerialName("tag_name") val tagName: String? = null,
    @SerialName("html_url") val htmlUrl: String? = null,
    val body: String? = null,
    val assets: List<GitHubReleaseAsset> = emptyList(),
)

class GitHubReleasesApiImpl(
    private val okHttpClient: OkHttpClient,
    // Overridable only so unit tests can point at a MockWebServer; production
    // wiring leaves these as the GitHub Releases endpoints.
    private val latestReleaseUrl: String = LATEST_RELEASE_URL,
    private val releasesListUrl: String = RELEASES_LIST_URL,
) : GitHubReleasesApi {

    private val json = SeerrApiClientImpl.lenientJson

    /**
     * The shared OkHttp execute chassis, shaped with GitHub's texts. No retry
     * (GitHub never had a `Resilient*` wrapper — the DI graph binds this impl
     * directly); Retry-After capture is new with the chassis fold so
     * `RetryPolicy` would honor the server's advice on the HTTP-failure arm.
     */
    private val http = HttpExecutor(
        okHttpClient = okHttpClient,
        options = HttpExecutor.Options(
            parseErrorMessage = { code, _ -> "GitHub request failed: $code" },
            formatNetworkError = { e -> e.message ?: "GitHub request failed" },
            captureRetryAfter = true,
            emptyBodyText = "Empty response from GitHub",
        ),
    )

    // GitHub's REST API serializes fields in snake_case (tag_name, html_url,
    // browser_download_url). kotlinx.serialization is case-sensitive and does
    // not map snake_case to camelCase automatically, so every mismatched field
    // needs an explicit @SerialName — otherwise it silently deserializes to
    // null under ignoreUnknownKeys=true, which made tagName come back empty and
    // the update check report "already latest" for every build.

    // The /releases list item: notes metadata only — no assets to vet, the
    // body is rendered (markdown/cards), never used to drive a download.
    @Serializable
    private data class GitHubReleaseListItem(
        @SerialName("tag_name") val tagName: String? = null,
        val name: String? = null,
        @SerialName("published_at") val publishedAt: String? = null,
        val body: String? = null,
    )

    override suspend fun fetchLatestUpdate(
        currentVersionName: String,
        flavor: String,
        supportedAbis: Array<String>,
        channel: UpdateChannel,
    ): Result<AppUpdateInfo> = try {
        withContext(Dispatchers.IO) {
            val release = when (channel) {
                UpdateChannel.STABLE -> fetchPinnedJson<GitHubRelease>(latestReleaseUrl)
                UpdateChannel.BETA -> fetchBetaChannelRelease()
            }
            toUpdateInfo(release, currentVersionName, flavor, supportedAbis)
        }.let { Result.success(it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: UpdateSecurityException) {
        // Fail closed WITHOUT the ApiException ladder: fromNetwork would
        // classify an IOException as retryable, and a repo-move/redirect
        // takeover must surface to the user, never be retried.
        Result.failure(e)
    } catch (e: ApiException) {
        // Already classified by the chassis (HTTP status with Retry-After,
        // or the empty-body arm) — pass through, never re-classify.
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(ApiException.fromNetwork(e, e.message ?: "GitHub request failed"))
    }

    /**
     * The beta channel's source: the recent-releases LIST, the one endpoint
     * that carries pre-releases (`/releases/latest` hides them — that is
     * what keeps a beta away from the stable app). It is already the What's
     * New feed's source, so the beta channel trusts no host or path the app
     * did not trust before. Thirty entries hold many release cycles of both
     * lanes.
     */
    private fun fetchBetaChannelRelease(): GitHubRelease {
        val releases = fetchPinnedJson<List<GitHubRelease>>(releasesListUrl)
        return selectBetaChannelRelease(releases)
            ?: throw ApiException(
                isRetryable = true,
                message = "No beta release found on the beta channel",
            )
    }

    override suspend fun fetchReleaseNotes(): Result<List<GitHubReleaseNotes>> = try {
        withContext(Dispatchers.IO) {
            var items = fetchPinnedJson<List<GitHubReleaseListItem>>(releasesListUrl)
            var notes = items.stableNotes()
            var page = 1
            // Only page past a full window of prereleases. Keep the usual single request
            // and build every subsequent URL from the pinned endpoint.
            while (notes.isEmpty() && items.size == RELEASES_PAGE_SIZE) {
                ensureActive()
                val url = releasesListUrl.toHttpUrl().newBuilder()
                    .setQueryParameter("page", (++page).toString())
                    .build()
                val next = fetchPinnedJson<List<GitHubReleaseListItem>>(url.toString())
                if (next == items) break // A server ignoring pagination must not loop forever.
                items = next
                notes = items.stableNotes()
            }
            notes
        }.let { Result.success(it) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: UpdateSecurityException) {
        Result.failure(e)
    } catch (e: ApiException) {
        Result.failure(e)
    } catch (e: Exception) {
        Result.failure(ApiException.fromNetwork(e, e.message ?: "GitHub request failed"))
    }

    private fun List<GitHubReleaseListItem>.stableNotes(): List<GitHubReleaseNotes> =
        mapNotNull { item ->
            val tag = versionOf(item.tagName)
            // Stable releases only: What's New is the history of SHIPPED
            // releases, and a pre-release (a desktop `-alpha.N`, an
            // Android `-beta.N`) is not shipped — testers read a beta's
            // notes in the update sheet and on its release page.
            if (tag.isBlank() || isPreReleaseVersion(tag)) null
            else GitHubReleaseNotes(
                version = tag,
                // ISO-8601 `2026-09-26T10:00:00Z` → display date.
                date = item.publishedAt?.takeIf { it.length >= 10 }?.take(10),
                title = item.name?.takeIf { it.isNotBlank() },
                body = item.body.orEmpty(),
            )
        }

    /**
     * Gate #1, shared by every release-endpoint read: GET [url], then verify
     * the FINAL post-redirect URL before a byte of the body is trusted.
     * OkHttp follows every redirect transparently (including cross-host), and
     * a moved repo lands as a 301 onto a different /repos/<owner>/ path on the
     * SAME host, which the host half alone cannot see. (Redirects are
     * deliberately NOT disabled — verifying the final URL is sufficient and
     * keeps the client shared.) Stream-decoded: release notes and asset
     * lists can be large and previously paid double (buffered String +
     * decoded objects).
     */
    private inline fun <reified T> fetchPinnedJson(url: String): T {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/vnd.github.v3+json")
            .get()
            .build()
        return http.execute(request) { response ->
            val finalUrl = response.request.url
            if (!GitHubRepoAllowList.isReleaseEndpoint(finalUrl)) {
                throw securityViolation(
                    "GitHub releases endpoint left the pinned repo (final URL: $finalUrl)",
                )
            }
            val stream = response.body?.byteStream()
                ?: throw http.emptyBodyNetworkError()
            json.decodeFromStream<T>(stream)
        }
    }

    /**
     * Gate #2 plus the [AppUpdateInfo] fold, shared by both channels so a
     * beta chosen off the releases list gets exactly the vetting
     * `/releases/latest` gets: `html_url` and every asset's
     * `browser_download_url` are server-controlled strings that later flow
     * into AppUpdateRepositoryImpl.downloadUpdate / the desktop browser
     * handoff — verify each against the asset allow-list before any of them
     * can be published. One bad URL fails the WHOLE release, chosen asset or
     * not.
     */
    private fun toUpdateInfo(
        release: GitHubRelease,
        currentVersionName: String,
        flavor: String,
        supportedAbis: Array<String>,
    ): AppUpdateInfo {
        release.htmlUrl?.takeIf { it.isNotBlank() }?.let { htmlUrl ->
            if (!GitHubRepoAllowList.isAssetEndpoint(htmlUrl)) {
                throw securityViolation(
                    "GitHub release html_url left the pinned repo: $htmlUrl",
                )
            }
        }
        release.assets.forEach { asset ->
            val downloadUrl = asset.browserDownloadUrl
            if (!downloadUrl.isNullOrBlank() &&
                !GitHubRepoAllowList.isAssetEndpoint(downloadUrl)
            ) {
                throw securityViolation(
                    "GitHub release asset left the pinned repo (${asset.name}): $downloadUrl",
                )
            }
        }
        val tag = versionOf(release.tagName)
        val chosen = selectAsset(release.assets, tag, flavor, supportedAbis)

        return AppUpdateInfo(
            latestVersion = tag,
            htmlUrl = release.htmlUrl.orEmpty(),
            releaseNotes = release.body.orEmpty(),
            isUpdateAvailable = compareVersions(tag, currentVersionName) > 0,
            downloadAssetUrl = chosen?.browserDownloadUrl,
            downloadAssetName = chosen?.name,
            releaseSize = chosen?.size ?: 0L,
        )
    }

    /**
     * Logs the allow-list violation at warn (the security breadcrumb) and
     * shapes it as the fail-closed failure the callers surface.
     */
    private fun securityViolation(message: String): UpdateSecurityException {
        NetworkLog.w(TAG, message)
        return UpdateSecurityException(message)
    }

    companion object {
        private const val TAG = "GitHubReleases"

        const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/raulshma/jellyplay/releases/latest"

        private const val RELEASES_PAGE_SIZE = 30

        /**
         * The recent-releases list: the What's New feed's remote source, and
         * the beta channel's (pre-releases are listed here, never on
         * `/releases/latest`).
         */
        const val RELEASES_LIST_URL =
            "https://api.github.com/repos/raulshma/jellyplay/releases?per_page=$RELEASES_PAGE_SIZE"

        /**
         * A release tag as the version the comparator and the tag predicates
         * read: trimmed, no leading `v`.
         */
        private fun versionOf(tag: String?): String = tag.orEmpty().trim().removePrefix("v")

        /**
         * Picks the APK asset whose name matches the running [flavor] and the
         * device's most-preferred ABI. Asset names follow the CI convention
         * `jellyplay-v<version>-<flavor>[-<distribution>]-<abi>.apk` (e.g.
         * `jellyplay-v1.2.3-phone-arm64-v8a.apk`, or
         * `jellyplay-v1.2.3-phone-store-arm64-v8a.apk` since the distribution
         * flavor split added the optional `store` segment to the release
         * lane's output names). Falls back to the `-universal.apk` of the
         * same flavor when no ABI-specific build is published, and finally to
         * any universal asset.
         *
         * Matching is prefix + suffix, never full equality: the optional
         * distribution segment sits between the flavor and the ABI, and older
         * releases (still listed on GitHub, still the target while a user
         * skips versions) predate it. The trailing hyphen in the prefix keeps
         * a longer flavor lookalike (`…-phoneXYZ-…`) from matching.
         *
         * Mirrors the Android ABI name (`arm64-v8a`, `x86_64`, `armeabi-v7a`)
         * that the release workflow embeds in asset names.
         */
        fun selectAsset(
            assets: List<GitHubReleaseAsset>,
            version: String,
            flavor: String,
            supportedAbis: Array<String>,
        ): GitHubReleaseAsset? {
            val prefix = "jellyplay-v$version-$flavor-"
            // Prefer the device's most-preferred ABI, in declaration order.
            for (abi in supportedAbis) {
                val abiSuffix = "-$abi.apk"
                assets.firstOrNull { asset ->
                    val name = asset.name ?: return@firstOrNull false
                    name.startsWith(prefix, ignoreCase = true) &&
                        name.endsWith(abiSuffix, ignoreCase = true)
                }?.let { return it }
            }
            // Fall back to the universal build for this flavor.
            assets.firstOrNull { asset ->
                val name = asset.name ?: return@firstOrNull false
                name.startsWith(prefix, ignoreCase = true) &&
                    name.endsWith("-universal.apk", ignoreCase = true)
            }?.let { return it }
            // Last resort: any universal asset (covers a flavorless publish).
            return assets.firstOrNull {
                it.name?.lowercase()?.endsWith("-universal.apk") == true
            }
        }

        /**
         * The beta channel's pick from a `/releases` page: the NEWEST beta
         * tag on it by [compareVersions]. Betas only. A stable is not the
         * Beta app's update — it is another package's — and the stable app
         * never reads this list (it follows `/releases/latest`, which hides
         * pre-releases). Only the Android beta name shape with an ordinal in
         * 1..97 qualifies ([isAndroidBetaVersion]): the desktop lane's
         * `-alpha.N` tags are passed over, as is anything without a usable
         * tag. Null when the page holds no beta; the caller fails the check
         * rather than guessing.
         *
         * Assets play no part in the pick. Every Android release carries
         * both flavors, and the flavor / ABI / universal tiers of
         * [selectAsset] apply to the chosen release afterwards, exactly as
         * for a stable.
         */
        fun selectBetaChannelRelease(releases: List<GitHubRelease>): GitHubRelease? =
            releases.asSequence()
                .mapNotNull { release ->
                    val version = versionOf(release.tagName)
                    if (isAndroidBetaVersion(version)) release to version else null
                }
                .maxWithOrNull { a, b -> compareVersions(a.second, b.second) }
                ?.first
    }
}
