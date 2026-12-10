package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import okio.Path.Companion.toPath
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [SyncMirror] over a real temp-file DataStore — the mirror is jvmShared
 * plumbing over DataStore, so this suite lives in jvmTest (ADR-0006 rule
 * 2), following the adapter suites' DataStore idiom.
 */
class SyncMirrorTest {

    private fun newDataStore(name: String): DataStore<Preferences> =
        PreferenceDataStoreFactory.createWithPath(
            scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ) {
            val dir = File(System.getProperty("java.io.tmpdir"), "jellyplay-sync-mirror-test").apply { mkdirs() }
            File(dir, "$name-${System.nanoTime()}.preferences_pb").absolutePath.toPath()
        }

    private fun mirrorKeyOf(key: String) =
        stringPreferencesKey(JpsyncReservation.mirrorKey(NAMESPACE, key))

    @Test
    fun markSynced_jsonNullValue_removesEntry_notDirtyNotDeleted() = runTest {
        val store = newDataStore("jsonnull")
        val mirror = SyncMirror(store, JpsyncReservation.mirrorPrefix(NAMESPACE))
        val key = "gone"

        mirror.markSynced(mapOf(key to JsonPrimitive("v")))
        assertEquals("\"v\"", store.data.first()[mirrorKeyOf(key)])
        assertTrue(mirror.dirtyValues(mapOf(key to JsonPrimitive("v"))).isEmpty())

        // A synced delete removes the entry — never the literal "null",
        // whose stranded entry would read as a pending tombstone.
        mirror.markSynced(mapOf(key to JsonNull))

        assertNull(store.data.first()[mirrorKeyOf(key)])
        assertTrue(mirror.dirtyValues(emptyMap()).isEmpty())
        assertTrue(mirror.deletedKeys(emptyMap()).isEmpty())
    }

    @Test
    fun markSynced_jsonNullValue_respectsShouldMirrorGuard() = runTest {
        val store = newDataStore("jsonnull-guarded")
        val mirror = SyncMirror(
            store,
            JpsyncReservation.mirrorPrefix(NAMESPACE),
            shouldMirror = { it != "secret" },
        )
        // A stranded entry for an excluded key (seeded raw, as a pre-exclusion
        // sync would have left it): the guarded faces never touch it.
        store.edit { it[mirrorKeyOf("secret")] = "\"x\"" }

        mirror.markSynced(mapOf("secret" to JsonNull))

        assertEquals("\"x\"", store.data.first()[mirrorKeyOf("secret")])
    }

    private companion object {
        const val NAMESPACE = "syncmirror"
    }
}
