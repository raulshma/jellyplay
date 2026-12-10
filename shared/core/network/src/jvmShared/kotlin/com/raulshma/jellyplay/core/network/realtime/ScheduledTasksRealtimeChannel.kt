package com.raulshma.jellyplay.core.network.realtime

import com.raulshma.jellyplay.core.model.ScheduledTaskInfo
import com.raulshma.jellyplay.core.network.NetworkLog
import com.raulshma.jellyplay.core.network.api.toScheduledTaskInfo
import com.raulshma.jellyplay.core.network.websocket.JellyfinWebSocketClient
import com.raulshma.jellyplay.core.network.websocket.WebSocketEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.launch

/**
 * Realtime stream of Jellyfin scheduled tasks over the shared [JellyfinWebSocketClient].
 *
 * Jellyfin does NOT push scheduled-task updates by default — the client must send a
 * `ScheduledTasksInfoStart` message to begin the subscription, and the server then
 * pushes the *full* `TaskInfo[]` array at a fixed interval (default 1s) regardless
 * of whether values changed. This mirrors what the Jellyfin TS SDK's
 * `api.subscribe([ScheduledTasksInfo], cb)` does under the hood (it sends the
 * Start/Stop messages and re-subscribes on reconnect).
 *
 * This channel is ref-counted via [shareIn] + [SharingStarted.WhileSubscribed]:
 * the first collector sends `ScheduledTasksInfoStart`; the last collector leaving
 * (after a 5s grace window) sends `ScheduledTasksInfoStop`. The WS connection
 * itself is owned app-lifetime by `MainViewModel`; we only own the subscription
 * lifecycle.
 *
 * On every socket reconnect ([JellyfinWebSocketClient.reconnects]) the Start
 * message is re-sent, because the server drops per-socket subscriptions
 * when the connection closes.
 */
class ScheduledTasksRealtimeChannel(
    private val webSocketClient: JellyfinWebSocketClient,
    private val scope: CoroutineScope,
) {
    private val rawTasks: Flow<StampedList<ScheduledTaskInfo>> = callbackFlow {
        // Initial subscription — the first-connect arm [JellyfinWebSocketClient.reconnects]
        // deliberately does NOT cover (its first open is not a reconnect): an
        // already-up socket subscribes synchronously; a down socket defers the
        // Start until its first connect lands.
        var deferredStartJob: Job? = null
        if (webSocketClient.isConnected.value) {
            sendStart()
        } else {
            deferredStartJob = scope.launch {
                // Suspend until the socket reports connected, then subscribe.
                webSocketClient.isConnected.first { it }
                sendStart()
            }
        }

        // Every true reconnect re-subscribes: the server drops per-socket
        // subscriptions when the connection closes.
        val connectionJob: Job = scope.launch {
            webSocketClient.reconnects.collect {
                NetworkLog.d(TAG, "Socket reconnected, re-subscribing to ScheduledTasksInfo")
                sendStart()
            }
        }

        val eventsJob: Job = scope.launch {
            webSocketClient.events.collect { event ->
                if (event.type == MESSAGE_SCHEDULED_TASKS_INFO) {
                    // A malformed push is skipped entirely — no emission (the
                    // last good list stays, stamp included: a push we cannot
                    // parse is not evidence of freshness).
                    val parsed = parseTasks(event) ?: return@collect
                    trySend(StampedList(parsed, System.currentTimeMillis()))
                }
            }
        }

        // The deferred first-connect Start above runs on [scope], NOT the
        // flow's own context, so without the awaitClose cancel a collector
        // that goes away while the socket is still down would leak it — the
        // job would later send `ScheduledTasksInfoStart` with no owner left
        // to send the matching Stop (awaitClose's sendStop has already run).
        // No-op guard needed on sendStart itself: cancelling before it runs
        // is the fix; if it already ran, the Stop in awaitClose balances it.
        awaitClose {
            connectionJob.cancel()
            eventsJob.cancel()
            deferredStartJob?.cancel()
            sendStop()
        }
    }
        .shareIn(
            scope = scope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = UNSUBSCRIBE_GRACE_MS),
            replay = 1,
        )

    /**
     * The full scheduled-task list as last pushed by the server, stamped
     * atomically with that push's time (see [StampedList]). Emits on every
     * successfully parsed push at the server cadence (~1 Hz), including
     * pushes whose contents are identical to the previous one — the stamp
     * must advance with each push or a replayed list could be judged stale
     * while the socket is alive (and a stamp kept beside the flow could be
     * judged fresh while the list is a ghost). Consumers gate presentation
     * themselves. Nothing until the first successfully parsed push lands;
     * malformed pushes are skipped so the last good snapshot stays.
     */
    val tasks: Flow<StampedList<ScheduledTaskInfo>> = rawTasks

    /**
     * Convenience: the "Scan media library" task (key `RefreshLibrary`),
     * or null when not present / not running. Consumed by the dashboard hero
     * scan-library button for live progress.
     */
    val scanLibraryTask: Flow<ScheduledTaskInfo?> = rawTasks
        .map { stamped -> stamped.value.firstOrNull { it.key == KEY_SCAN_LIBRARY } }

    private fun sendStart() {
        // Data format: "$initialDelayMs,$intervalMs" — 0ms initial, 1000ms cadence.
        webSocketClient.sendMessageWithDataString(
            MESSAGE_SCHEDULED_TASKS_START,
            DATA_SUBSCRIBE_1HZ,
        )
    }

    private fun sendStop() {
        webSocketClient.sendMessage(MESSAGE_SCHEDULED_TASKS_STOP)
    }

    private fun parseTasks(event: WebSocketEvent): List<ScheduledTaskInfo>? {
        val data = event.dataArray ?: return null
        return try {
            buildList {
                for (i in 0 until data.length()) {
                    val obj = data.optJSONObject(i) ?: continue
                    add(obj.toScheduledTaskInfo())
                }
            }
        } catch (e: Exception) {
            NetworkLog.w(TAG, "Failed to parse ScheduledTasksInfo payload", e)
            null
        }
    }

    private companion object {
        private const val TAG = "ScheduledTasksRT"
        private const val MESSAGE_SCHEDULED_TASKS_INFO = "ScheduledTasksInfo"
        private const val MESSAGE_SCHEDULED_TASKS_START = "ScheduledTasksInfoStart"
        private const val MESSAGE_SCHEDULED_TASKS_STOP = "ScheduledTasksInfoStop"
        private const val DATA_SUBSCRIBE_1HZ = "0,1000"
        private const val UNSUBSCRIBE_GRACE_MS = 5_000L
        private const val KEY_SCAN_LIBRARY = "RefreshLibrary"
    }
}
