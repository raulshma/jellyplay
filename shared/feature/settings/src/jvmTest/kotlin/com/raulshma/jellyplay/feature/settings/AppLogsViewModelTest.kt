package com.raulshma.jellyplay.feature.settings

import com.raulshma.jellyplay.core.data.repository.AuthRepository
import com.raulshma.jellyplay.core.model.ServerInfo
import com.raulshma.jellyplay.core.model.log.AppLogLevel
import com.raulshma.jellyplay.core.model.log.AppLogRegistry
import com.raulshma.jellyplay.core.model.log.AppLogSink
import com.raulshma.jellyplay.core.testfixtures.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AppLogsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()
    private val lines = mutableListOf(
        "2026-12-25T16:00:00.000Z I/App: Started",
        "2026-12-25T16:00:01.000Z W/HomeSections: Partial failure",
        "2026-12-25T16:00:02.000Z E/HomeRefresher: Boom",
        "\tat com.raulshma.jellyplay.HomeRefresher.refresh(HomeRefresher.kt:476)",
    )
    private var afterRead: () -> Unit = {}
    private var cleared = false
    private lateinit var authRepository: AuthRepository
    private lateinit var appMetaProvider: AppMetaProvider
    private lateinit var viewModel: AppLogsViewModel

    @BeforeTest
    fun setup() {
        cleared = false
        AppLogRegistry.install(object : AppLogSink {
            override fun record(level: AppLogLevel, tag: String, message: String, throwable: Throwable?) = Unit
            override fun readTail(maxLines: Int): List<String> = lines.takeLast(maxLines).also { afterRead() }
            override fun logDirectoryPath(): String = "/tmp/jellyplay-logs"
            override fun clear() {
                cleared = true
                lines.clear()
            }
        })
        authRepository = mockk(relaxed = true)
        every { authRepository.currentServer } returns MutableStateFlow<ServerInfo?>(null)
        appMetaProvider = object : AppMetaProvider {
            override val versionName: String = "0.12.1"
            override val isDebugBuild: Boolean = false
            override val minSdk: Int = 26
            override val targetSdk: Int = 36
        }
    }

    @AfterTest
    fun tearDown() {
        AppLogRegistry.reset()
    }

    @Test
    fun `clear while a refresh holds the old tail invalidates that result`() = runTest {
        viewModel = AppLogsViewModel(LogCollector { _, _, _ -> null }, appMetaProvider, authRepository, mainDispatcherRule.testDispatcher)
        advanceUntilIdle()
        val before = viewModel.refreshToken
        afterRead = { viewModel.clearLogs() }
        viewModel.refresh()
        advanceUntilIdle()
        assertTrue(cleared)
        assertTrue(viewModel.allLines.isEmpty())
        assertEquals(before + 1, viewModel.refreshToken)
        assertEquals(AppLogsLoadPhase.Ready, viewModel.loadPhase)
    }

    @Test
    fun `unreachable server does not stall or duplicate local export`() = runTest {
        val admin = mockk<ServerAdminActions>()
        every { admin.isSupported } returns true
        coEvery { admin.getSystemInfo() } coAnswers { awaitCancellation() }
        viewModel = AppLogsViewModel(
            LogCollector { _, _, _ -> "local" }, appMetaProvider, authRepository,
            mainDispatcherRule.testDispatcher, serverAdminActions = admin,
        )
        val results = mutableListOf<String?>()
        repeat(2) { viewModel.exportLogs { results.add(it) } }
        assertEquals(AppLogExportPhase.Exporting, viewModel.exportPhase)
        advanceUntilIdle()
        assertEquals(listOf<String?>("local"), results)
        assertTrue(testScheduler.currentTime <= 1_000)
        assertEquals(AppLogExportPhase.Idle, viewModel.exportPhase)
    }

    @Test
    fun `loads tail, filters, exports, and clears`() = runTest {
        val collector = LogCollector { v, b, _ -> "/tmp/export-$v-$b.txt" }
        viewModel = AppLogsViewModel(collector, appMetaProvider, authRepository, mainDispatcherRule.testDispatcher)
        advanceUntilIdle()

        assertEquals(4, viewModel.allLines.size)
        assertEquals("/tmp/jellyplay-logs", viewModel.logDirectoryPath)

        viewModel.updateFilter(AppLogFilter.ERROR)
        assertEquals(2, viewModel.filteredLines.size)

        var exported: String? = null
        viewModel.exportLogs { exported = it }
        advanceUntilIdle()
        assertEquals("/tmp/export-0.12.1-Release.txt", exported)
        assertEquals(AppLogExportPhase.Idle, viewModel.exportPhase)

        viewModel.updateFilter(AppLogFilter.ALL)
        viewModel.updateQuery("partial")
        assertEquals(1, viewModel.filteredLines.size)
        assertTrue(viewModel.filteredLines[0].contains("Partial failure"))

        viewModel.updateQuery("")
        viewModel.clearLogs()
        advanceUntilIdle()
        assertTrue(cleared)
        assertTrue(viewModel.allLines.isEmpty())
        assertEquals(AppLogsLoadPhase.Ready, viewModel.loadPhase)
    }

    @Test
    fun `export returning null enters failed phase`() = runTest {
        val collector = LogCollector { _, _, _ -> null }
        viewModel = AppLogsViewModel(collector, appMetaProvider, authRepository, mainDispatcherRule.testDispatcher)
        advanceUntilIdle()

        var exported: String? = "sentinel"
        viewModel.exportLogs { exported = it }
        advanceUntilIdle()
        assertEquals(null, exported)
        assertEquals(AppLogExportPhase.Failed, viewModel.exportPhase)
        viewModel.dismissExportError()
        assertEquals(AppLogExportPhase.Idle, viewModel.exportPhase)
    }
}
