package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.ServerInfo
import kotlinx.coroutines.flow.first

/**
 * The active server with its freshest persisted addresses.
 *
 * [AuthRepository.currentServer] is the engine's published session selection
 * (the authority for WHICH server is active), while [AuthRepository.servers]
 * is the database row stream — the only place
 * [AuthRepository.addServerAddress] / [AuthRepository.removeServerAddress]
 * persist address edits. Matching the active id back to its stored row keeps
 * address-sensitive reads (e.g. the external-link host config) current during
 * the session; falling back to the engine copy when the row is not available
 * yet (such as the initial empty DB emission) never widens the selection to
 * another saved server.
 */
suspend fun AuthRepository.activeServer(): ServerInfo? {
    val current = currentServer.first() ?: return null
    return servers.first().firstOrNull { it.id == current.id } ?: current
}
