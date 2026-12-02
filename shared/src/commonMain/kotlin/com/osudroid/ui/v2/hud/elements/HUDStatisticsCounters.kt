package com.osudroid.ui.v2.hud.elements

import com.reco1l.verktex.data.Color3
import com.osudroid.game.rules.ScoreProcessor
import com.reco1l.verktex.bindables.BindableInt
import com.reco1l.verktex.data.px


import com.reco1l.verktex.time.FrameClock

import com.osudroid.ui.v2.skin.SkinComponent
import com.osudroid.ui.v2.skin.SkinPieces
import com.reco1l.framework.*
import com.osudroid.ui.v2.hud.HUDElement
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.ui.text.Text
import com.osudroid.ui.v2.hud.GameplayState
import ru.nsu.ccfit.zuev.skins.*

@Suppress("LeakingThis")
sealed class HUDStatisticCounter(label: String) : HUDElement() {

    protected val labelText = Text().apply {
        fontSize = 21f.px
        text = label
    }

    protected val valueText = SkinPieces.current.create(SkinComponent.ScoreFont)

    /**
     * The integer value displayed by [valueText].
     *
     * [valueText] is only updated when this changes, so that a new [String] is not allocated every frame.
     */
    protected var displayedValue = Int.MIN_VALUE
        set(value) {
            if (field != value) {
                field = value
                valueText.text = value.toString()
            }
        }

    init {
        +labelText
        +valueText
    }

    override fun onUpdate(clock: FrameClock) {

        valueText.y = labelText.measuredSize.y.px

        val innerAnchor = when (anchor.x) {
            0f -> Anchor.TopLeft
            0.5f -> Anchor.TopCenter
            else -> Anchor.TopRight
        }

        labelText.anchor = innerAnchor
        labelText.origin = innerAnchor
        valueText.anchor = innerAnchor
        valueText.origin = innerAnchor

        super.onUpdate(clock)
    }
}

sealed class HUDHitStatisticCounter(label: String, tint: Color3) : HUDStatisticCounter(label) {

    init {
        labelText.color = tint
        valueText.color = tint
    }

    /**
     * The count of [processor] shown.
     */
    protected abstract fun countOf(processor: ScoreProcessor): BindableInt

    override fun bindTo(game: GameplayState) {
        bindings.bind(countOf(game.scoreProcessor)) { displayedValue = it.newValue }
    }
}

class HUDGreatCounter : HUDHitStatisticCounter("Great", Color3(0x46b4dc)) {
    override fun countOf(processor: ScoreProcessor) = processor.hit300
}

class HUDOkCounter : HUDHitStatisticCounter("Ok", Color3(0x64DC28)) {
    override fun countOf(processor: ScoreProcessor) = processor.hit100
}

class HUDMehCounter : HUDHitStatisticCounter("Meh", Color3(0xc8b46e)) {
    override fun countOf(processor: ScoreProcessor) = processor.hit50
}

class HUDMissCounter : HUDHitStatisticCounter("Miss", Color3(0xFF0000)) {
    override fun countOf(processor: ScoreProcessor) = processor.misses
}
