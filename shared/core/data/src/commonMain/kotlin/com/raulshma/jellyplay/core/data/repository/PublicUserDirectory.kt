package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.PublicUser

/**
 * Feature-visible seam for a server's anonymous public-user directory
 * (`GET /Users/Public`) — the data behind the login screen's avatar strip.
 *
 * A narrow collaborator on purpose, not an [AuthRepository] member: the
 * `AuthRepositorySurfaceTest` ratchet pins that surface at 26 members and
 * names this route for a genuinely new auth capability (same rationale as the
 * [SelfSignedTrustRepository] / [ServerDiscoveryRepository] splits). The read
 * is pre-login by definition — it must work with no session, and it must not
 * read through one either (the login screen is reachable behind a signed-in
 * session via Add Server) — so it takes the address explicitly and carries no
 * credential in either direction.
 *
 * A failed or refused call is a `Result.failure`: the directory is
 * decoration the login form degrades on, never a gate it blocks behind.
 */
interface PublicUserDirectory {

    /** The public users [serverAddress] lists anonymously, in server order. */
    suspend fun getPublicUsers(serverAddress: String): Result<List<PublicUser>>
}
