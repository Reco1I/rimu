package com.osudroid.game.rules

import com.osudroid.beatmaps.timings.BreakPeriod
import com.osudroid.mods.hooks.IModHasFailCondition
import com.reco1l.verktex.bindables.BindableFloat
import kotlin.math.max
import kotlin.math.min

/**
 * Drains the health of a play over time and decides when it fails: as its health runs out ([checkFailed]), or as a
 * judgement meets a mod's fail condition ([applyResult], told to [onFailed]), as osu!lazer's.
 *
 * It keeps the [health] the judgements give and take ([changeHealth], from the [ScoreProcessor]) as a [BindableFloat]
 * the HUD's health bar follows.
 *
 * @param drainRate The HP of the beatmap, its health drain.
 * @param lives The lives the play has once its health runs out, three with Easy, each restoring all of it.
 * @param canFail Whether the play can fail: it can't with the mods preventing it.
 * @param healthDrain The HP of the beatmap as the mods make it, which makes misses cost more health.
 */
class HealthProcessor(
    private val drainRate: Float,
    private val lives: Int = 0,
    val canFail: Boolean = true,
    private val healthDrain: Float = 0f
) {

    /**
     * The health, from 0 to 1.
     */
    val health = BindableFloat(1f, 0f, 1f)

    /**
     * Whether the player's health didn't run out, or recovered since: what a multiplayer score tells.
     */
    var isAlive = true
        private set

    // The health running out once more than this fails a multiplayer score, as it always has.
    private var life = 1

    /**
     * The lives used so far.
     */
    var usedLives = 0
        private set

    /**
     * What the mods fail the play on, see [IModHasFailCondition]: how a judgement fails it, null when it doesn't.
     */
    var failConditions: ((JudgementResult, SliderPart?) -> IModHasFailCondition.FailBehavior?)? = null

    /**
     * Called as a judgement meets a mod's fail condition, with how it fails the play.
     */
    var onFailed: ((IModHasFailCondition.FailBehavior) -> Unit)? = null

    /**
     * Applies the result of a judgement as it's played: the play fails when it meets a mod's fail condition.
     *
     * @param sliderPart The part of a slider judged, null for an object judged as a whole.
     */
    fun applyResult(result: JudgementResult, sliderPart: SliderPart?) {
        failConditions?.invoke(result, sliderPart)?.let { onFailed?.invoke(it) }
    }

    /**
     * Gives the [health] a spin of a spinner gives.
     */
    fun applySpinnerHealth(health: Float) {
        changeHealth(health)
    }

    /**
     * Gives or takes [amount] of health, clamped from 0 to 1.
     */
    fun changeHealth(amount: Float) {
        var hp = health.value + amount

        if (hp < 0) {
            hp = 0f
            life = max(0, life - 1)

            if (canFail && life == 0) {
                isAlive = false
            }
        }

        if (hp > 1) {
            hp = 1f
            isAlive = true
        }

        health.value = hp
    }

    /**
     * Takes the health a miss costs.
     */
    fun applyMissPenalty() {
        changeHealth(-(5 + healthDrain) / 100f)
    }

    /**
     * The health drained per second, in hundredths, between objects [distanceToNextObject] seconds apart.
     */
    fun drainPerSecond(distanceToNextObject: Double): Double {
        if (drainRate > 0 && distanceToNextObject > 0) {
            return 1 + drainRate / (2 * distanceToNextObject)
        }

        return 0.375
    }

    /**
     * Drains the health of a frame [deltaTime] seconds long.
     *
     * @return Whether the play failed: its health ran out, it can fail and it has no lives left.
     */
    fun drain(deltaTime: Float, distanceToNextObject: Double): Boolean {
        changeHealth((-drainPerSecond(distanceToNextObject)).toFloat() * 0.01f * deltaTime)

        return checkFailed()
    }

    /**
     * Drains the health of [seconds] seconds at once, as a seek does, using as many lives as it would have used
     * frame by frame.
     *
     * @return Whether the play failed.
     */
    fun drainSegment(seconds: Double, distanceToNextObject: Double): Boolean {
        // Drained incrementally, so that a long section can use more than one life: a single change clamps at 0 and
        // loses what's left.
        var remaining = (drainPerSecond(distanceToNextObject) * 0.01 * seconds).toFloat()

        while (remaining > 0) {
            val hp = health.value

            if (remaining < hp) {
                changeHealth(-remaining)
                return false
            }

            remaining -= hp
            changeHealth(-hp)

            if (!canFail) {
                return false
            }

            if (!useLife()) {
                return true
            }
        }

        return false
    }

    /**
     * Whether the play failed now, using a life instead when it has one.
     */
    fun checkFailed(): Boolean {
        if (health.value > 0 || !canFail) {
            return false
        }

        return !useLife()
    }

    /**
     * Starts the play over: full health, the lives restored.
     */
    fun reset() {
        usedLives = 0
        life = 1
        isAlive = true
        health.value = 1f
    }

    /**
     * Everything the processor keeps of the play at a time, which [restoreState] gives back, as a rewind does.
     */
    class State internal constructor(
        internal val health: Float,
        internal val life: Int,
        internal val usedLives: Int,
        internal val isAlive: Boolean
    )

    /**
     * What the processor keeps of the play now.
     */
    fun saveState() = State(health.value, life, usedLives, isAlive)

    /**
     * Goes back to [state], saved earlier in the play ([saveState]).
     */
    fun restoreState(state: State) {
        life = state.life
        usedLives = state.usedLives
        isAlive = state.isAlive
        health.value = state.health
    }

    private fun useLife(): Boolean {
        if (usedLives >= lives) {
            return false
        }

        usedLives++
        changeHealth(1f)
        return true
    }

    companion object {

        /**
         * The seconds from [startTime] to [endTime], in milliseconds, out of [breaks].
         *
         * @param firstBreak The index of the first break that may overlap them: the breaks before it end before
         * [startTime].
         */
        fun drainingSeconds(startTime: Double, endTime: Double, breaks: Array<BreakPeriod>?, firstBreak: Int = 0): Double {
            if (startTime >= endTime) {
                return 0.0
            }

            var total = endTime - startTime

            if (breaks != null) {
                for (i in firstBreak until breaks.size) {
                    val period = breaks[i]

                    if (period.startTime >= endTime) {
                        break
                    }

                    val overlap = min(period.endTime.toDouble(), endTime) - max(period.startTime.toDouble(), startTime)

                    if (overlap > 0) {
                        total -= overlap
                    }
                }
            }

            return max(0.0, total) / 1000
        }
    }
}
