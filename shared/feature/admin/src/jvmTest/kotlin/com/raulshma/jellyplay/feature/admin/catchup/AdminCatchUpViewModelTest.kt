package com.raulshma.jellyplay.feature.admin.catchup

import com.raulshma.jellyplay.core.data.repository.CatchUpRepository
import com.raulshma.jellyplay.core.model.CatchUpAction
import com.raulshma.jellyplay.core.model.CatchUpDeckFilters
import com.raulshma.jellyplay.core.model.CatchUpEntry
import com.raulshma.jellyplay.core.model.CatchUpSummary
import com.raulshma.jellyplay.core.model.MediaItem
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import org.junit.Rule

/**
 * Pins the Catch Up feed's stale-write guard (`AdminCatchUpViewModel`):
 * the epoch token replaces the former state-match check, so a slower
 * earlier pull landing after a same-filter restart must not overwrite
 * the newer pull's entries.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class AdminCatchUpViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    /** Feed fake whose pulls park on per-call gates the test completes by hand. */
    private class GatedCatchUpRepository : CatchUpRepository {
        val gates = ArrayDeque<CompletableDeferred<List<CatchUpEntry>>>()

        override val localDismissed: StateFlow<List<String>> = MutableStateFlow(emptyList())

        override suspend fun record(itemId: String, action: CatchUpAction, itemName: String?): Boolean = false

        override suspend fun undo(): Boolean = false

        override suspend fun dismissedIds(): Set<String> = emptySet()

        override suspend fun sampleDeck(filters: CatchUpDeckFilters): Result<List<MediaItem>> =
            Result.success(emptyList())

        override suspend fun seasonsOf(seriesId: String): Result<List<MediaItem>> =
            Result.success(emptyList())

        override suspend fun feed(
            userId: String?,
            action: CatchUpAction?,
            search: String?,
            since: Long?,
            limit: Int,
        ): List<CatchUpEntry> = gates.removeFirst().await()

        override suspend fun summary(): CatchUpSummary? = null
    }

    private fun entry(id: Long) = CatchUpEntry(
        id = id,
        userId = "u-1",
        itemId = "item-$id",
        action = CatchUpAction.WATCHED,
    )

    @Test
    fun `a stale same-filter pull cannot overwrite the newer pull`() =
        runTest(mainDispatcherRule.testDispatcher) {
            val repository = GatedCatchUpRepository()
            val staleGate = CompletableDeferred<List<CatchUpEntry>>()
            val freshGate = CompletableDeferred<List<CatchUpEntry>>()
            repository.gates += staleGate
            repository.gates += freshGate

            // init's refresh() starts pull #1 (staleGate) under the default filters.
            val viewModel = AdminCatchUpViewModel(repository)
            runCurrent()

            // Same-filter restart: pull #2 (freshGate) mints the newer epoch.
            viewModel.refresh()
            runCurrent()

            // The newer pull lands first.
            freshGate.complete(listOf(entry(2)))
            runCurrent()
            assertEquals(listOf(entry(2)), viewModel.state.value.entries)

            // The stale pull lands second: under the former state-match
            // guard its identical filters would have let it through.
            staleGate.complete(listOf(entry(1)))
            runCurrent()
            assertEquals(listOf(entry(2)), viewModel.state.value.entries)
        }
}
