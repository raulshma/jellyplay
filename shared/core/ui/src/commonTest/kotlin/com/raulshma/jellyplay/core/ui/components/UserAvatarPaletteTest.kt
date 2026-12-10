package com.raulshma.jellyplay.core.ui.components

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins the pure avatar palette helpers of [UserAvatar] — the "THE avatar
 * palette helpers" single-home contract every initials-avatar surface shares
 * (home's switcher chip and rows, the login public-user strip):
 *
 * 1. [avatarColorsFor] picks the container AND matching on-container color at
 *    the SAME hash-derived index — the pairing (not the hash itself) is the
 *    invariant the initials avatar legibility depends on.
 * 2. [avatarColorPair] maps the M3 scheme triplet in canonical
 *    primary → secondary → tertiary order.
 */
class UserAvatarPaletteTest {

    private val containers = listOf(
        Color(0xFF000001),
        Color(0xFF000002),
        Color(0xFF000003),
    )
    private val onContainers = listOf(
        Color(0xFF100001),
        Color(0xFF100002),
        Color(0xFF100003),
    )

    @Test
    fun avatarColorsFor_picksContainerAndOnContainerAtTheSameIndex() {
        for (name in listOf("Tester", "Alice", "Bob", "", "Ø", "very-long-name-用户")) {
            val (bg, fg) = avatarColorsFor(name, containers, onContainers)
            val index = containers.indexOf(bg)
            assertTrue(index in containers.indices, "$name picked an out-of-list container")
            assertEquals(onContainers[index], fg, "$name's on-color must pair with its container index")
        }
    }

    @Test
    fun avatarColorsFor_isStablePerName() {
        val first = avatarColorsFor("Alice", containers, onContainers)
        val second = avatarColorsFor("Alice", containers, onContainers)
        assertEquals(first, second)
    }

    @Test
    fun avatarColorsFor_coversEveryBucketAcrossAUserSet() {
        // The hash-mod over a 3-triplet must not collapse the whole user list
        // onto one bucket — a diverse name set exercises more than one index.
        val indices = listOf("Alice", "Bob", "Carol", "Dave", "Eve").map { name ->
            containers.indexOf(avatarColorsFor(name, containers, onContainers).first)
        }
        assertTrue(indices.toSet().size > 1, "every name hashed to the same bucket: $indices")
    }

    @Test
    fun avatarColorPair_mapsSchemeTripletInPrimarySecondaryTertiaryOrder() {
        val c1 = Color(0xFF200001)
        val c2 = Color(0xFF200002)
        val c3 = Color(0xFF200003)
        val o1 = Color(0xFF300001)
        val o2 = Color(0xFF300002)
        val o3 = Color(0xFF300003)
        val scheme = lightColorScheme(
            primaryContainer = c1,
            secondaryContainer = c2,
            tertiaryContainer = c3,
            onPrimaryContainer = o1,
            onSecondaryContainer = o2,
            onTertiaryContainer = o3,
        )

        val (containersOut, onContainersOut) = avatarColorPair(scheme)

        assertEquals(listOf(c1, c2, c3), containersOut)
        assertEquals(listOf(o1, o2, o3), onContainersOut)
    }
}
