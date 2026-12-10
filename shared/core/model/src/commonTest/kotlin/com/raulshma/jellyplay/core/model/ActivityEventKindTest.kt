package com.raulshma.jellyplay.core.model

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins [ActivityEventKind.of] — the type → kind fold every activity surface
 * reads: the Jellyfin type strings map to their semantic kinds, the fold is
 * case-insensitive and keyword-based (an exact-string match would break on
 * every server rename), the ORDER keeps the alert kinds ahead of the nouns
 * they contain, and an unrecognised or blank type is the neutral fallback.
 */
class ActivityEventKindTest {

    @Test
    fun knownJellyfinTypes_mapToTheirKind() {
        assertEquals(ActivityEventKind.LOCKED_OUT, ActivityEventKind.of("UserLockedOut"))
        assertEquals(ActivityEventKind.FAILED, ActivityEventKind.of("AuthenticationFailed"))
        assertEquals(ActivityEventKind.FAILED, ActivityEventKind.of("TaskFailed"))
        assertEquals(ActivityEventKind.SIGN_IN, ActivityEventKind.of("AuthenticationSucceeded"))
        assertEquals(ActivityEventKind.SIGN_IN, ActivityEventKind.of("SessionStarted"))
        assertEquals(ActivityEventKind.PLAYBACK, ActivityEventKind.of("PlaybackStart"))
        assertEquals(ActivityEventKind.PLAYBACK, ActivityEventKind.of("PlaybackStopped"))
        assertEquals(ActivityEventKind.PLUGIN, ActivityEventKind.of("PluginInstalled"))
        assertEquals(ActivityEventKind.TASK, ActivityEventKind.of("TaskCompleted"))
        assertEquals(ActivityEventKind.TASK, ActivityEventKind.of("ScheduledTaskEnded"))
        assertEquals(ActivityEventKind.DEVICE, ActivityEventKind.of("DeviceDeleted"))
        assertEquals(ActivityEventKind.LIBRARY, ActivityEventKind.of("ItemAdded"))
        assertEquals(ActivityEventKind.LIBRARY, ActivityEventKind.of("ItemDeleted"))
        assertEquals(ActivityEventKind.USER, ActivityEventKind.of("UserCreated"))
        assertEquals(ActivityEventKind.USER, ActivityEventKind.of("UserDeleted"))
        assertEquals(ActivityEventKind.USER, ActivityEventKind.of("UserPasswordChanged"))
        assertEquals(ActivityEventKind.USER, ActivityEventKind.of("UserConfigurationUpdated"))
    }

    @Test
    fun alertKinds_winOverTheNounsTheyContain() {
        // "UserLockedOut" contains "user"; "AuthenticationFailed" contains
        // "auth" — the alert reading must win.
        assertEquals(ActivityEventKind.LOCKED_OUT, ActivityEventKind.of("UserLockedOut"))
        assertEquals(ActivityEventKind.FAILED, ActivityEventKind.of("AuthenticationFailed"))
        // A library scan is a task, not an item change.
        assertEquals(ActivityEventKind.TASK, ActivityEventKind.of("ScanLibrary"))
    }

    @Test
    fun matchIgnoresCase_andWhitespace() {
        assertEquals(ActivityEventKind.PLAYBACK, ActivityEventKind.of("PLAYBACKSTART"))
        assertEquals(ActivityEventKind.PLUGIN, ActivityEventKind.of(" plugin_updated "))
    }

    @Test
    fun unknownOrBlankType_isTheNeutralFallback() {
        assertEquals(ActivityEventKind.SYSTEM, ActivityEventKind.of("SomethingNewInTheServer"))
        assertEquals(ActivityEventKind.SYSTEM, ActivityEventKind.of(""))
    }

    @Test
    fun entryFold_readsItsOwnType() {
        assertEquals(
            ActivityEventKind.LOCKED_OUT,
            ActivityLogEntry(name = "Locked out", type = "UserLockedOut").eventKind(),
        )
        assertEquals(
            ActivityEventKind.SYSTEM,
            ActivityLogEntry(name = "Mystery").eventKind(),
        )
    }
}
