package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.network.api.JellyPlaySettingsEntry
import kotlinx.serialization.json.JsonElement

/**
 * The pure cycle arithmetic of [ProfileSyncRepository], extracted so the two
 * adopt faces share one fold instead of two hand-spellings. No I/O and no
 * engine references: the engine keeps every adapter call (`applyRemote`,
 * `markSynced`, `deleteRemote`), wire push, and flow write; this object only
 * maps plain cycle-start values to the sets/maps those calls consume.
 *
 * The two adopt faces genuinely differ — the drift is pinned here, not
 * unified:
 * - Resolved face ([adoptFromResolved]): `forceRemoteWins` drops the dirty
 *   exemption (every differing key adopts); there is no arbitrated leg.
 *   The deletes leg is checked in both branches (the engine already passes
 *   an emptied deletes set on the force path).
 * - Delta face ([adoptFromDelta]): the dirty and pending-delete exclusions
 *   are unconditional — even under `forceRemoteWins` a dirty key never
 *   adopts from the delta; only the arbitrated exclusion is waived on force.
 *
 * [pendingCount] is the pending face's arithmetic over the cycle-start
 * basis (the mirror-cycle-read rule, GLOSSARY.md): dirty ∪ outbound
 * tombstones minus the keys the cycle confirmed resolved, never a re-diff.
 */
object ProfileSyncCyclePlan {

    /**
     * The shared adopt fold: remote values that differ from [local] and whose
     * key sits in none of the exclusion sets. Callers encode each face's
     * policy in the sets they pass (see [adoptFromResolved]/[adoptFromDelta]);
     * a missing local entry differs from any remote value, `JsonNull`
     * included, exactly as the inline filters read at both faces.
     */
    fun adoptCandidates(
        local: Map<String, JsonElement>,
        dirtyKeys: Set<String>,
        deletes: Set<String>,
        remote: Map<String, JsonElement>,
        arbitratedKeys: Set<String> = emptySet(),
    ): Map<String, JsonElement> = remote.filter { (key, value) ->
        key !in dirtyKeys &&
            key !in deletes &&
            key !in arbitratedKeys &&
            local[key] != value
    }

    /**
     * The resolved-pull adopt face: clean differing keys normally; under
     * [forceRemoteWins] dirty keys adopt too. [deletes] is the engine's
     * per-cycle set (already emptied on the force path) and is checked in
     * both branches, as the inline filter did.
     */
    fun adoptFromResolved(
        local: Map<String, JsonElement>,
        dirty: Map<String, JsonElement>,
        deletes: Set<String>,
        remote: Map<String, JellyPlaySettingsEntry>,
        forceRemoteWins: Boolean,
    ): Map<String, JsonElement> = adoptCandidates(
        local = local,
        dirtyKeys = if (forceRemoteWins) emptySet() else dirty.keys,
        deletes = deletes,
        remote = remote.mapValues { it.value.value },
    )

    /**
     * The delta-sweep adopt face: dirty and locally-deleted keys never adopt
     * (force included — the drift from the resolved face); keys the resolved
     * pull already arbitrated adopt only under [forceRemoteWins].
     */
    fun adoptFromDelta(
        local: Map<String, JsonElement>,
        dirty: Map<String, JsonElement>,
        deletes: Set<String>,
        remote: Map<String, JsonElement>,
        arbitratedKeys: Set<String>,
        forceRemoteWins: Boolean,
    ): Map<String, JsonElement> = adoptCandidates(
        local = local,
        dirtyKeys = dirty.keys,
        deletes = deletes,
        remote = remote,
        arbitratedKeys = if (forceRemoteWins) emptySet() else arbitratedKeys,
    )

    /**
     * The dirty subset the server row already agrees with — no write to send,
     * but the mirror must record the agreement or the key re-reads dirty
     * (and pending) forever. A missing remote row never confirms; a
     * `JsonNull` remote value confirms only a `JsonNull` dirty value.
     */
    fun confirmedEqual(
        dirty: Map<String, JsonElement>,
        remote: Map<String, JellyPlaySettingsEntry>,
    ): Map<String, JsonElement> = dirty.filter { (key, value) -> remote[key]?.value == value }

    /**
     * Pending keys after the cycle: the cycle-start basis ([dirtyKeys] ∪
     * [deletes], overlap counted once) minus the basis keys [resolvedKeys]
     * confirmed resolved this cycle. Resolved keys outside the basis
     * (adopts of clean keys, inbound tombstones) never drive it negative.
     */
    fun pendingCount(
        dirtyKeys: Set<String>,
        deletes: Set<String>,
        resolvedKeys: Set<String>,
    ): Int {
        val basis = dirtyKeys + deletes
        return basis.size - resolvedKeys.intersect(basis).size
    }
}
