package com.osudroid.game.play.components

import com.osudroid.difficulty.BeatmapDifficultyCalculator
import com.osudroid.difficulty.attributes.DifficultyAttributes
import com.osudroid.difficulty.attributes.DroidPerformanceAttributes
import com.osudroid.difficulty.attributes.StandardPerformanceAttributes
import com.osudroid.difficulty.attributes.TimedDifficultyAttributes
import com.osudroid.difficulty.calculator.DroidPerformanceCalculationParameters
import com.osudroid.difficulty.calculator.PerformanceCalculationParameters
import com.osudroid.difficulty.calculator.StandardPerformanceCalculationParameters
import com.osudroid.game.loading.TimedDifficulty
import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.scoring.ScoreInfo
import com.reco1l.verktex.bindables.BindableDouble
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.config.OsuSkin
import com.osudroid.ui.hud.HUDElements
import com.reco1l.verktex.settings.Settings
import com.osudroid.difficulty.DifficultyAlgorithm

/**
 * The performance of an attempt as it's played, shown by the HUD's pp counter: calculated after each judgement from
 * the difficulty of the beatmap up to the object judged, with the algorithm of the settings.
 *
 * @param timedDifficulty The difficulty at each object, which may still be calculated while playing.
 */
class LivePerformance(private val timedDifficulty: TimedDifficulty) {

    // The performance at an object, made the first time the pp counter is shown: nothing is calculated before.
    private val calculator by lazy { createCalculator() }

    private val isCounterInSkin: Boolean
        get() = OsuSkin.current.hud.hasElement(HUDElements.pp_counter.name)

    /**
     * Sets [pp] to the performance of the score of [processor] after the object [objectId], when the pp counter is
     * shown.
     *
     * @param isEditingHUD Whether the HUD editor is open, which shows the pp counter.
     */
    fun update(objectId: Int, processor: ScoreProcessor, pp: BindableDouble, isEditingHUD: Boolean) {
        if (Settings[OsuSettings.HideInGameUI] || !isEditingHUD && !isCounterInSkin) {
            return
        }

        pp.value = calculator(objectId, processor.populateScore())
    }

    private fun createCalculator(): (Int, ScoreInfo) -> Double = when (OsuSettings.difficultyAlgorithm) {
        DifficultyAlgorithm.droid -> droidCalculator()
        DifficultyAlgorithm.standard -> standardCalculator()
    }

    private fun droidCalculator(): (Int, ScoreInfo) -> Double {
        val parameters = DroidPerformanceCalculationParameters()
        val performance = DroidPerformanceAttributes()

        return { objectId, stat ->
            calculate(timedDifficulty.droid, objectId, stat, parameters) {
                BeatmapDifficultyCalculator.calculateDroidPerformance(it, parameters, performance).total
            }
        }
    }

    private fun standardCalculator(): (Int, ScoreInfo) -> Double {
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
        stat: ScoreInfo,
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
