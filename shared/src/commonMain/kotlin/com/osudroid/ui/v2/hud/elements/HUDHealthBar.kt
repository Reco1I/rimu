package com.osudroid.ui.v2.hud.elements

import com.osudroid.ui.v2.hud.HUDElement
import com.osudroid.ui.v2.skin.SkinComponent
import com.osudroid.ui.v2.skin.SkinPieces
import com.osudroid.ui.v2.hud.GameplayState

/**
 * The health bar, drawn by the skin's piece.
 */
class HUDHealthBar : HUDElement() {

    private val piece = SkinPieces.current.create(SkinComponent.HealthBar)

    init {
        +piece
    }

    private var health = 1f

    override fun bindTo(game: GameplayState) {
        bindings.bind(game.healthProcessor.health) { health = it.newValue }

        // A hit flashes the bar, its health already given.
        bindings.bind(game.scoreProcessor.hitEvents, runOnceImmediately = false) { event ->
            if (event.added.any { it.isHit }) {
                piece.flash(health)
            }
        }
    }

    override fun onGameplayUpdate(game: GameplayState, secondsElapsed: Float) {
        piece.update(health, secondsElapsed)
    }

    override fun onBreakStateChange(isBreak: Boolean) {
        isVisible = !isBreak
    }
}
