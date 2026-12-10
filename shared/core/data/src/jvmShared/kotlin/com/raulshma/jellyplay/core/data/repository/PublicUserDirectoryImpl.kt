package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.PublicUser
import com.raulshma.jellyplay.core.network.api.AuthApiClient

// Placement note (the SelfSignedTrustRepositoryImpl precedent): the interface
// in commonMain is the feature-visible seam; this impl is the one place that
// seam touches core:network, which feature modules never import.

/**
 * Thin module-boundary view of `AuthApiClient.getPublicUsers` (core:network
 * stays hidden from feature modules). One delegate, no own state: the
 * anonymous-client rule (a fresh token-less client bound to the asked address)
 * is the network client's to keep, so this seam cannot drift from it.
 */
class PublicUserDirectoryImpl(
    private val authApiClient: AuthApiClient,
) : PublicUserDirectory {

    override suspend fun getPublicUsers(serverAddress: String): Result<List<PublicUser>> =
        authApiClient.getPublicUsers(serverAddress)
}
