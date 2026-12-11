package com.raulshma.jellyplay.core.data.realtime

import com.raulshma.jellyplay.core.network.realtime.StampedList
import com.raulshma.jellyplay.core.network.websocket.JellyfinWebSocketClient
import com.raulshma.jellyplay.core.network.websocket.WebSocketEvent
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.json.JSONObject
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the stamped-snapshot contract of [SessionsRealtimeChannel] (the
 * [com.raulshma.jellyplay.core.network.realtime.ScheduledTasksRealtimeChannel]
 * sibling shape):
 *  1. a `Sessions` push is parsed and emitted as one [StampedList] whose
 *     stamp was taken at that push's parse site;
 *  2. identical consecutive pushes each emit (no distinctUntilChanged — the
 *     stamp must advance with every push);
 *  3. a malformed push is skipped entirely — no emission, so the last good
 *     stamped snapshot stays;
 *  4. a second collector replays the same stamped snapshot (payload and its
 *     original push time together).
 *
 * Pure policy tests — the socket is a stubbed [JellyfinWebSocketClient].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionsRealtimeChannelTest {

    private lateinit var webSocketClient: JellyfinWebSocketClient
    private lateinit var channelScope: CoroutineScope

    private val socketEvents = MutableSharedFlow<WebSocketEvent>(extraBufferCapacity = 64)

    @BeforeTest
    fun setUp() {
        webSocketClient = mockk(relaxed = true)
        every { webSocketClient.events } returns socketEvents
    }

    private fun TestScope.createChannel(): SessionsRealtimeChannel {
        channelScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        return SessionsRealtimeChannel(
            webSocketClient = webSocketClient,
            json = Json { ignoreUnknownKeys = true },
            scope = channelScope,
        )
    }

    @Test
    fun `parses a Sessions push into a stamped snapshot`() = runTest {
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.SessionInfo>>()
        val job = launch { channel.sessions.take(1).toList(received) }
        runCurrent()

        val beforeMs = System.currentTimeMillis()
        socketEvents.tryEmit(sessionsEvent(session(id = "s1", userName = "Alice")))
        runCurrent()
        val afterMs = System.currentTimeMillis()

        assertEquals(1, received.size)
        val session = received[0].value.single()
        assertEquals("s1", session.id)
        assertEquals("Alice", session.userName)
        // Atomic pin: the stamp arrives in the SAME emission as its payload
        // and was taken at that push's parse site (inside the emit window).
        assertTrue(
            received[0].pushedAtMs in beforeMs..afterMs,
            "stamp ${received[0].pushedAtMs} belongs to this push ($beforeMs..$afterMs)",
        )
        job.cancel()
    }

    @Test
    fun `identical consecutive pushes each emit a stamped snapshot`() = runTest {
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.SessionInfo>>()
        val job = launch { channel.sessions.take(2).toList(received) }
        runCurrent()

        socketEvents.tryEmit(sessionsEvent(session(id = "s1", userName = "Alice")))
        runCurrent()
        socketEvents.tryEmit(sessionsEvent(session(id = "s1", userName = "Alice")))
        runCurrent()

        assertEquals(2, received.size)
        assertEquals(received[0].value, received[1].value)
        assertTrue(received.all { it.pushedAtMs > 0 }, "every push carries its stamp")
        assertTrue(
            received[1].pushedAtMs >= received[0].pushedAtMs,
            "the identical second push stamps its own (non-earlier) emission",
        )
        job.cancel()
    }

    @Test
    fun `skips a malformed push and emits no stamped snapshot`() = runTest {
        val channel = createChannel()
        val received = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.SessionInfo>>()
        val job = launch { channel.sessions.take(1).toList(received) }
        runCurrent()

        socketEvents.tryEmit(
            WebSocketEvent(
                type = "Sessions",
                data = JSONObject(),
                rawText = "not json",
            ),
        )
        runCurrent()

        assertTrue(received.isEmpty(), "a malformed push emits no snapshot — hence no stamp")
        job.cancel()
    }

    @Test
    fun `second collector replays the last stamped snapshot`() = runTest {
        val channel = createChannel()
        val first = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.SessionInfo>>()
        val firstJob = launch { channel.sessions.take(1).toList(first) }
        runCurrent()
        socketEvents.tryEmit(sessionsEvent(session(id = "s1", userName = "Alice")))
        runCurrent()
        assertEquals(1, first.size)
        firstJob.cancel()

        val second = mutableListOf<StampedList<com.raulshma.jellyplay.core.model.SessionInfo>>()
        val secondJob = launch { second.add(channel.sessions.first()) }
        runCurrent()

        assertEquals(1, second.size, "replay=1 gives a new collector the last snapshot immediately")
        // Payload and its original push time replay together — never a list
        // paired with a fresher stamp.
        assertEquals(first[0], second[0])
        secondJob.cancel()
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /** Builds a `Sessions` envelope event whose Data is the session array. */
    private fun sessionsEvent(vararg sessions: String): WebSocketEvent {
        val rawText = sessions.joinToString(prefix = """{"Data":[""", postfix = """]}""", separator = ",") { it }
        return WebSocketEvent(
            type = "Sessions",
            data = JSONObject(),
            rawText = rawText,
        )
    }

    /** Minimal PascalCase `SessionInfo` payload matching the server's WS contract. */
    private fun session(id: String, userName: String): String =
        """{"Id":"$id","UserName":"$userName"}"""
}
