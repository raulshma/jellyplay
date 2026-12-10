package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.network.api.JellyPlaySettingsEntry
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins [ProfileSyncCyclePlan]'s pure folds per face — including the drift
 * between the resolved face (force drops the dirty exemption, no arbitrated
 * leg) and the delta face (dirty/deletes exclusions unconditional, arbitrated
 * waived only on force) — so extracting the arithmetic cannot silently unify
 * the two.
 */
class ProfileSyncCyclePlanTest {

    private val a = JsonPrimitive("a")
    private val b = JsonPrimitive("b")
    private val c = JsonPrimitive("c")

    private fun entry(key: String, value: JsonElement): JellyPlaySettingsEntry =
        JellyPlaySettingsEntry(ns = "prefs", key = key, schemaVersion = 1, updatedAt = 0, value = value)

    // ------------------------------------------------------------------
    // adoptCandidates (the shared fold)
    // ------------------------------------------------------------------

    @Test
    fun adoptCandidatesKeepsDifferingCleanRemote() {
        val adopt = ProfileSyncCyclePlan.adoptCandidates(
            local = mapOf("k" to a),
            dirtyKeys = emptySet(),
            deletes = emptySet(),
            remote = mapOf("k" to b),
        )
        assertEquals(mapOf("k" to b), adopt)
    }

    @Test
    fun adoptCandidatesExcludesDirtyDeletesArbitratedAndEqual() {
        val adopt = ProfileSyncCyclePlan.adoptCandidates(
            local = mapOf(
                "clean" to a,
                "dirty" to a,
                "deleted" to a,
                "arbitrated" to a,
                "equal" to b,
            ),
            dirtyKeys = setOf("dirty"),
            deletes = setOf("deleted"),
            arbitratedKeys = setOf("arbitrated"),
            remote = mapOf(
                "clean" to b,
                "dirty" to b,
                "deleted" to b,
                "arbitrated" to b,
                "equal" to b,
            ),
        )
        assertEquals(mapOf("clean" to b), adopt)
    }

    @Test
    fun adoptCandidatesIncludesMissingLocal() {
        // No local entry differs from any remote value — JsonNull included,
        // exactly as both inline faces read.
        val adopt = ProfileSyncCyclePlan.adoptCandidates(
            local = emptyMap(),
            dirtyKeys = emptySet(),
            deletes = emptySet(),
            remote = mapOf("present" to a, "null" to JsonNull),
        )
        assertEquals(mapOf("present" to a, "null" to JsonNull), adopt)
    }

    // ------------------------------------------------------------------
    // Resolved face
    // ------------------------------------------------------------------

    @Test
    fun adoptFromResolvedNormalExcludesDirtyAndDeletes() {
        val adopt = ProfileSyncCyclePlan.adoptFromResolved(
            local = mapOf("clean" to a, "dirty" to a, "deleted" to a, "equal" to b),
            dirtyKeys = setOf("dirty"),
            deletes = setOf("deleted"),
            remote = mapOf(
                "clean" to entry("clean", b),
                "dirty" to entry("dirty", c),
                "deleted" to entry("deleted", c),
                "equal" to entry("equal", b),
                "missing" to entry("missing", c),
            ),
            forceRemoteWins = false,
        )
        assertEquals(mapOf("clean" to b, "missing" to c), adopt)
    }

    @Test
    fun adoptFromResolvedForceIncludesDirtyButNotEqual() {
        // The engine empties deletes on the force path before calling, so
        // deletes is empty here; the dirty exemption is the dropped leg.
        val adopt = ProfileSyncCyclePlan.adoptFromResolved(
            local = mapOf("dirty" to a, "equal" to b),
            dirtyKeys = setOf("dirty"),
            deletes = emptySet(),
            remote = mapOf(
                "dirty" to entry("dirty", c),
                "equal" to entry("equal", b),
                "missing" to entry("missing", c),
            ),
            forceRemoteWins = true,
        )
        assertEquals(mapOf("dirty" to c, "missing" to c), adopt)
    }

    @Test
    fun adoptFromResolvedForceStillExcludesDeletes() {
        // Plan-level pin (the engine empties deletes on its force path, so it
        // never passes a non-empty set here): the deletes leg is checked in
        // both branches of the resolved face.
        val adopt = ProfileSyncCyclePlan.adoptFromResolved(
            local = mapOf("dirty" to a, "deleted" to a),
            dirtyKeys = setOf("dirty"),
            deletes = setOf("deleted"),
            remote = mapOf(
                "dirty" to entry("dirty", c),
                "deleted" to entry("deleted", c),
            ),
            forceRemoteWins = true,
        )
        assertEquals(mapOf("dirty" to c), adopt)
    }

    // ------------------------------------------------------------------
    // Delta face
    // ------------------------------------------------------------------

    @Test
    fun adoptFromDeltaNormalExcludesDirtyDeletesAndArbitrated() {
        val adopt = ProfileSyncCyclePlan.adoptFromDelta(
            local = mapOf(
                "clean" to a,
                "dirty" to a,
                "deleted" to a,
                "arbitrated" to a,
                "equal" to b,
            ),
            dirtyKeys = setOf("dirty"),
            deletes = setOf("deleted"),
            remote = mapOf(
                "clean" to c,
                "dirty" to c,
                "deleted" to c,
                "arbitrated" to c,
                "equal" to b,
                "missing" to c,
            ),
            arbitratedKeys = setOf("arbitrated"),
            forceRemoteWins = false,
        )
        assertEquals(mapOf("clean" to c, "missing" to c), adopt)
    }

    @Test
    fun adoptFromDeltaForceWaivesArbitratedButStillExcludesDirtyAndDeletes() {
        // The drift, pinned: unlike the resolved face, force does NOT drop
        // the delta face's dirty exemption — only the arbitrated leg waives.
        val adopt = ProfileSyncCyclePlan.adoptFromDelta(
            local = mapOf("clean" to a, "dirty" to a, "deleted" to a, "arbitrated" to a),
            dirtyKeys = setOf("dirty"),
            deletes = setOf("deleted"),
            remote = mapOf(
                "clean" to c,
                "dirty" to c,
                "deleted" to c,
                "arbitrated" to c,
            ),
            arbitratedKeys = setOf("arbitrated"),
            forceRemoteWins = true,
        )
        assertEquals(mapOf("clean" to c, "arbitrated" to c), adopt)
    }

    // ------------------------------------------------------------------
    // confirmedEqual
    // ------------------------------------------------------------------

    @Test
    fun confirmedEqualKeepsOnlyDirtyTheRemoteAlreadyAgreesWith() {
        val confirmed = ProfileSyncCyclePlan.confirmedEqual(
            dirty = mapOf(
                "equal" to a,
                "different" to a,
                "missing" to a,
                "null" to JsonNull,
            ),
            remote = mapOf(
                "equal" to entry("equal", a),
                "different" to entry("different", b),
                "null" to entry("null", JsonNull),
            ),
        )
        // Missing remote never confirms (null != value); a JsonNull remote
        // value confirms only a JsonNull dirty value, as typed.
        assertEquals(mapOf("equal" to a, "null" to JsonNull), confirmed)
    }

    @Test
    fun confirmedEqualEmptyDirtyIsEmpty() {
        val confirmed = ProfileSyncCyclePlan.confirmedEqual(
            dirty = emptyMap(),
            remote = mapOf("k" to entry("k", a)),
        )
        assertEquals(emptyMap(), confirmed)
    }

    // ------------------------------------------------------------------
    // pendingCount
    // ------------------------------------------------------------------

    @Test
    fun pendingCountSubtractsResolvedBasisKeysOnly() {
        val pending = ProfileSyncCyclePlan.pendingCount(
            dirtyKeys = setOf("dirty1", "dirty2"),
            deletes = setOf("deleted"),
            resolvedKeys = setOf("dirty1", "outsideBasis"),
        )
        assertEquals(2, pending)
    }

    @Test
    fun pendingCountCountsDirtyDeleteOverlapOnce() {
        val pending = ProfileSyncCyclePlan.pendingCount(
            dirtyKeys = setOf("k1", "k2"),
            deletes = setOf("k2", "k3"),
            resolvedKeys = emptySet(),
        )
        assertEquals(3, pending)
    }

    @Test
    fun pendingCountAllResolvedAndEmptyBasisAreZero() {
        assertEquals(
            0,
            ProfileSyncCyclePlan.pendingCount(
                dirtyKeys = setOf("k1"),
                deletes = emptySet(),
                resolvedKeys = setOf("k1"),
            ),
        )
        assertEquals(
            0,
            ProfileSyncCyclePlan.pendingCount(
                dirtyKeys = emptySet(),
                deletes = emptySet(),
                resolvedKeys = setOf("k1"),
            ),
        )
    }
}
