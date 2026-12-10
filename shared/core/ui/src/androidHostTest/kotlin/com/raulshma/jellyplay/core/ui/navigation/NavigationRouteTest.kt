package com.raulshma.jellyplay.core.ui.navigation

import androidx.navigation3.runtime.serialization.NavKeySerializer
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The NavKeySerializer round-trip (restore contract) over the shared
 * [allRouteSamples] set. This file keeps no sample list of its own: totality
 * — exactly one sample per [Route] subclass — is pinned in
 * [RoutePredicatesTest] against the sealed serializer descriptors, and the
 * top-level tab maps are pinned by `RouteClassificationTest` (jvmTest).
 */
class NavigationRouteTest {

    @Test
    fun route_serialization_roundTrip() {
        // Real round-trip through nav3's reflective NavKeySerializer — the
        // exact path rememberNavBackStack uses to save/restore back stacks on
        // Android. Each entry is persisted as {type = <binary class name>,
        // value} and restored via Class.forName, so this pins the FQCN restore
        // contract: any accidental package/nesting move fails here.
        val serializer = NavKeySerializer<Route>()

        allRouteSamples.forEach { route ->
            val encoded = Json.encodeToString(serializer, route)
            assertTrue(
                "type discriminator must be the binary class name for $route",
                encoded.contains("\"type\":\"${route::class.java.name}\""),
            )
            val restored = Json.decodeFromString(serializer, encoded)
            assertEquals("round-trip must restore $route", route, restored)
        }
    }
}
