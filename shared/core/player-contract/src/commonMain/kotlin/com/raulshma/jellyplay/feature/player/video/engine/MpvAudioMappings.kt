package com.raulshma.jellyplay.feature.player.video.engine

// Moved verbatim from :shared:feature:player-video (SAME package, zero consumer
// import churn) so the mpv option vocabulary has one home beside MpvPropertyIntake
// and MpvStyleMapping; the engine choreography (MpvCore, MpvBinding) stayed behind.
import com.raulshma.jellyplay.core.model.AudioNormalizationMode
import com.raulshma.jellyplay.core.model.ChannelMixMode
import com.raulshma.jellyplay.core.model.DecoderMode

/**
 * Pure mapping helpers for mpv option/property values that were previously
 * duplicated verbatim between `initOptions` (load-time, `setOptionString`)
 * and `updateConfig` (live, `setPropertyString`). Keeping the mapping in one
 * place stops the two sites from drifting.
 *
 * Lives in commonMain (the `MpvOpenableUrl` / `MpvErrorTaxonomy` precedent):
 * every input is a plain core.model enum, so the tables stay jvmTest-pinnable
 * without a libmpv handle. The Android `MpvPlayerEngine` is the mpv-engine
 * caller; same package, its call sites are unchanged. [DYNAMIC_COMPRESSOR_FILTER]
 * is additionally consumed by the desktop adapter's `DesktopAudioEffectChain`
 * (the af-chain parity table's ReplayGain-DYNAMIC row) — public for that
 * cross-module read, the `MpvStyleMapping`/`MpvConfigMapping` precedent; not
 * a stable API surface.
 */

fun decoderModeToHwdec(mode: DecoderMode): String = when (mode) {
    // Zero-copy `mediacodec` first: mpv picks the first entry that inits, and
    // `mediacodec-copy` (GPU→CPU→GPU per frame) almost always inits when listed
    // first, so copy-first ordering silently forced every HW decode through the
    // slow path — the primary cause of mpv lag vs. zero-copy ExoPlayer. Keep
    // copy as fallback, then SW last.
    DecoderMode.HW_PREFERRED -> "mediacodec,mediacodec-copy,no"
    DecoderMode.HW_ONLY -> "mediacodec,mediacodec-copy"
    DecoderMode.SW_ONLY -> "no"
}

fun channelMixModeToAudioChannels(
    mode: ChannelMixMode,
    enabled: Boolean = true,
): String = if (!enabled) {
    "auto"
} else when (mode) {
    ChannelMixMode.STEREO_DOWNMIX -> "stereo"
    ChannelMixMode.MONO -> "mono"
    ChannelMixMode.SURROUND_UPMIX -> "5.1"
    ChannelMixMode.AUTO -> "auto"
}

/** Returns null for NONE so callers can omit it from the af chain. */
fun audioNormalizationModeToAfFilter(mode: AudioNormalizationMode): String? = when (mode) {
    AudioNormalizationMode.DYNAMIC -> DYNAMIC_COMPRESSOR_FILTER
    AudioNormalizationMode.TRACK, AudioNormalizationMode.ALBUM -> "loudnorm=I=-23:LRA=7:tp=-1"
    AudioNormalizationMode.NONE -> null
}

/**
 * The DYNAMIC normalization arm's `acompressor` filter — Android
 * `DynamicsCompressorAudioProcessor` default params, exactly the string the
 * Android MPV path emits (bare) and the desktop af chain wraps in
 * `lavfi=[...]`. One constant so the two chains cannot drift.
 */
const val DYNAMIC_COMPRESSOR_FILTER: String = "acompressor=ratio=3:threshold=0.05:attack=10:release=200"

/**
 * The dialogue-boost voice-band de-noise stage: cut sub-bass rumble below
 * the ~85 Hz voice fundamental (the `HighPassFilterAudioProcessor` default
 * the ExoPlayer path applies in-sink). The value originated in the desktop
 * `DesktopAudioEffectChain`; one constant here so the Android mpv chain
 * (bare) and the desktop chain (`lavfi=[...]`-wrapped) cannot drift.
 */
const val DIALOGUE_HIGH_PASS_FILTER: String = "highpass=f=80"

/**
 * The Android mpv `af` chain subset: the normalization stage (when enabled)
 * followed by the dialogue-boost highpass stage (when enabled) — exactly
 * the two stages [MpvPlayerEngine] built at both its load-time
 * `initOptions` and its live `updateConfig` sites. Pure and ordered; the
 * empty-list handling stays at the call site (init SKIPS the `af` option
 * write entirely, live CLEARS the chain via `af clr` — the one deliberate
 * divergence between the sites).
 */
fun mpvVideoAfChain(config: AudioEffectsConfig): List<String> {
    val afFilters = mutableListOf<String>()
    // Normalization filters (DYNAMIC compression / TRACK-ALBUM loudnorm).
    if (config.audioNormalizationEnabled) {
        audioNormalizationModeToAfFilter(config.audioNormalizationMode)?.let {
            afFilters.add(it)
        }
    }
    // Dialogue-boost voice-band de-noise: cut sub-bass rumble below
    // the ~85 Hz voice fundamental. Mirrors the HighPassFilterAudioProcessor
    // stage on the ExoPlayer path. The EQ vocal-band lift is applied
    // separately via the EqualizerHelper overlay (no af filter needed).
    if (config.dialogueBoostEnabled) {
        afFilters.add(DIALOGUE_HIGH_PASS_FILTER)
    }
    return afFilters
}

private val MPV_USER_COMMAND_WHITESPACE = Regex("\\s+")

/**
 * Splits one raw user mpv command line into its transport arguments:
 * whitespace-split, blank tokens dropped — exactly the fold both mpv hosts
 * applied before handing the args to their transports (the Android JNI
 * `command(*args)` and the desktop JNA `binding.command(*args)`). Hosts
 * keep the transport/catch and the empty-args refusal.
 */
fun splitMpvUserCommand(command: String): List<String> =
    command.trim().split(MPV_USER_COMMAND_WHITESPACE).filter { it.isNotEmpty() }
