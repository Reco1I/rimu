package com.osudroid.ui.v2.test

import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.hitobjects.HitCircle
import com.osudroid.math.Vector2
import com.osudroid.game.rules.HitEvent
import com.osudroid.game.rules.JudgementResult
import com.osudroid.ui.v2.hud.IGameplayEvents
import com.reco1l.verktex.testing.UITestStage
import kotlin.random.Random

/**
 * Makes up a play on [gameScene], which isn't playing: hits notes with some error now and then, and
 * sends the gameplay events to [listeners] as the game scene sends them to the HUD.
 *
 * Only the score, the health and the time of [gameScene] follow the play. The play lasts [PLAY_LENGTH] and
 * starts over after.
 */
class FakeGameplayDriver(
    stage: UITestStage,
    private val gameScene: FakeGameplayState,
    private val listeners: List<IGameplayEvents>
) {

    private val random = Random(727)

    private val hitObject = HitCircle(0.0, Vector2(256f, 192f), true, 0)

    private var time = 0f

    private var nextNoteTime = 0f


    init {
        resetPlay()

        stage.onEachFrame { frame ->
            val deltaTime = frame.elapsedFrameTime
            time += deltaTime

            if (time >= PLAY_LENGTH) {
                restart()
            }

            while (time >= nextNoteTime) {
                hitNote()
                nextNoteTime += NOTE_INTERVAL
            }

            gameScene.elapsedTime = time
            listeners.forEach { it.onGameplayUpdate(gameScene, deltaTime) }
        }

    }


    private fun resetPlay() {
        time = 0f
        gameScene.scoreProcessor.reset()
        gameScene.healthProcessor.reset()
        gameScene.performancePoints.value = 0.0
        gameScene.firstObjectStartTime = 0f
        gameScene.lastObjectEndTime = PLAY_LENGTH
    }

    private fun restart() {
        resetPlay()
        nextNoteTime = 0f
        listeners.forEach { it.onSeek() }
    }

    private fun hitNote() {
        val processor = gameScene.scoreProcessor
        val roll = random.nextFloat()

        listeners.forEach {
            it.onHitObjectLifetimeStart(hitObject)
            it.onGameplayTouchDown(time)
        }

        val (result, maxError) = when {
            roll < 0.75f -> JudgementResult.Great to 0.025f
            roll < 0.92f -> JudgementResult.Ok to 0.07f
            roll < 0.97f -> JudgementResult.Meh to 0.1f
            else -> JudgementResult.Miss to 0f
        }

        val offset = (random.nextFloat() * 2f - 1f) * maxError
        val objectPosition = Vector2(256f, 192f)
        val cursorPosition = Vector2(256f + random.nextFloat() * 40f - 20f, 192f + random.nextFloat() * 40f - 20f)

        if (result != JudgementResult.Miss) {
            processor.applyHitOffset(HitObjectType.Normal, offset.toDouble())
        }

        processor.applyResult(
            HitEvent(0, HitObjectType.Normal, result, null, offset, objectPosition, cursorPosition, OBJECT_RADIUS),
            endCombo = false
        )
    }


    private companion object {
        const val PLAY_LENGTH = 60f
        const val NOTE_INTERVAL = 0.2f
        const val OBJECT_RADIUS = 50f
    }
}

