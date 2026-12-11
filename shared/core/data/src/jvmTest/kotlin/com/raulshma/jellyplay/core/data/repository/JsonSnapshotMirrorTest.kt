package com.raulshma.jellyplay.core.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Mirror: roundtrip across instances, the hydrate-ordering guarantee
 * (update awaits hydration), corrupt-blob fallback, and the one
 * optimistic-local-first failure policy (encode/edit failures keep
 * memory, never throw).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class JsonSnapshotMirrorTest {

    private class ThrowingEditDataStore : DataStore<Preferences> {
        override val data: Flow<Preferences> = flowOf(emptyPreferences())

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences = throw IllegalStateException("disk on fire")
    }

    /** In-memory store whose emission/edit complete on the caller's dispatcher (no IO thread). */
    private class FakePreferencesDataStore : DataStore<Preferences> {
        private val prefs = MutableStateFlow(emptyPreferences())

        override val data: Flow<Preferences> = prefs

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences {
            val updated = transform(prefs.value)
            prefs.value = updated
            return updated
        }
    }

    private object ThrowingEncodeSerializer : KSerializer<String> {
        override val descriptor = PrimitiveSerialDescriptor("ThrowingString", PrimitiveKind.STRING)

        override fun serialize(encoder: Encoder, value: String) {
            throw IllegalStateException("encode boom")
        }

        override fun deserialize(decoder: Decoder): String = decoder.decodeString()
    }

    private val key = stringPreferencesKey("test.snapshot_json")
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(String.serializer())

    private lateinit var scope: CoroutineScope
    private lateinit var dataStoreFile: okio.Path
    private lateinit var dataStore: DataStore<Preferences>

    @Before
    fun setup() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val tempDir = Files.createTempDirectory("json-snapshot-mirror-test").toFile()
        dataStoreFile = java.io.File(tempDir, "mirror.preferences_pb").absolutePath.toPath()
        dataStore = PreferenceDataStoreFactory.createWithPath(
            scope = scope,
            produceFile = { dataStoreFile },
        )
    }

    @After
    fun teardown() {
        scope.cancel()
        dataStoreFile.toFile().delete()
    }

    private fun mirror(
        store: DataStore<Preferences>? = dataStore,
        mirrorScope: CoroutineScope? = scope,
        initial: List<String> = emptyList(),
        onHydrate: (Preferences) -> Unit = {},
    ) = JsonSnapshotMirror(
        dataStore = store,
        scope = mirrorScope,
        key = key,
        serializer = serializer,
        json = json,
        initial = initial,
        onHydrate = onHydrate,
    )

    @Test
    fun roundtrip_FreshMirrorReadsPersistedValue() = runBlocking {
        mirror().update { listOf("a", "b") }

        val fresh = mirror()
        // Identity update awaits hydration deterministically.
        assertEquals(listOf("a", "b"), fresh.update { it })
        assertEquals(listOf("a", "b"), fresh.value.value)
    }

    @Test
    fun update_BeforeHydrateLands_SeesHydratedBase() = runBlocking {
        val seeded = listOf("seeded")
        // In-memory store for this ordering test: hydrate emission and the
        // persist edit both complete on the test scheduler, so advancement
        // is deterministic with no wall-clock wait. (The real-file DataStore
        // read/write path runs on Dispatchers.IO outside the scheduler and
        // is covered by the roundtrip tests, which await update() directly.)
        val fakeStore = FakePreferencesDataStore()
        fakeStore.edit { it[key] = json.encodeToString(serializer, seeded) }

        val scheduler = TestCoroutineScheduler()
        val testDispatcher = StandardTestDispatcher(scheduler)
        val mirrorScope = CoroutineScope(SupervisorJob() + testDispatcher)
        try {
            val mirror = mirror(store = fakeStore, mirrorScope = mirrorScope)
            // Hydrate is queued on the test dispatcher and has not run.
            assertEquals(emptyList<String>(), mirror.value.value)

            var transformInput: List<String>? = null
            val updateDeferred = CoroutineScope(testDispatcher).async {
                mirror.update { current ->
                    transformInput = current
                    current + "added"
                }
            }
            var iterations = 0
            while (!updateDeferred.isCompleted && iterations < 100) {
                scheduler.advanceUntilIdle()
                iterations++
            }
            assertTrue("update did not complete after advancing", updateDeferred.isCompleted)

            assertEquals(seeded, transformInput)
            assertEquals(seeded + "added", updateDeferred.await())
            assertEquals(seeded + "added", mirror.value.value)
        } finally {
            mirrorScope.cancel()
        }
    }

    @Test
    fun corruptBlob_KeepsInitial_AndNextUpdateOverwrites() = runBlocking {
        dataStore.edit { it[key] = "{not json" }

        val mirror = mirror()
        assertEquals(emptyList<String>(), mirror.update { it })

        mirror.update { listOf("fixed") }
        assertEquals(listOf("fixed"), mirror().update { it })
    }

    @Test
    fun onHydrate_RunsEvenWhenBlobUndecodable() = runBlocking {
        val siblingKey = longPreferencesKey("test.cursor")
        dataStore.edit {
            it[key] = "{not json"
            it[siblingKey] = 42L
        }

        var seen: Long? = null
        val mirror = mirror(onHydrate = { prefs -> seen = prefs[siblingKey] })
        assertEquals(emptyList<String>(), mirror.update { it })
        assertEquals(42L, seen)
    }

    @Test
    fun encodeThrowingSerializer_UpdateKeepsMemoryAndDoesNotThrow() = runBlocking {
        val mirror = JsonSnapshotMirror(
            dataStore = dataStore,
            scope = scope,
            key = key,
            serializer = ThrowingEncodeSerializer,
            json = json,
            initial = "initial",
        )

        assertEquals("updated", mirror.update { "updated" })
        assertEquals("updated", mirror.value.value)
        // The failed encode skipped the persist: a fresh reader sees nothing.
        val reader = JsonSnapshotMirror(
            dataStore = dataStore,
            scope = scope,
            key = key,
            serializer = String.serializer(),
            json = json,
            initial = "initial",
        )
        assertEquals("initial", reader.update { it })
    }

    @Test
    fun editThrowingDataStore_UpdateSwallowsAndKeepsValue() = runBlocking {
        val mirror = mirror(store = ThrowingEditDataStore())

        assertEquals(listOf("kept"), mirror.update { listOf("kept") })
        assertEquals(listOf("kept"), mirror.value.value)
    }

    @Test
    fun nullStoreAndScope_UpdateAppliesMemoryOnly() = runBlocking {
        val noStore = mirror(store = null, mirrorScope = null)
        assertEquals(listOf("x"), noStore.update { it + "x" })
        assertEquals(listOf("x"), noStore.value.value)

        val noScope = mirror(mirrorScope = null)
        assertEquals(listOf("y"), noScope.update { it + "y" })
        assertEquals(listOf("y"), noScope.value.value)
    }
}
