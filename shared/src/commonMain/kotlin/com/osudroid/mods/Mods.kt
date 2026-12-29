@file:kotlin.jvm.JvmName("ModUtils")

package com.osudroid.mods

import com.osudroid.mods.implementations.ModApproachDifferent
import com.osudroid.mods.implementations.ModAutopilot
import com.osudroid.mods.implementations.ModAutoplay
import com.osudroid.mods.implementations.ModCustomSpeed
import com.osudroid.mods.implementations.ModDifficultyAdjust
import com.osudroid.mods.implementations.ModDoubleTime
import com.osudroid.mods.implementations.ModEasy
import com.osudroid.mods.implementations.ModFlashlight
import com.osudroid.mods.implementations.ModFreezeFrame
import com.osudroid.mods.implementations.ModHalfTime
import com.osudroid.mods.implementations.ModHardRock
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.mods.implementations.ModMirror
import com.osudroid.mods.implementations.ModMuted
import com.osudroid.mods.implementations.ModNightCore
import com.osudroid.mods.implementations.ModNoFail
import com.osudroid.mods.implementations.ModPerfect
import com.osudroid.mods.implementations.ModPrecise
import com.osudroid.mods.implementations.ModRandom
import com.osudroid.mods.implementations.ModReallyEasy
import com.osudroid.mods.implementations.ModRelax
import com.osudroid.mods.implementations.ModReplayV6
import com.osudroid.mods.implementations.ModScoreV2
import com.osudroid.mods.implementations.ModSmallCircle
import com.osudroid.mods.implementations.ModSuddenDeath
import com.osudroid.mods.implementations.ModSynesthesia
import com.osudroid.mods.implementations.ModTraceable
import com.osudroid.mods.implementations.ModWindDown
import com.osudroid.mods.implementations.ModWindUp
import com.osudroid.GameMode
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitwindows.DroidHitWindow
import com.osudroid.beatmaps.hitwindows.PreciseDroidHitWindow
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.mods.hooks.IModApplicableToDifficulty
import com.osudroid.mods.hooks.IModApplicableToDifficultyWithMods
import com.osudroid.mods.hooks.IModApplicableToTrackRate
import com.osudroid.mods.hooks.IModFacilitatesAdjustment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.jvm.JvmName
import kotlin.jvm.JvmOverloads
import kotlin.reflect.KClass

/**
 * Creates a new instance of each available [Mod] type.
 */
val modFactories: Map<KClass<out Mod>, () -> Mod> = linkedMapOf(
    ModApproachDifferent::class to { ModApproachDifferent() },
    ModAutoplay::class to { ModAutoplay() },
    ModAutopilot::class to { ModAutopilot() },
    ModCustomSpeed::class to { ModCustomSpeed() },
    ModDifficultyAdjust::class to { ModDifficultyAdjust() },
    ModDoubleTime::class to { ModDoubleTime() },
    ModEasy::class to { ModEasy() },
    ModFlashlight::class to { ModFlashlight() },
    ModFreezeFrame::class to { ModFreezeFrame() },
    ModHalfTime::class to { ModHalfTime() },
    ModHardRock::class to { ModHardRock() },
    ModHidden::class to { ModHidden() },
    ModMirror::class to { ModMirror() },
    ModMuted::class to { ModMuted() },
    ModNightCore::class to { ModNightCore() },
    ModNoFail::class to { ModNoFail() },
    ModPerfect::class to { ModPerfect() },
    ModPrecise::class to { ModPrecise() },
    ModRandom::class to { ModRandom() },
    ModReallyEasy::class to { ModReallyEasy() },
    ModRelax::class to { ModRelax() },
    ModReplayV6::class to { ModReplayV6() },
    ModScoreV2::class to { ModScoreV2() },
    ModSmallCircle::class to { ModSmallCircle() },
    ModSuddenDeath::class to { ModSuddenDeath() },
    ModSynesthesia::class to { ModSynesthesia() },
    ModTraceable::class to { ModTraceable() },
    ModWindDown::class to { ModWindDown() },
    ModWindUp::class to { ModWindUp() }
)

/**
 * All available [Mod]s.
 */
val allModsInstances by lazy {
    modFactories.values.map { it() }.toTypedArray()
}

/**
 * Creates a new instance of this [Mod] type.
 *
 * @throws IllegalArgumentException If this type isn't one of the [modFactories].
 */
@Suppress("UNCHECKED_CAST")
fun <T : Mod> KClass<out T>.createModInstance(): T =
    requireNotNull(modFactories[this]) { "No factory for the mod type $simpleName." }() as T

/**
 * All [Mod] classes by their acronym.
 */
val allModsClassesByAcronym = allModsInstances.associateBy({ it.acronym }, { it::class })

/**
 * Serializes a list of [Mod]s into a list of [APIMod]s, contained within a JSON string.
 *
 * The result can be deserialized using [deserializeMods].
 *
 * @param includeNonUserPlayable Whether to include [Mod]s whose [Mod.isUserPlayable] is `false`. Defaults to `true`.
 * @param includeIrrelevantMods Whether to include [Mod]s whose [Mod.isRelevant] is `false`. Defaults to `false`.
 * @return The list of [APIMod]s as a JSON string.
 * @throws SerializationException If there is an error during serialization.
 */
@JvmOverloads
@Throws(SerializationException::class)
fun Iterable<Mod>.serialize(includeNonUserPlayable: Boolean = true, includeIrrelevantMods: Boolean = false) =
    Json.encodeToString(mapNotNull {
        if ((includeNonUserPlayable || it.isUserPlayable) && (includeIrrelevantMods || it.isRelevant)) it.toAPIMod() else null
    })

/**
 * Deserializes a list of [APIMod]s into their [Mod] counterparts from a JSON string received from [serialize].
 *
 * @param str The JSON string containing the list of [APIMod]s.
 * @return The deserialized [Mod]s in a [ModHashMap].
 * @throws SerializationException If there is an error during deserialization of [str].
 * @throws IllegalArgumentException If [str] is not a valid representation of a list of [APIMod]s.
 */
@Throws(SerializationException::class, IllegalArgumentException::class)
fun deserializeMods(str: String): ModHashMap {
    if (str.isEmpty()) {
        return ModHashMap()
    }

    val apiMods = Json.decodeFromString<List<APIMod>>(str)

    return ModHashMap(apiMods.mapNotNull { it.toMod() })
}

/**
 * Calculates the playback rate for the track with the selected [Mod]s at [time].
 *
 * This is a faster version that uses [Collection.indices] rather than [Iterable.iterator].
 *
 * @param time The time at which the playback rate is queried, in milliseconds. Defaults to 0.
 * @return The rate with [Mod]s.
 */
@JvmOverloads
fun List<Mod>.calculateRate(time: Double = 0.0): Float {
    var rate = 1f

    for (i in indices) {
        val mod = this[i]

        if (mod is IModApplicableToTrackRate) {
            rate = mod.applyToRate(time, rate)
        }
    }

    return rate
}

/**
 * Calculates the playback rate for the track with the selected [IModApplicableToTrackRate]s at [time].
 *
 * This is a faster version that uses [Collection.indices] rather than [Iterable.iterator].
 *
 * @param time The time at which the playback rate is queried, in milliseconds. Defaults to 0.
 * @return The rate with [IModApplicableToTrackRate]s.
 */
@JvmOverloads
@JvmName("calculateRateWithTrackRateMods")
fun List<IModApplicableToTrackRate>.calculateRate(time: Double = 0.0): Float {
    var rate = 1f

    for (i in indices) {
        val mod = this[i]

        rate = mod.applyToRate(time, rate)
    }

    return rate
}

/**
 * Calculates the playback rate for the track with the selected [Mod]s at [time].
 *
 * @param time The time at which the playback rate is queried, in milliseconds. Defaults to 0.
 * @return The rate with [Mod]s.
 */
@JvmOverloads
fun Iterable<Mod>.calculateRate(time: Double = 0.0) = fold(1f) { rate, mod ->
    (mod as? IModApplicableToTrackRate)?.applyToRate(time, rate) ?: rate
}

/**
 * Calculates the playback rate for the track with the selected [IModApplicableToTrackRate]s at [time].
 *
 * @param time The time at which the playback rate is queried, in milliseconds. Defaults to 0.
 * @return The rate with [IModApplicableToTrackRate]s.
 */
@JvmOverloads
@JvmName("calculateRateWithTrackRateMods")
fun Iterable<IModApplicableToTrackRate>.calculateRate(time: Double = 0.0) = fold(1f) { rate, mod ->
    mod.applyToRate(time, rate)
}

/**
 * Determines whether this [Mod] is an instance of the given [Mod] types.
 *
 * @param types The [Mod] types to check this [Mod] against.
 * @return `true` if this [Mod] is an instance of any of [types], `false` otherwise.
 */
fun Mod.isInstanceOfAny(vararg types: KClass<out Mod>) = types.any { it.isInstance(this) }

/**
 * Applies the selected [Mod]s to this [BeatmapDifficulty].
 *
 * @param mode The [GameMode] to apply the [Mod]s for.
 * @param mods The selected [Mod]s.
 * @param withRateChange Whether to apply rate changes to the [BeatmapDifficulty].
 */
@JvmOverloads
@JvmName("applyModsToBeatmapDifficulty")
fun BeatmapDifficulty.applyMods(
    mode: GameMode,
    mods: Iterable<Mod>,
    withRateChange: Boolean = false,
    scope: CoroutineScope? = null
) {
    val adjustmentMods = mods.filterIsInstance<IModFacilitatesAdjustment>()

    for (mod in mods) {
        scope?.ensureActive()

        if (mod is IModApplicableToDifficulty) {
            mod.applyToDifficulty(mode, this, adjustmentMods)
        }
    }

    for (mod in mods) {
        scope?.ensureActive()

        if (mod is IModApplicableToDifficultyWithMods) {
            mod.applyToDifficulty(mode, this, mods)
        }
    }

    if (!withRateChange) {
        return
    }

    // Apply rate adjustments
    val trackRate = mods.calculateRate(Double.POSITIVE_INFINITY)

    val preempt = BeatmapDifficulty.difficultyRange(
        ar.toDouble(), HitObject.PREEMPT_MAX, HitObject.PREEMPT_MID, HitObject.PREEMPT_MIN
    ) / trackRate

    ar = BeatmapDifficulty.inverseDifficultyRange(
        preempt, HitObject.PREEMPT_MAX, HitObject.PREEMPT_MID, HitObject.PREEMPT_MIN
    ).toFloat()

    val isPreciseMod = mods.any { it is ModPrecise }
    val hitWindow = if (isPreciseMod) PreciseDroidHitWindow(od) else DroidHitWindow(od)
    val greatWindow = hitWindow.greatWindow / trackRate

    od =
        if (isPreciseMod) PreciseDroidHitWindow.hitWindow300ToOverallDifficulty(greatWindow).toFloat()
        else DroidHitWindow.hitWindow300ToOverallDifficulty(greatWindow).toFloat()
}
