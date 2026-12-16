package com.raulshma.jellyplay.deeplink

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.raulshma.jellyplay.core.model.deeplink.DeepLinkGrammar
import com.raulshma.jellyplay.core.model.deeplink.DeepLinkTarget
import com.raulshma.jellyplay.core.model.deeplink.ExternalMediaUrlParser
import com.raulshma.jellyplay.core.model.deeplink.ExternalUrlConfig
import com.raulshma.jellyplay.core.ui.navigation.Route
import com.raulshma.jellyplay.core.ui.navigation.searchPrefillQuery
import com.raulshma.jellyplay.core.ui.navigation.toRoute

/**
 * Resolved deep-link destination plus an optional search prefill query (when
 * the link targets [Route.Search] with `?q=...`).
 */
data class DeepLinkResolution(
    val route: Route,
    val searchQuery: String? = null,
)

/**
 * Android Intent/Uri glue over the pure [DeepLinkGrammar] and
 * [ExternalMediaUrlParser].
 *
 * Internal callers (widgets, notifications) carry a same-package
 * [PendingIntent] proof (`EXTRA_INTERNAL_PROOF`) and keep working even when
 * the user disables external deep links in Security settings. Android TV
 * Watch Next intents cannot carry that proof (the system serializes them as
 * URIs), so they travel on the dedicated `ACTION_INTERNAL_WATCH_NEXT` action
 * — routing vocabulary only, NOT origin proof (any sending app can set the
 * action string): they resolve through the same [isDeepLinksEnabled] gate as
 * any external `ACTION_VIEW`, and stop navigating while deep links are off.
 * External intents are gated by [isDeepLinksEnabled] and (for non-AppLink
 * `http(s)` URLs) [isExternalWebDeepLinksEnabled].
 */
class DeepLinkHandler(
    private val internalPackageName: String? = null,
    private val isDeepLinksEnabled: suspend () -> Boolean = { true },
    private val isExternalWebDeepLinksEnabled: suspend () -> Boolean = { false },
    private val externalUrlConfig: suspend () -> ExternalUrlConfig = { ExternalUrlConfig() },
) {

    /**
     * Pure synchronous parse for tests and callers that want raw grammar
     * parsing without reading persisted settings.
     */
    fun parse(intent: Intent): Route? = parseTarget(intent, allowExternalWeb = false, ExternalUrlConfig())?.toRoute()

    /**
     * Settings-aware resolution for live incoming intents.
     */
    suspend fun resolve(intent: Intent): DeepLinkResolution? {
        val uri = intent.data ?: return null
        val internal = isInternalOrigin(intent)
        if (!internal && !isDeepLinksEnabled()) {
            return null
        }

        val scheme = uri.scheme?.lowercase()
        val target = when {
            scheme == DeepLinkGrammar.SCHEME_CUSTOM -> parseCustomScheme(uri)
            scheme == DeepLinkGrammar.SCHEME_HTTPS && uri.host?.lowercase() == DeepLinkGrammar.HOST_WEB ->
                parseHttpsMirrorScheme(uri)
            !internal && (scheme == "http" || scheme == DeepLinkGrammar.SCHEME_HTTPS) -> {
                if (!isExternalWebDeepLinksEnabled()) return null
                ExternalMediaUrlParser.parse(uri.toString(), externalUrlConfig())
            }
            else -> null
        } ?: return null

        val route = target.toRoute() ?: return null
        return DeepLinkResolution(
            route = route,
            searchQuery = target.searchPrefillQuery(),
        )
    }

    /**
     * Settings-aware resolution for an incoming `ACTION_SEND` shared-text
     * payload. Returns `null` when external deep links are disabled in
     * Security settings.
     */
    internal suspend fun resolveSharedText(sharedText: String): SharedTextTarget? {
        if (!isDeepLinksEnabled()) return null
        val allowExternalWeb = isExternalWebDeepLinksEnabled()
        val config = if (allowExternalWeb) externalUrlConfig() else ExternalUrlConfig(allowTmdb = false)
        return parseSharedText(
            text = sharedText,
            externalUrlConfig = config,
            allowExternalWebUrls = allowExternalWeb,
        )
    }

    internal fun isInternalOrigin(intent: Intent): Boolean {
        // Deliberately no ACTION_INTERNAL_WATCH_NEXT arm: an action string is
        // self-asserted by the sender, so trusting it would let any app bypass
        // the user's deep-link disable switch with a forged explicit intent.
        // Only the unforgeable same-package PendingIntent proof counts.
        val expectedPkg = internalPackageName ?: return false
        val proof = readProofPendingIntent(intent) ?: return false
        return proof.creatorPackage == expectedPkg
    }

    @Suppress("DEPRECATION")
    private fun readProofPendingIntent(intent: Intent): PendingIntent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(DeepLinkGrammar.EXTRA_INTERNAL_PROOF, PendingIntent::class.java)
        } else {
            intent.getParcelableExtra(DeepLinkGrammar.EXTRA_INTERNAL_PROOF)
        }

    private fun parseTarget(
        intent: Intent,
        allowExternalWeb: Boolean,
        config: ExternalUrlConfig,
    ): DeepLinkTarget? {
        val uri = intent.data ?: return null
        return when (uri.scheme?.lowercase()) {
            DeepLinkGrammar.SCHEME_CUSTOM -> parseCustomScheme(uri)
            DeepLinkGrammar.SCHEME_HTTPS -> {
                if (uri.host?.lowercase() == DeepLinkGrammar.HOST_WEB) {
                    parseHttpsMirrorScheme(uri)
                } else if (allowExternalWeb) {
                    ExternalMediaUrlParser.parse(uri.toString(), config)
                } else {
                    null
                }
            }
            "http" -> if (allowExternalWeb) ExternalMediaUrlParser.parse(uri.toString(), config) else null
            else -> null
        }
    }

    private fun parseCustomScheme(uri: Uri): DeepLinkTarget? {
        val host = uri.host ?: return null
        return DeepLinkGrammar.parseCustom(host, uri.pathSegments, extractQueryParameters(uri))
    }

    private fun parseHttpsMirrorScheme(uri: Uri): DeepLinkTarget? {
        if (uri.host?.lowercase() != DeepLinkGrammar.HOST_WEB) return null
        return DeepLinkGrammar.parseWeb(uri.pathSegments, extractQueryParameters(uri))
    }

    private fun extractQueryParameters(uri: Uri): Map<String, String> = buildMap {
        for (name in uri.queryParameterNames) {
            uri.getQueryParameter(name)?.let { put(name, it) }
        }
    }
}
