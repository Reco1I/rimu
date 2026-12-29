package com.osudroid.game.play.components

import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.game.rules.HealthProcessor
import com.osudroid.game.rules.HitEvent
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.scoring.ScoreInfo
import com.reco1l.verktex.data.Vec2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayHistoryTest {

    private val health = HealthProcessor(drainRate = 5f)
    private val processor = ScoreProcessor(beatmapNoteCount = 100, beatmapMaxCombo = 100, health = health)
    private val history = PlayHistory(processor, health)

    private var objectId = 0

    private fun judge(result: JudgementResult, offset: Double = 0.01) {
        val event = HitEvent(objectId++, HitObjectType.Normal, result, null, offset.toFloat(), Vec2.Zero, null, 1f)
        processor.applyResult(event, endCombo = objectId % 4 == 0)
        processor.applyHitOffset(HitObjectType.Normal, offset)
    }

    // What the play shows of its rules, compared after going back.
    private fun snapshot(): Pair<ScoreInfo, List<Any>> = processor.populateScore() to listOf(
        processor.totalScore.value, processor.combo.value, processor.highestCombo.value, processor.accuracy.value,
        processor.rank.value, processor.hitEvents.size, processor.hitOffsets.size, processor.unstableRate.value,
        processor.averageHitOffset.value, health.health.value, health.usedLives, health.isAlive
    )

    // Plays steps of a 60th of a second from time, a judgement every few, a miss every so often, recording each.
    private fun play(from: Float, steps: Int): Float {
        var time = from
        repeat(steps) { step ->
            time += 1 / 60f
            health.drain(1 / 60f, 0.5)

            if (step % 5 == 0) {
                judge(if (step % 35 == 0) JudgementResult.Miss else if (step % 15 == 0) JudgementResult.Ok else JudgementResult.Great, offset = (step % 7 - 3) / 100.0)
            }
            history.record(time, performancePoints = step.toDouble(), isDrainingHealth = step % 2 == 0)
        }
        return time
    }

    @Test
    fun `Going back to a step gives the rules back as they were then`() {
        val middle = play(0f, 120)
        val atMiddle = snapshot()
        val end = play(middle, 120)

        val step = history.restore(middle)!!

        assertEquals(middle, step.time)
        assertEquals(119.0, step.performancePoints, 0.0)
        assertEquals(atMiddle.second, snapshot().second)
        assertEquals(atMiddle.first.toString(), snapshot().first.toString())

        // The play goes on from there as it went.
        play(middle, 120)
        val again = snapshot()
        history.restore(end)
        assertEquals(again.second, snapshot().second)
    }

    @Test
    fun `Going back between steps goes to the last one before`() {
        play(0f, 60)
        val time = history.stepTimeAt(0.5f + 1 / 120f)

        assertEquals(0.5f, time, 1e-4f)
        assertEquals(time, history.restore(0.5f + 1 / 120f)!!.time)
        assertEquals(30, history.size)
    }

    @Test
    fun `Going back before every step starts the play over`() {
        play(0f, 60)

        assertNull(history.restore(0f))
        assertEquals(0, processor.hitEvents.size)
        assertEquals(0L, processor.totalScore.value)
        assertEquals(1f, health.health.value)
        assertEquals(0, history.size)
    }
}
