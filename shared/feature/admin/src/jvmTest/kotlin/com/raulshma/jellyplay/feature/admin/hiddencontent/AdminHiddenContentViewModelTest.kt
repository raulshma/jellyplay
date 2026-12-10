package com.raulshma.jellyplay.feature.admin.hiddencontent

import com.raulshma.jellyplay.core.data.repository.AdminRepository
import com.raulshma.jellyplay.core.data.repository.DetailFeed
import com.raulshma.jellyplay.core.data.repository.HiddenContentRepository
import com.raulshma.jellyplay.core.data.repository.LibraryFeed
import com.raulshma.jellyplay.core.model.HiddenContentEntry
import com.raulshma.jellyplay.core.model.HiddenContentSnapshot
import com.raulshma.jellyplay.core.model.HiddenScope
import com.raulshma.jellyplay.core.model.HiddenTargetType
import com.raulshma.jellyplay.core.model.ManagedUser
import com.raulshma.jellyplay.core.model.MediaDetail
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.model.MediaType
import com.raulshma.jellyplay.core.model.UsersOverview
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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins [AdminHiddenContentViewModel]'s IdEnricher adoption (the
 * HiddenContent template): hydration lands the selected user's items, the
 * cross-call cache means mutation reloads refetch nothing already resolved
 * (the declared freshness delta — pre-adoption every load re-fetched all),
 * the failed-id latch holds until a prune releases it, and superseded
 * loads/hydrations (user switch) never land.
 *
 * Loading is pinned at its declared first-settle semantics (the twin
 * HiddenContentViewModel's, unlike VideoBookmarks' settle-counted fall):
 * reconcile publishes entries immediately with cache-only items and
 * loading up while hydration is parked, and the first settle drops
 * loading even while later ids are still pending.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminHiddenContentViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private class FakeHiddenRepository(
        initial: Map<String, List<HiddenContentEntry>>,
    ) : HiddenContentRepository {
        private val entriesByUser = initial.mapValues { it.value.toMutableList() }.toMutableMap()
        private val _snapshot = MutableStateFlow(HiddenContentSnapshot())
        override val snapshot: StateFlow<HiddenContentSnapshot> = _snapshot
        override val hidePromptSnoozedUntilMs = MutableStateFlow(0L)

        /** Per-user adminList gates (absent = immediate). */
        val adminListGates = mutableMapOf<String, CompletableDeferred<Unit>>()

        fun addEntry(userId: String, entry: HiddenContentEntry) {
            entriesByUser.getOrPut(userId) { mutableListOf() } += entry
        }

        override suspend fun refresh() = Unit

        override suspend fun hide(itemId: String, targetType: HiddenTargetType, scope: HiddenScope, seriesId: String?) = Unit
        override suspend fun unhide(itemId: String, scope: HiddenScope?) = Unit
        override suspend fun clear(scope: HiddenScope?) = Unit
        override suspend fun snoozeHidePrompt(nowMs: Long) = Unit

        override suspend fun adminList(userId: String): List<HiddenContentEntry> {
            adminListGates[userId]?.await()
            return entriesByUser[userId].orEmpty().toList()
        }

        override suspend fun adminHide(userId: String, itemId: String, targetType: HiddenTargetType, scope: HiddenScope, seriesId: String?) {
            addEntry(userId, HiddenContentEntry(itemId, targetType, scope, seriesId))
        }

        override suspend fun adminUnhide(userId: String, itemId: String, scope: HiddenScope?) {
            entriesByUser[userId]?.removeAll { it.itemId == itemId && (scope == null || it.scope == scope) }
        }

        override suspend fun adminClear(userId: String, scope: HiddenScope?) {
            entriesByUser[userId] = mutableListOf()
        }
    }

    private lateinit var adminRepository: AdminRepository
    private lateinit var detailFeed: DetailFeed
    private lateinit var libraryFeed: LibraryFeed

    /** Detail fetches, in start order (one entry per id, refetches included). */
    private val fetchCalls = mutableListOf<String>()

    /** Ids whose detail fetch parks until the test completes the gate. */
    private val gates = mutableMapOf<String, CompletableDeferred<Unit>>()

    /** Ids whose detail fetch fails. */
    private val failingIds = mutableSetOf<String>()

    @BeforeTest
    fun setUp() {
        adminRepository = mockk(relaxed = true)
        detailFeed = mockk(relaxed = true)
        libraryFeed = mockk(relaxed = true)

        coEvery { adminRepository.getUsersOverview() } returns Result.success(
            UsersOverview(
                users = listOf(
                    ManagedUser(id = "user-a", name = "A"),
                    ManagedUser(id = "user-b", name = "B"),
                ),
                currentUserId = "user-a",
                adminCount = 1,
            ),
        )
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

    private fun entry(itemId: String) = HiddenContentEntry(
        itemId = itemId,
        targetType = HiddenTargetType.MOVIE,
        scope = HiddenScope.GLOBAL,
    )

    private fun viewModel(
        entriesByUser: Map<String, List<HiddenContentEntry>>,
    ): Pair<AdminHiddenContentViewModel, FakeHiddenRepository> {
        val repo = FakeHiddenRepository(entriesByUser)
        return AdminHiddenContentViewModel(adminRepository, repo, detailFeed, libraryFeed) to repo
    }

    @Test
    fun hydration_lands_items_for_the_selected_user() = runTest(mainDispatcherRule.testDispatcher) {
        val (vm, _) = viewModel(mapOf("user-a" to listOf(entry("a-1"), entry("a-2"))))
        advanceUntilIdle()

        vm.selectUser("user-a")
        advanceUntilIdle()

        assertEquals(listOf("a-1", "a-2"), vm.state.value.entries.map { it.itemId })
        assertEquals(setOf("a-1", "a-2"), vm.state.value.items.keys)
        assertEquals("Title a-1", vm.state.value.items.getValue("a-1").name)
        assertFalse(vm.state.value.loading)
    }

    @Test
    fun reconcile_publishes_entries_with_cache_only_items_while_hydration_is_parked() =
        runTest(mainDispatcherRule.testDispatcher) {
            val (vm, repo) = viewModel(mapOf("user-a" to listOf(entry("a-1"))))
            advanceUntilIdle()
            vm.selectUser("user-a")
            advanceUntilIdle()
            assertEquals(setOf("a-1"), vm.state.value.items.keys)

            // Reload with a gated second entry: reconcile publishes both
            // entries immediately, but items stay cache-only (a-1) and
            // loading stays up while the a-2 fetch is parked.
            gates["a-2"] = CompletableDeferred()
            repo.addEntry("user-a", entry("a-2"))
            vm.selectUser("user-a")
            advanceUntilIdle()

            assertEquals(listOf("a-1", "a-2"), vm.state.value.entries.map { it.itemId })
            assertEquals(setOf("a-1"), vm.state.value.items.keys, "items-from-cache-only before hydration settles")
            assertTrue(vm.state.value.loading)
            assertEquals(1, fetchCalls.count { it == "a-2" })

            gates.getValue("a-2").complete(Unit)
            advanceUntilIdle()
            assertEquals(setOf("a-1", "a-2"), vm.state.value.items.keys)
            assertFalse(vm.state.value.loading)
        }

    @Test
    fun first_settle_drops_loading_while_later_ids_are_still_pending() =
        runTest(mainDispatcherRule.testDispatcher) {
            gates["g-1"] = CompletableDeferred()
            gates["g-2"] = CompletableDeferred()
            val (vm, _) = viewModel(mapOf("user-a" to listOf(entry("g-1"), entry("g-2"))))
            advanceUntilIdle()

            vm.selectUser("user-a")
            advanceUntilIdle()

            // Before any settle: entries are already published, loading is
            // up, and nothing has resolved yet.
            assertEquals(listOf("g-1", "g-2"), vm.state.value.entries.map { it.itemId })
            assertTrue(vm.state.value.items.isEmpty())
            assertTrue(vm.state.value.loading)

            gates.getValue("g-1").complete(Unit)
            advanceUntilIdle()

            // The FIRST settle (merge/onSettled) drops loading even though
            // g-2 is still pending — its fetch has started and is parked on
            // its gate. This is the declared twin semantics, NOT
            // VideoBookmarks' settle-counted loading fall.
            assertEquals(setOf("g-1"), vm.state.value.items.keys)
            assertFalse(vm.state.value.loading, "first settle drops loading while g-2 still pending")
            assertEquals(1, fetchCalls.count { it == "g-2" })

            gates.getValue("g-2").complete(Unit)
            advanceUntilIdle()
            assertEquals(setOf("g-1", "g-2"), vm.state.value.items.keys)
            assertFalse(vm.state.value.loading)
        }

    @Test
    fun mutation_reload_reuses_cache_and_failure_latch_until_pruned() = runTest(mainDispatcherRule.testDispatcher) {
        failingIds += "a-2"
        val (vm, repo) = viewModel(
            mapOf("user-a" to listOf(entry("a-1"), entry("a-2"), entry("a-3"))),
        )
        advanceUntilIdle()
        vm.selectUser("user-a")
        advanceUntilIdle()
        assertEquals(1, fetchCalls.count { it == "a-1" })
        assertEquals(1, fetchCalls.count { it == "a-2" })
        assertEquals(setOf("a-1", "a-3"), vm.state.value.items.keys)

        // Unhide a-3: the mutation reload must refetch NOTHING — a-1 comes
        // from the cross-call cache, a-2 stays latched.
        vm.setEditUnlocked(true)
        vm.unhide(entry("a-3"))
        advanceUntilIdle()
        assertEquals(listOf("a-1", "a-2"), vm.state.value.entries.map { it.itemId })
        assertEquals(setOf("a-1"), vm.state.value.items.keys, "a-3 pruned with its entry")
        assertEquals(1, fetchCalls.count { it == "a-1" }, "cross-call cache: no refetch on reload")
        assertEquals(1, fetchCalls.count { it == "a-2" }, "failed id latched: no refetch on reload")

        // Unhide a-2 (pruning its latch), then re-hide it: the latch was
        // released by the prune, so it fetches (and fails) again.
        vm.unhide(entry("a-2"))
        advanceUntilIdle()
        repo.addEntry("user-a", entry("a-2"))
        vm.selectUser("user-a")
        advanceUntilIdle()
        assertEquals(2, fetchCalls.count { it == "a-2" }, "prune released the failure latch")
        assertEquals(1, fetchCalls.count { it == "a-1" }, "a-1 still served from cache")
        assertEquals(setOf("a-1"), vm.state.value.items.keys)
    }

    @Test
    fun superseded_hydration_does_not_land_on_user_switch() = runTest(mainDispatcherRule.testDispatcher) {
        gates["ax"] = CompletableDeferred()
        val (vm, _) = viewModel(
            mapOf(
                "user-a" to listOf(entry("ax")),
                "user-b" to listOf(entry("bx")),
            ),
        )
        advanceUntilIdle()

        vm.selectUser("user-a")
        advanceUntilIdle()
        assertEquals(listOf("ax"), vm.state.value.entries.map { it.itemId })
        assertTrue(vm.state.value.items.isEmpty())

        // Switching users cancels user-a's parked hydration; user-b lands.
        vm.selectUser("user-b")
        advanceUntilIdle()
        assertEquals(listOf("bx"), vm.state.value.entries.map { it.itemId })
        assertEquals(setOf("bx"), vm.state.value.items.keys)
        assertFalse(vm.state.value.loading)

        // Releasing the superseded gate lands nothing.
        gates.getValue("ax").complete(Unit)
        advanceUntilIdle()
        assertEquals(setOf("bx"), vm.state.value.items.keys)
        assertEquals(1, fetchCalls.count { it == "ax" })
        assertEquals(1, fetchCalls.count { it == "bx" })
    }

    @Test
    fun superseded_entries_load_does_not_reconcile_after_user_switch() = runTest(mainDispatcherRule.testDispatcher) {
        val (vm, repo) = viewModel(
            mapOf(
                "user-a" to listOf(entry("ax")),
                "user-b" to listOf(entry("bx")),
            ),
        )
        repo.adminListGates["user-a"] = CompletableDeferred()
        advanceUntilIdle()

        // user-a's entries fetch parks; switching to user-b supersedes the
        // whole load (job cancel), so releasing the gate reconciles nothing
        // and user-a's ids are never even detail-fetched.
        vm.selectUser("user-a")
        advanceUntilIdle()
        vm.selectUser("user-b")
        advanceUntilIdle()
        assertEquals(listOf("bx"), vm.state.value.entries.map { it.itemId })

        repo.adminListGates.getValue("user-a").complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf("bx"), vm.state.value.entries.map { it.itemId })
        assertEquals(setOf("bx"), vm.state.value.items.keys)
        assertEquals(0, fetchCalls.count { it == "ax" })
    }
}
