package com.osudroid.ui.hud.elements

import com.osudroid.ui.hud.HUDNumberText

import com.osudroid.ui.hud.HUDFont

import com.osudroid.ui.hud.HUDElementProperty

import com.reco1l.verktex.time.FrameClock

import com.osudroid.ui.hud.HUDElement
import com.osudroid.ui.hud.HUDElementSkinData
import com.reco1l.verktex.ui.text.TextAlign
import com.osudroid.utils.RollingFloatCounter
import com.osudroid.ui.hud.GameplayState
import com.reco1l.verktex.localization.formatString
import kotlin.math.roundToInt

class HUDAccuracyCounter : HUDElement() {

    override val properties
        get() = listOf(HUDFont.ScoreProperty)

    override fun onPropertyChanged(property: HUDElementProperty<*>) {
        if (property === HUDFont.ScoreProperty) {
            sprite.font = this[HUDFont.ScoreProperty]
        }
    }

    private val sprite = HUDNumberText(HUDFont.Score).apply {
        useFixedDigitWidth()

        measureText = "100.00%"
        text = "100.00%"
    }

    // In hundredths of a percent, as shown: 0.95 is 9500, 95.00%.
    private fun format(hundredths: Int) = formatString("%.2f%%", hundredths / 100f)

    // Formatted only when what's shown changes, not on every frame the counter rolls.
    private var value = 10000
        set(value) {
            if (field != value) {
                field = value
                sprite.text = format(value)
            }
        }

    private val counter = RollingFloatCounter(1f).apply { rollingDuration = 1f }

    init {
        +sprite
    }

    override fun setSkinData(data: HUDElementSkinData?) {
        super.setSkinData(data)

        sprite.textAlign = when {
            anchor.x < 0.5f -> TextAlign.Left
            anchor.x > 0.5f -> TextAlign.Right
            else -> TextAlign.Center
        }
    }

    override fun bindTo(game: GameplayState) {
        bindings.bind(game.scoreProcessor.accuracy) { counter.targetValue = it.newValue }
    }

    override fun onUpdate(clock: FrameClock) {
        counter.onUpdate(clock.elapsedFrameTime)

        value = (counter.currentValue * 10000f).roundToInt()

        super.onUpdate(clock)
    }
}