package com.raulshma.jellyplay.feature.player.video.engine

import com.raulshma.jellyplay.core.model.AudioNormalizationMode
import com.raulshma.jellyplay.core.model.AudioPassthroughCodec
import com.raulshma.jellyplay.core.model.ChannelMixMode
import com.raulshma.jellyplay.core.model.DecoderMode
import com.raulshma.jellyplay.core.model.MaxAudioChannelsEnum
import com.raulshma.jellyplay.core.model.MpvAudioOutputMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Pins for the pure mpv option/property mapping tables ([MpvAudioMappings.kt])
 * the Android `MpvPlayerEngine` applies at both its load-time `setOptionString`
 * and live `setPropertyString` sites — the arms are pinned verbatim (including
 * the zero-copy hwdec ORDER, which is behavior, not formatting) so the two
 * apply sites can never drift from the tested table.
 */
class MpvAudioMappingsTest {

    // ── decoderModeToHwdec ─────────────────────────────────────────────────

    @Test
    fun hwdec_hwPreferred_listsZeroCopyFirst() {
        // Order is load-bearing: mpv picks the first entry that inits, so a
        // copy-first string silently forces the GPU→CPU→GPU slow path.
        assertEquals("mediacodec,mediacodec-copy,no", decoderModeToHwdec(DecoderMode.HW_PREFERRED))
    }

    @Test
    fun hwdec_hwOnly_keepsCopyFallbackWithoutSoftware() {
        assertEquals("mediacodec,mediacodec-copy", decoderModeToHwdec(DecoderMode.HW_ONLY))
    }

    @Test
    fun hwdec_swOnly_disablesHardwareDecoding() {
        assertEquals("no", decoderModeToHwdec(DecoderMode.SW_ONLY))
    }

    // ── channelMixModeToAudioChannels ──────────────────────────────────────

    @Test
    fun channelMix_disabled_fallsBackToAutoForEveryMode() {
        ChannelMixMode.entries.forEach { mode ->
            assertEquals("auto", channelMixModeToAudioChannels(mode, enabled = false), "mode $mode")
        }
    }

    @Test
    fun channelMix_stereoDownmix_mapsToStereo() {
        assertEquals("stereo", channelMixModeToAudioChannels(ChannelMixMode.STEREO_DOWNMIX))
    }

    @Test
    fun channelMix_mono_mapsToMono() {
        assertEquals("mono", channelMixModeToAudioChannels(ChannelMixMode.MONO))
    }

    @Test
    fun channelMix_surroundUpmix_mapsTo51() {
        assertEquals("5.1", channelMixModeToAudioChannels(ChannelMixMode.SURROUND_UPMIX))
    }

    @Test
    fun channelMix_auto_mapsToAuto() {
        assertEquals("auto", channelMixModeToAudioChannels(ChannelMixMode.AUTO))
    }

    // ── audioNormalizationModeToAfFilter ───────────────────────────────────

    @Test
    fun afFilter_dynamic_isCompressor() {
        assertEquals(
            "acompressor=ratio=3:threshold=0.05:attack=10:release=200",
            audioNormalizationModeToAfFilter(AudioNormalizationMode.DYNAMIC),
        )
    }

    @Test
    fun afFilter_trackAndAlbum_shareLoudnorm() {
        assertEquals(
            "loudnorm=I=-23:LRA=7:tp=-1",
            audioNormalizationModeToAfFilter(AudioNormalizationMode.TRACK),
        )
        assertEquals(
            "loudnorm=I=-23:LRA=7:tp=-1",
            audioNormalizationModeToAfFilter(AudioNormalizationMode.ALBUM),
        )
    }

    @Test
    fun afFilter_none_isOmittedFromTheChain() {
        assertNull(audioNormalizationModeToAfFilter(AudioNormalizationMode.NONE))
    }

    // ── DIALOGUE_HIGH_PASS_FILTER ──────────────────────────────────────────

    @Test
    fun dialogueHighPassFilter_isThe80HzCut() {
        // The value the desktop chain originated with — one constant so the
        // Android bare stage and the desktop `lavfi=[...]` stage cannot drift.
        assertEquals("highpass=f=80", DIALOGUE_HIGH_PASS_FILTER)
    }

    // ── mpvVideoAfChain (the Android af subset builder) ────────────────────

    @Test
    fun afChain_nothingEnabled_isEmpty() {
        assertEquals(emptyList(), mpvVideoAfChain(AudioEffectsConfig()))
    }

    @Test
    fun afChain_dynamicNormalizationOnly_isTheCompressorAlone() {
        assertEquals(
            listOf("acompressor=ratio=3:threshold=0.05:attack=10:release=200"),
            mpvVideoAfChain(
                AudioEffectsConfig(
                    audioNormalizationEnabled = true,
                    audioNormalizationMode = AudioNormalizationMode.DYNAMIC,
                ),
            ),
        )
    }

    @Test
    fun afChain_trackNormalization_isTheLoudnormStage() {
        assertEquals(
            listOf("loudnorm=I=-23:LRA=7:tp=-1"),
            mpvVideoAfChain(
                AudioEffectsConfig(
                    audioNormalizationEnabled = true,
                    audioNormalizationMode = AudioNormalizationMode.TRACK,
                ),
            ),
        )
    }

    @Test
    fun afChain_noneNormalizationMode_contributesNoStage() {
        // Enabled-but-NONE maps to a null filter — omitted from the chain.
        assertEquals(
            emptyList(),
            mpvVideoAfChain(
                AudioEffectsConfig(
                    audioNormalizationEnabled = true,
                    audioNormalizationMode = AudioNormalizationMode.NONE,
                ),
            ),
        )
    }

    @Test
    fun afChain_disabledNormalization_contributesNoStage_evenWithAMode() {
        // The enabled gate dominates the mode: DYNAMIC-but-disabled is silent.
        assertEquals(
            emptyList(),
            mpvVideoAfChain(
                AudioEffectsConfig(
                    audioNormalizationEnabled = false,
                    audioNormalizationMode = AudioNormalizationMode.DYNAMIC,
                ),
            ),
        )
    }

    @Test
    fun afChain_dialogueBoostOnly_isTheHighpassAlone() {
        assertEquals(
            listOf("highpass=f=80"),
            mpvVideoAfChain(AudioEffectsConfig(dialogueBoostEnabled = true)),
        )
    }

    @Test
    fun afChain_bothStages_normalizationFirstThenHighpass() {
        // Stage ORDER is the pinned contract (both Android sites built
        // normalization first, dialogue second).
        assertEquals(
            listOf("loudnorm=I=-23:LRA=7:tp=-1", "highpass=f=80"),
            mpvVideoAfChain(
                AudioEffectsConfig(
                    audioNormalizationEnabled = true,
                    audioNormalizationMode = AudioNormalizationMode.ALBUM,
                    dialogueBoostEnabled = true,
                ),
            ),
        )
    }

    // ── splitMpvUserCommand ────────────────────────────────────────────────

    @Test
    fun splitUserCommand_splitsOnWhitespaceRuns() {
        assertEquals(
            listOf("vf", "toggle", "sharpen"),
            splitMpvUserCommand("vf toggle sharpen"),
        )
        assertEquals(
            listOf("seek", "10", "relative"),
            splitMpvUserCommand("  seek\t10   relative "),
        )
    }

    @Test
    fun splitUserCommand_blankInput_isEmpty() {
        // Both hosts refuse an empty arg list before touching the transport.
        assertEquals(emptyList(), splitMpvUserCommand(""))
        assertEquals(emptyList(), splitMpvUserCommand("   "))
    }

    @Test
    fun splitUserCommand_singleToken_passesThrough() {
        assertEquals(listOf("stop"), splitMpvUserCommand("stop"))
    }

    // ── MpvConfigMapping.audioSpdif codec-set composition ──────────────────

    @Test
    fun spdif_autoPassthroughFullSet_reproducesTheLegacyList() {
        assertEquals(
            MpvConfigMapping.SPDIF_LEGACY_PASSTHROUGH,
            MpvConfigMapping.audioSpdif(
                MpvAudioOutputMode.AUTO,
                passthroughFallback = true,
                passthroughCodecs = AudioPassthroughCodec.ALL,
            ),
        )
    }

    @Test
    fun spdif_autoPassthroughOff_clearsTheList() {
        assertNull(
            MpvConfigMapping.audioSpdif(
                MpvAudioOutputMode.AUTO,
                passthroughFallback = false,
                passthroughCodecs = AudioPassthroughCodec.ALL,
            ),
        )
    }

    @Test
    fun spdif_disabledCodecs_dropFromTheComposedList() {
        assertEquals(
            "ac3,dts",
            MpvConfigMapping.audioSpdif(
                MpvAudioOutputMode.AUTO,
                passthroughFallback = true,
                passthroughCodecs = setOf(AudioPassthroughCodec.AC3, AudioPassthroughCodec.DTS),
            ),
        )
    }

    @Test
    fun spdif_emptyEnabledSet_composesNothing() {
        assertNull(
            MpvConfigMapping.audioSpdif(
                MpvAudioOutputMode.HDMI,
                passthroughFallback = true,
                passthroughCodecs = emptySet(),
            ),
        )
    }

    @Test
    fun spdif_opticalMode_composesOnlyItsOwnCodecTable() {
        // The OPTICAL composition never carried the surround-only codecs, so
        // enabling them adds nothing; disabling one removes just its token.
        assertEquals(
            "ac3,dts",
            MpvConfigMapping.audioSpdif(
                MpvAudioOutputMode.OPTICAL,
                passthroughFallback = true,
                passthroughCodecs = AudioPassthroughCodec.ALL,
            ),
        )
        assertEquals(
            "ac3",
            MpvConfigMapping.audioSpdif(
                MpvAudioOutputMode.OPTICAL,
                passthroughFallback = true,
                passthroughCodecs = setOf(AudioPassthroughCodec.AC3, AudioPassthroughCodec.DTS_HD),
            ),
        )
    }

    // ── MpvConfigMapping.effectiveAudioChannels channel cap ────────────────

    @Test
    fun audioChannels_capAppliesWhenNoEffectHasAnOpinion() {
        assertEquals(
            "5.1",
            MpvConfigMapping.effectiveAudioChannels(
                MpvAudioOutputMode.AUTO,
                ChannelMixMode.AUTO,
                channelMixEnabled = false,
                maxAudioChannels = MaxAudioChannelsEnum.FIVE_POINT_ONE,
            ),
        )
        assertEquals(
            "mono",
            MpvConfigMapping.effectiveAudioChannels(
                MpvAudioOutputMode.AUTO,
                ChannelMixMode.AUTO,
                channelMixEnabled = false,
                maxAudioChannels = MaxAudioChannelsEnum.MONO,
            ),
        )
    }

    @Test
    fun audioChannels_effectsOpinionWinsOverTheCap() {
        assertEquals(
            "stereo",
            MpvConfigMapping.effectiveAudioChannels(
                MpvAudioOutputMode.AUTO,
                ChannelMixMode.STEREO_DOWNMIX,
                channelMixEnabled = true,
                maxAudioChannels = MaxAudioChannelsEnum.FIVE_POINT_ONE,
            ),
        )
    }

    @Test
    fun audioChannels_autoCap_defersToTheMpvDefault() {
        assertEquals(
            "auto",
            MpvConfigMapping.effectiveAudioChannels(
                MpvAudioOutputMode.AUTO,
                ChannelMixMode.AUTO,
                channelMixEnabled = false,
                maxAudioChannels = MaxAudioChannelsEnum.AUTO,
            ),
        )
    }
}
