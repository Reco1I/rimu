package com.osudroid.ui.v2.hud.elements

import com.reco1l.verktex.time.FrameClock

import com.osudroid.ui.v2.hud.HUDElement
import com.osudroid.ui.v2.skin.SkinComponent
import com.osudroid.ui.v2.skin.SkinPieces
import com.osudroid.utils.RollingLongCounter
import com.osudroid.ui.v2.hud.GameplayState
import com.osudroid.skinning.config.OsuSkin
import com.reco1l.verktex.localization.formatString

class HUDScoreCounter : HUDElement() {

    private val sprite = SkinPieces.current.create(SkinComponent.ScoreFont)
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