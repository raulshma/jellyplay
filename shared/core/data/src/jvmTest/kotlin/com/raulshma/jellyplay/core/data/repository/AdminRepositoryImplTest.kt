package com.raulshma.jellyplay.core.data.repository

import com.raulshma.jellyplay.core.model.LibraryFolder
import com.raulshma.jellyplay.core.model.ManagedUser
import com.raulshma.jellyplay.core.model.ManagedUserPolicy
import com.raulshma.jellyplay.core.model.ScheduledTaskInfo
import com.raulshma.jellyplay.core.model.SessionInfo
import com.raulshma.jellyplay.core.model.SystemInfo
import com.raulshma.jellyplay.core.model.TaskState
import com.raulshma.jellyplay.core.network.api.AdminApiClient
import com.raulshma.jellyplay.core.network.api.JellyfinApiEngine
import com.raulshma.jellyplay.core.network.api.LibraryApiClient
import com.raulshma.jellyplay.core.network.api.LiveTvApiClient
import com.raulshma.jellyplay.core.network.api.UserApiClient
import com.raulshma.jellyplay.core.network.realtime.ActivityLogRealtimeChannel
import com.raulshma.jellyplay.core.network.realtime.ScheduledTasksRealtimeChannel
import com.raulshma.jellyplay.core.network.realtime.StampedList
import com.raulshma.jellyplay.core.data.realtime.SessionsRealtimeChannel
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins [AdminRepositoryImpl]'s composition logic over the family API clients +
 * realtime channels (pure pass-throughs are not retested):
 *  1. `startLibraryScan` resolves the scan task by the `RefreshLibrary` key
 *     first, then by display name (case-insensitive), and only then falls back
 *     to the bare library-refresh endpoint (which has no progress to poll);
 *  2. `getDashboardSummary` degrades independently — a failing card blanks
 *     its own field (null / empty) while the summary still succeeds;
 *  3. `getUsersOverview` / `getUserEditorContext` count only ACTIVE admins
 *     (administrator AND not disabled) and degrade auxiliary fetches;
 *  4. the realtime task streams + user image URL delegate to the
 *     engine/channel state. (The plugin family's compositions moved to
 *     PluginAdminRepositoryImplTest at the facade split.)
 *
 * The ctor injects the family singles directly (admin + user clients in
 * these tests; the live-tv/library clients carry the two remaining
 * pass-throughs and are omitted here) — the retired JellyfinApiClient union
 * it used to inject was a pure delegation over these same singles.
 */
class AdminRepositoryImplTest {

    private lateinit var adminApiClient: AdminApiClient
    private lateinit var userApiClient: UserApiClient
    private lateinit var engine: JellyfinApiEngine
    private lateinit var realtimeTasks: ScheduledTasksRealtimeChannel
    private lateinit var realtimeSessions: SessionsRealtimeChannel
    private lateinit var activityLogChannel: ActivityLogRealtimeChannel
    private lateinit var repository: AdminRepositoryImpl

    private val currentServer = MutableStateFlow<com.raulshma.jellyplay.core.model.ServerInfo?>(
        com.raulshma.jellyplay.core.model.ServerInfo(
            id = "server-1",
            name = "Test",
            address = "https://server.example.com",
        ),
    )

    @BeforeTest
    fun setup() {
        adminApiClient = mockk()
        userApiClient = mockk()
        engine = mockk()
        realtimeTasks = mockk()
        realtimeSessions = mockk()
        activityLogChannel = mockk()
        // The router-address read the URL builder consumes; the default mirrors
        // "no failover configured" (active == the server's primary).
        every { engine.activeServerAddress } answers { currentServer.value?.address }
        every { realtimeTasks.tasks } returns flowOf(StampedList(emptyList(), pushedAtMs = 0L))
        every { realtimeTasks.scanLibraryTask } returns flowOf(null)
        every { realtimeSessions.sessions } returns flowOf(StampedList(emptyList(), pushedAtMs = 0L))
        every { activityLogChannel.entries(any()) } returns flowOf()
        repository = AdminRepositoryImpl(
            adminApiClient = adminApiClient,
            userApiClient = userApiClient,
            liveTvApiClient = mockk<LiveTvApiClient>(relaxed = true),
            libraryApiClient = mockk<LibraryApiClient>(relaxed = true),
            engine = engine,
            realtimeTasks = realtimeTasks,
            realtimeSessions = realtimeSessions,
            activityLogRealtimeChannel = activityLogChannel,
        )
    }

    private fun task(id: String, key: String, name: String) = ScheduledTaskInfo(
        id = id,
        key = key,
        name = name,
        state = TaskState.IDLE,
    )

    @Test
    fun `startLibraryScan prefers the RefreshLibrary task key`() = runTest {
        coEvery { adminApiClient.getScheduledTasks() } returns Result.success(
            listOf(task("t-key", key = "RefreshLibrary", name = "Other name")),
        )
        coEvery { adminApiClient.startTask("t-key") } returns Result.success(Unit)

        repository.startLibraryScan()

        coVerifyScanStarted("t-key")
    }

    @Test
    fun `startLibraryScan falls back to a case-insensitive name match`() = runTest {
        coEvery { adminApiClient.getScheduledTasks() } returns Result.success(
            listOf(task("t-name", key = "different", name = "scan MEDIA library")),
        )
        coEvery { adminApiClient.startTask("t-name") } returns Result.success(Unit)

        repository.startLibraryScan()

        coVerifyScanStarted("t-name")
    }

    @Test
    fun `startLibraryScan falls back to the bare refresh endpoint without a task`() = runTest {
        coEvery { adminApiClient.getScheduledTasks() } returns Result.success(emptyList())
        coEvery { adminApiClient.scanLibrary() } returns Result.success(Unit)

        repository.startLibraryScan()

        coVerify(exactly = 0) { adminApiClient.startTask(any()) }
        coVerify(exactly = 1) { adminApiClient.scanLibrary() }
    }

    @Test
    fun `the dashboard summary degrades each failing endpoint independently`() = runTest {
        coEvery { adminApiClient.getSystemInfo() } returns Result.success(SystemInfo(serverName = "Jelly"))
        coEvery { adminApiClient.getItemCounts() } returns Result.failure(IllegalStateException("x"))
        coEvery { adminApiClient.getSessions() } returns Result.failure(IllegalStateException("x"))
        coEvery { adminApiClient.getActivityLogEntries(startIndex = null, limit = 10) } returns
            Result.failure(IllegalStateException("x"))
        coEvery { adminApiClient.getScheduledTasks() } returns Result.success(emptyList())

        val summary = repository.getDashboardSummary().getOrThrow()

        assertEquals("Jelly", summary.systemInfo?.serverName)
        assertNull(summary.itemCounts, "a failing card must blank only itself")
        assertTrue(summary.sessions.isEmpty())
        assertTrue(summary.recentActivity.isEmpty())
    }

    @Test
    fun `the dashboard summary still succeeds when everything fails`() = runTest {
        coEvery { adminApiClient.getSystemInfo() } returns Result.failure(IllegalStateException("down"))
        coEvery { adminApiClient.getItemCounts() } returns Result.failure(IllegalStateException("down"))
        coEvery { adminApiClient.getSessions() } returns Result.failure(IllegalStateException("down"))
        coEvery { adminApiClient.getActivityLogEntries(any(), any()) } returns Result.failure(IllegalStateException("down"))
        coEvery { adminApiClient.getScheduledTasks(any()) } returns Result.failure(IllegalStateException("down"))

        val summary = repository.getDashboardSummary().getOrThrow()

        assertNull(summary.systemInfo)
        assertTrue(summary.tasks.isEmpty())
    }

    @Test
    fun `the sessions dashboard passes populated lists through`() = runTest {
        val sessions = listOf(SessionInfo(id = "s1"))
        coEvery { adminApiClient.getSystemInfo() } returns Result.success(SystemInfo())
        coEvery { adminApiClient.getItemCounts() } returns Result.failure(IllegalStateException("x"))
        coEvery { adminApiClient.getSessions() } returns Result.success(sessions)
        coEvery { adminApiClient.getActivityLogEntries(any(), any()) } returns Result.failure(IllegalStateException("x"))
        coEvery { adminApiClient.getScheduledTasks(any()) } returns Result.failure(IllegalStateException("x"))

        assertEquals(sessions, repository.getDashboardSummary().getOrThrow().sessions)
    }

    @Test
    fun `getUsersOverview counts only active administrators`() = runTest {
        coEvery { userApiClient.getManagedUsers() } returns Result.success(
            listOf(
                user("u1", isAdministrator = true, isDisabled = false),   // counts
                user("u2", isAdministrator = true, isDisabled = true),    // disabled: no
                user("u3", isAdministrator = false, isDisabled = false),  // non-admin: no
            ),
        )
        coEvery { userApiClient.getCurrentUserId() } returns Result.success("u1")

        val overview = repository.getUsersOverview().getOrThrow()

        assertEquals(1, overview.adminCount)
        assertEquals("u1", overview.currentUserId)
        assertEquals(3, overview.users.size)
    }

    @Test
    fun `getUserEditorContext degrades failed auxiliary fetches to empty`() = runTest {
        coEvery { userApiClient.getManagedUser("u1") } returns Result.success(user("u1", isAdministrator = true))
        coEvery { userApiClient.getLibraryFoldersForEditor() } returns
            Result.failure(IllegalStateException("no folders"))
        coEvery { userApiClient.getCurrentUserId() } returns Result.success("u1")
        coEvery { userApiClient.getManagedUsers() } returns
            Result.success(listOf(user("u1", isAdministrator = true)))

        val context = repository.getUserEditorContext("u1").getOrThrow()

        assertEquals("u1", context.user.id)
        assertTrue(context.libraries.isEmpty())
        assertEquals(1, context.adminCount)
    }

    @Test
    fun `getUserEditorContext passes the folder list through when available`() = runTest {
        val folders = listOf(LibraryFolder(id = "f1", name = "Movies", collectionType = "movies"))
        coEvery { userApiClient.getManagedUser("u1") } returns Result.success(user("u1", isAdministrator = false))
        coEvery { userApiClient.getLibraryFoldersForEditor() } returns Result.success(folders)
        coEvery { userApiClient.getCurrentUserId() } returns Result.failure(IllegalStateException("no session"))
        coEvery { userApiClient.getManagedUsers() } returns Result.success(emptyList())

        val context = repository.getUserEditorContext("u1").getOrThrow()

        assertEquals(folders, context.libraries)
        assertNull(context.currentUserId)
        assertEquals(0, context.adminCount)
    }

    @Test
    fun `scheduled task streams delegate to the realtime channel`() = runTest {
        val tasks = listOf(task("t1", key = "k", name = "n"))
        every { realtimeTasks.tasks } returns flowOf(StampedList(tasks, pushedAtMs = 42L))
        every { realtimeTasks.scanLibraryTask } returns flowOf(tasks.first())

        // The stamped snapshot delegates whole — value and its push time
        // together, with no separate freshness read to keep in sync.
        assertEquals(StampedList(tasks, pushedAtMs = 42L), repository.scheduledTasks.firstOrNull())
        assertEquals(tasks.first(), repository.libraryScanTask.firstOrNull())
    }

    @Test
    fun `session feed delegates the stamped channel flow`() = runTest {
        val sessions = listOf(SessionInfo(id = "s1"))
        every { realtimeSessions.sessions } returns flowOf(StampedList(sessions, pushedAtMs = 7L))

        assertEquals(StampedList(sessions, pushedAtMs = 7L), repository.sessions.firstOrNull())
    }

    @Test
    fun `getUserImageUrl builds the server-scoped primary portrait URL`() {
        val url = repository.getUserImageUrl("11111111-1111-4111-8111-111111111111", tag = "abc", maxWidth = 200)

        assertTrue(url.startsWith("https://server.example.com/Users/"), url)
        assertTrue(url.contains("/Images/Primary"), url)
        assertTrue(url.contains("maxWidth=200"), url)
        assertTrue(url.contains("tag=abc"), url)
    }

    @Test
    fun `getUserImageUrl follows the router's failover address, not the server's primary`() {
        // Failover pin: the router moved to an alternate while currentServer
        // still carries the (dead) primary — the URL must target the active
        // endpoint, never the straggler primary address.
        every { engine.activeServerAddress } returns "https://failover.example.com"

        val url = repository.getUserImageUrl("11111111-1111-4111-8111-111111111111", tag = "abc", maxWidth = 200)

        assertTrue(url.startsWith("https://failover.example.com/Users/"), url)
    }

    @Test
    fun `getUserImageUrl is empty without a server`() {
        currentServer.value = null

        assertEquals("", repository.getUserImageUrl("11111111-1111-4111-8111-111111111111", tag = "Primary", maxWidth = 400))
    }

    private fun user(id: String, isAdministrator: Boolean, isDisabled: Boolean = false) = ManagedUser(
        id = id,
        name = "User $id",
        policy = ManagedUserPolicy(isAdministrator = isAdministrator, isDisabled = isDisabled),
    )

    private fun coVerifyScanStarted(taskId: String) {
        coVerify(exactly = 1) { adminApiClient.startTask(taskId) }
        coVerify(exactly = 0) { adminApiClient.scanLibrary() }
    }
}
