package com.raulshma.jellyplay.core.datastore.settings

import com.raulshma.jellyplay.core.datastore.appearance.AppearanceSlice
import com.raulshma.jellyplay.core.datastore.audio.AudioSlice
import com.raulshma.jellyplay.core.datastore.audiocache.AudioCacheSlice
import com.raulshma.jellyplay.core.datastore.audioeffects.AudioEffectsSlice
import com.raulshma.jellyplay.core.datastore.downloads.DownloadsSlice
import com.raulshma.jellyplay.core.datastore.engine.PlayerEngineSlice
import com.raulshma.jellyplay.core.datastore.experimental.ExperimentalSlice
import com.raulshma.jellyplay.core.datastore.home.HomeDiscoverySlice
import com.raulshma.jellyplay.core.datastore.library.LibrarySlice
import com.raulshma.jellyplay.core.datastore.navigation.NavigationSlice
import com.raulshma.jellyplay.core.datastore.network.NetworkOfflineSlice
import com.raulshma.jellyplay.core.datastore.notification.NotificationSlice
import com.raulshma.jellyplay.core.datastore.playback.PlaybackSlice
import com.raulshma.jellyplay.core.datastore.screensaver.ScreensaverSlice
import com.raulshma.jellyplay.core.datastore.security.SecuritySlice
import com.raulshma.jellyplay.core.datastore.subtitle.SubtitleSlice
import com.raulshma.jellyplay.core.datastore.syncplaycast.SyncPlayCastSlice
import com.raulshma.jellyplay.core.datastore.videoplayer.VideoPlayerSlice
import com.raulshma.jellyplay.core.datastore.volume.VolumeProfileSlice
import com.raulshma.jellyplay.core.model.InputPattern
import kotlinx.coroutines.flow.StateFlow
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import kotlin.reflect.KClass
import kotlin.reflect.KProperty1
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins each **projection lane**'s membership from its read model (ADR-0020).
 *
 * Every read-model type defaults all its fields (each lane seeds its
 * `stateIn` with `XPreferences()`), so an assembly that forgets one compiles,
 * passes every other test, and leaves the screen reading the seed value
 * forever. Nothing else looks at that gap: `DeclaredProjectionFieldsTest`
 * pins the shared field sets and the `<Domain>SpecDerivationTest`s pin key
 * identity — neither sees a lane.
 *
 * How: each row in [lanes] names a lane and repeats the assembly expression
 * that lane's combine ends in — the named call most lanes make, a chained
 * values holder, or (notification) the read-model property the slice itself
 * stores. The row runs it on two input sets built so every field
 * of every slice differs ([TwoPass]) — a read-model field then differs iff
 * the assembly fills it. A field that does not differ must be declared
 * [LaneRow.notCarried] with its reason; a stale exemption is as red as a
 * miss. Totality runs both ways: every non-static `StateFlow` on
 * [PreferenceProjections] has exactly one row, every row names a live lane.
 *
 * Reflection is test-only (the production no-reflection rule holds).
 *
 * Not caught (accepted in the ADR): a slice field no read model declares; a
 * lane re-pointed at another assembly without its row following; a
 * same-typed misroute (field `a` filled from `b`).
 */
class ProjectionLaneMembershipTest {

    /** One projection lane: the [StateFlow] property, its assembly, and the read-model fields it deliberately leaves at default. */
    private class LaneRow(
        val lane: KProperty1<PreferenceProjections, StateFlow<*>>,
        val notCarried: Map<String, String> = emptyMap(),
        val assemble: (Slices) -> Any,
    )

    /** One input set, keyed by slice class — `s[VideoPlayerSlice::class]` reads this set's instance. */
    private class Slices(private val byType: Map<Class<*>, Any>) {
        @Suppress("UNCHECKED_CAST") // the key IS the value's class — that is the point of the map
        operator fun <T : Any> get(type: KClass<T>): T = byType.getValue(type.java) as T
    }

    /** Every slice a lane reads. A row naming one missing here fails loudly on its first `s[...]`. */
    private val sliceClasses: List<KClass<*>> = listOf(
        AppearanceSlice::class,
        AudioSlice::class,
        AudioCacheSlice::class,
        AudioEffectsSlice::class,
        DownloadsSlice::class,
        PlayerEngineSlice::class,
        ExperimentalSlice::class,
        HomeDiscoverySlice::class,
        LibrarySlice::class,
        NavigationSlice::class,
        NetworkOfflineSlice::class,
        NotificationSlice::class,
        PlaybackSlice::class,
        ScreensaverSlice::class,
        SecuritySlice::class,
        SubtitleSlice::class,
        SyncPlayCastSlice::class,
        VideoPlayerSlice::class,
        VolumeProfileSlice::class,
    )

    /** The two input sets: index 0 and index 1 differ on every field of every slice. */
    private val passes: List<Slices> = (0..1).map { pass ->
        Slices(sliceClasses.associate { it.java to TwoPass.value(it.java, pass)!! })
    }

    // ── Membership ──────────────────────────────────────────────────────────

    @Test
    fun `every lane fills every read-model field, or declares the field not carried`() {
        val failures = lanes().flatMap { row ->
            val first = row.assemble(passes[0])
            val second = row.assemble(passes[1])
            val readModel = first.javaClass.simpleName
            val fields = instanceFields(first.javaClass)
            val carried = fields.filter { it.get(first) != it.get(second) }.map { it.name }.toSet()

            val leftAtDefault = fields.filter { it.name !in carried && it.name !in row.notCarried }.map {
                "${row.lane.name} leaves $readModel.${it.name} at its default — the screen reads the " +
                    "seed value forever. Fill it in the lane's assembly, or list it in notCarried with the reason."
            }
            val stale = row.notCarried.keys.filter { it in carried }.map {
                "${row.lane.name} carries $readModel.$it — drop the stale notCarried entry."
            }
            val unknown = row.notCarried.keys.filter { name -> fields.none { it.name == name } }.map {
                "${row.lane.name} exempts `$it`, which is not a field of $readModel."
            }
            leftAtDefault + stale + unknown
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    // ── Totality ────────────────────────────────────────────────────────────

    @Test
    fun `every lane has exactly one row and every row names a live lane`() {
        val live = PreferenceProjections::class.java.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && StateFlow::class.java.isAssignableFrom(it.type) }
            .map { it.name }
            .toSet()
        val rows = lanes().map { it.lane.name }

        assertEquals(
            emptySet(),
            live - rows.toSet(),
            "lanes without a row (a new lane is unpinned until it gets one)",
        )
        assertEquals(
            emptySet(),
            rows.toSet() - live,
            "rows naming no live lane",
        )
        assertEquals(
            emptyList(),
            rows.groupBy { it }.filterValues { it.size > 1 }.keys.toList(),
            "lanes with more than one row",
        )
    }

    // ── The inputs' own premise ─────────────────────────────────────────────

    @Test
    fun `the two input sets differ on every field of every slice`() {
        val same = sliceClasses.flatMap { slice ->
            instanceFields(slice.java)
                .filter { it.get(passes[0][slice]) == it.get(passes[1][slice]) }
                .map { "${slice.simpleName}.${it.name}" }
        }
        assertTrue(same.isEmpty(), "two-pass inputs collide on: $same")
    }

    // ── The rows, in PreferenceProjections declaration order ────────────────

    private fun lanes() = listOf(
        LaneRow(PreferenceProjections::videoPlayerPreferences) { s ->
            toVideoPlayerPreferences(
                s[PlaybackSlice::class],
                s[VideoPlayerSlice::class],
                s[AudioEffectsSlice::class],
                s[AppearanceSlice::class],
                s[SubtitleSlice::class],
                s[PlayerEngineSlice::class],
            )
        },
        LaneRow(PreferenceProjections::audioPlayerPreferences) { s ->
            audioSurfaceValues(s[AudioSlice::class], s[AudioEffectsSlice::class]).toAudioPlayerPreferences()
        },
        LaneRow(PreferenceProjections::subtitlePreferences) { s -> toSubtitlePreferences(s[SubtitleSlice::class]) },
        LaneRow(PreferenceProjections::securityPreferences) { s ->
            toSecurityPreferences(s[SecuritySlice::class], s[VideoPlayerSlice::class])
        },
        LaneRow(PreferenceProjections::downloadPreferences) { s ->
            toDownloadPreferences(s[DownloadsSlice::class], s[NetworkOfflineSlice::class])
        },
        LaneRow(PreferenceProjections::syncPlayPreferences) { s -> toSyncPlayPreferences(s[SyncPlayCastSlice::class]) },
        LaneRow(PreferenceProjections::appearancePreferences) { s ->
            appearanceCoreValues(s[AppearanceSlice::class], s[NavigationSlice::class], s[HomeDiscoverySlice::class], s[LibrarySlice::class])
                .toAppearancePreferences()
        },
        LaneRow(PreferenceProjections::notificationPreferences) { s -> s[NotificationSlice::class].notificationPreferences },
        LaneRow(PreferenceProjections::playbackPreferences) { s ->
            PlaybackCoreBundle(
                s[PlaybackSlice::class],
                s[VideoPlayerSlice::class],
                s[AudioEffectsSlice::class],
                s[SubtitleSlice::class],
                s[AudioSlice::class],
                s[PlayerEngineSlice::class],
                s[NetworkOfflineSlice::class],
            ).toPlaybackPreferences(s[SyncPlayCastSlice::class], s[VolumeProfileSlice::class])
        },
        // The playback hub's leaves (ADR-0020) — in lane order.
        LaneRow(PreferenceProjections::playbackBasicsPreferences) { s ->
            toPlaybackBasicsPreferences(s[PlaybackSlice::class], s[VideoPlayerSlice::class], s[VolumeProfileSlice::class])
        },
        LaneRow(PreferenceProjections::playbackControlsPreferences) { s ->
            toPlaybackControlsPreferences(s[VideoPlayerSlice::class])
        },
        LaneRow(PreferenceProjections::playbackPlayerChromePreferences) { s ->
            toPlaybackPlayerChromePreferences(s[VideoPlayerSlice::class])
        },
        LaneRow(PreferenceProjections::playbackVideoQualityPreferences) { s ->
            toPlaybackVideoQualityPreferences(
                s[PlaybackSlice::class],
                s[AudioEffectsSlice::class],
                s[AudioSlice::class],
                s[NetworkOfflineSlice::class],
            )
        },
        LaneRow(PreferenceProjections::playbackEnginePreferences) { s ->
            toPlaybackEnginePreferences(s[PlaybackSlice::class], s[VideoPlayerSlice::class], s[PlayerEngineSlice::class])
        },
        LaneRow(PreferenceProjections::playbackSegmentPreferences) { s ->
            toPlaybackSegmentPreferences(s[VideoPlayerSlice::class])
        },
        LaneRow(PreferenceProjections::playbackSyncPlayCastingPreferences) { s ->
            toPlaybackSyncPlayCastingPreferences(s[SyncPlayCastSlice::class])
        },
        LaneRow(PreferenceProjections::playbackLiveTvDvrPreferences) { s ->
            toPlaybackLiveTvDvrPreferences(s[SyncPlayCastSlice::class])
        },
        LaneRow(PreferenceProjections::audioPreferences) { s ->
            audioSurfaceValues(s[AudioSlice::class], s[AudioEffectsSlice::class])
                .toAudioPreferences(s[AudioCacheSlice::class], s[ExperimentalSlice::class])
        },
        LaneRow(PreferenceProjections::storagePreferences) { s ->
            toStoragePreferences(s[DownloadsSlice::class], s[NetworkOfflineSlice::class], s[PlaybackSlice::class])
        },
        LaneRow(PreferenceProjections::navigationCustomizationPreferences) { s ->
            toNavigationCustomizationPreferences(s[NavigationSlice::class])
        },
        LaneRow(PreferenceProjections::languagePreferences) { s ->
            toLanguagePreferences(s[SubtitleSlice::class], s[PlaybackSlice::class])
        },
        LaneRow(PreferenceProjections::experimentalPreferences) { s -> toExperimentalPreferences(s[ExperimentalSlice::class]) },
        LaneRow(PreferenceProjections::appearanceScreenPreferences) { s ->
            AppearanceScreenBundle(
                s[AppearanceSlice::class],
                s[NavigationSlice::class],
                s[HomeDiscoverySlice::class],
                s[LibrarySlice::class],
                s[ExperimentalSlice::class],
            ).let { g1 ->
                g1.appearanceCoreValues().toAppearanceScreenPreferences(
                    appearance = g1.appearance,
                    navigation = g1.navigation,
                    home = g1.home,
                    library = g1.library,
                    experimental = g1.experimental,
                    notification = s[NotificationSlice::class],
                )
            }
        },
        LaneRow(PreferenceProjections::homeScreenPreferences) { s -> toHomeScreenPreferences(s[HomeDiscoverySlice::class]) },
        LaneRow(PreferenceProjections::audioPlayerUiPreferences) { s ->
            toAudioPlayerUiPreferences(s[AudioSlice::class], s[AppearanceSlice::class])
        },
        LaneRow(PreferenceProjections::seerrDetailPreferences) { s ->
            toSeerrDetailPreferences(s[AppearanceSlice::class], s[VideoPlayerSlice::class])
        },
        LaneRow(PreferenceProjections::detailPreferences) { s ->
            toDetailPreferences(
                DetailScreenBundle(s[AppearanceSlice::class], s[VideoPlayerSlice::class], s[SubtitleSlice::class], s[ExperimentalSlice::class]),
                s[HomeDiscoverySlice::class],
                s[LibrarySlice::class],
            )
        },
        LaneRow(PreferenceProjections::onboardingPreferences) { s ->
            toOnboardingPreferences(
                OnboardingThemeHomeNavPlaybackBundle(
                    s[AppearanceSlice::class],
                    s[HomeDiscoverySlice::class],
                    s[NavigationSlice::class],
                    s[PlaybackSlice::class],
                ),
                OnboardingPlayerAudioSubSecurityDownloadsBundle(
                    s[VideoPlayerSlice::class],
                    s[AudioSlice::class],
                    s[SubtitleSlice::class],
                    s[SecuritySlice::class],
                    s[DownloadsSlice::class],
                ),
            )
        },
        LaneRow(PreferenceProjections::settingsScreenPreferences) { s ->
            toSettingsScreenPreferences(
                SettingsCoreBundle(s[AppearanceSlice::class], s[PlaybackSlice::class], s[AudioSlice::class], s[SubtitleSlice::class], s[SecuritySlice::class]),
                SettingsAuxBundle(s[ExperimentalSlice::class], s[NotificationSlice::class], s[ScreensaverSlice::class]),
            )
        },
        LaneRow(
            PreferenceProjections::mainPreferences,
            notCarried = mapOf(
                // Runtime-only state — no preference slice holds either; MainViewModel
                // merges both in off this lane (PinRateLimiter, the app runtime store).
                "onboardingCompleted" to "runtime-only, merged in by MainViewModel",
                "pinLockoutUntilEpochMs" to "runtime-only, merged in by MainViewModel",
            ),
        ) { s ->
            mainScreenPreferences(
                appearance = s[AppearanceSlice::class],
                security = s[SecuritySlice::class],
                home = s[HomeDiscoverySlice::class],
                navigation = s[NavigationSlice::class],
                experimental = s[ExperimentalSlice::class],
                networkOffline = s[NetworkOfflineSlice::class],
                playback = s[PlaybackSlice::class],
            )
        },
    )

    private fun instanceFields(type: Class<*>): List<Field> =
        type.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) }
            .sortedBy { it.name }
            .onEach { it.isAccessible = true }
}

/**
 * Builds two instances of a slice type whose every field differs — the inputs
 * that make "this read-model field differs" mean "the assembly fills it".
 *
 * Walks the primary constructor with Java reflection (no kotlin-reflect):
 * leaves take pass-dependent values, collections get one pass-dependent
 * element, nested data classes recurse. [overrides] is for the one shape the
 * walk cannot build blind — a sealed class has no constructor to reflect on.
 */
private object TwoPass {

    private val overrides: Map<Class<*>, (Int) -> Any> = mapOf(
        InputPattern::class.java to { pass -> if (pass == 0) InputPattern.Tap else InputPattern.LongPress },
    )

    private fun actual(t: Type): Type = (t as? WildcardType)?.upperBounds?.first() ?: t

    private fun leaf(type: Class<*>, pass: Int): Any = when (type) {
        Boolean::class.javaPrimitiveType, Boolean::class.javaObjectType -> pass == 1
        Int::class.javaPrimitiveType, Int::class.javaObjectType -> pass + 1
        Long::class.javaPrimitiveType, Long::class.javaObjectType -> (pass + 1).toLong()
        Float::class.javaPrimitiveType, Float::class.javaObjectType -> (pass + 1).toFloat()
        Double::class.javaPrimitiveType, Double::class.javaObjectType -> (pass + 1).toDouble()
        String::class.java -> if (pass == 0) "a" else "b"
        else -> error("no leaf value for $type")
    }

    private fun construct(type: Class<*>, pass: Int): Any {
        val ctors = type.declaredConstructors.filter { !it.isSynthetic }
        check(ctors.isNotEmpty()) { "no constructor for $type" }
        val ctor = ctors.maxBy { it.parameterCount }
        ctor.isAccessible = true
        val args = ctor.genericParameterTypes.map { value(it, pass) }
        return ctor.newInstance(*args.toTypedArray())
    }

    private fun collection(type: ParameterizedType, pass: Int): Any {
        val raw = type.rawType as Class<*>
        val args = type.actualTypeArguments.map { actual(it) }
        return when {
            List::class.java.isAssignableFrom(raw) -> listOf(value(args[0], pass))
            Set::class.java.isAssignableFrom(raw) -> setOf(value(args[0], pass))
            Map::class.java.isAssignableFrom(raw) -> mapOf(value(args[0], 0) to value(args[1], pass))
            else -> error("unsupported collection $raw")
        }
    }

    fun value(type: Type, pass: Int): Any? = when (type) {
        is ParameterizedType -> collection(type, pass)
        is Class<*> -> when {
            // Leaves first: `Modifier.isAbstract` is true of the primitive classes too.
            overrides.containsKey(type) -> overrides.getValue(type)(pass)
            type.isEnum -> type.enumConstants.let {
                check(it.size >= 2) { "single-constant enum ${type.simpleName} needs a TwoPass override" }
                it[pass]
            }
            type == String::class.java || type.isPrimitive || type.name.startsWith("java.lang.") -> leaf(type, pass)
            type.isInterface || Modifier.isAbstract(type.modifiers) -> error("not constructible: $type (needs a TwoPass override)")
            Collection::class.java.isAssignableFrom(type) || Map::class.java.isAssignableFrom(type) -> error("raw collection $type")
            else -> construct(type, pass)
        }
        else -> error("unsupported type $type")
    }
}
