package com.osudroid.game.session

import com.osudroid.difficulty.BeatmapDifficultyCalculator
import com.osudroid.difficulty.attributes.DifficultyAttributes
import com.osudroid.difficulty.attributes.DroidPerformanceAttributes
import com.osudroid.difficulty.attributes.StandardPerformanceAttributes
import com.osudroid.difficulty.attributes.TimedDifficultyAttributes
import com.osudroid.difficulty.calculator.DroidPerformanceCalculationParameters
import com.osudroid.difficulty.calculator.PerformanceCalculationParameters
import com.osudroid.difficulty.calculator.StandardPerformanceCalculationParameters
import com.osudroid.game.loading.TimedDifficulty
import com.osudroid.scoring.Statistic
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.skinning.OsuSkin
import com.osudroid.ui.v2.hud.HUDElements
import com.reco1l.verktex.settings.Settings
import ru.nsu.ccfit.zuev.osu.DifficultyAlgorithm

/**
 * The performance of an attempt as it's played, shown by the HUD's pp counter: calculated after each judgement from
 * the difficulty of the beatmap up to the object judged, with the algorithm of the settings.
 *
 * @param timedDifficulty The difficulty at each object, which may still be calculated while playing.
 * @param isHUDEditor Whether the attempt is played in the HUD editor, which shows the pp counter to be placed.
 */
class LivePerformance(private val timedDifficulty: TimedDifficulty, isHUDEditor: Boolean) {

    // The performance at an object, null when the pp counter isn't shown: nothing is calculated then.
    private val calculator: ((objectId: Int, stat: Statistic) -> Double)? =
        if (isHUDEditor || isCounterInSkin) createCalculator() else null

    private val isCounterInSkin: Boolean
        get() = OsuSkin.current.hud.hasElement(HUDElements.pp_counter.name)

    /**
     * Sets the pp of [stat] to the performance after the object [objectId], when the pp counter is shown.
     *
     * @param isHUDEditor Whether the HUD editor is shown, which shows the pp counter.
     */
    fun update(objectId: Int, stat: Statistic, isHUDEditor: Boolean) {
        if (Settings[OsuSettings.HideInGameUI] || !isHUDEditor && !isCounterInSkin) {
            return
        }

        stat.pp = calculator?.invoke(objectId, stat) ?: 0.0
    }

    private fun createCalculator(): (Int, Statistic) -> Double = when (OsuSettings.difficultyAlgorithm) {
        DifficultyAlgorithm.droid -> droidCalculator()
        DifficultyAlgorithm.standard -> standardCalculator()
    }

    private fun droidCalculator(): (Int, Statistic) -> Double {
        val parameters = DroidPerformanceCalculationParameters()
        val performance = DroidPerformanceAttributes()

        return { objectId, stat ->
            calculate(timedDifficulty.droid, objectId, stat, parameters) {
                BeatmapDifficultyCalculator.calculateDroidPerformance(it, parameters, performance).total
            }
        }
    }

    private fun standardCalculator(): (Int, Statistic) -> Double {
        val parameters = StandardPerformanceCalculationParameters()
        val performance = StandardPerformanceAttributes()

        return { objectId, stat ->
            calculate(timedDifficulty.standard, objectId, stat, parameters) {
                BeatmapDifficultyCalculator.calculateStandardPerformance(it, parameters, performance).total
            }
        }
    }

    // The performance after the object [objectId] of the difficulty [timedAttributes], 0 while it isn't calculated.
    private inline fun <T : DifficultyAttributes> calculate(
        timedAttributes: Array<TimedDifficultyAttributes<T>>?,
        objectId: Int,
        stat: Statistic,
        parameters: PerformanceCalculationParameters,
        performanceOf: (T) -> Double
    ): Double {
        if (timedAttributes == null || objectId !in timedAttributes.indices) {
            return 0.0
        }

        val attributes = timedAttributes[objectId]
        parameters.populate(stat, attributes.sliderCount, attributes.sliderTickCount, attributes.sliderRepeatCount)

        return performanceOf(attributes.attributes)
    }
}
