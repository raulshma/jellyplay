package com.raulshma.jellyplay.core.network.realtime

import com.raulshma.jellyplay.core.model.TaskState
import com.raulshma.jellyplay.core.network.websocket.JellyfinWebSocketClient
import com.raulshma.jellyplay.core.network.websocket.WebSocketEvent
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the subscription lifecycle + payload handling of
 * [ScheduledTasksRealtimeChannel]:
 *  1. the first collector sends `ScheduledTasksInfoStart` with the 1 Hz data
 *     string ("0,1000") — Jellyfin pushes nothing without it;
 *  2. the Start message is re-sent after every socket reconnect
 *     ([JellyfinWebSocketClient.reconnects] — the server drops per-socket
 *     subscriptions on disconnect);
 *  3. a `ScheduledTasksInfo` array push is parsed into task models and
 *     emitted as one [StampedList] whose stamp was taken at that parse site;
 *     a push without a parseable array is skipped entirely — no emission
 *     (hence no stamp) and the last good snapshot stays;
 *  4. identical consecutive pushes each emit (no distinctUntilChanged — the
 *     stamp must advance with every push);
 *  5. `scanLibraryTask` projects the `RefreshLibrary` task only;
 *  6. the channel sends `ScheduledTasksInfoStop` when its scope is cancelled.
 *
 * Pure policy tests — the socket is a stubbed [JellyfinWebSocketClient]
 * (same shape as [UserDataRealtimeChannelTest]); no real socket involved.
 */
class ScheduledTasksRealtimeChannelTest {

    private lateinit var webSocketClient: JellyfinWebSocketClient
    private lateinit var channelScope: CoroutineScope

    private val socketEvents = MutableSharedFlow<WebSocketEvent>(extraBufferCapacity = 64)
    private val connected = MutableStateFlow(false)
    private val reconnects = MutableSharedFlow<Unit>(extraBufferCapacity = 64)

    @BeforeTest
    fun setUp() {
        webSocketClient = mockk(relaxed = true)
        every { webSocketClient.events } returns socketEvents
        every { webSocketClient.isConnected } returns connected
        every { webSocketClient.reconnects } returns reconnects
    }

    private fun TestScope.createChannel(): ScheduledTasksRealtimeChannel {
        channelScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        return ScheduledTasksRealtimeChannel(webSocketClient, channelScope)
    }

    @Test
    fun `first collector sends ScheduledTasksInfoStart with the 1Hz data string`() = runTest {
        connected.value = true
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val job = launch { channel.tasks.take(1).toList(received) }
        runCurrent()

        verify(exactly = 1) {
            webSocketClient.sendMessageWithDataString("ScheduledTasksInfoStart", "0,1000")
        }
        job.cancel()
    }

    @Test
    fun `subscribes once the socket reports connected after starting disconnected`() = runTest {
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val job = launch { channel.tasks.take(1).toList(received) }
        runCurrent()

        connected.value = true
        runCurrent()

        verify(atLeast = 1) {
            webSocketClient.sendMessageWithDataString("ScheduledTasksInfoStart", any())
        }
        job.cancel()
    }

    @Test
    fun `collector leaving while the socket is still down cancels the deferred subscribe`() = runTest {
        val channel = createChannel()
        val job = launch { channel.tasks.first() }
        runCurrent()

        // The collector goes away while the socket is still down; the
        // WhileSubscribed grace (5s) then tears the shared upstream down and
        // awaitClose runs. The deferred wait-for-socket job runs on the
        // channel's scope — NOT the flow's context — so it must be cancelled
        // by awaitClose, or it would later send ScheduledTasksInfoStart with
        // no owner left to send the matching Stop.
        job.cancel()
        advanceTimeBy(5_001)
        runCurrent()

        // The socket comes up after the collector is gone: the abandoned
        // deferred Start must NOT fire.
        connected.value = true
        runCurrent()

        verify(exactly = 0) {
            webSocketClient.sendMessageWithDataString("ScheduledTasksInfoStart", any())
        }
    }

    @Test
    fun `re-sends the Start message after a socket reconnect`() = runTest {
        connected.value = true
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val job = launch { channel.tasks.take(1).toList(received) }
        runCurrent()

        // The drop+reopen arrives from the client as a `reconnects` emission.
        reconnects.tryEmit(Unit)
        runCurrent()

        // One subscribe on the first collector + one re-subscribe on the
        // reconnect — the server dropped the old subscription.
        verify(exactly = 2) {
            webSocketClient.sendMessageWithDataString("ScheduledTasksInfoStart", "0,1000")
        }
        job.cancel()
    }

    @Test
    fun `parses a ScheduledTasksInfo push into a stamped snapshot`() = runTest {
        connected.value = true
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val job = launch { channel.tasks.take(1).toList(received) }
        runCurrent()

        val beforeMs = System.currentTimeMillis()
        socketEvents.tryEmit(
            scheduledTasksEvent(
                task(
                    id = "t1",
                    key = "RefreshLibrary",
                    name = "Scan media library",
                    state = "Running",
                    progress = 42.5,
                    category = "Library",
                ),
            ),
        )
        runCurrent()
        val afterMs = System.currentTimeMillis()

        assertEquals(1, received.size)
        val task = received[0].value.single()
        assertEquals("t1", task.id)
        assertEquals("RefreshLibrary", task.key)
        assertEquals("Scan media library", task.name)
        assertEquals(TaskState.RUNNING, task.state)
        assertEquals(42.5, task.currentProgressPercentage)
        assertEquals("Library", task.category)
        // Atomic pin: the stamp arrives in the SAME emission as its payload
        // and was taken at that push's parse site (inside the emit window).
        assertTrue(
            received[0].pushedAtMs in beforeMs..afterMs,
            "stamp ${received[0].pushedAtMs} belongs to this push ($beforeMs..$afterMs)",
        )
        job.cancel()
    }

    @Test
    fun `skips a push without a parseable array and emits no stamped snapshot`() = runTest {
        connected.value = true
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val job = launch { channel.tasks.take(1).toList(received) }
        runCurrent()

        // Object-payload shape (dataArray == null): the parser cannot read it,
        // so the last good list stays and freshness is NOT re-stamped.
        socketEvents.tryEmit(
            WebSocketEvent(
                type = "ScheduledTasksInfo",
                data = JSONObject().put("Data", "garbage"),
                dataArray = null,
                rawText = "garbage",
            ),
        )
        runCurrent()

        assertTrue(received.isEmpty(), "a malformed push emits no snapshot — hence no stamp")
        job.cancel()
    }

    @Test
    fun `identical consecutive pushes each emit a stamped snapshot`() = runTest {
        connected.value = true
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val job = launch { channel.tasks.take(3).toList(received) }
        runCurrent()

        // The server pushes the full list at a fixed cadence whether or not
        // anything changed. Each parsed push emits — dropping the old
        // distinctUntilChanged is deliberate: the stamp must advance with
        // every push so consumers can tell a live socket from a ghost
        // replay. Presentation gating lives with the consumers.
        socketEvents.tryEmit(scheduledTasksEvent(task(id = "t1", state = "Idle")))
        runCurrent()
        socketEvents.tryEmit(scheduledTasksEvent(task(id = "t1", state = "Running")))
        runCurrent()
        socketEvents.tryEmit(scheduledTasksEvent(task(id = "t1", state = "Running")))
        runCurrent()

        assertEquals(3, received.size)
        assertEquals(TaskState.RUNNING, received[1].value.single().state)
        // Identical contents, distinct emissions: equal values, real stamps.
        assertEquals(received[1].value, received[2].value)
        assertTrue(received.all { it.pushedAtMs > 0 }, "every push carries its stamp")
        assertTrue(
            received[2].pushedAtMs >= received[1].pushedAtMs,
            "the identical third push stamps its own (non-earlier) emission",
        )
        job.cancel()
    }

    @Test
    fun `scanLibraryTask projects only the RefreshLibrary task`() = runTest {
        connected.value = true
        val channel = createChannel()
        val received = mutableListOf<com.raulshma.jellyplay.core.model.ScheduledTaskInfo?>()
        val job = launch { channel.scanLibraryTask.take(2).toList(received) }
        runCurrent()

        socketEvents.tryEmit(
            scheduledTasksEvent(
                task(id = "t1", key = "OptimizeDatabase", name = "Optimize database"),
                task(id = "t2", key = "RefreshLibrary", name = "Scan media library", state = "Running"),
            ),
        )
        runCurrent()

        assertEquals(1, received.size)
        assertEquals("t2", received[0]?.id)
        job.cancel()
    }

    @Test
    fun `idle push with no progress parses a null percentage`() = runTest {
        connected.value = true
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val job = launch { channel.tasks.take(1).toList(received) }
        runCurrent()

        socketEvents.tryEmit(scheduledTasksEvent(task(id = "t1", state = "Idle")))
        runCurrent()

        val task = received[0].value.single()
        assertEquals(TaskState.IDLE, task.state)
        assertNull(task.currentProgressPercentage)
        job.cancel()
    }

    @Test
    fun `cancelling the channel scope sends ScheduledTasksInfoStop`() = runTest {
        connected.value = true
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val job = launch { channel.tasks.take(1).toList(received) }
        runCurrent()

        // Cancelling the channel's own scope tears down the shared upstream;
        // awaitClose must send the Stop message (the server keeps pushing
        // TaskInfo[] at 1 Hz forever otherwise).
        channelScope.cancel()
        runCurrent()

        // Match the default `data` arg with any(): org.json.JSONObject has no
        // structural equals, so an eq({}) matcher against the recorded call's
        // own default JSONObject instance can never match.
        verify(atLeast = 1) { webSocketClient.sendMessage("ScheduledTasksInfoStop", any()) }
        job.cancel()
    }

    @Test
    fun `second collector replays the last push once`() = runTest {
        connected.value = true
        val channel = createChannel()
        val first = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val firstJob = launch { channel.tasks.take(1).toList(first) }
        runCurrent()
        socketEvents.tryEmit(scheduledTasksEvent(task(id = "t1")))
        runCurrent()
        assertEquals(1, first.size)
        firstJob.cancel()

        val second = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.ScheduledTaskInfo>>()
        val secondJob = launch { second.add(channel.tasks.first()) }
        runCurrent()

        assertEquals(1, second.size, "replay=1 gives a new collector the last list immediately")
        assertEquals("t1", second[0].value.single().id)
        // The replay is the same stamped snapshot — payload and its original
        // push time together, never a list paired with a later stamp.
        assertEquals(first[0], second[0])
        secondJob.cancel()
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** Builds a `ScheduledTasksInfo` event whose Data is the task array. */
    private fun scheduledTasksEvent(vararg tasks: JSONObject): WebSocketEvent {
        val array = JSONArray(tasks.toList())
        return WebSocketEvent(
            type = "ScheduledTasksInfo",
            data = JSONObject(),
            dataArray = array,
            rawText = array.toString(),
        )
    }

    /** Minimal PascalCase `TaskInfo` payload matching the server's WS contract. */
    private fun task(
        id: String,
        key: String = "Key-$id",
        name: String = "Task $id",
        state: String = "Idle",
        progress: Double? = null,
        category: String? = null,
    ): JSONObject {
        val obj = JSONObject()
            .put("Id", id)
            .put("Key", key)
            .put("Name", name)
            .put("State", state)
            .put("Hidden", false)
        if (progress != null) obj.put("CurrentProgressPercentage", progress)
        if (category != null) obj.put("Category", category)
        return obj
    }
}
