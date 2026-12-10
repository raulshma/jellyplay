package com.raulshma.jellyplay.core.network.api

import com.raulshma.jellyplay.core.model.ActiveSession
import com.raulshma.jellyplay.core.model.PublicUser
import com.raulshma.jellyplay.core.model.QuickConnectInfo
import com.raulshma.jellyplay.core.model.QuickConnectState
import com.raulshma.jellyplay.core.model.ServerInfo
import com.raulshma.jellyplay.core.model.UserInfo
import kotlinx.coroutines.flow.Flow

interface AuthApiClient {
    val currentServer: Flow<ServerInfo?>
    val currentUser: Flow<UserInfo?>

    /**
     * The [ActiveSession] server+user pair published atomically by the
     * engine: a session transition is observed as one step (stable pair →
     * stable pair, or →/from null), never the synthetic `(newServer, oldUser)`
     * intermediate that `combine(currentServer, currentUser)` produces across
     * a two-step publish (login / switchUser / disconnect). `null` means no
     * fully established identity. Identity observers should consume this
     * instead of combining the two separate flows.
     */
    val session: Flow<ActiveSession?>

    suspend fun connectToServer(address: String): Result<ServerInfo>

    suspend fun getServerInfo(address: String): Result<ServerInfo>

    /**
     * The server's anonymous public-user directory (`GET /Users/Public`) at
     * [serverAddress] — the pre-login avatar strip's data. Always a FRESH
     * unauthenticated client bound to that address: the login screen is also
     * reachable while a session is established (Settings → Add Server), so
     * neither the engine's authenticated client nor its cached Quick Connect
     * client may answer. A failed or refused call is a `Result.failure` the
     * caller degrades on — the login form never depends on the directory.
     */
    suspend fun getPublicUsers(serverAddress: String): Result<List<PublicUser>>

    /**
     * Re-runs endpoint selection for the active server (probe the primary
     * first, then alternates; first reachable wins, falling back to the
     * current selection when nothing answers). Returns the selected address,
     * or null when no server is configured.
     */
    suspend fun selectReachableAddress(): String?

    suspend fun authenticateUser(
        serverAddress: String,
        username: String,
        password: String,
    ): Result<UserInfo>

    suspend fun authenticateUser(
        serverInfo: ServerInfo,
        username: String,
        password: String,
    ): Result<UserInfo>

    suspend fun setServer(serverInfo: ServerInfo)
    suspend fun setUser(userInfo: UserInfo)
    suspend fun disconnect()

    suspend fun isQuickConnectEnabled(): Result<Boolean>
    suspend fun initiateQuickConnect(): Result<QuickConnectInfo>
    suspend fun getQuickConnectState(secret: String): Result<QuickConnectState>

    suspend fun authenticateWithQuickConnect(
        serverInfo: ServerInfo,
        secret: String,
    ): Result<UserInfo>

    suspend fun authorizeQuickConnect(code: String): Result<Boolean>

    suspend fun postCapabilities(): Result<Unit>

    suspend fun revokeServerSession(): Result<Unit>

    fun getServerUrl(): String?
    fun getAccessToken(): String?
}
