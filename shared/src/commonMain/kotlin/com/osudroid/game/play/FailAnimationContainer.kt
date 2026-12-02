package com.osudroid.game.play

import com.osudroid.audio.MusicService
import com.osudroid.game.objects.GameObject
import com.osudroid.math.MathUtils
import com.osudroid.ui.v2.game.GameplayPlayfield
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.container.Container
import kotlin.math.max
import kotlin.random.Random

/**
 * The wind down animation played when failing, based on osu!stable's: the music slows down to a stop while what's
 * in the playfield falls away.
 *
 * @param playfield The playfield whose objects and effects fall.
 * @param background The layer under the objects, in the space of the screen, which falls as well.
 * @param speedMultiplier The rate of the play as it failed.
 * @param onSpeedChanged Called with the rate the play slowed down to, for the video to follow.
 * @param onFinished Called once the music stopped, which ends the animation.
 */
class FailAnimationContainer(
    private val music: MusicService,
    private val playfield: GameplayPlayfield,
    private val background: Container,
    private val speedMultiplier: Float,
    private val onSpeedChanged: (Float) -> Unit,
    private val onFinished: () -> Unit
) {
    private val initialFrequency = music.frequency
    private var elapsedTime = 0f

    /**
     * Whether the animation ended, [onFinished] called.
     */
    var isFinished = false
        private set

    fun update(secondsElapsed: Float) {
        if (isFinished) {
            return
        }

        elapsedTime += secondsElapsed

        // In osu!stable, the update is capped to 60 FPS. This means in higher framerates, the animations need to be
        // slowed down to match 60 FPS.
        if (elapsedTime < FRAME_TIME) {
            return
        }

        elapsedTime -= FRAME_TIME

        if (music.frequency > MIN_FREQUENCY) {
            val top = playfield.visibleArea.y
            applyEffectToLayer(playfield.objects, top)
            applyEffectToLayer(playfield.judgements, top)
            applyEffectToLayer(playfield.underlay, top)
            applyEffectToLayer(playfield.spinners, top)
            applyEffectToLayer(background)

            val decreasedFrequency = max(MIN_FREQUENCY, music.frequency - 300)
            onSpeedChanged(speedMultiplier * (1 - (initialFrequency - decreasedFrequency) / initialFrequency))

            music.setFrequencyForcefully(decreasedFrequency)
        } else {
            // The music goes back to the frequency it had.
            music.setFrequencyForcefully(initialFrequency)
            isFinished = true
            onFinished()
        }
    }

    // Things fall away from the top of the screen, which is at [top] in the layer: the top of the part of the
    // playfield that's shown for its layers, in osu!pixels.
    private fun applyEffectToLayer(layer: Container, top: Float = 0f) {
        if (layer.alpha > 0) {
            layer.alpha = max(0f, layer.alpha - 0.007f)
        }

        for (i in 0 until layer.childCount) {
            val entity = layer[i]

            // Hit objects fill the layer, their pieces fall as the layer's own children do.
            if (entity is GameObject) {
                for (j in 0 until entity.childCount) {
                    applyEffectToEntity(entity[j], top)
                }
                continue
            }

            applyEffectToEntity(entity, top)
        }
    }

    private fun applyEffectToEntity(entity: Component, top: Float) {
        val y = entity.y.resolve(0f) - top
        val newY = top + if (y < 0f) y * 0.6f else y * 1.01f

        entity.setPosition(entity.x.resolve(0f), newY)

        entity.rotationZ += when {
            entity.rotationZ == 0f -> Random.Default.nextDouble(-0.02, 0.02).toFloat() * DEGREES_PER_RADIAN
            entity.rotationZ > 0 -> 0.01f * DEGREES_PER_RADIAN
            else -> -0.01f * DEGREES_PER_RADIAN
        }
    }

    companion object {
        /**
         * The frequency the music slows down to, at which the animation ends. Setting it, as a back press does while
         * failing, finishes the animation.
         */
        const val MIN_FREQUENCY = 101f

        private const val FRAME_TIME = 1 / 60f
        private const val DEGREES_PER_RADIAN = 180 / MathUtils.PI_F
    }
}
