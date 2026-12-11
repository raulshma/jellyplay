package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.database.JellyPlayDatabase
import com.raulshma.jellyplay.core.database.dao.DownloadDao
import com.raulshma.jellyplay.core.database.dao.DownloadPolicyDao
import com.raulshma.jellyplay.core.database.entity.SeriesDownloadPolicyEntity
import com.raulshma.jellyplay.core.datastore.toEnumOrNull
import com.raulshma.jellyplay.core.model.AutoDownloadMode
import com.raulshma.jellyplay.core.model.AutoDownloadSuggestion
import com.raulshma.jellyplay.core.model.TimeSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * The gh-181 / ADR-0015 series-download-policy cluster behind
 * [SeriesDownloadPolicyStore]: per-series arm rows and the ASK-mode pending
 * prompts. Extracted verbatim from [DownloadRepositoryImpl] so the policy
 * bodies have one leaf home over their DAOs — the store binding resolves
 * this core directly (no repository forwarding shell), [OfflineDownloadWriterCore]
 * rides [armSeries] for its implicit-arm funnel instead of hand-copying the
 * insert/backfill, and the repository rides it for its internal un-arm call.
 *
 * Bound as its own Koin single (the [OfflineDeletionCore] precedent): the
 * writer, the repository and every store consumer share the one instance.
 */
class SeriesDownloadPolicyCore(
    private val downloadPolicyDao: DownloadPolicyDao,
    private val downloadDao: DownloadDao,
    private val database: JellyPlayDatabase,
    private val timeSource: TimeSource,
) : SeriesDownloadPolicyStore {

    override suspend fun seriesPolicy(seriesId: String): AutoDownloadMode? =
        downloadPolicyDao.getPolicyBySeriesId(seriesId)?.mode?.toEnumOrNull()

    override suspend fun hasSeriesPolicies(): Boolean = downloadPolicyDao.countPolicies() > 0

    override suspend fun armedSeriesIds(): List<String> =
        // Parseable arms only (see the interface KDoc's fail-safe note): an
        // unknown mode name is inert by the downloads.status convention, so it
        // joins neither the universe nor the armed list.
        observeArmedSeries().first().map(SeriesDownloadArm::seriesId)

    override fun observeArmedSeries(): Flow<List<SeriesDownloadArm>> =
        downloadPolicyDao.observePolicies().map { rows ->
            rows.mapNotNull { row ->
                row.mode.toEnumOrNull<AutoDownloadMode>()?.let { mode ->
                    SeriesDownloadArm(seriesId = row.seriesId, mode = mode, seriesName = row.seriesName)
                }
            }
        }

    override suspend fun armSeries(seriesId: String, seriesName: String) {
        // Arm without downloading — the arr auto-arm sync's add-only write
        // (gh-225 follow-up) and the one implicit-arm funnel (ADR-0015)
        // OfflineDownloadWriterCore rides: insert-if-absent never clobbers
        // an existing row (an explicit INSTANT/ASK/NEVER sheet override, or
        // an earlier arm), and a blank display name is backfilled without
        // overwriting a set one.
        val existingArm = downloadPolicyDao.getPolicyBySeriesId(seriesId)
        if (existingArm == null) {
            downloadPolicyDao.insertPolicyIfAbsent(
                SeriesDownloadPolicyEntity(
                    seriesId = seriesId,
                    mode = AutoDownloadMode.FOLLOW_GLOBAL.name,
                    seriesName = seriesName,
                ),
            )
        } else if (existingArm.seriesName.isBlank() && seriesName.isNotBlank()) {
            downloadPolicyDao.updatePolicySeriesName(seriesId, seriesName)
        }
    }

    override suspend fun manualArmSeries(seriesId: String, seriesName: String) {
        // The manual entries' verb: a raw NEVER tombstone flips back to
        // FOLLOW_GLOBAL through the one upsert body (setSeriesPolicy), then
        // armSeries runs insert-if-absent — a no-op on the now-existing row
        // except the blank-name backfill. Any other row state rides
        // armSeries alone, so an explicit override is never demoted. The arr
        // sync keeps calling armSeries directly: only a user action re-arms
        // a tombstone. One write transaction so a concurrent sweep/pass
        // cannot interleave between the read, the flip and the insert.
        database.withTransaction {
            if (downloadPolicyDao.getPolicyBySeriesId(seriesId).isNeverTombstone()) {
                setSeriesPolicy(seriesId, AutoDownloadMode.FOLLOW_GLOBAL)
            }
            armSeries(seriesId, seriesName)
        }
    }

    override suspend fun clearSeriesArmIfNoDownloads(seriesId: String) {
        // One write transaction (the manualArmSeries shape): the download
        // check, the tombstone check and the deletions must be atomic against
        // a concurrent setSeriesPolicy(NEVER) — a read-then-delete outside a
        // transaction could erase a tombstone that landed between the two,
        // and the follow-up arr auto-arm sync would resurrect it.
        database.withTransaction {
            if (downloadDao.getDownloadsForSeries(seriesId).isNotEmpty()) return@withTransaction
            // An explicit NEVER row is the "never auto-download" tombstone,
            // not a live arm: it must survive the zero-rows clear, because the
            // follow-up arr auto-arm sync re-arms any series with NO policy
            // row — an erased tombstone would be resurrected (re-arming a
            // series the user explicitly barred). Unparseable rows stay
            // deletable as before. The ROW survives, but its pending Ask
            // prompts die exactly like a setSeriesPolicy(NEVER): prompts
            // recorded under a policy that no longer wants them are dead.
            if (downloadPolicyDao.getPolicyBySeriesId(seriesId).isNeverTombstone()) {
                downloadPolicyDao.deleteSuggestionsBySeriesId(seriesId)
                return@withTransaction
            }
            downloadPolicyDao.deletePolicyBySeriesId(seriesId)
            downloadPolicyDao.deleteSuggestionsBySeriesId(seriesId)
        }
    }

    // The raw-mode tombstone fold shared by the manual re-arm and the
    // zero-rows clear: decode through the same toEnumOrNull helper the
    // armed reads use, never the resolved mode.
    private fun SeriesDownloadPolicyEntity?.isNeverTombstone(): Boolean =
        this?.mode.toEnumOrNull<AutoDownloadMode>() == AutoDownloadMode.NEVER

    override suspend fun seriesPolicies(seriesIds: List<String>): Map<String, AutoDownloadMode> =
        if (seriesIds.isEmpty()) {
            emptyMap()
        } else {
            val policies = mutableMapOf<String, AutoDownloadMode>()
            downloadPolicyDao.getPoliciesBySeriesIds(seriesIds).forEach { row ->
                val mode: AutoDownloadMode? = row.mode.toEnumOrNull()
                if (mode != null) policies[row.seriesId] = mode
            }
            policies
        }

    override suspend fun setSeriesPolicy(seriesId: String, mode: AutoDownloadMode?) {
        if (mode == null) {
            downloadPolicyDao.deletePolicyBySeriesId(seriesId)
        } else {
            // An upsert replaces the whole row, so re-confirming a sheet chip
            // would blank the arm display name a download backfilled — carry
            // the cached name over (blank for a genuinely new row; the next
            // download re-backfills either way).
            val cachedName = downloadPolicyDao.getPolicyBySeriesId(seriesId)?.seriesName.orEmpty()
            downloadPolicyDao.upsertPolicy(
                SeriesDownloadPolicyEntity(seriesId = seriesId, mode = mode.name, seriesName = cachedName),
            )
        }
        // NEVER and disarm both invalidate the series' pending prompts — they
        // were recorded under a policy that no longer wants them. FOLLOW_GLOBAL
        // keeps them (ADR-0015): it is an ARM — the sheet's "Default" — whose
        // prompts stay answerable at zero rows.
        if (mode == null || mode == AutoDownloadMode.NEVER) {
            downloadPolicyDao.deleteSuggestionsBySeriesId(seriesId)
        }
    }

    override fun observeAutoDownloadSuggestions(): Flow<List<AutoDownloadSuggestion>> =
        downloadPolicyDao.observePendingSuggestions().map { rows -> rows.map { it.toSuggestion() } }

    override suspend fun recordAutoDownloadSuggestions(suggestions: List<AutoDownloadSuggestion>): Int {
        if (suggestions.isEmpty()) return 0
        val knownIds = downloadPolicyDao.getKnownSuggestionIds(suggestions.map { it.episodeId }).toSet()
        val fresh = suggestions.filter { it.episodeId !in knownIds }
        if (fresh.isNotEmpty()) {
            downloadPolicyDao.upsertSuggestions(fresh.map { it.toEntity() })
        }
        return fresh.size
    }

    override suspend fun autoDownloadSuggestionsByIds(episodeIds: List<String>): List<AutoDownloadSuggestion> =
        if (episodeIds.isEmpty()) {
            emptyList()
        } else {
            downloadPolicyDao.getPendingSuggestionsByIds(episodeIds).map { it.toSuggestion() }
        }

    override suspend fun dismissAutoDownloadSuggestions(episodeIds: List<String>) {
        if (episodeIds.isNotEmpty()) {
            downloadPolicyDao.dismissSuggestions(episodeIds, timeSource.nowEpochMillis())
        }
    }
}
