package com.osudroid.game.play.components

import com.osudroid.game.rules.HealthProcessor
import com.osudroid.game.rules.ScoreProcessor

/**
 * What the rules of a play kept at each of its steps, so that a rewind gives them back as they were at an earlier
 * time, as osu!lazer's processors revert the results the time goes back past: the [score] and [health] processors'
 * states, and what the player keeps along with them.
 *
 * A step is recorded once its objects were judged ([record]), and [restore] goes back to the last step recorded by a
 * time, forgetting those after it: the play goes on from there.
 */
class PlayHistory(private val score: ScoreProcessor, private val health: HealthProcessor) {

    /**
     * What the play kept at a step.
     *
     * @param time The time of the step, in seconds.
     * @param performancePoints The performance shown.
     * @param isDrainingHealth Whether the health drained.
     */
    class Step(
        val time: Float,
        internal val score: ScoreProcessor.State,
        internal val health: HealthProcessor.State,
        val performancePoints: Double,
        val isDrainingHealth: Boolean
    )

    // In the order of their time.
    private val steps = ArrayList<Step>()

    // The score's state last saved and the change count it was saved at, shared by the steps it didn't change in.
    private var lastScore: ScoreProcessor.State? = null
    private var lastScoreChangeCount = -1

    /**
     * The steps recorded.
     */
    val size: Int
        get() = steps.size

    /**
     * The time of the last step recorded by [time], in seconds, NaN when none was: where a rewind to [time] ends for
     * the play to go on as it went, each step draining health from the last.
     */
    fun stepTimeAt(time: Float): Float {
        for (i in steps.indices.reversed()) {
            val stepTime = steps[i].time
            if (stepTime <= time) {
                return stepTime
            }
        }
        return Float.NaN
    }

    /**
     * Records the step at [time], in seconds, once its objects were judged. A step at a time already recorded, or
     * before, replaces those.
     */
    fun record(time: Float, performancePoints: Double, isDrainingHealth: Boolean) {
        while (steps.isNotEmpty() && steps.last().time >= time) {
            steps.removeAt(steps.size - 1)
        }

        var scoreState = lastScore
        if (scoreState == null || lastScoreChangeCount != score.changeCount) {
            scoreState = score.saveState()
            lastScore = scoreState
            lastScoreChangeCount = score.changeCount
        }

        steps += Step(time, scoreState, health.saveState(), performancePoints, isDrainingHealth)
    }

    /**
     * Gives the processors back their state at the last step recorded by [time], in seconds, and forgets the steps
     * after it.
     *
     * @return The step gone back to, null when none was recorded by then: the processors are then reset, as the play
     * starts.
     */
    fun restore(time: Float): Step? {
        var index = steps.size - 1
        while (index >= 0 && steps[index].time > time) {
            index--
        }

        // Nothing to forget: the processors are already there.
        if (index == steps.size - 1 && index >= 0) {
            return steps[index]
        }

        while (steps.size > index + 1) {
            steps.removeAt(steps.size - 1)
        }

        val step = steps.getOrNull(index)

        if (step == null) {
            score.reset()
            health.reset()
        } else {
            score.restoreState(step.score)
            health.restoreState(step.health)
        }

        lastScore = step?.score
        lastScoreChangeCount = score.changeCount
        return step
    }

    /**
     * Forgets every step, as the play starts over.
     */
    fun clear() {
        steps.clear()
        lastScore = null
        lastScoreChangeCount = -1
    }
}
