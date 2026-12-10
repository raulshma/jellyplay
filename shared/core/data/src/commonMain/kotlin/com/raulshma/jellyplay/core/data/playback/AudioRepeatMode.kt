package com.raulshma.jellyplay.core.data.playback

/**
 * The audio queue's repeat mode — the ONE core-owned spelling of the
 * 0/1/2 encoding the two adapters previously hand-mirrored through
 * `StateFlow<Int>` cells, `coerceIn(0, 2)` writes and `== 2` checks.
 *
 * [persistedCode] is the persistence-edge encoding ONLY: the
 * `audio_queue_state.repeatMode` INTEGER column (0/1/2, the historical
 * values — the column shape is unchanged). Encode with [persistedCode]
 * (in `QueuePersistenceHelper`), decode with [fromPersistedCode], which
 * clamps a corrupt/out-of-range persisted value into 0..2 first — the
 * exact `coerceIn(0, 2)` the restore sites performed — so a bad row can
 * never crash restore. Engine Int APIs (media3's `Player.REPEAT_MODE_*`,
 * whose ALL/ONE codes differ from these) map at their adapter edge, not
 * here.
 */
enum class AudioRepeatMode(val persistedCode: Int) {
    OFF(0),
    ALL(1),
    ONE(2),
    ;

    /** The next mode in the user-facing cycle: OFF → ALL → ONE → OFF. */
    fun next(): AudioRepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }

    companion object {
        /**
         * Decodes a persisted [persistedCode], clamping any out-of-range
         * (corrupt or legacy) value into 0..2 exactly as the former
         * `coerceIn(0, 2)` restore writes did: below-range → [OFF],
         * above-range → [ONE]. Total — never throws.
         */
        fun fromPersistedCode(code: Int): AudioRepeatMode = when (code.coerceIn(0, 2)) {
            ALL.persistedCode -> ALL
            ONE.persistedCode -> ONE
            else -> OFF
        }

        /**
         * Decodes a remote-control repeat label ("RepeatOne" / "RepeatAll" /
         * anything else) — the one fold both dispatchers ride; unknown
         * labels are [OFF], as the former per-dispatcher `else` arms were.
         */
        fun fromRemoteLabel(label: String): AudioRepeatMode = when (label) {
            "RepeatOne" -> ONE
            "RepeatAll" -> ALL
            else -> OFF
        }
    }
}
