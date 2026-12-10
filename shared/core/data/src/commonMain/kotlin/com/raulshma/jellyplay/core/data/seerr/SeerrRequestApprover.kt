package com.raulshma.jellyplay.core.data.seerr

import com.raulshma.jellyplay.core.data.repository.SeerrRepository
import com.raulshma.jellyplay.core.data.repository.SeerrRequestLifecycle
import com.raulshma.jellyplay.core.model.seerr.SeerrApproveOptions
import com.raulshma.jellyplay.core.model.seerr.seerrEditRequest

/**
 * "Approve with options" — the reference's `ActOnRequest`: Seerr takes the
 * server, quality profile, root folder, tags and requester through "edit
 * request" (PUT), which replaces them wholesale, so the request's current
 * values are read first, only the chosen ones are changed
 * ([seerrEditRequest]), and the approve follows the edit.
 *
 * With no option set the edit is skipped and the request is approved as it
 * stands. A failed read or edit stops here — the request is never approved
 * with options that did not land.
 */
class SeerrRequestApprover(
    private val seerrRepository: SeerrRepository,
    private val lifecycle: SeerrRequestLifecycle,
) {
    suspend fun approve(id: Int, options: SeerrApproveOptions = SeerrApproveOptions()): Result<Unit> {
        if (options.hasOverrides) {
            val current = seerrRepository.getRequest(id).getOrElse { return Result.failure(it) }
            val edit = seerrEditRequest(current, options)
            lifecycle.editRequest(
                id = id,
                mediaType = edit.mediaType,
                mediaId = edit.mediaId,
                serverId = edit.serverId,
                profileId = edit.profileId,
                rootFolder = edit.rootFolder,
                tags = edit.tags,
                seasons = edit.seasons,
                languageProfileId = edit.languageProfileId,
                userId = edit.userId,
            ).getOrElse { return Result.failure(it) }
        }
        return seerrRepository.approveRequest(id).map { Unit }
    }
}
