package com.raulshma.jellyplay.core.network.api

import com.raulshma.jellyplay.core.model.AudioPassthroughCodec
import com.raulshma.jellyplay.core.model.MaxAudioChannelsEnum
import com.raulshma.jellyplay.core.model.PlayerType
import com.raulshma.jellyplay.core.model.TranscodeAudioCodecPreference
import com.raulshma.jellyplay.core.model.TranscodeVideoCodecPreference
import com.raulshma.jellyplay.core.network.NetworkLog
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import org.jellyfin.sdk.model.api.CodecType
import org.jellyfin.sdk.model.api.DlnaProfileType
import org.jellyfin.sdk.model.api.EncodingContext
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.ProfileConditionValue
import org.jellyfin.sdk.model.api.SubtitleDeliveryMethod
import org.jellyfin.sdk.model.deviceprofile.buildCodecProfile
import org.jellyfin.sdk.model.deviceprofile.buildDeviceProfile

/**
 * Builds the Jellyfin [org.jellyfin.sdk.model.api.DeviceProfile] sent with
 * the `PlaybackInfo` request and with client-capabilities registration.
 *
 * The profile tells the server which container/codec combinations the
 * player can decode natively (so it picks Direct Play) and which
 * transcode target to fall back to. It is varied by [PlayerType]:
 *
 * - **MPV** uses libav/ffmpeg under the hood and can decode almost
 *   everything, so it advertises a fixed permissive direct-play profile.
 * - **ExoPlayer / LibVLC** rely on the hardware/media framework codecs,
 *   so the direct-play codec set is derived from
 *   [DeviceCodecCapabilities] (a platform codec-enumeration query) rather
 *   than a hardcoded list. This avoids over-claiming codecs the device
 *   cannot decode (which would make the server hand back an unplayable
 *   direct stream) and under-claiming (which would trigger needless
 *   transcoding).
 *
 * The candidate codec lists per container mirror the official Jellyfin
 * Android client's `AVAILABLE_VIDEO_CODECS` / `AVAILABLE_AUDIO_CODECS`.
 */
class DeviceProfileProvider(
    private val deviceCodecCapabilities: DeviceCodecCapabilities,
) {

    /**
     * @param pgsDirectPlay when `true`, image-based subtitles (PGS, HDMV-PGS,
     * VOBSUB, DVB) are advertised as direct-playable external profiles so the
     * server sends them unmodified (MPV renders them natively via libav). When
     * `false` (default), they are omitted from the profile so the server burns
     * them into the video track. Named for PGS (the common case) but covers
     * the full image-subtitle family.
     * @param audioPassthrough the master passthrough toggle: the per-codec
     * allow-list ([passthroughCodecs]) only shapes delivery while it is on.
     * @param passthroughCodecs the enabled per-codec passthrough allow-list.
     * A disabled codec is removed from the direct-play audio lists (MPV and
     * LibVLC — the engines with a bitstream surface), so the server
     * transcodes that codec to one the user allows instead of handing back a
     * stream the receiver chain rejects. ExoPlayer has no passthrough surface
     * (it decodes everything to PCM), so its set is untouched.
     * @param maxAudioChannels the speaker-layout cap (`AUTO` = uncapped).
     * Advertised as a `VideoAudioCodec` LessThanEqual `AudioChannels`
     * condition so the server transcodes (or the client downmixes) sources
     * wider than the cap — the jellyfin-web mechanism; the SDK's
     * `DeviceProfile` has no `maxAudioChannels` property.
     * @param preferredVideoCodec the TRANSCODE target video codec when not
     * [TranscodeVideoCodecPreference.AUTO]: the transcoding profile's video
     * codec list is reordered so the preferred token comes FIRST (the
     * server's encoder picks the first advertised target), the other
     * advertised codecs stay behind as fallback — filtering to only-one
     * risks a server without that encoder finding no transcode target at
     * all. Direct-play sets are untouched.
     * @param preferredAudioCodec the TRANSCODE target audio codec, same
     * reorder-to-front semantics as [preferredVideoCodec].
     * @param customDeviceProfileJson a user-authored JSON object DEEP-MERGED
     * over the generated profile ([deepMerge]: objects merge recursively,
     * arrays/scalars replace). Invalid JSON logs a warning and is ignored —
     * the generated profile ships unchanged (a broken override must never
     * take playback down).
     */
    fun forPlayer(
        playerType: PlayerType,
        pgsDirectPlay: Boolean = false,
        audioPassthrough: Boolean = false,
        passthroughCodecs: Set<AudioPassthroughCodec> = AudioPassthroughCodec.ALL,
        maxAudioChannels: MaxAudioChannelsEnum = MaxAudioChannelsEnum.AUTO,
        maxVideoHeight: Int? = null,
        preferredVideoCodec: TranscodeVideoCodecPreference = TranscodeVideoCodecPreference.AUTO,
        preferredAudioCodec: TranscodeAudioCodecPreference = TranscodeAudioCodecPreference.AUTO,
        customDeviceProfileJson: String = "",
    ): org.jellyfin.sdk.model.api.DeviceProfile {
        val base = when (playerType) {
            PlayerType.MPV -> if (pgsDirectPlay) mpvProfilePgsDirectPlay else mpvProfileDefault
            PlayerType.EXO_PLAYER -> exoPlayerProfile
            PlayerType.LIBVLC, PlayerType.EXTERNAL -> hardwareProfile
        }
        val removedTokens = directPlayRemovals(playerType, audioPassthrough, passthroughCodecs)
        val capChannels = maxAudioChannels.channelCount
        // The memoised default profiles stand while the prefs ask for nothing
        // this provider honours (the historical behaviour, byte for byte).
        if (removedTokens.isEmpty() && capChannels == null && maxVideoHeight == null &&
            preferredVideoCodec == TranscodeVideoCodecPreference.AUTO &&
            preferredAudioCodec == TranscodeAudioCodecPreference.AUTO &&
            customDeviceProfileJson.isBlank()
        ) {
            return base
        }
        val shaped = base.copy(
            directPlayProfiles = base.directPlayProfiles.map { profile ->
                val audio = profile.audioCodec
                if (removedTokens.isEmpty() || audio.isNullOrBlank()) {
                    profile
                } else {
                    profile.copy(
                        audioCodec = audio.split(',')
                            .filterNot { it.trim() in removedTokens }
                            .joinToString(","),
                    )
                }
            },
            codecProfiles = base.codecProfiles + listOfNotNull(
                capChannels?.let(::channelCapProfile),
                maxVideoHeight?.takeIf { it > 0 }?.let(::resolutionCapProfile),
            ),
            transcodingProfiles = base.transcodingProfiles.map { profile ->
                profile.copy(
                    videoCodec = preferTranscodeCodec(profile.videoCodec, preferredVideoCodec.token),
                    audioCodec = preferTranscodeCodec(profile.audioCodec, preferredAudioCodec.token),
                )
            },
        )
        if (customDeviceProfileJson.isBlank()) return shaped
        val userObject = parseUserDeviceProfile(customDeviceProfileJson) ?: return shaped
        return deepMergeDeviceProfile(shaped, userObject)
    }

    /**
     * The TRANSCODE codec list shaped by the user's preferred target: the
     * preferred token moved to the FRONT of the comma-joined list (the rest
     * stay as fallback, order intact). `null` preference token (`AUTO`)
     * returns the list unchanged. The SDK's `TranscodingProfile` carries its
     * codec sets as NON-NULL comma-joined strings (the same shape the
     * direct-play profiles use; an unset set serializes as "").
     */
    private fun preferTranscodeCodec(codecList: String, preferredToken: String?): String {
        if (preferredToken == null) return codecList
        val codecs = codecList.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return (listOf(preferredToken) + codecs.filterNot { it == preferredToken }).joinToString(",")
    }

    /**
     * Parses the user's custom device-profile JSON; `null` (with a warning
     * log) when it is invalid or not a JSON object — a scalar/array payload
     * cannot merge over an object and is ignored whole.
     */
    private fun parseUserDeviceProfile(json: String): JsonObject? {
        val element = try {
            Json.parseToJsonElement(json)
        } catch (e: Exception) {
            NetworkLog.w(TAG, "Ignoring custom device profile: invalid JSON (${e.message})")
            return null
        }
        return element as? JsonObject ?: run {
            NetworkLog.w(TAG, "Ignoring custom device profile: not a JSON object")
            null
        }
    }

    /**
     * The direct-play codec tokens the enabled passthrough set removes, or
     * empty when nothing may be removed: the master toggle is off (engines
     * decode to PCM — every advertised codec is decodable) or the engine has
     * no bitstream surface (ExoPlayer; EXTERNAL hands off to an app this
     * profile does not command).
     */
    private fun directPlayRemovals(
        playerType: PlayerType,
        audioPassthrough: Boolean,
        passthroughCodecs: Set<AudioPassthroughCodec>,
    ): Set<String> {
        val hasPassthroughSurface = playerType == PlayerType.MPV || playerType == PlayerType.LIBVLC
        if (!audioPassthrough || !hasPassthroughSurface) return emptySet()
        return AudioPassthroughCodec.entries
            .filterNot { it in passthroughCodecs }
            .flatMap { it.jellyfinKeys }
            .toSet()
    }

    /**
     * The `VideoAudioCodec` LessThanEqual [audio-channels][ProfileConditionValue.AUDIO_CHANNELS]
     * condition advertising [maxChannels] as the widest layout the server may
     * direct-play/transcode to — the jellyfin-web channel-cap mechanism (the
     * SDK's `DeviceProfile` has no `maxAudioChannels` property).
     */
    private fun channelCapProfile(maxChannels: Int): org.jellyfin.sdk.model.api.CodecProfile =
        buildCodecProfile {
            type = CodecType.VIDEO_AUDIO
            applyConditions {
                lowerThanOrEquals(ProfileConditionValue.AUDIO_CHANNELS, maxChannels)
            }
        }

    /**
     * The VIDEO LessThanEqual width/height conditions capping the stream at
     * [maxHeight] (16:9 width assumption, rounded even). Jellyfin uses these
     * conditions both to reject oversized direct streams and to generate
     * MaxWidth/MaxHeight in the transcode URL.
     */
    private fun resolutionCapProfile(maxHeight: Int): org.jellyfin.sdk.model.api.CodecProfile =
        buildCodecProfile {
            type = CodecType.VIDEO
            applyConditions {
                lowerThanOrEquals(ProfileConditionValue.WIDTH, (maxHeight * 16 / 9 + 1) / 2 * 2)
                lowerThanOrEquals(ProfileConditionValue.HEIGHT, maxHeight)
            }
        }

    /**
     * Subtitle delivery map shared by every profile: deliver SRT/ASS/VTT/etc.
     * as external side-loaded files rather than burning them in. Declared
     * before the eager [directPlayAll] initializer so it is non-null when
     * [directPlayAll]'s initializer runs (Kotlin initializes properties in
     * declaration order — a forward reference here would NPE on construction,
     * crashing the app at launch via Hilt's provider).
     */
    private val subtitleFormats = listOf(
        "srt" to SubtitleDeliveryMethod.EXTERNAL,
        "subrip" to SubtitleDeliveryMethod.EXTERNAL,
        "ass" to SubtitleDeliveryMethod.EXTERNAL,
        "ssa" to SubtitleDeliveryMethod.EXTERNAL,
        "vtt" to SubtitleDeliveryMethod.EXTERNAL,
        "webvtt" to SubtitleDeliveryMethod.EXTERNAL,
        "ttml" to SubtitleDeliveryMethod.EXTERNAL,
    )

    /**
     * "Direct play all" profile for [PlaybackMode.FORCE_DIRECT_PLAY]. no codec/container
     * restrictions, no transcoding profiles, and a 1 Gbps bitrate sentinel so
     * the server marks every media source as `supportsDirectPlay=true`. The
     * client then requests `/Videos/{id}/stream?static=true` verbatim.
     *
     * Consequence: the server hands back a static URL even for codecs the
     * player may not actually decode; the player surfaces a runtime error and
     * the UI offers a transcode fallback. This is the explicit trade-off of "force direct play" —
     * the user has asked the server not to transcode, so we trust the static
     * URL and let the player be the arbiter.
     */
    val directPlayAll: org.jellyfin.sdk.model.api.DeviceProfile = buildDeviceProfile {
        name = "jellyplay-direct-all"

        // No transcodingProfile → server has no transcode target and will not
        // report SupportsTranscoding. No codecProfile / containerProfile → no
        // restrictions shrink the direct-play set. An empty directPlayProfile
        // list means "allow direct play of everything" in Jellyfin's DLNA
        // resolution (the absence of a constraining profile is permissive).
        maxStreamingBitrate = 1_000_000_000

        subtitleFormats.forEach { (format, method) -> subtitleProfile(format, method) }
    }

    /**
     * Profile used for client-capabilities registration when no player is
     * known yet (defaults to the device-derived hardware profile).
     */
    val default: org.jellyfin.sdk.model.api.DeviceProfile get() = hardwareProfile

    /**
     * Both [mpvProfile] variants, lazily computed once each — the profile
     * content is process-static (libav's decoder set never changes at runtime),
     * so rebuilding it per `PlaybackInfo` request is pure overhead. Mirrors
     * the memoization of [hardwareProfile].
     */
    private val mpvProfileDefault: org.jellyfin.sdk.model.api.DeviceProfile by lazy {
        mpvProfile(pgsDirectPlay = false)
    }
    private val mpvProfilePgsDirectPlay: org.jellyfin.sdk.model.api.DeviceProfile by lazy {
        mpvProfile(pgsDirectPlay = true)
    }

    private fun mpvProfile(pgsDirectPlay: Boolean): org.jellyfin.sdk.model.api.DeviceProfile = buildDeviceProfile {
        name = "jellyplay-mpv"

        transcodingProfile {
            type = DlnaProfileType.VIDEO
            context = EncodingContext.STREAMING
            container = "ts"
            protocol = MediaStreamProtocol.HLS
            videoCodec("hevc", "h264")
            audioCodec("aac", "ac3", "eac3", "mp3", "opus", "flac")
            copyTimestamps = false
            enableSubtitlesInManifest = true
        }

        directPlayProfile {
            type = DlnaProfileType.VIDEO
            container(
                "asf", "avi", "flv", "m4v", "mkv", "mov", "mp4", "mpeg",
                "mpg", "ogm", "ogv", "ts", "vob", "webm", "wmv", "3gp",
            )
            videoCodec(
                "h264", "hevc", "vp8", "vp9", "av1", "mpeg1video", "mpeg2video",
                "mpeg4", "msmpeg4v3", "vc1", "wmv2", "wmv3",
            )
            audioCodec(
                "aac", "ac3", "eac3", "flac", "mp3", "mp2", "opus", "vorbis",
                "dca", "dts", "alac", "pcm_s16le", "pcm_s24le", "truehd",
                "wmav2",
            )
        }

        // Live TV (HTSP / M3U / TVMosaic tuners) reports the source container
        // as "hls"; without an hls DirectPlayProfile the server forces a
        // transcode (ContainerNotSupported) and the user's "Direct Stream"
        // preference is silently ignored. MPV demuxes HLS natively via libav.
        liveHlsDirectPlayProfile()

        subtitleFormats.forEach { (format, method) -> subtitleProfile(format, method) }
        // Image-based subtitles can only be rendered locally by the MPV engine
        // (via libav's PGS/VOBSUB/DVB decoders). When the user opts into PGS
        // direct play we advertise the whole image-subtitle family as external
        // (deliver-as-is) profiles so the server populates a `deliveryUrl` for
        // them rather than burning them in; otherwise they are omitted, which
        // causes the server to burn the subtitles into the video during
        // transcoding. The setting is named for PGS (the most common case) but
        // covers VOBSUB/DVB/HDMV-PGS so Blu-ray/DVD rips are handled too.
        if (pgsDirectPlay) {
            subtitleProfile("pgssub", SubtitleDeliveryMethod.EXTERNAL)
            subtitleProfile("pgs", SubtitleDeliveryMethod.EXTERNAL)
            subtitleProfile("hdmv_pgs_subtitle", SubtitleDeliveryMethod.EXTERNAL)
            subtitleProfile("dvd_subtitle", SubtitleDeliveryMethod.EXTERNAL)
            subtitleProfile("vobsub", SubtitleDeliveryMethod.EXTERNAL)
            subtitleProfile("dvb_subtitle", SubtitleDeliveryMethod.EXTERNAL)
        }
    }

    /**
     * Built from [DeviceCodecCapabilities]: each candidate codec is only
     * advertised for direct play if the device actually exposes a decoder
     * for it. Lazily computed once (codec availability is fixed for the
     * process lifetime).
     *
     * The audio set additionally includes [FORCED_AUDIO_CODECS] — codecs
     * ExoPlayer handles but that are not reliably surfaced by the platform
     * codec enumeration (notably DTS/MLP/TrueHD, which have no standard
     * mime and are therefore never detected, yet are extremely common in MKV
     * movie rips). Without these, the server transcodes every file carrying
     * such audio. This mirrors the official Jellyfin Android client's
     * `FORCED_AUDIO_CODECS`.
     */
    private val hardwareProfile: org.jellyfin.sdk.model.api.DeviceProfile by lazy {
        buildHardwareProfile(deviceCodecCapabilities.supportedVideoCodecs)
    }

    private val exoPlayerProfile by lazy {
        val codecs = deviceCodecCapabilities.exoPlayerVideoCodecs
        if (codecs == deviceCodecCapabilities.supportedVideoCodecs) hardwareProfile else buildHardwareProfile(codecs)
    }

    private fun buildHardwareProfile(supported: Set<String>): org.jellyfin.sdk.model.api.DeviceProfile {
        val videoCodecs = HARDWARE_VIDEO_CANDIDATES.intersect(supported)
        val audioCodecs = HARDWARE_AUDIO_CANDIDATES.intersect(deviceCodecCapabilities.supportedAudioCodecs) + FORCED_AUDIO_CODECS
        return buildDeviceProfile {
            name = "jellyplay-hardware"

            transcodingProfile {
                type = DlnaProfileType.VIDEO
                context = EncodingContext.STREAMING
                container = "ts"
                protocol = MediaStreamProtocol.HLS
                videoCodec("h264", "hevc")
                audioCodec("aac", "ac3", "eac3", "mp3")
                copyTimestamps = false
                enableSubtitlesInManifest = true
            }

            // An omitted codec list is a wildcard. Keep it only for unknown capabilities.
            if (videoCodecs.isNotEmpty() || deviceCodecCapabilities.supportedVideoCodecs.isEmpty()) directPlayProfile {
                type = DlnaProfileType.VIDEO
                // Containers ExoPlayer's bundled extractors can demux. Includes
                // MPEG-TS variants (m2ts/mts for Blu-ray BDAV / AVCHD) and
                // MPEG-PS (mpeg/mpg/vob) — omitting these made the server
                // transcode items in those containers even with supported codecs.
                container(
                    "mp4", "m4v", "mov",                 // MP4 / QuickTime family
                    "mkv",                                // Matroska
                    "webm",                               // WebM
                    "ts", "mpegts", "m2ts", "mts",       // MPEG-TS family
                    "mpeg", "mpg", "vob",                 // MPEG-PS family
                    "flv",                                // FLV
                    "3gp", "3g2", "3gpp",                 // 3GPP family
                )
                if (videoCodecs.isNotEmpty()) videoCodec(*videoCodecs.toTypedArray())
                if (audioCodecs.isNotEmpty()) audioCodec(*audioCodecs.toTypedArray())
            }

            // Live TV (HTSP / M3U / TVMosaic tuners) reports the source
            // container as "hls"; without an hls DirectPlayProfile the server
            // forces a transcode (ContainerNotSupported) and the user's
            // "Direct Stream" preference is silently ignored. ExoPlayer
            // decodes HLS via HlsMediaSource.
            liveHlsDirectPlayProfile()

            subtitleFormats.forEach { (format, method) -> subtitleProfile(format, method) }
        }
    }

    /**
     * DirectPlayProfile for the `hls` container reported by live-TV tuners
     * (HTSP / M3U / TVMosaic). Advertising the common live codec set here stops
     * the server from forcing a transcode (ContainerNotSupported) so the user's
     * "Direct Stream" preference is honoured. Both MPV (libav demux) and
     * ExoPlayer (HlsMediaSource) handle this container. Mirrors the official
     * web client's `Container: 'hls'` DirectPlayProfile.
     */
    private fun org.jellyfin.sdk.model.deviceprofile.DeviceProfileBuilder.liveHlsDirectPlayProfile() {
        directPlayProfile {
            type = DlnaProfileType.VIDEO
            container("hls")
            videoCodec("h264", "hevc")
            audioCodec("aac", "ac3", "eac3", "mp3")
        }
    }

    private companion object {
        private const val TAG = "DeviceProfile"

        /** Candidate video codecs intersected with the device decoder list. */
        private val HARDWARE_VIDEO_CANDIDATES = setOf(
            "h264", "hevc", "vp8", "vp9", "av1", "mpeg2video", "mpeg4", "h263",
        )
        /** Candidate audio codecs intersected with the device decoder list. */
        private val HARDWARE_AUDIO_CANDIDATES = setOf(
            "aac", "ac3", "eac3", "mp3", "opus", "vorbis", "flac", "alac", "raw",
        )
        /**
         * Audio codecs advertised for direct play regardless of a
         * [DeviceCodecCapabilities] hit. Either ExoPlayer decodes them in
         * software, or the platform decoder exists but is not enumerated via a
         * recognisable mime (DTS, MLP, TrueHD). Omitting these caused the
         * server to transcode media whose audio the device can in fact decode.
         */
        private val FORCED_AUDIO_CODECS = setOf(
            "aac", "ac3", "eac3", "mp3", "alac", "dts", "mlp", "truehd",
            "pcm_s8", "pcm_s16be", "pcm_s16le", "pcm_s24le", "pcm_s32le",
            "pcm_f32le", "pcm_alaw", "pcm_mulaw",
        )
    }
}

/**
 * The Jellyfin transcode-target codec token a preference maps to, or `null`
 * for [com.raulshma.jellyplay.core.model.TranscodeVideoCodecPreference.AUTO]
 * (the profile stands). File-level so the provider and its jvmTest pin the
 * same table.
 */
internal val TranscodeVideoCodecPreference.token: String?
    get() = when (this) {
        TranscodeVideoCodecPreference.AUTO -> null
        TranscodeVideoCodecPreference.H264 -> "h264"
        TranscodeVideoCodecPreference.HEVC -> "hevc"
        TranscodeVideoCodecPreference.AV1 -> "av1"
    }

/** The audio twin of [TranscodeVideoCodecPreference.token]. */
internal val TranscodeAudioCodecPreference.token: String?
    get() = when (this) {
        TranscodeAudioCodecPreference.AUTO -> null
        TranscodeAudioCodecPreference.AAC -> "aac"
        TranscodeAudioCodecPreference.AC3 -> "ac3"
        TranscodeAudioCodecPreference.EAC3 -> "eac3"
        TranscodeAudioCodecPreference.OPUS -> "opus"
    }

/**
 * The user-override merge for the custom device-profile editor (#10):
 * [overlay] (the user's JSON object) merged over [base] (the generated
 * profile, serialized) — JSON objects merge RECURSIVELY key by key, while
 * arrays and scalars REPLACE whole (a user-edited codec list is a complete
 * list, never a per-element patch). The merged document decodes back into
 * the SDK [org.jellyfin.sdk.model.api.DeviceProfile]; unknown user keys are
 * ignored by the decode ([Json.ignoreUnknownKeys]), and an un-decodable
 * merged document falls back to the un-merged profile — note a REPLACED
 * array's entries must be complete (the SDK models carry required fields,
 * e.g. `CodecProfile.ApplyConditions`), a partial nested object fails the
 * decode and takes the fallback with it. The override can shape the profile
 * but never crash the resolution.
 */
internal fun deepMergeDeviceProfile(
    base: org.jellyfin.sdk.model.api.DeviceProfile,
    overlay: JsonObject,
): org.jellyfin.sdk.model.api.DeviceProfile {
    return try {
        val baseJson = MERGE_JSON.encodeToJsonElement(
            org.jellyfin.sdk.model.api.DeviceProfile.serializer(),
            base,
        ).let { it as? JsonObject ?: JsonObject(emptyMap()) }
        val merged = deepMergeJson(baseJson, overlay)
        MERGE_JSON.decodeFromJsonElement(org.jellyfin.sdk.model.api.DeviceProfile.serializer(), merged)
    } catch (e: Exception) {
        NetworkLog.w(MERGE_LOG_TAG, "Ignoring custom device profile: merge/decode failed (${e.message})")
        base
    }
}

private val MERGE_JSON = Json {
    ignoreUnknownKeys = true
    encodeDefaults = false
}

/** File-level tag for the top-level merge helpers (the class's TAG is companion-private). */
private const val MERGE_LOG_TAG = "DeviceProfile"

/**
 * The recursive JSON object merge: where both sides hold an object the merge
 * descends; every other combination (array/scalar over anything, object over
 * a scalar) replaces the base value with the overlay's.
 */
internal fun deepMergeJson(base: JsonObject, overlay: JsonObject): JsonObject {
    val merged = LinkedHashMap<String, JsonElement>(base)
    overlay.forEach { (key, value) ->
        val existing = merged[key]
        merged[key] = if (existing is JsonObject && value is JsonObject) {
            deepMergeJson(existing, value)
        } else {
            value
        }
    }
    return JsonObject(merged)
}
