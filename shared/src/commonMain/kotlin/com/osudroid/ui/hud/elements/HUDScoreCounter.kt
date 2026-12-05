package com.osudroid.ui.hud.elements

import com.osudroid.ui.hud.HUDNumberText

import com.osudroid.ui.hud.HUDFont

import com.osudroid.ui.hud.HUDElementProperty

import com.reco1l.verktex.time.FrameClock

import com.osudroid.ui.hud.HUDElement
import com.osudroid.utils.RollingLongCounter
import com.osudroid.ui.hud.GameplayState
import com.osudroid.skinning.config.OsuSkin
import com.reco1l.verktex.localization.formatString

class HUDScoreCounter : HUDElement() {

    override val properties
        get() = listOf(HUDFont.ScoreProperty)

    override fun onPropertyChanged(property: HUDElementProperty<*>) {
        if (property === HUDFont.ScoreProperty) {
            sprite.font = this[HUDFont.ScoreProperty]
        }
    }

    private val sprite = HUDNumberText(HUDFont.Score)
    // Eight digits, padded with zeros.
    // Formatted on every frame the counter rolls, without formatString's parsing and boxing.
    private fun format(value: Long) = if (value < 0) formatString("%08d", value) else value.toString().padStart(8, '0')

    private var value = 0L
        set(value) {
            if (field != value) {
                field = value
                sprite.text = format(value)
            }
        }

    private val counter = RollingLongCounter(0L).apply { rollingDuration = 1f }

    init {
        sprite.spacing = -OsuSkin.current.fonts.scoreOverlap

        sprite.useFixedDigitWidth()
        sprite.text = format(0)
        +sprite
    }

    override fun bindTo(game: GameplayState) {
        bindings.bind(game.scoreProcessor.totalScore) { counter.targetValue = it.newValue }
    }

    override fun onUpdate(clock: FrameClock) {
        counter.onUpdate(clock.elapsedFrameTime)

        value = counter.currentValue

        super.onUpdate(clock)
    }
}