package com.osudroid.ui.hud.elements

import com.osudroid.ui.hud.HUDNumberText

import com.osudroid.ui.hud.HUDFont

import com.osudroid.ui.hud.HUDElementProperty

import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.time.FrameClock

import com.osudroid.ui.hud.HUDElement
import com.osudroid.utils.RollingDoubleCounter
import com.osudroid.difficulty.DifficultyAlgorithm
import com.osudroid.ui.hud.GameplayState
import kotlin.math.roundToInt

class HUDPPCounter : HUDElement() {

    override val properties
        get() = listOf(HUDFont.ScoreProperty)

    override fun onPropertyChanged(property: HUDElementProperty<*>) {
        if (property === HUDFont.ScoreProperty) {
            sprite.font = this[HUDFont.ScoreProperty]
        }
    }

    override val name = "PP counter"

    private val sprite = HUDNumberText(HUDFont.Score)

    private var value = 0
        set(value) {
            if (field != value) {
                field = value
                updateText()
            }
        }

    private val counter = RollingDoubleCounter(0.0).apply { rollingDuration = 1f }

    init {
        +sprite
        updateText()
    }

    override fun bindTo(game: GameplayState) {
        // The NaN check here is necessary as calculations may result in NaN values, which should not be displayed.
        // This is not a foolproof solution, but is enough to prevent crashes from happening.
        // Until the source of the NaN values is found and fixed, this must remain in place.
        bindings.bind(game.performancePoints) { counter.targetValue = it.newValue.takeIf { pp -> !pp.isNaN() } ?: 0.0 }
    }

    override fun onUpdate(clock: FrameClock) {
        counter.onUpdate(clock.elapsedFrameTime)

        value = counter.currentValue.roundToInt()

        super.onUpdate(clock)
    }

    private fun updateText() {
        sprite.text = "${value}${if (OsuSettings.difficultyAlgorithm == DifficultyAlgorithm.droid) "dpp" else "pp"}"
    }
}