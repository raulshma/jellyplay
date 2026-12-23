package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.raulshma.jellyplay.core.datastore.widget.WidgetDataStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Adapter tests against a real temp-file DataStore: dirty semantics,
 * kind-preserving remote application, mirror bookkeeping.
 */
class JellyPlayPreferencesSyncAdapterTest {

    private fun newDataStore(name: String): DataStore<Preferences> =
        PreferenceDataStoreFactory.createWithPath(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ) {
            val dir = File(System.getProperty("java.io.tmpdir"), "jellyplay-adapter-test").apply { mkdirs() }
            File(dir, "$name.preferences_pb").absolutePath.toPath()
        }

    private suspend fun DataStore<Preferences>.reset() = edit { it.clear() }

    @Test
    fun dirtyValues_neverSyncedKeyIsDirty_syncedKeyIsClean() = runTest {
        val store = newDataStore("dirty-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)

        store.edit { it[stringPreferencesKey("theme")] = "dark" }
        assertTrue(adapter.dirtyValues(adapter.snapshot()).containsKey("theme")) // no mirror yet

        adapter.markSynced(mapOf("theme" to JsonPrimitive("dark")))
        assertTrue(adapter.dirtyValues(adapter.snapshot()).isEmpty())

        store.edit { it[stringPreferencesKey("theme")] = "light" }
        assertEquals(mapOf("theme" to JsonPrimitive("light")), adapter.dirtyValues(adapter.snapshot()))
    }

    @Test
    fun applyRemote_preservesLocalIntKind() = runTest {
        val store = newDataStore("kind-int-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)
        store.edit { it[intPreferencesKey("volume")] = 30 }

        adapter.applyRemote(mapOf("volume" to JsonPrimitive(80)))

        // Must be readable as INT — a Long write here would crash int-key readers.
        assertEquals(80, store.data.first()[intPreferencesKey("volume")])
    }

    @Test
    fun applyRemote_preservesLocalFloatKind() = runTest {
        val store = newDataStore("kind-float-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)
        store.edit { it[floatPreferencesKey("speed")] = 1.5f }

        adapter.applyRemote(mapOf("speed" to JsonPrimitive(2.0)))

        assertEquals(2.0f, store.data.first()[floatPreferencesKey("speed")]!!)
    }

    @Test
    fun applyRemote_newKeyTakesIncomingKind() = runTest {
        val store = newDataStore("kind-new-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)

        adapter.applyRemote(mapOf("enabled" to JsonPrimitive(true), "label" to JsonPrimitive("x")))

        assertEquals(true, store.data.first()[booleanPreferencesKey("enabled")])
        assertEquals("x", store.data.first()[stringPreferencesKey("label")])
    }

    @Test
    fun reservedAndByteArrayKeys_neverSync() = runTest {
        val store = newDataStore("reserved-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)
        store.edit {
            it[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "theme")] = "\"dark\""
            it[stringPreferencesKey("normal")] = "value"
        }

        val snapshot = adapter.snapshot()

        assertTrue(snapshot.containsKey("normal"))
        assertNull(snapshot[JpsyncReservation.MIRROR_ROOT + "theme"])
    }

    @Test
    fun excludedKeysAndPrefixes_neverSync() = runTest {
        val store = newDataStore("excluded-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(
            store,
            excludedPrefixes = listOf("dream"),
            excludedKeys = setOf("pin_hash", "device_id"),
        )
        store.edit {
            it[stringPreferencesKey("pin_hash")] = "secret"
            it[stringPreferencesKey("device_id")] = "dev-1"
            it[stringPreferencesKey("dream_enabled")] = "true"
            it[stringPreferencesKey("theme_mode")] = "DARK"
        }

        val snapshot = adapter.snapshot()

        // Secrets and identity must never leave the device; prefix-excluded
        // namespaces stay per-device.
        assertNull(snapshot["pin_hash"])
        assertNull(snapshot["device_id"])
        assertNull(snapshot["dream_enabled"])
        assertEquals(JsonPrimitive("DARK"), snapshot["theme_mode"])
    }

    @Test
    fun applyRemoteAndMarkSynced_dropExcludedAndReservedEntries() = runTest {
        val store = newDataStore("excluded-inbound-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(
            store,
            excludedPrefixes = listOf("dream"),
            excludedKeys = setOf("pin_hash", "device_id"),
        )
        store.edit { it[stringPreferencesKey("pin_hash")] = "local-secret" }

        // A server still holding pre-exclusion leaked rows (or a hostile one)
        // must not re-write secrets, identity, per-device namespaces, or
        // mirror state back onto this device.
        adapter.applyRemote(
            mapOf(
                "pin_hash" to JsonPrimitive("attacker-hash"),
                "device_id" to JsonPrimitive("attacker-device"),
                "dream_enabled" to JsonPrimitive(true),
                JpsyncReservation.MIRROR_ROOT + "theme" to JsonPrimitive("\"dark\""),
                "theme_mode" to JsonPrimitive("LIGHT"),
            ),
        )
        adapter.markSynced(
            mapOf(
                "pin_hash" to JsonPrimitive("attacker-hash"),
                "theme_mode" to JsonPrimitive("LIGHT"),
            ),
        )

        val prefs = store.data.first()
        assertEquals("local-secret", prefs[stringPreferencesKey("pin_hash")])
        assertNull(prefs[booleanPreferencesKey("dream_enabled")])
        assertNull(prefs[stringPreferencesKey("device_id")])
        assertNull(prefs[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "theme")])
        assertEquals("LIGHT", prefs[stringPreferencesKey("theme_mode")])
        assertNull(prefs[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "pin_hash")])
        assertEquals("\"LIGHT\"", prefs[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "theme_mode")])
    }

    @Test
    fun deleteRemote_removesValueOfAnyKind_andItsMirror() = runTest {
        // The inbound tombstone face (a namespace reset's tombstone batch, or
        // another device's roaming delete): the local value AND its mirror
        // entry go — the adopted delete never resurrects nor re-reads dirty.
        val store = newDataStore("delete-remote-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)
        store.edit {
            it[stringPreferencesKey("theme")] = "dark"
            it[intPreferencesKey("volume")] = 30
            it[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "theme")] = "\"dark\""
            it[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "volume")] = "30"
        }
        // The cursors the sync wiring parks under the reserved prefix are
        // untouchable (a hostile/stale tombstone cannot wipe identity or
        // cursor state).
        store.edit { it[stringPreferencesKey(JpsyncReservation.cursorKey("delta", "user-1"))] = "42" }

        adapter.deleteRemote(setOf("theme", "volume", "pin_hash"))

        val prefs = store.data.first()
        assertNull(prefs[stringPreferencesKey("theme")])
        assertNull(prefs[intPreferencesKey("volume")])
        assertNull(prefs[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "theme")])
        assertNull(prefs[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "volume")])
        assertEquals("42", prefs[stringPreferencesKey(JpsyncReservation.cursorKey("delta", "user-1"))])
        // Nothing re-reads as deleted or dirty afterwards.
        assertTrue(adapter.dirtyValues(adapter.snapshot()).isEmpty())
        assertTrue(adapter.deletedKeys(adapter.snapshot()).isEmpty())
    }

    @Test
    fun widgetPayloadKeys_neverEnterTheSyncedSet() = runTest {
        // The widget payload is derived, per-device I/O rewritten on every
        // home refresh — a synced-set leak would push the whole buffer each
        // cycle (HomeRefresher.setContinueWatching runs per refresh).
        val store = newDataStore("widget-payload-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store, excludedKeys = WidgetDataStore.SyncExcludedKeys)
        store.edit { it[stringPreferencesKey("continue_watching")] = "[{\"id\":\"item-1\"}]" }

        val snapshot = adapter.snapshot()

        // Excluded at the seam: the key never rides a snapshot, so it can
        // never read dirty and never reach the wire.
        assertNull(snapshot["continue_watching"])
        assertTrue(adapter.dirtyValues(adapter.snapshot()).isEmpty())
    }

    @Test
    fun staleWidgetMirrorEntries_prunedOnFirstSnapshot() = runTest {
        // A device that synced BEFORE the exclusion landed holds dead
        // `jpsync.mirror.<widgetKey>` entries — swept once per process at the
        // first snapshot, whatever the current store content.
        val store = newDataStore("widget-prune-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store, excludedKeys = WidgetDataStore.SyncExcludedKeys)
        store.edit {
            it[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "continue_watching")] = "\"[{\\\"id\\\":\\\"item-1\\\"}]\""
            it[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "theme")] = "\"dark\""
        }

        adapter.snapshot()

        assertNull(store.data.first()[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "continue_watching")])
        // A live synced key's mirror entry is untouched by the sweep.
        assertEquals("\"dark\"", store.data.first()[stringPreferencesKey(JpsyncReservation.MIRROR_ROOT + "theme")])
    }

    @Test
    fun widgetSyncExcludedKeys_coversEveryWidgetKey() {
        // The ratchet: a key rename in WidgetDataStore.Keys would silently
        // re-enter the synced set (or strand its stale mirror entry) — the
        // exported set must carry all five raw names.
        assertEquals(
            setOf(
                "continue_watching",
                "widget_config",
                "widget_configs",
                "library_widget_items",
                "seerr_widget_items",
            ),
            WidgetDataStore.SyncExcludedKeys,
        )
    }

    @Test
    fun localScopedMapCarriers_stripLocalKeysOutbound_andLocalOnlyEditsNeverReadDirty() = runTest {
        val store = newDataStore("local-scoped-out-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)
        store.edit {
            it[stringPreferencesKey("reader_reading_directions")] =
                """{"directions":{"jf-1":"RTL","local:ch-1":"LTR"}}"""
            it[stringPreferencesKey("reader_per_book_appearance")] =
                """{"appearances":{"local:ch-1":{"fontSizePx":20},"jf-1":{"fontSizePx":18}}}"""
        }

        val snapshot = adapter.snapshot()
        assertEquals(JsonPrimitive("""{"directions":{"jf-1":"RTL"}}"""), snapshot["reader_reading_directions"])
        assertEquals(
            JsonPrimitive("""{"appearances":{"jf-1":{"fontSizePx":18}}}"""),
            snapshot["reader_per_book_appearance"],
        )
        adapter.markSynced(snapshot)
        assertTrue(adapter.dirtyValues(adapter.snapshot()).isEmpty())

        // Editing only install-local entries never makes the carrier dirty.
        store.edit {
            it[stringPreferencesKey("reader_reading_directions")] =
                """{"directions":{"jf-1":"RTL","local:ch-1":"LTR","local:ch-2":"RTL"}}"""
        }
        assertEquals(snapshot, adapter.snapshot())
        assertTrue(adapter.dirtyValues(adapter.snapshot()).isEmpty())
    }

    @Test
    fun localScopedMapCarriers_inboundPreservesLocalKeysDropsRemoteLocalAndConvergesClean() = runTest {
        val store = newDataStore("local-scoped-in-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)
        store.edit {
            it[stringPreferencesKey("reader_reading_directions")] =
                """{"directions":{"local:ch-1":"LTR","jf-1":"LTR"}}"""
        }

        val remote = mapOf(
            "reader_reading_directions" to JsonPrimitive(
                """{"directions":{"jf-1":"RTL","local:ch-1":"RTL","local:evil":"RTL","jf-2":"LTR"}}""",
            ),
        )
        adapter.applyRemote(remote)
        adapter.markSynced(remote)

        val stored = store.data.first()[stringPreferencesKey("reader_reading_directions")].orEmpty()
        val directions = kotlinx.serialization.json.Json.parseToJsonElement(stored)
            .let { it as kotlinx.serialization.json.JsonObject }["directions"] as kotlinx.serialization.json.JsonObject
        assertEquals("LTR", (directions["local:ch-1"] as JsonPrimitive).content)
        assertNull(directions["local:evil"])
        assertEquals("RTL", (directions["jf-1"] as JsonPrimitive).content)
        assertEquals("LTR", (directions["jf-2"] as JsonPrimitive).content)
        // Neither dirty nor repeating-adopt mismatch after adoption.
        assertTrue(adapter.dirtyValues(adapter.snapshot()).isEmpty())
        assertEquals(JsonPrimitive(stripExpectedDirections()), adapter.snapshot()["reader_reading_directions"])

        // Corrupt inbound carrier is skipped like any other uncoercible value.
        adapter.applyRemote(mapOf("reader_reading_directions" to JsonPrimitive("not-json")))
        assertEquals(stored, store.data.first()[stringPreferencesKey("reader_reading_directions")])
    }

    private fun stripExpectedDirections(): String = """{"directions":{"jf-1":"RTL","jf-2":"LTR"}}"""

    @Test
    fun localScopedMapCarriers_allFourPolicyFieldsAreProtected() = runTest {
        val store = newDataStore("local-scoped-all-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)
        assertEquals(
            mapOf(
                "reader_reading_directions" to "directions",
                "reader_reading_layouts" to "layouts",
                "reader_per_book_appearance" to "appearances",
                "reader_last_cfis" to "cfis",
            ),
            com.raulshma.jellyplay.core.datastore.spec.PreferenceSyncPolicy.LOCAL_BOOK_SCOPED_JSON_MAP_FIELDS,
        )
        for ((keyName, field) in com.raulshma.jellyplay.core.datastore.spec.PreferenceSyncPolicy.LOCAL_BOOK_SCOPED_JSON_MAP_FIELDS) {
            store.edit {
                it[stringPreferencesKey(keyName)] = """{"$field":{"local:c":"RTL","jf":"LTR"}}"""
            }
        }
        val snapshot = adapter.snapshot()
        for ((keyName, field) in com.raulshma.jellyplay.core.datastore.spec.PreferenceSyncPolicy.LOCAL_BOOK_SCOPED_JSON_MAP_FIELDS) {
            assertEquals(JsonPrimitive("""{"$field":{"jf":"LTR"}}"""), snapshot[keyName])
        }
    }

    @Test
    fun localScopedMapCarriers_deleteRemoteKeepsLocalEntriesOnly() = runTest {
        val store = newDataStore("local-scoped-del-${System.nanoTime()}").apply { reset() }
        val adapter = JellyPlayPreferencesSyncAdapter(store)
        store.edit {
            it[stringPreferencesKey("reader_last_cfis")] =
                """{"cfis":{"local:ch-1":"epubcfi(/6/2)","jf-1":"epubcfi(/6/4)"}}"""
            it[stringPreferencesKey("reader_reading_layouts")] =
                """{"layouts":{"jf-1":"DOUBLE"}}"""
        }

        adapter.deleteRemote(setOf("reader_last_cfis", "reader_reading_layouts"))

        val prefs = store.data.first()
        assertEquals(
            """{"cfis":{"local:ch-1":"epubcfi(/6/2)"}}""",
            prefs[stringPreferencesKey("reader_last_cfis")],
        )
        assertNull(prefs[stringPreferencesKey("reader_reading_layouts")])
        assertEquals(
            JsonPrimitive("""{"cfis":{}}"""),
            adapter.snapshot()["reader_last_cfis"],
        )
        assertNull(adapter.snapshot()["reader_reading_layouts"])
        assertTrue(adapter.deletedKeys(adapter.snapshot()).isEmpty())
        adapter.markSynced(adapter.snapshot())
        assertTrue(adapter.dirtyValues(adapter.snapshot()).isEmpty())
    }

}
