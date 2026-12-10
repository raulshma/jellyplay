package com.raulshma.jellyplay.feature.player.video.engine

/**
 * Pure slice-diff between two [EngineConfig] values — the DECISION half of the
 * hosts' `onConfigChanged` reconfiguration: which config slices moved, never
 * what to write. [of] is total (every pair of configs yields a delta), and the
 * four consumers — the two mpv hosts (Android's `MpvPlayerEngine` and the
 * desktop `MpvDesktopEngine`) plus Exo (`ExoPlayerEngine`) and VLC
 * (`LibVlcPlayerEngine`) — switch on the returned flags and apply their own
 * native writes, keeping each host's diff caches and dispatch threading
 * exactly as they were.
 *
 * Carve-out rule for [subtitleStyleChangedExcludingDelay]: it exists so hosts
 * that apply delay through a separate live setter (Exo's offset reload, VLC's
 * `setSpuDelay`) can gate their style path WITHOUT the delay arm. mpv's style
 * arm legitimately INCLUDES delay — its `sub-delay` write and the style
 * applier touch disjoint keys, so there re-firing the style applier on a
 * delay-only move is harmless and [subtitleStyleChanged] remains its gate.
 *
 * Converged behaviour (the two hand-mirrored ladders had drifted):
 *  - The shared-pairs re-diff ([sharedPairsChanged]) fires on ANY
 *    `engineSpecific` change, including a change TO null. The desktop's
 *    former `newConfig.engineSpecific != null` guard skipped the re-diff on
 *    that edge; that was accidental — the mapping treats a null slice as its
 *    defaults, exactly what Android's ladder (which never had the guard)
 *    already did.
 *  - The desktop's former engineSpecific-triggered FULL re-apply — which
 *    unconditionally re-wrote the delay/hwdec/subtitle-style values even when
 *    those slices had not moved — narrows to the per-slice flags below. Its
 *    diff caches already made those re-writes no-ops, so native state is
 *    unchanged; only the redundant property writes disappear (Android's
 *    per-slice discipline).
 *
 * Deliberately not covered: `drmSessionManagerProvider` — no engine's
 * `onConfigChanged` consumes it. (`pauseOnAudioFocusLoss` left the config
 * with the video focus slice: the OS audio-focus seat moved into core:data's
 * PlaybackFocus module, and ExoPlayer's built-in `handleAudioFocus` is
 * forced off — one seat, one owner.)
 */
data class EngineConfigDelta(
    /** `audioDelayMs` moved — the mpv `audio-delay` write. */
    val audioDelayChanged: Boolean,
    /** `subtitleDelayMs` moved — the mpv `sub-delay` write. */
    val subtitleDelayChanged: Boolean,
    /**
     * `decoderMode` moved — the hwdec mapping write. Adapters may additionally
     * OR in their own `engineSpecific` sub-diffs (Android's `hwdecOverride`
     * participates in the same write; the desktop's `hwdecFor` is decoder
     * mode-only).
     */
    val decoderModeChanged: Boolean,
    /** `subtitleStyle` moved — the full subtitle-style application. */
    val subtitleStyleChanged: Boolean,
    /**
     * `subtitleStyle` moved IGNORING the [com.raulshma.jellyplay.core.model.SubtitleStyle.offsetMs]
     * field — computed from the raw configs by normalising `old`'s offset to
     * `new`'s, never derived from [subtitleStyleChanged] / [subtitleDelayChanged]
     * (deriving `subtitleStyleChanged && !subtitleDelayChanged` would be
     * unsound: in Exo the delay lives inside `subtitleStyle.offsetMs`, so a
     * delay-only move there flips [subtitleStyleChanged] too — and a joint
     * style+delay move must still fire the style path). Consumers whose style
     * path must not re-run on a delay-only adjustment (VLC's reload gate) read
     * this; see the class KDoc for the carve-out rule.
     */
    val subtitleStyleChangedExcludingDelay: Boolean,
    /** The `engineSpecific` slice moved as a whole (value-blind equality). */
    val engineSpecificChanged: Boolean,
    /**
     * The shared mpv pair re-diff group: `engineSpecific`,
     * `audioPassthrough`, `audioPassthroughCodecs`, `deinterlace`,
     * `hdrSource` or `hdrFormatPreference` moved. The passthrough/codec-set/
     * deinterlace/HDR inputs ride the SHARED [EngineConfig] on both hosts —
     * the spdif list is composed from the master boolean AND the enabled
     * codec set, the session-scoped deinterlace cycle rides the base config,
     * and an HDR-source or HDR-format-preference change flips the HDR output
     * posture — so any of them must reach the pair diff even when the
     * engine-specific slice did not move.
     */
    val sharedPairsChanged: Boolean,
    /**
     * The whole [AudioEffectsConfig] slice moved. The desktop re-derives its
     * `af`/`audio-channels`/`pitch` writes from the slice through diff caches;
     * Android consumes the three narrower groups below instead.
     */
    val audioEffectsChanged: Boolean,
    /** `channelMixMode`/`channelMixEnabled`/`maxAudioChannels` moved — Android's `audio-channels` fx half. */
    val channelMixChanged: Boolean,
    /**
     * Normalization (enabled/mode) or dialogue-boost ENABLED moved — Android's
     * mpv `af` chain rebuild gate (dialogue boost contributes a highpass stage
     * to the chain).
     */
    val audioAfChainChanged: Boolean,
    /**
     * `spatialAudioEnabled` moved — ExoPlayer's audio-pipeline reconfiguration
     * gate half. The spatial toggle flips what the in-sink channel-mix
     * processor is told (downmix neutralized + speaker cap lifted while
     * spatial is effective), so it needs the same pipeline re-run the
     * channel-mix knobs get: `channelMixChanged || audioAfChainChanged ||
     * spatialAudioChanged` is exactly the former
     * `requiresAudioPipelineReconfiguration` predicate (pinned by
     * `EngineConfigDeltaTest`'s equivalence table). `spatialAudioOnlyHeadphones`
     * is deliberately absent: it only narrows WHEN the gate applies (the
     * route evaluation), never the processor state itself.
     */
    val spatialAudioChanged: Boolean,
    /**
     * The AudioEffect session group moved — dialogue-boost strength/enabled,
     * night-mode strength/enabled, or equalizer enabled (Android's AudioEffect
     * re-apply; no mpv property consumes it).
     */
    val audioSessionEffectsChanged: Boolean,
    /** The whole `com.raulshma.jellyplay.core.model.VideoEffectsConfig` slice moved. */
    val videoEffectsChanged: Boolean,
) {
    companion object {
        /** The identity for equal configs — every flag false. */
        val NONE = EngineConfigDelta(
            audioDelayChanged = false,
            subtitleDelayChanged = false,
            decoderModeChanged = false,
            subtitleStyleChanged = false,
            subtitleStyleChangedExcludingDelay = false,
            engineSpecificChanged = false,
            sharedPairsChanged = false,
            audioEffectsChanged = false,
            channelMixChanged = false,
            audioAfChainChanged = false,
            spatialAudioChanged = false,
            audioSessionEffectsChanged = false,
            videoEffectsChanged = false,
        )

        /** The total slice-diff: which of the [EngineConfig] slices above moved. */
        fun of(old: EngineConfig, new: EngineConfig): EngineConfigDelta {
            val oldAudioFx = old.audioEffects
            val newAudioFx = new.audioEffects
            val engineSpecificChanged = old.engineSpecific != new.engineSpecific
            return EngineConfigDelta(
                audioDelayChanged = old.audioDelayMs != new.audioDelayMs,
                subtitleDelayChanged = old.subtitleDelayMs != new.subtitleDelayMs,
                decoderModeChanged = old.decoderMode != new.decoderMode,
                subtitleStyleChanged = old.subtitleStyle != new.subtitleStyle,
                subtitleStyleChangedExcludingDelay =
                    old.subtitleStyle.copy(offsetMs = new.subtitleStyle.offsetMs) != new.subtitleStyle,
                engineSpecificChanged = engineSpecificChanged,
                sharedPairsChanged = engineSpecificChanged ||
                    old.audioPassthrough != new.audioPassthrough ||
                    old.audioPassthroughCodecs != new.audioPassthroughCodecs ||
                    old.deinterlace != new.deinterlace ||
                    old.hdrSource != new.hdrSource ||
                    old.hdrFormatPreference != new.hdrFormatPreference,
                audioEffectsChanged = old.audioEffects != new.audioEffects,
                channelMixChanged = oldAudioFx.channelMixMode != newAudioFx.channelMixMode ||
                    oldAudioFx.channelMixEnabled != newAudioFx.channelMixEnabled ||
                    oldAudioFx.maxAudioChannels != newAudioFx.maxAudioChannels,
                audioAfChainChanged = oldAudioFx.audioNormalizationEnabled != newAudioFx.audioNormalizationEnabled ||
                    oldAudioFx.audioNormalizationMode != newAudioFx.audioNormalizationMode ||
                    oldAudioFx.dialogueBoostEnabled != newAudioFx.dialogueBoostEnabled,
                spatialAudioChanged = oldAudioFx.spatialAudioEnabled != newAudioFx.spatialAudioEnabled,
                audioSessionEffectsChanged = oldAudioFx.dialogueBoostStrength != newAudioFx.dialogueBoostStrength ||
                    oldAudioFx.dialogueBoostEnabled != newAudioFx.dialogueBoostEnabled ||
                    oldAudioFx.nightModeStrength != newAudioFx.nightModeStrength ||
                    oldAudioFx.nightModeEnabled != newAudioFx.nightModeEnabled ||
                    oldAudioFx.equalizerEnabled != newAudioFx.equalizerEnabled,
                videoEffectsChanged = old.videoEffects != new.videoEffects,
            )
        }
    }
}
