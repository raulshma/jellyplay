package com.raulshma.jellyplay.feature.player.video.engine

import com.raulshma.jellyplay.core.model.AudioNormalizationMode
import com.raulshma.jellyplay.core.model.ChannelMixMode
import com.raulshma.jellyplay.core.model.DecoderMode
import com.raulshma.jellyplay.core.model.DeinterlaceMode
import com.raulshma.jellyplay.core.model.EffectStrength
import com.raulshma.jellyplay.core.model.HdrFormatPreference
import com.raulshma.jellyplay.core.model.MaxAudioChannelsEnum
import com.raulshma.jellyplay.core.model.MpvEngineConfig
import com.raulshma.jellyplay.core.model.SubtitleStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Table-tests the total [EngineConfigDelta.of] diff — no change, each slice
 * alone, and the shared-pairs group — so the hosts switching on the delta
 * cannot silently re-shape their `onConfigChanged` reconfiguration
 * gates.
 */
class EngineConfigDeltaTest {

    private val base = EngineConfig()

    private fun changed(transform: EngineConfig.() -> EngineConfig): EngineConfigDelta =
        EngineConfigDelta.of(base, base.transform())

    private fun assertFlags(
        actual: EngineConfigDelta,
        audioDelay: Boolean = false,
        subtitleDelay: Boolean = false,
        decoderMode: Boolean = false,
        subtitleStyle: Boolean = false,
        subtitleStyleExcludingDelay: Boolean = false,
        engineSpecific: Boolean = false,
        sharedPairs: Boolean = false,
        audioEffects: Boolean = false,
        channelMix: Boolean = false,
        audioAfChain: Boolean = false,
        spatialAudio: Boolean = false,
        audioSessionEffects: Boolean = false,
        videoEffects: Boolean = false,
    ) {
        assertEquals(audioDelay, actual.audioDelayChanged, "audioDelayChanged")
        assertEquals(subtitleDelay, actual.subtitleDelayChanged, "subtitleDelayChanged")
        assertEquals(decoderMode, actual.decoderModeChanged, "decoderModeChanged")
        assertEquals(subtitleStyle, actual.subtitleStyleChanged, "subtitleStyleChanged")
        assertEquals(
            subtitleStyleExcludingDelay,
            actual.subtitleStyleChangedExcludingDelay,
            "subtitleStyleChangedExcludingDelay",
        )
        assertEquals(engineSpecific, actual.engineSpecificChanged, "engineSpecificChanged")
        assertEquals(sharedPairs, actual.sharedPairsChanged, "sharedPairsChanged")
        assertEquals(audioEffects, actual.audioEffectsChanged, "audioEffectsChanged")
        assertEquals(channelMix, actual.channelMixChanged, "channelMixChanged")
        assertEquals(audioAfChain, actual.audioAfChainChanged, "audioAfChainChanged")
        assertEquals(spatialAudio, actual.spatialAudioChanged, "spatialAudioChanged")
        assertEquals(audioSessionEffects, actual.audioSessionEffectsChanged, "audioSessionEffectsChanged")
        assertEquals(videoEffects, actual.videoEffectsChanged, "videoEffectsChanged")
    }

    // ── no change ──

    @Test
    fun of_identicalConfigs_isNone() {
        assertEquals(EngineConfigDelta.NONE, EngineConfigDelta.of(base, base))
    }

    // ── each scalar slice alone ──

    @Test
    fun of_audioDelayAlone() {
        assertFlags(changed { copy(audioDelayMs = 500) }, audioDelay = true)
    }

    @Test
    fun of_subtitleDelayAlone() {
        assertFlags(changed { copy(subtitleDelayMs = 250) }, subtitleDelay = true)
    }

    @Test
    fun of_decoderModeAlone() {
        assertFlags(changed { copy(decoderMode = DecoderMode.SW_ONLY) }, decoderMode = true)
    }

    @Test
    fun of_subtitleStyleAlone() {
        assertFlags(
            changed { copy(subtitleStyle = SubtitleStyle(applyCustomStyle = true)) },
            subtitleStyle = true,
            subtitleStyleExcludingDelay = true,
        )
    }

    // ── subtitleStyleChangedExcludingDelay: the offset-normalised style diff ──

    @Test
    fun of_styleAndDelayMovedTogether_stillExcludesDelay() {
        // A joint style+delay move must still fire the style path — deriving
        // `subtitleStyleChanged && !subtitleDelayChanged` would wrongly report
        // false here (in Exo the delay lives INSIDE subtitleStyle.offsetMs).
        assertFlags(
            changed {
                copy(
                    subtitleStyle = subtitleStyle.copy(fontSize = 36, offsetMs = 250),
                    subtitleDelayMs = 250,
                )
            },
            subtitleDelay = true,
            subtitleStyle = true,
            subtitleStyleExcludingDelay = true,
        )
    }

    @Test
    fun of_styleMovedWithoutDelay_excludesDelay() {
        assertFlags(
            changed { copy(subtitleStyle = subtitleStyle.copy(fontSize = 36)) },
            subtitleStyle = true,
            subtitleStyleExcludingDelay = true,
        )
    }

    @Test
    fun of_delayOnlyMove_reportsTheStyleSliceButNotExcludingDelay() {
        // The builder-mirrored delay-only adjustment (EngineConfigBuilder writes
        // subtitleDelayMs = subtitleStyle.offsetMs): the structural style diff
        // fires, the offset-normalised one must not.
        assertFlags(
            changed {
                copy(
                    subtitleStyle = subtitleStyle.copy(offsetMs = 250),
                    subtitleDelayMs = 250,
                )
            },
            subtitleDelay = true,
            subtitleStyle = true,
            subtitleStyleExcludingDelay = false,
        )
    }

    @Test
    fun of_offsetOnlyStyleMove_reportsTheStyleSliceButNotExcludingDelay() {
        // The anti-derivation pin: subtitleStyle changed ONLY in offsetMs while
        // the raw subtitleDelayMs field did not move — `subtitleStyleChanged &&
        // !subtitleDelayChanged` would be true, the flag must be false.
        assertFlags(
            changed { copy(subtitleStyle = subtitleStyle.copy(offsetMs = 250)) },
            subtitleStyle = true,
            subtitleStyleExcludingDelay = false,
        )
    }

    @Test
    fun of_rawSubtitleDelayAlone_neitherStyleFlagFires() {
        // A raw subtitleDelayMs move without a matching SubtitleStyle move
        // (only reachable by direct config authorship, not the builder) —
        // neither style flag may fire.
        assertFlags(
            changed { copy(subtitleDelayMs = 250) },
            subtitleDelay = true,
            subtitleStyle = false,
            subtitleStyleExcludingDelay = false,
        )
    }

    // ── the shared-pairs re-diff group ──

    @Test
    fun of_audioPassthroughAlone_flipsOnlyTheGroup() {
        assertFlags(changed { copy(audioPassthrough = true) }, sharedPairs = true)
    }

    @Test
    fun of_deinterlaceAlone_flipsOnlyTheGroup() {
        assertFlags(changed { copy(deinterlace = DeinterlaceMode.ON) }, sharedPairs = true)
    }

    @Test
    fun of_hdrSourceAlone_flipsOnlyTheGroup() {
        assertFlags(changed { copy(hdrSource = true) }, sharedPairs = true)
    }

    @Test
    fun of_hdrFormatPreferenceAlone_flipsOnlyTheGroup() {
        // The #5 posture: a runtime HDR-format pick must reach the hosts'
        // shared-pair re-diff even when no engine-specific slice moved.
        assertFlags(
            changed { copy(hdrFormatPreference = HdrFormatPreference.SDR_ONLY) },
            sharedPairs = true,
        )
    }

    @Test
    fun of_engineSpecificAlone_flipsItselfAndTheGroup() {
        // Convergence pin: a change TO an engine-specific slice (including to
        // null — see EngineConfigDelta's KDoc) must re-diff the shared pairs.
        assertFlags(
            changed { copy(engineSpecific = MpvEngineConfig()) },
            engineSpecific = true,
            sharedPairs = true,
        )
    }

    @Test
    fun of_engineSpecificToNull_stillFlipsTheGroup() {
        // The desktop's former `newConfig.engineSpecific != null` guard skipped
        // the re-diff on exactly this edge.
        val withEngine = base.copy(engineSpecific = MpvEngineConfig())
        assertFlags(
            EngineConfigDelta.of(withEngine, base),
            engineSpecific = true,
            sharedPairs = true,
        )
    }

    // ── the audio-effects slice and its narrower groups ──

    @Test
    fun of_channelMixAlone_flipsTheGroupAndTheSlice() {
        assertFlags(
            changed { copy(audioEffects = audioEffects.copy(channelMixEnabled = true)) },
            audioEffects = true,
            channelMix = true,
        )
    }

    @Test
    fun of_afChainInputsAlone_flipTheChainGroupAndTheSlice() {
        assertFlags(
            changed { copy(audioEffects = audioEffects.copy(audioNormalizationEnabled = true)) },
            audioEffects = true,
            audioAfChain = true,
        )
    }

    @Test
    fun of_spatialAudioAlone_flipsTheSpatialFlagAndTheSlice() {
        // The spatial toggle is its own flag (ExoPlayer's pipeline gate) and
        // belongs to no other Android sub-group — channel-mix and af-chain
        // stay quiet.
        assertFlags(
            changed { copy(audioEffects = audioEffects.copy(spatialAudioEnabled = true)) },
            audioEffects = true,
            spatialAudio = true,
        )
    }

    @Test
    fun of_spatialOnlyHeadphonesAlone_flipsOnlyTheSlice() {
        // Deliberate exclusion (the former predicate's pin): the
        // headphones-only qualification narrows WHEN the spatial gate
        // applies — never the processor state — so no gate flag fires.
        assertFlags(
            changed { copy(audioEffects = audioEffects.copy(spatialAudioOnlyHeadphones = false)) },
            audioEffects = true,
        )
    }

    @Test
    fun pipelineGate_channelMixAfChainOrSpatial_matchesTheFormerPredicate() {
        // Equivalence pin: `channelMixChanged || audioAfChainChanged ||
        // spatialAudioChanged` must reproduce the deleted
        // `requiresAudioPipelineReconfiguration(old, new)` field-for-field —
        // the channel-mix trio, the normalization pair + dialogue-boost
        // enabled, and the spatial toggle fire it; every other audio-effect
        // field alone must not.
        fun formerPredicate(old: AudioEffectsConfig, new: AudioEffectsConfig): Boolean =
            old.channelMixMode != new.channelMixMode ||
                old.channelMixEnabled != new.channelMixEnabled ||
                old.maxAudioChannels != new.maxAudioChannels ||
                old.audioNormalizationMode != new.audioNormalizationMode ||
                old.audioNormalizationEnabled != new.audioNormalizationEnabled ||
                old.dialogueBoostEnabled != new.dialogueBoostEnabled ||
                old.spatialAudioEnabled != new.spatialAudioEnabled

        fun gate(transform: AudioEffectsConfig.() -> AudioEffectsConfig): Boolean {
            val new = base.copy(audioEffects = base.audioEffects.transform())
            val delta = EngineConfigDelta.of(base, new)
            return delta.channelMixChanged || delta.audioAfChainChanged || delta.spatialAudioChanged
        }

        // Firing arms — one per predicate field.
        val firing: List<Pair<String, AudioEffectsConfig.() -> AudioEffectsConfig>> = listOf(
            "channelMixMode" to { copy(channelMixMode = ChannelMixMode.MONO) },
            "channelMixEnabled" to { copy(channelMixEnabled = true) },
            "maxAudioChannels" to {
                copy(maxAudioChannels = MaxAudioChannelsEnum.MONO)
            },
            "audioNormalizationMode" to {
                copy(audioNormalizationMode = AudioNormalizationMode.DYNAMIC)
            },
            "audioNormalizationEnabled" to { copy(audioNormalizationEnabled = true) },
            "dialogueBoostEnabled" to { copy(dialogueBoostEnabled = true) },
            "spatialAudioEnabled" to { copy(spatialAudioEnabled = true) },
        )
        firing.forEach { (field, transform) ->
            val newFx = base.audioEffects.transform()
            assertTrue(formerPredicate(base.audioEffects, newFx), "precondition: $field fires the former predicate")
            assertTrue(gate(transform), "gate must fire on $field alone")
        }

        // Non-firing arms — every other audio-effect field alone.
        val quiet: List<Pair<String, AudioEffectsConfig.() -> AudioEffectsConfig>> = listOf(
            "dialogueBoostStrength" to {
                copy(
                    dialogueBoostStrength =
                        EffectStrength.HIGH,
                )
            },
            "nightModeEnabled" to { copy(nightModeEnabled = true) },
            "equalizerEnabled" to { copy(equalizerEnabled = true) },
            "spatialAudioOnlyHeadphones" to { copy(spatialAudioOnlyHeadphones = false) },
            "pitchSemitones" to { copy(pitchSemitones = 2f) },
            "bassBoostEnabled" to { copy(bassBoostEnabled = true) },
        )
        quiet.forEach { (field, transform) ->
            val newFx = base.audioEffects.transform()
            assertFalse(formerPredicate(base.audioEffects, newFx), "precondition: $field is outside the former predicate")
            assertFalse(gate(transform), "gate must stay quiet on $field alone")
        }
    }

    @Test
    fun of_sessionInputsAlone_flipTheSessionGroupAndTheSlice() {
        assertFlags(
            changed { copy(audioEffects = audioEffects.copy(nightModeEnabled = true)) },
            audioEffects = true,
            audioSessionEffects = true,
        )
    }

    @Test
    fun of_audioEffectOutsideEveryGroup_flipsOnlyTheSlice() {
        // pitch is a real audio-effects change (desktop re-derives its `pitch`
        // write from the slice) but belongs to no Android sub-group.
        assertFlags(
            changed { copy(audioEffects = audioEffects.copy(pitchSemitones = 2f)) },
            audioEffects = true,
        )
    }

    // ── video slice ──

    @Test
    fun of_videoEffectsAlone() {
        assertFlags(changed { copy(videoEffects = videoEffects.copy(brightness = 0.2f)) }, videoEffects = true)
    }

    // ── everything at once ──

    @Test
    fun of_everySliceChanged_flipsEveryFlag() {
        val loud = base.copy(
            audioDelayMs = 100,
            subtitleDelayMs = 100,
            decoderMode = DecoderMode.SW_ONLY,
            subtitleStyle = SubtitleStyle(applyCustomStyle = true),
            engineSpecific = MpvEngineConfig(),
            audioPassthrough = true,
            deinterlace = DeinterlaceMode.ON,
            hdrSource = true,
            hdrFormatPreference = HdrFormatPreference.DOLBY_VISION_ONLY,
            audioEffects = base.audioEffects.copy(channelMixEnabled = true, spatialAudioEnabled = true),
            videoEffects = base.videoEffects.copy(brightness = 0.2f),
        )
        assertFlags(
            EngineConfigDelta.of(base, loud),
            audioDelay = true,
            subtitleDelay = true,
            decoderMode = true,
            subtitleStyle = true,
            subtitleStyleExcludingDelay = true,
            engineSpecific = true,
            sharedPairs = true,
            audioEffects = true,
            channelMix = true,
            audioAfChain = false,
            spatialAudio = true,
            audioSessionEffects = false,
            videoEffects = true,
        )
    }
}
