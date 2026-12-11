package com.raulshma.jellyplay.feature.home

import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.LeavingSoonRepository
import com.raulshma.jellyplay.core.data.repository.MediaTagStore
import com.raulshma.jellyplay.core.model.LeavingSoonEntry
import com.raulshma.jellyplay.core.model.LeavingSoonSnapshot
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaTagConfig
import com.raulshma.jellyplay.core.model.MediaTagEntry
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.TagLookOverride
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins [LeavingSoonViewModel]'s IdEnricher adoption (the HiddenContent
 * template): hydration lands rows, the fan-out is bounded (concurrency 4,
 * replacing the unbounded async/awaitAll), resolved ids are cached across
 * the reloads after keep/postpone/remove verbs, failed ids latch until a
 * prune releases them, and a superseded hydration never lands.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LeavingSoonViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeLeavingSoonRepository(
        initial: LeavingSoonSnapshot,
    ) : LeavingSoonRepository {
        var current: LeavingSoonSnapshot = initial

        override suspend fun snapshot(): LeavingSoonSnapshot = current

        override suspend fun refresh(): LeavingSoonSnapshot = current

        override suspend fun keep(jellyfinItemId: String): Boolean {
            current = current.copy(
                entries = current.entries.filterNot { it.jellyfinItemId == jellyfinItemId },
            )
            return true
        }

        override suspend fun postpone(jellyfinItemId: String, days: Int?): Boolean = true

        override suspend fun markForRemoval(jellyfinItemId: String): Boolean = true

        override suspend fun requestRemoval(jellyfinItemId: String, reason: String?): Boolean = true
    }

    private class FakeMediaTagStore(
        hideWatched: Boolean = false,
    ) : MediaTagStore {
        override val entries: StateFlow<Map<String, MediaTagEntry>> = MutableStateFlow(emptyMap())
        override val entriesByProvider: StateFlow<Map<String, MediaTagEntry>> = MutableStateFlow(emptyMap())
        override val config: StateFlow<MediaTagConfig> =
            MutableStateFlow(MediaTagConfig(leavingSoonHideWatched = hideWatched))
        override val facets: StateFlow<Map<String, Map<String, Int>>> = MutableStateFlow(emptyMap())
        override val transcodeVerdicts: StateFlow<Map<String, Boolean>> = MutableStateFlow(emptyMap())

        override fun entryFor(itemId: String): MediaTagEntry? = null
        override fun entryForProvider(kind: String, providerId: String): MediaTagEntry? = null
        override suspend fun refresh() = Unit
        override suspend fun refreshFacets() = Unit
        override suspend fun ensureEntry(itemId: String): MediaTagEntry? = null
        override fun recordTranscodeVerdict(itemId: String, wonPlayDirectly: Boolean) = Unit
        override suspend fun probeTranscodeVerdicts(itemIds: Collection<String>) = Unit
        override suspend fun lookOverrides(): List<TagLookOverride> = emptyList()
        override suspend fun putLookOverride(itemId: String, scope: String, lookJson: String): TagLookOverride? = null
        override suspend fun deleteLookOverride(itemId: String, scope: String): Boolean = false
        override suspend fun rebuildCache(): Int = 0
    }

    private lateinit var detailFeed: DetailFeed

    /** Detail fetches, in start order (one entry per id, refetches included). */
    private val fetchCalls = mutableListOf<String>()

    /** Ids whose detail fetch parks until the test completes the gate. */
    private val gates = mutableMapOf<String, CompletableDeferred<Unit>>()

    /** Ids whose detail fetch fails. */
    private val failingIds = mutableSetOf<String>()

    @BeforeTest
    fun setUp() {
        detailFeed = mockk(relaxed = true)
        coEvery { detailFeed.getMediaDetail(any(), force = false) } coAnswers {
            val id = firstArg<String>()
            fetchCalls += id
            gates[id]?.await()
            if (id in failingIds) {
                Result.failure(IllegalStateException("boom $id"))
            } else {
                Result.success(
                    MediaDetail(item = MediaItem(id = id, name = "Title $id", mediaType = MediaType.MOVIE)),
                )
            }
        }
    }

    private fun entry(jellyfinItemId: String?) = LeavingSoonEntry(
        itemKey = "k-${jellyfinItemId ?: "none"}",
        jellyfinItemId = jellyfinItemId,
        title = "Entry ${jellyfinItemId ?: "none"}",
        leavesAtMs = 1_000,
        providerKey = "p-${jellyfinItemId ?: "none"}",
        sizeBytes = 10,
    )

    private fun snapshotOf(vararg ids: String?): LeavingSoonSnapshot =
        LeavingSoonSnapshot(
            entries = ids.map { entry(it) },
            totalReclaimableBytes = 100,
        )

    private fun viewModel(
        repo: FakeLeavingSoonRepository,
    ): LeavingSoonViewModel = LeavingSoonViewModel(repo, detailFeed, FakeMediaTagStore())

    private fun LeavingSoonViewModel.ready(): LeavingSoonUiState.Ready =
        state.value as LeavingSoonUiState.Ready

    @Test
    fun hydration_lands_rows_and_null_id_rows_stay_unhydrated() = runTest(mainDispatcherRule.testDispatcher) {
        val vm = viewModel(FakeLeavingSoonRepository(snapshotOf("i-1", null)))
        advanceUntilIdle()

        val ready = vm.ready()
        assertEquals(2, ready.rows.size)
        assertEquals("Title i-1", ready.rows[0].item?.name)
        assertNull(ready.rows[1].item)
        assertEquals(100, ready.totalReclaimableBytes)
        assertEquals(listOf("i-1"), fetchCalls)
    }

    @Test
    fun fan_out_is_bounded_at_four_permits() = runTest(mainDispatcherRule.testDispatcher) {
        val ids = (1..6).map { "i-$it" }
        ids.forEach { gates[it] = CompletableDeferred() }
        val vm = viewModel(FakeLeavingSoonRepository(snapshotOf(*ids.toTypedArray())))
        advanceUntilIdle()

        // Rows publish progressively (pending ids render unhydrated) and
        // exactly `concurrency` fetches have started — never all six.
        assertEquals(6, vm.ready().rows.size)
        assertEquals(4, fetchCalls.size, "bounded fan-out: only four fetches may run at once")
        assertTrue(vm.ready().rows.all { it.item == null })

        ids.forEach { gates.getValue(it).complete(Unit) }
        advanceUntilIdle()
        assertEquals(6, fetchCalls.size)
        assertTrue(vm.ready().rows.all { it.item != null })
    }

    @Test
    fun cache_and_failure_latch_survive_keep_reload_until_pruned() = runTest(mainDispatcherRule.testDispatcher) {
        failingIds += "i-2"
        val repo = FakeLeavingSoonRepository(snapshotOf("i-1", "i-2", "i-3"))
        val vm = viewModel(repo)
        advanceUntilIdle()
        assertEquals(1, fetchCalls.count { it == "i-1" })
        assertEquals(1, fetchCalls.count { it == "i-2" })
        assertNull(vm.ready().rows[1].item, "failed detail renders the entry row unhydrated")

        // keep(i-1) reloads [i-2, i-3]: i-3 comes from cache, i-2 stays
        // latched — neither refetches.
        vm.keep("i-1")
        advanceUntilIdle()
        assertEquals(listOf("i-2", "i-3"), vm.ready().rows.map { it.entry.jellyfinItemId })
        assertEquals(1, fetchCalls.count { it == "i-3" }, "cross-load cache: no refetch")
        assertEquals(1, fetchCalls.count { it == "i-2" }, "failed id latched: no refetch loop")

        // Dropping i-2 from the snapshot prunes its latch; re-adding it
        // (and i-1, pruned when kept) fetches both again.
        repo.current = snapshotOf("i-3")
        vm.refresh()
        advanceUntilIdle()
        repo.current = snapshotOf("i-1", "i-2", "i-3")
        vm.refresh()
        advanceUntilIdle()
        assertEquals(2, fetchCalls.count { it == "i-1" }, "kept id pruned from cache, refetched on return")
        assertEquals(2, fetchCalls.count { it == "i-2" }, "prune released the failure latch")
        assertEquals(1, fetchCalls.count { it == "i-3" }, "surviving id still cached")
        assertNotNull(vm.ready().rows.first { it.entry.jellyfinItemId == "i-1" }.item)
    }

    @Test
    fun superseded_hydration_does_not_land() = runTest(mainDispatcherRule.testDispatcher) {
        gates["ia"] = CompletableDeferred()
        val repo = FakeLeavingSoonRepository(snapshotOf("ia"))
        val vm = viewModel(repo)
        advanceUntilIdle()
        assertEquals(listOf("ia"), fetchCalls)
        assertNull(vm.ready().rows.single().item, "progressive publish: pending row renders from its entry")

        // A refresh with a new snapshot cancels ia's parked pass; ib lands.
        repo.current = snapshotOf("ib")
        vm.refresh()
        advanceUntilIdle()
        assertEquals("Title ib", vm.ready().rows.single().item?.name)

        // Releasing the superseded gate lands nothing.
        gates.getValue("ia").complete(Unit)
        advanceUntilIdle()
        val ready = vm.ready()
        assertEquals(listOf("ib"), ready.rows.map { it.entry.jellyfinItemId })
        assertEquals("Title ib", ready.rows.single().item?.name)
        assertEquals(1, fetchCalls.count { it == "ia" })
        assertEquals(1, fetchCalls.count { it == "ib" })
    }
}
