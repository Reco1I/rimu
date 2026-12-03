package com.osudroid.difficulty

import com.osudroid.GameMode
import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.DroidPlayableBeatmap
import com.osudroid.beatmaps.IBeatmap
import com.osudroid.beatmaps.StandardPlayableBeatmap
import com.osudroid.difficulty.attributes.*
import com.osudroid.difficulty.calculator.*
import com.osudroid.mods.Mod
import com.osudroid.replay.analysis.SliderCheeseChecker
import com.osudroid.replay.analysis.ThreeFingerChecker
import com.osudroid.replay.analysis.createCursorGroups
import com.osudroid.scoring.ScoreInfo
import com.osudroid.utils.LRUCache
import com.osudroid.utils.ModHashMap
import com.osudroid.game.replay.HitObjectResult
import kotlinx.coroutines.CoroutineScope
import com.osudroid.replay.Replay
import kotlin.jvm.JvmName
import kotlin.jvm.JvmOverloads
import kotlin.jvm.JvmStatic

private val droidDifficultyCalculator = DroidDifficultyCalculator()
private val standardDifficultyCalculator = StandardDifficultyCalculator()

private var droidPerformanceCalculator: DroidPerformanceCalculator? = null
private var standardPerformanceCalculator: StandardPerformanceCalculator? = null

/**
 * A helper class for operations relating to difficulty and performance calculation.
 */
object BeatmapDifficultyCalculator {
    /**
     * Cache of difficulty calculations, mapped by MD5 hash of a beatmap.
     */
    private val difficultyCacheManager = LRUCache<String, BeatmapDifficultyCacheManager>(10)

    /**
     * Constructs a [DroidPerformanceCalculationParameters] from an [IBeatmap] and [ScoreInfo].
     *
     * @param beatmap The [IBeatmap] to construct the [DroidPerformanceCalculationParameters] from.
     * @param stat The [ScoreInfo] to construct the [DroidPerformanceCalculationParameters] from.
     * @return The [DroidPerformanceCalculationParameters] representing the [ScoreInfo],
     * `null` if the [ScoreInfo] instance is `null`.
     */
    @JvmStatic
    fun constructDroidPerformanceParameters(beatmap: IBeatmap, stat: ScoreInfo?) = stat?.run {
        DroidPerformanceCalculationParameters().also {
            it.populate(beatmap, this)
        }
    }

    /**
     * Constructs a [StandardPerformanceCalculationParameters] from an [IBeatmap] and [ScoreInfo].
     *
     * @param beatmap The [IBeatmap] to construct the [StandardPerformanceCalculationParameters] from.
     * @param stat The [ScoreInfo] to construct the [StandardPerformanceCalculationParameters] from.
     * @return The [StandardPerformanceCalculationParameters] representing the [ScoreInfo],
     * `null` if the [ScoreInfo] instance is `null`.
     */
    @JvmStatic
    fun constructStandardPerformanceParameters(beatmap: IBeatmap, stat: ScoreInfo?) = stat?.run {
        StandardPerformanceCalculationParameters().also {
            it.populate(beatmap, this)
        }
    }

    /**
     * Calculates the difficulty of a [Beatmap] with specific [Mod]s.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param mods The [Mod]s to apply to the [Beatmap].
     * @param scope The [CoroutineScope] to use for coroutines.
     * @return A structure describing the osu!droid difficulty of the [Beatmap] relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    fun calculateDroidDifficulty(beatmap: Beatmap, mods: Iterable<Mod>? = null, scope: CoroutineScope? = null) =
        difficultyCacheManager[beatmap.md5]?.getDroidDifficultyCache(mods, false) ?:
        droidDifficultyCalculator.calculate(beatmap, mods, scope).also { addCache(beatmap, it, false) }

    /**
     * Calculates the difficulty of a [Beatmap] with specific [Mod]s. The result of this calculation can be used in
     * replay-based performance calculations.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param mods The [Mod]s to apply to the [Beatmap].
     * @param scope The [CoroutineScope] to use for coroutines.
     * @return A structure describing the osu!droid difficulty of the [Beatmap] relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    fun calculateDroidDifficultyForReplay(beatmap: Beatmap, mods: Iterable<Mod>? = null, scope: CoroutineScope? = null) =
        difficultyCacheManager[beatmap.md5]?.getDroidDifficultyCache(mods, true) ?:
        droidDifficultyCalculator.calculate(beatmap, mods, scope).also { addCache(beatmap, it, true) }

    /**
     * Calculates the difficulty of a [DroidPlayableBeatmap]. The result of this calculation can be used in
     * replay-based performance calculations.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param playableBeatmap The [DroidPlayableBeatmap] to calculate.
     * @param scope The [CoroutineScope] to use for coroutines.
     * @return A structure describing the osu!droid difficulty of the [DroidPlayableBeatmap].
     */
    @JvmStatic
    @JvmOverloads
    fun calculateDroidDifficultyForReplay(beatmap: Beatmap, playableBeatmap: DroidPlayableBeatmap, scope: CoroutineScope? = null) =
        difficultyCacheManager[playableBeatmap.md5]?.getDroidDifficultyCache(playableBeatmap.mods.values, true) ?:
        droidDifficultyCalculator.calculate(beatmap, playableBeatmap, scope).also { addCache(playableBeatmap, it, true) }

    /**
     * Calculates the difficulty of a [Beatmap] with specific [Mod]s, returning a set of [TimedDifficultyAttributes]
     * representing the difficulty of the [Beatmap] at any relevant time.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param mods The [Mod]s to apply to the [Beatmap].
     * @param scope The [CoroutineScope] to use for coroutines.
     * @return A set of [TimedDifficultyAttributes] describing the difficulty of
     * the [Beatmap] at any relevant time relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    fun calculateDroidTimedDifficulty(beatmap: Beatmap, mods: Iterable<Mod>? = null, scope: CoroutineScope? = null) =
        difficultyCacheManager[beatmap.md5]?.getDroidTimedDifficultyCache(mods) ?:
        droidDifficultyCalculator.calculateTimed(beatmap, mods, scope).also { addCache(beatmap, it) }

    /**
     * Calculates the difficulty of a [DroidPlayableBeatmap], returning a set of [TimedDifficultyAttributes]
     * representing the difficulty of the [DroidPlayableBeatmap] at any relevant time.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param playableBeatmap The [DroidPlayableBeatmap] to calculate.
     * @param scope The [CoroutineScope] to use for coroutines.
     * @return A set of [TimedDifficultyAttributes] describing the difficulty of the [DroidPlayableBeatmap]
     * at any relevant time.
     */
    @JvmStatic
    @JvmOverloads
    fun calculateDroidTimedDifficulty(beatmap: Beatmap, playableBeatmap: DroidPlayableBeatmap, scope: CoroutineScope? = null) =
        difficultyCacheManager[playableBeatmap.md5]?.getDroidTimedDifficultyCache(playableBeatmap.mods.values) ?:
        droidDifficultyCalculator.calculateTimed(beatmap, playableBeatmap, scope).also { addCache(playableBeatmap, it) }

    /**
     * Calculates the difficulty of a [Beatmap] with specific [Mod]s.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param mods The [Mod]s to apply to the [Beatmap].
     * @return A structure describing the osu!standard difficulty of the [Beatmap] relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    fun calculateStandardDifficulty(beatmap: Beatmap, mods: Iterable<Mod>? = null, scope: CoroutineScope? = null) =
        difficultyCacheManager[beatmap.md5]?.getStandardDifficultyCache(mods) ?:
        standardDifficultyCalculator.calculate(beatmap, mods, scope).also { addCache(beatmap, it) }

    /**
     * Calculates the difficulty of a [StandardPlayableBeatmap].
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param playableBeatmap The [StandardPlayableBeatmap] to calculate.
     * @param scope The [CoroutineScope] to use for coroutines.
     * @return A structure describing the osu!standard difficulty of the [StandardPlayableBeatmap].
     */
    @JvmStatic
    @JvmOverloads
    fun calculateStandardDifficulty(beatmap: Beatmap, playableBeatmap: StandardPlayableBeatmap, scope: CoroutineScope? = null) =
        difficultyCacheManager[playableBeatmap.md5]?.getStandardDifficultyCache(playableBeatmap.mods.values) ?:
        standardDifficultyCalculator.calculate(beatmap, playableBeatmap, scope).also { addCache(playableBeatmap, it) }

    /**
     * Calculates the difficulty of a [Beatmap] with specific [Mod]s, returning a set of [TimedDifficultyAttributes]
     * representing the difficulty of the [Beatmap] at any relevant time.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param mods The [Mod]s to apply to the [Beatmap].
     * @param scope The [CoroutineScope] to use for coroutines.
     * @return A set of [TimedDifficultyAttributes] describing the difficulty of
     * the [Beatmap] at any relevant time relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    fun calculateStandardTimedDifficulty(beatmap: Beatmap, mods: Iterable<Mod>? = null, scope: CoroutineScope? = null) =
        calculateStandardTimedDifficulty(beatmap, beatmap.createStandardPlayableBeatmap(mods, scope), scope)

    /**
     * Calculates the difficulty of a [StandardPlayableBeatmap], returning a set of [TimedDifficultyAttributes]
     * representing the difficulty of the [StandardPlayableBeatmap] at any relevant time.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param playableBeatmap The [StandardPlayableBeatmap] to calculate.
     * @param scope The [CoroutineScope] to use for coroutines.
     * @return A set of [TimedDifficultyAttributes] describing the difficulty of the [StandardPlayableBeatmap]
     * at any relevant time.
     */
    @JvmStatic
    @JvmOverloads
    fun calculateStandardTimedDifficulty(beatmap: Beatmap, playableBeatmap: StandardPlayableBeatmap, scope: CoroutineScope? = null) =
        difficultyCacheManager[playableBeatmap.md5]?.getStandardTimedDifficultyCache(playableBeatmap.mods.values) ?:
        standardDifficultyCalculator.calculateTimed(beatmap, playableBeatmap, scope).also { addCache(playableBeatmap, it) }

    /**
     * Calculates the performance of a [DroidDifficultyAttributes].
     *
     * @param beatmap The [IBeatmap] associated with the [DroidDifficultyAttributes].
     * @param attributes The [DroidDifficultyAttributes] to calculate.
     * @param stat The [ScoreInfo] to calculate for.
     * @param perfAttributes The [DroidPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [DroidPerformanceAttributes] relating to the [ScoreInfo].
     */
    @JvmStatic
    @JvmOverloads
    fun calculateDroidPerformance(
        beatmap: IBeatmap,
        attributes: DroidDifficultyAttributes,
        stat: ScoreInfo,
        perfAttributes: DroidPerformanceAttributes? = null
    ) = calculateDroidPerformance(attributes, constructDroidPerformanceParameters(beatmap, stat), perfAttributes)

    /**
     * Calculates the performance of a [DroidDifficultyAttributes].
     *
     * @param attributes The [DroidDifficultyAttributes] to calculate.
     * @param parameters The parameters of the calculation. Can be `null`.
     * @param perfAttributes The [DroidPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [DroidPerformanceAttributes] relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    fun calculateDroidPerformance(
        attributes: DroidDifficultyAttributes,
        parameters: DroidPerformanceCalculationParameters? = null,
        perfAttributes: DroidPerformanceAttributes? = null
    ): DroidPerformanceAttributes {
        val calculator = droidPerformanceCalculator ?: DroidPerformanceCalculator(attributes).also {
            droidPerformanceCalculator = it
        }

        calculator.attributes = attributes

        return calculator.calculate(parameters, perfAttributes)
    }

    /**
     * Calculates the performance of a [DroidDifficultyAttributes] and applies necessary adjustments to
     * the performance value using replay data.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param attributes The [DroidDifficultyAttributes] of the [Beatmap].
     * @param replay The [Replay] to calculate for, whose frames the penalties check.
     * @param results How each object was hit: the play's own judgements, or its replay's, simulated (see
     * [com.osudroid.game.replay.ReplaySimulator]).
     * @param stat The [ScoreInfo] to calculate for.
     * @param perfAttributes The [DroidPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [DroidPerformanceAttributes] relating to the [ScoreInfo].
     */
    @JvmStatic
    @JvmOverloads
    @JvmName("calculateDroidPerformanceWithStat")
    fun calculateDroidPerformance(
        beatmap: Beatmap,
        attributes: DroidDifficultyAttributes,
        replay: Replay,
        results: Array<HitObjectResult>,
        stat: ScoreInfo? = null,
        perfAttributes: DroidPerformanceAttributes? = null
    ) = calculateDroidPerformance(
        beatmap, attributes, replay, results, constructDroidPerformanceParameters(beatmap, stat), perfAttributes
    )

    /**
     * Calculates the performance of a [DroidDifficultyAttributes] and applies necessary adjustments to
     * the performance value using replay data.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param attributes The [DroidDifficultyAttributes] of the [Beatmap].
     * @param replay The [Replay] to calculate for, whose frames the penalties check.
     * @param results How each object was hit: the play's own judgements, or its replay's, simulated (see
     * [com.osudroid.game.replay.ReplaySimulator]).
     * @param parameters The parameters of the calculation. Can be `null`.
     * @param perfAttributes The [DroidPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [DroidPerformanceAttributes] relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    @JvmName("calculateDroidPerformanceWithParameters")
    fun calculateDroidPerformance(
        beatmap: Beatmap,
        attributes: DroidDifficultyAttributes,
        replay: Replay,
        results: Array<HitObjectResult>,
        parameters: DroidPerformanceCalculationParameters? = null,
        perfAttributes: DroidPerformanceAttributes? = null
    ) = calculateDroidPerformance(
            beatmap.createDroidPlayableBeatmap(attributes.mods),
            attributes, replay, results, parameters, perfAttributes
        )

    /**
     * Calculates the performance of a [DroidDifficultyAttributes] and applies necessary adjustments to
     * the performance value using replay data.
     *
     * @param beatmap The [DroidPlayableBeatmap] to calculate.
     * @param attributes The [DroidDifficultyAttributes] of the [DroidPlayableBeatmap].
     * @param replay The [Replay] to calculate for, whose frames the penalties check.
     * @param results How each object was hit: the play's own judgements, or its replay's, simulated (see
     * [com.osudroid.game.replay.ReplaySimulator]).
     * @param stat The [ScoreInfo] to calculate for.
     * @param perfAttributes The [DroidPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [DroidPerformanceAttributes] relating to the [ScoreInfo].
     */
    @JvmStatic
    @JvmOverloads
    @JvmName("calculateDroidPerformanceWithReplayStat")
    fun calculateDroidPerformance(
        beatmap: DroidPlayableBeatmap,
        attributes: DroidDifficultyAttributes,
        replay: Replay,
        results: Array<HitObjectResult>,
        stat: ScoreInfo? = null,
        perfAttributes: DroidPerformanceAttributes? = null
    ) = calculateDroidPerformance(beatmap, attributes, replay, results, constructDroidPerformanceParameters(beatmap, stat), perfAttributes)

    /**
     * Calculates the performance of a [DroidDifficultyAttributes] and applies necessary adjustments to
     * the performance value using replay data.
     *
     * @param beatmap The [DroidPlayableBeatmap] to calculate.
     * @param attributes The [DroidDifficultyAttributes] of the [DroidPlayableBeatmap].
     * @param replay The [Replay] to calculate for, whose frames the penalties check.
     * @param results How each object was hit: the play's own judgements, or its replay's, simulated (see
     * [com.osudroid.game.replay.ReplaySimulator]).
     * @param parameters The parameters of the calculation. Can be `null`.
     * @param perfAttributes The [DroidPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [DroidPerformanceAttributes] relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    @JvmName("calculateDroidPerformanceWithReplayParameters")
    fun calculateDroidPerformance(
        beatmap: DroidPlayableBeatmap,
        attributes: DroidDifficultyAttributes,
        replay: Replay,
        results: Array<HitObjectResult>,
        parameters: DroidPerformanceCalculationParameters? = null,
        perfAttributes: DroidPerformanceAttributes? = null
    ): DroidPerformanceAttributes {
        val actualParameters =
            (parameters ?: DroidPerformanceCalculationParameters()).also {
                val cursorGroups = createCursorGroups(replay.cursorMoves)

                it.tapPenalty = ThreeFingerChecker(beatmap, attributes, cursorGroups, results).calculatePenalty()
                it.sliderCheesePenalty = SliderCheeseChecker(beatmap, attributes, cursorGroups, results).calculatePenalty()
                it.populateNestedSliderObjectParameters(beatmap, results)
            }

        val calculator = droidPerformanceCalculator ?: DroidPerformanceCalculator(attributes).also {
            droidPerformanceCalculator = it
        }

        calculator.attributes = attributes

        return calculator.calculate(actualParameters, perfAttributes)
    }

    /**
     * Calculates the performance of a [StandardDifficultyAttributes].
     *
     * @param beatmap The [IBeatmap] associated with the [StandardDifficultyAttributes].
     * @param attributes The [StandardDifficultyAttributes] to calculate.
     * @param stat The [ScoreInfo] to calculate for.
     * @param perfAttributes The [StandardPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [StandardPerformanceAttributes] relating to the [ScoreInfo].
     */
    @JvmStatic
    @JvmOverloads
    fun calculateStandardPerformance(
        beatmap: IBeatmap, attributes: StandardDifficultyAttributes, stat: ScoreInfo, perfAttributes: StandardPerformanceAttributes? = null
    ) = calculateStandardPerformance(attributes, constructStandardPerformanceParameters(beatmap, stat), perfAttributes)

    /**
     * Calculates the performance of a [StandardDifficultyAttributes].
     *
     * @param attributes The [StandardDifficultyAttributes] to calculate.
     * @param parameters The parameters of the calculation. Can be `null`.
     * @param perfAttributes The [StandardPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [StandardPerformanceAttributes] relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    fun calculateStandardPerformance(
        attributes: StandardDifficultyAttributes,
        parameters: StandardPerformanceCalculationParameters? = null,
        perfAttributes: StandardPerformanceAttributes? = null
    ): StandardPerformanceAttributes {
        val calculator = standardPerformanceCalculator ?: StandardPerformanceCalculator(attributes).also {
            standardPerformanceCalculator = it
        }

        calculator.attributes = attributes

        return calculator.calculate(parameters, perfAttributes)
    }

    /**
     * Calculates the performance of a [StandardDifficultyAttributes] and applies necessary adjustments to
     * the performance value using replay data.
     *
     * @param beatmap The [StandardPlayableBeatmap] to calculate.
     * @param attributes The [StandardDifficultyAttributes] of the [Beatmap].
     * @param results How each object was hit: the play's own judgements, or its replay's, simulated (see
     * [com.osudroid.game.replay.ReplaySimulator]).
     * @param stat The [ScoreInfo] to calculate for.
     * @param perfAttributes The [StandardPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [StandardPerformanceAttributes] relating to the [ScoreInfo].
     */
    @JvmStatic
    @JvmOverloads
    @JvmName("calculateStandardPerformanceWithReplayStat")
    fun calculateStandardPerformance(
        beatmap: StandardPlayableBeatmap,
        attributes: StandardDifficultyAttributes,
        results: Array<HitObjectResult>,
        stat: ScoreInfo? = null,
        perfAttributes: StandardPerformanceAttributes? = null
    ) = calculateStandardPerformance(
        beatmap, attributes, results, constructStandardPerformanceParameters(beatmap, stat), perfAttributes
    )

    /**
     * Calculates the performance of a [StandardDifficultyAttributes] and applies necessary adjustments to
     * the performance value using replay data.
     *
     * @param beatmap The [Beatmap] to calculate.
     * @param attributes The [StandardDifficultyAttributes] of the [Beatmap].
     * @param results How each object was hit: the play's own judgements, or its replay's, simulated (see
     * [com.osudroid.game.replay.ReplaySimulator]).
     * @param parameters The parameters of the calculation. Can be `null`.
     * @param perfAttributes The [StandardPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [StandardPerformanceAttributes] relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    @JvmName("calculateStandardPerformanceWithParameters")
    fun calculateStandardPerformance(
        beatmap: Beatmap,
        attributes: StandardDifficultyAttributes,
        results: Array<HitObjectResult>,
        parameters: StandardPerformanceCalculationParameters? = null,
        perfAttributes: StandardPerformanceAttributes? = null
    ) = calculateStandardPerformance(
            beatmap.createStandardPlayableBeatmap(attributes.mods),
            attributes, results, parameters, perfAttributes
        )

    /**
     * Calculates the performance of a [StandardDifficultyAttributes] and applies necessary adjustments to
     * the performance value using replay data.
     *
     * @param beatmap The [StandardPlayableBeatmap] to calculate.
     * @param attributes The [StandardDifficultyAttributes] of the [StandardPlayableBeatmap].
     * @param results How each object was hit: the play's own judgements, or its replay's, simulated (see
     * [com.osudroid.game.replay.ReplaySimulator]).
     * @param parameters The parameters of the calculation. Can be `null`.
     * @param perfAttributes The [StandardPerformanceAttributes] to populate. This can be used to avoid extra allocations.
     * @return A [StandardPerformanceAttributes] relating to the calculation parameters.
     */
    @JvmStatic
    @JvmOverloads
    @JvmName("calculateStandardPerformanceWithReplayParameters")
    fun calculateStandardPerformance(
        beatmap: StandardPlayableBeatmap,
        attributes: StandardDifficultyAttributes,
        results: Array<HitObjectResult>,
        parameters: StandardPerformanceCalculationParameters? = null,
        perfAttributes: StandardPerformanceAttributes? = null
    ): StandardPerformanceAttributes {
        val actualParameters =
            (parameters ?: StandardPerformanceCalculationParameters()).also {
                it.populateNestedSliderObjectParameters(beatmap, results)
            }

        val calculator = standardPerformanceCalculator ?: StandardPerformanceCalculator(attributes).also {
            standardPerformanceCalculator = it
        }

        calculator.attributes = attributes

        return calculator.calculate(actualParameters, perfAttributes)
    }

    /**
     * Clears all entries from the difficulty cache.
     */
    @JvmStatic
    fun clearCache() = difficultyCacheManager.clear()

    /**
     * Adds a cache to the difficulty cache.
     *
     * @param beatmap The [IBeatmap] to cache.
     * @param attributes The [DifficultyAttributes] to cache.
     * @param forReplay Whether this cache is for replay-based calculations.
     */
    private fun addCache(beatmap: IBeatmap, attributes: DroidDifficultyAttributes, forReplay: Boolean) =
        difficultyCacheManager[beatmap.md5, { BeatmapDifficultyCacheManager() }].run { addCache(attributes, forReplay) }

    /**
     * Adds a cache to the difficulty cache.
     *
     * @param beatmap The [IBeatmap] to cache.
     * @param attributes The [DifficultyAttributes] to cache.
     */
    private fun addCache(beatmap: IBeatmap, attributes: StandardDifficultyAttributes) =
        difficultyCacheManager[beatmap.md5, { BeatmapDifficultyCacheManager() }].run { addCache(attributes) }

    /**
     * Adds a cache to the difficulty cache.
     *
     * @param beatmap The [IBeatmap] to cache.
     * @param attributes The [TimedDifficultyAttributes] to cache.
     */
    @JvmName("addDroidTimedCache")
    private fun addCache(
        beatmap: IBeatmap,
        attributes: Array<TimedDifficultyAttributes<DroidDifficultyAttributes>>
    ) =
        // Allow a maximum of 5 minutes of living cache.
        difficultyCacheManager[beatmap.md5, { BeatmapDifficultyCacheManager() }].run { addCache(attributes) }

    /**
     * Adds a cache to the difficulty cache.
     *
     * @param beatmap The [IBeatmap] to cache.
     * @param attributes The [TimedDifficultyAttributes] to cache.
     */
    @JvmName("addStandardTimedCache")
    private fun addCache(
        beatmap: IBeatmap,
        attributes: Array<TimedDifficultyAttributes<StandardDifficultyAttributes>>
    ) =
        // Allow a maximum of 5 minutes of living cache.
        difficultyCacheManager[beatmap.md5, { BeatmapDifficultyCacheManager() }].run { addCache(attributes) }
}

/**
 * A cache holder for a [Beatmap].
 */
private class BeatmapDifficultyCacheManager {
    private val droidAttributeCache =
        LRUCache<Set<Mod>, BeatmapDifficultyCache<DroidDifficultyAttributes>>(5)
    private val droidTimedAttributeCache =
        LRUCache<Set<Mod>, BeatmapDifficultyCache<Array<TimedDifficultyAttributes<DroidDifficultyAttributes>>>>(3)
    private val standardAttributeCache =
        LRUCache<Set<Mod>, BeatmapDifficultyCache<StandardDifficultyAttributes>>(5)
    private val standardTimedAttributeCache =
        LRUCache<Set<Mod>, BeatmapDifficultyCache<Array<TimedDifficultyAttributes<StandardDifficultyAttributes>>>>(3)

    /**
     * Adds a [DroidDifficultyAttributes] cache to this [BeatmapDifficultyCacheManager].
     *
     * @param attributes The [DroidDifficultyAttributes] to cache.
     * @param forReplay Whether this cache is for replay-based calculations.
     */
    fun addCache(attributes: DroidDifficultyAttributes, forReplay: Boolean) =
        addCache(attributes.mods, GameMode.Droid, attributes, droidAttributeCache, forReplay)

    /**
     * Adds a [StandardDifficultyAttributes] cache to this [BeatmapDifficultyCacheManager].
     *
     * @param attributes The [StandardDifficultyAttributes] to cache.
     */
    fun addCache(attributes: StandardDifficultyAttributes) =
        addCache(attributes.mods, GameMode.Standard, attributes, standardAttributeCache, false)

    /**
     * Adds a set of [TimedDifficultyAttributes] cache to this [BeatmapDifficultyCacheManager].
     *
     * @param attributes The set of [TimedDifficultyAttributes] to cache.
     */
    @JvmName("addDroidTimedCache")
    fun addCache(attributes: Array<TimedDifficultyAttributes<DroidDifficultyAttributes>>) =
        addCache(attributes.first().attributes.mods, GameMode.Droid, attributes, droidTimedAttributeCache, false)

    /**
     * Adds a set of [TimedDifficultyAttributes] cache to this [BeatmapDifficultyCacheManager].
     *
     * @param attributes The set of [TimedDifficultyAttributes] to cache.
     */
    @JvmName("addStandardTimedCache")
    fun addCache(attributes: Array<TimedDifficultyAttributes<StandardDifficultyAttributes>>) =
        addCache(attributes.first().attributes.mods, GameMode.Standard, attributes, standardTimedAttributeCache, false)

    /**
     * Retrieves the [DroidDifficultyAttributes] cache of a set of [Mod]s.
     *
     * @param mods The [Mod]s to retrieve.
     * @param forReplay Whether to retrieve a cache for replay-based calculations.
     * @return The [DroidDifficultyAttributes], `null` if not found.
     */
    fun getDroidDifficultyCache(mods: Iterable<Mod>?, forReplay: Boolean) = getCache(mods, GameMode.Droid, droidAttributeCache, forReplay)

    /**
     * Retrieves the [TimedDifficultyAttributes] cache of a set of [Mod]s.
     *
     * @param mods The [Mod]s to retrieve.
     * @return The [TimedDifficultyAttributes], `null` if not found.
     */
    fun getDroidTimedDifficultyCache(mods: Iterable<Mod>?) = getCache(mods, GameMode.Droid, droidTimedAttributeCache, false)

    /**
     * Retrieves the [StandardDifficultyAttributes] cache of a set of [Mod]s.
     *
     * @param mods The [Mod]s to retrieve.
     * @return The [StandardDifficultyAttributes], `null` if not found.
     */
    fun getStandardDifficultyCache(mods: Iterable<Mod>?) = getCache(mods, GameMode.Standard, standardAttributeCache, false)

    /**
     * Retrieves the [TimedDifficultyAttributes] cache of a set of [Mod]s.
     *
     * @param mods The [Mod]s to retrieve.
     * @return The [TimedDifficultyAttributes], `null` if not found.
     */
    fun getStandardTimedDifficultyCache(mods: Iterable<Mod>?) = getCache(mods, GameMode.Standard, standardTimedAttributeCache, false)

    /**
     * Whether this [BeatmapDifficultyCacheManager] does not hold any cache.
     */
    val isEmpty
        get() = droidAttributeCache.isEmpty() && droidTimedAttributeCache.isEmpty() &&
                standardAttributeCache.isEmpty() && standardTimedAttributeCache.isEmpty()

    /**
     * Adds a difficulty attributes cache to a cache map.
     *
     * @param mods The [ModHashMap] to cache for.
     * @param mode The [GameMode] to get for.
     * @param cache The difficulty attributes cache to add.
     * @param cacheMap The map to add the cache to.
     * @param forReplay Whether this cache is for replay-based calculations.
     */
    private fun <T> addCache(
        mods: Iterable<Mod>?, mode: GameMode, cache: T,
        cacheMap: MutableMap<Set<Mod>, BeatmapDifficultyCache<T>>,
        forReplay: Boolean
    ) {
        val existing = cacheMap[processMods(mods, mode)]

        if (!forReplay && existing != null && existing.forReplay) {
            // Do not overwrite a replay cache with a non-replay cache.
            return
        }

        cacheMap[processMods(mods, mode)] = BeatmapDifficultyCache(cache, forReplay)
    }

    /**
     * Gets the cache of difficulty attributes of a [ModHashMap].
     *
     * @param T The type of difficulty attributes to retrieve.
     * @param mods The [ModHashMap] to retrieve.
     * @param mode The [GameMode] to get for.
     * @param cacheMap The map containing the cache to lookup for.
     * @param forReplay Whether to retrieve a cache for replay-based calculations.
     * @return The difficulty attributes, `null` if not found.
     */
    private fun <T> getCache(
        mods: Iterable<Mod>?,
        mode: GameMode,
        cacheMap: MutableMap<Set<Mod>, BeatmapDifficultyCache<T>>,
        forReplay: Boolean
    ): T? {
        val cache = cacheMap[processMods(mods, mode)]

        if (forReplay && cache?.forReplay != true) {
            return null
        }

        return cache?.cache
    }

    /**
     * Processes and copies a set of [Mod]s for caching.
     *
     * @param mods The [Mod]s to process.
     * @param mode The [GameMode] to process for.
     * @return A new set of [Mod]s that can be used as a cache.
     */
    private fun processMods(mods: Iterable<Mod>?, mode: GameMode) = when (mode) {
        GameMode.Droid -> droidDifficultyCalculator.retainDifficultyAdjustmentMods(mods)
        GameMode.Standard -> standardDifficultyCalculator.retainDifficultyAdjustmentMods(mods)
    }
}

/**
 * Represents a beatmap difficulty cache.
 */
private data class BeatmapDifficultyCache<T>(
    /**
     * The cached data.
     */
    val cache: T,

    /**
     * Whether this cache is for replay-based calculations.
     */
    val forReplay: Boolean
)

operator fun <K : Any, V : Any> MutableMap<K, V>.get(
    key: K,
    fallback: () -> V
) = this[key] ?: fallback().also { this[key] = it }
