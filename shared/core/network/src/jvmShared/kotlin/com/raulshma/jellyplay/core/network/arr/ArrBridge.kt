package com.raulshma.jellyplay.core.network.arr

import com.raulshma.jellyplay.core.model.arr.ArrServerConfig

/**
 * The plugin-brokered *arr routing context (the [SeerrBridge] precedent,
 * per-server): when a server carries [ArrServerConfig.viaPluginServerId],
 * every request for it rewrites from `{arr}/api/v3/…` to
 * `{jellyfin}/jellyplay/arr/{pluginId}/…` (the plugin's catch-all proxy,
 * server-side key) and authenticates with the JELLYFIN token — the *arr API
 * key never leaves the server. Reads are sync lambda reads over the engine
 * session — safe inside request building.
 */
class ArrBridge(
    private val jellyfinBaseUrl: () -> String?,
    private val jellyfinToken: () -> String?,
) {
    /** One resolved plugin route: Jellyfin base + plugin server id + Jellyfin token. */
    data class Route(
        val baseUrl: String,
        val pluginServerId: String,
        val token: String,
    )

    /**
     * The route for [server], or null when the server is a direct connection
     * (no plugin id) or no Jellyfin session is live to route through — null
     * falls back to the direct `{baseUrl}/api/v3` addressing.
     */
    fun routeFor(server: ArrServerConfig): Route? {
        val pluginServerId = server.viaPluginServerId?.takeIf { it.isNotBlank() } ?: return null
        val base = jellyfinBaseUrl() ?: return null
        val token = jellyfinToken() ?: return null
        return Route(base.trimEnd('/'), pluginServerId, token)
    }
}
