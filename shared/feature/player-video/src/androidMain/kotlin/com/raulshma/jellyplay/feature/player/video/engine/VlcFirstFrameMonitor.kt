package com.raulshma.jellyplay.feature.player.video.engine

/** Sample only during startup. A seek, audio-only playback or a hidden surface is not a stalled decoder. */
internal class VlcFirstFrameMonitor {
    private var finished = false
    private var lastSampleMs = -1L
    private var lastPositionMs = -1L
    private var advancingMs = 0L

    fun reset() {
        finished = false
        lastSampleMs = -1L
        lastPositionMs = -1L
        advancingMs = 0L
    }

    fun shouldSample(nowMs: Long, visible: Boolean): Boolean {
        if (finished) return false
        if (!visible) {
            reset()
            return false
        }
        if (lastSampleMs >= 0 && nowMs - lastSampleMs < 1_000L) return false
        lastSampleMs = nowMs
        return true
    }

    fun stalled(positionMs: Long, decoded: Int, displayed: Int): Boolean {
        if (finished) return false
        if (displayed > 0) {
            finished = true
            return false
        }
        val delta = positionMs - lastPositionMs
        lastPositionMs = positionMs
        advancingMs = if (decoded > 0 && delta in 1..4_000) advancingMs + delta else 0L
        finished = advancingMs >= 10_000L
        return finished
    }
}
