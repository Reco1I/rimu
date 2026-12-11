package com.osudroid.game.replay

import com.osudroid.beatmaps.hitwindows.HitWindow
import com.osudroid.beatmaps.IBeatmap
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.game.GameplayContext
import com.osudroid.game.Playfield
import com.osudroid.game.rules.HitJudging
import com.osudroid.game.rules.JudgementResult
import com.osudroid.utils.BitSet
import kotlin.math.abs
import kotlin.math.sqrt
import com.osudroid.replay.Replay
import com.osudroid.scoring.ResultType
import com.osudroid.replay.TouchType

/**
 * Judges the frames of a [Replay] without playing it, as the pp's checks need the result of each object of a replay
 * loaded from a file, which records frames alone.
 *
 * It runs gameplay's rules, simplified, over the presses and positions of the cursors: a press goes to the first object
 * under it not judged yet, which it hits within its hit window as the game's hit policy allows (osu!lazer's note lock:
 * once the last circle or slider head before it was judged or started, missing those not judged), a part of a slider is hit
 * when a cursor pressed is within the follow circle at its time, and a spinner counts the angle turned around its
 * centre while pressed. A replay watched in the game is judged by the objects themselves, which this may differ from
 * slightly.
 *
 * @param beatmap The playable beatmap the replay was played on, with the mods of the play: its objects in gameplay's
 * positions.
 * @param reflectsInput Whether the play's mods flip the playfield vertically, as replays record positions unflipped.
 */
class ReplaySimulator(private val beatmap: IBeatmap, private val reflectsInput: Boolean) {

    private val objects = beatmap.hitObjects.objects

    private val spinnerRotationsPerSecond = GameplayContext.spinnerRotationsPerSecond(beatmap.difficulty.od)

    /**
     * The result of each object of the beatmap, judged from the frames of [replay].
     */
    fun simulate(replay: Replay): Array<HitObjectResult> {
        val cursors = replay.cursorMoves.map { Frames(it) }
        val presses = cursors.flatMap { it.presses() }.sortedBy { it.time }
        val headHitTimes = judgeHeads(presses)

        val results = HitObjectResults(objects.size)

        for (id in objects.indices) {
            when (val obj = objects[id]) {
                is Spinner -> {
                    val (spins, result) = spin(obj, cursors)
                    results.addResult(id, (spins * 4 + resultCode(result)).toShort(), null)
                    results.addScore(id, result.resultType)
                }

                else -> {
                    val hitWindow = obj.hitWindow!!
                    val mehWindow = hitWindow.mehWindow

                    val hitTime = headHitTimes[id]
                    val offset = if (hitTime.isNaN()) mehWindow + LATE_MISS_DELAY else hitTime - obj.startTime
                    val headHit = abs(offset) <= mehWindow

                    if (obj is Slider) {
                        val tickSet = BitSet()
                        var hitParts = if (headHit) 1 else 0

                        for (j in 1 until obj.nestedHitObjects.size) {
                            val nested = obj.nestedHitObjects[j]
                            val isHit = isFollowed(obj, nested, cursors)

                            tickSet.set(j - 1, isHit)
                            if (isHit) {
                                hitParts++
                            }
                        }

                        val result = HitJudging.judgeSlider(hitParts, obj.nestedHitObjects.size)
                        results.addResult(id, offset.toInt().toShort(), tickSet)
                        results.addScore(id, result.resultType)
                    } else {
                        val result = HitJudging.judge((offset / 1000).toFloat(), hitWindow)
                        results.addResult(id, offset.toInt().toShort(), null)
                        results.addScore(id, result.resultType)
                    }
                }
            }
        }

        return results.toArray()
    }

    // The time each circle and slider head was hit at, in the order of the presses, as the game's hit policy
    // (StartTimeOrderedHitPolicy) has it: a press goes to the first object under it not judged yet, which it hits if
    // it's within its hit window and the last circle or slider head before it was judged or started, missing those
    // before it not judged yet; otherwise it shakes it. NaN for those missed.
    private fun judgeHeads(presses: List<Press>): DoubleArray {
        val hitTimes = DoubleArray(objects.size) { Double.NaN }
        // Whether each head was judged by a press: hit, or missed as a later one was hit.
        val judged = BooleanArray(objects.size)

        // Whether the head of [id] was judged by [time]: by a press, or as it timed out.
        fun isJudged(id: Int, time: Double) = judged[id] || time > objects[id].startTime + objects[id].hitWindow!!.mehWindow

        for (press in presses) {
            var lastBlocking = -1

            for (id in objects.indices) {
                val obj = objects[id]
                if (obj is Spinner) {
                    continue
                }

                // Objects that didn't appear yet are after every one that did.
                if (press.time < obj.startTime - obj.timePreempt) {
                    break
                }

                if (!isJudged(id, press.time) && isOn(obj, press)) {
                    val blocking = lastBlocking
                    val isUnlocked = blocking < 0 || isJudged(blocking, press.time) || press.time >= objects[blocking].startTime

                    if (isUnlocked && press.time >= obj.startTime - HitWindow.MISS_WINDOW) {
                        for (earlier in 0 until id) {
                            if (objects[earlier] !is Spinner && !isJudged(earlier, press.time)) {
                                judged[earlier] = true
                            }
                        }

                        hitTimes[id] = press.time
                        judged[id] = true
                    }

                    // The press is the object's, whether it hits or shakes it.
                    break
                }

                lastBlocking = id
            }
        }

        return hitTimes
    }

    // Whether [press] landed on [obj].
    private fun isOn(obj: HitObject, press: Press): Boolean {
        val position = obj.gameplayStackedPosition
        val radius = obj.gameplayRadius
        return squaredDistance(press.x, press.y, position.x, position.y) <= radius * radius
    }

    // Whether a cursor pressed is within the follow circle of [slider] at the time of its part [nested], around the
    // ball, where it is along the path then.
    private fun isFollowed(slider: Slider, nested: HitObject, cursors: List<Frames>): Boolean {
        // The end is judged a moment before the slider ends, as osu!'s.
        val time = if (nested === slider.nestedHitObjects.last()) {
            maxOf(slider.startTime, slider.endTime - TAIL_LENIENCY)
        } else {
            nested.startTime
        }

        val progress = if (slider.duration > 0) ((time - slider.startTime) / slider.duration).coerceIn(0.0, 1.0) else 0.0
        val head = slider.gameplayStackedPosition
        val curve = slider.curvePositionAt(progress)
        val ballX = head.x + curve.x
        val ballY = head.y + curve.y

        val radius = slider.gameplayRadius * FOLLOW_RADIUS

        return cursors.any { frames ->
            val frame = frames.at(time)
            frame != null && squaredDistance(frame.x, frame.y, ballX, ballY) <= radius * radius
        }
    }

    // The spins of [spinner] and its result: a quarter of the angle the cursors turn around its centre while pressed,
    // in radians, as the game counts them.
    private fun spin(spinner: Spinner, cursors: List<Frames>): Pair<Int, JudgementResult> {
        val centerX = Playfield.WIDTH / 2f
        val centerY = Playfield.HEIGHT / 2f

        var rotations = 0.0
        for (frames in cursors) {
            rotations += frames.turnsAround(centerX, centerY, spinner.startTime, spinner.endTime) / 4
        }
        rotations = abs(rotations)

        val duration = spinner.duration / 1000
        val needed = if (duration < 0.05) 0.1 else spinnerRotationsPerSecond * duration
        val fill = rotations / needed

        val result = when {
            needed <= 0.1 || rotations >= needed -> JudgementResult.Great
            fill > 0.95 -> JudgementResult.Ok
            fill > 0.9 -> JudgementResult.Meh
            else -> JudgementResult.Miss
        }

        return rotations.toInt() to result
    }

    private fun resultCode(result: JudgementResult) = when (result) {
        JudgementResult.Great -> 3
        JudgementResult.Ok -> 2
        JudgementResult.Meh -> 1
        else -> 0
    }

    private fun squaredDistance(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2
        val dy = y1 - y2
        return dx * dx + dy * dy
    }

    private class Press(val time: Double, val x: Float, val y: Float)

    private class Frame(val x: Float, val y: Float)

    // The movements of a cursor, in the playfield as the objects are.
    private inner class Frames(private val moves: Replay.MoveArray) {

        private fun y(movementY: Float) = if (reflectsInput) Playfield.HEIGHT - movementY else movementY

        fun presses() = (0 until moves.size)
            .map { moves.movements[it] }
            .filter { it.touchType == TouchType.DOWN }
            .map { Press(it.time.toDouble(), it.x, y(it.y)) }

        // Where the cursor is at [time] while pressed, null while it's up.
        fun at(time: Double): Frame? {
            var index = -1
            for (i in 0 until moves.size) {
                if (moves.movements[i].time > time) {
                    break
                }
                index = i
            }

            if (index < 0) {
                return null
            }

            val movement = moves.movements[index]
            return if (movement.touchType == TouchType.UP) null else Frame(movement.x, y(movement.y))
        }

        // The angle turned around a centre while pressed from [start] to [end], in radians, signed.
        fun turnsAround(centerX: Float, centerY: Float, start: Double, end: Double): Double {
            var angle = 0.0
            var previousX = Float.NaN
            var previousY = Float.NaN

            for (i in 0 until moves.size) {
                val movement = moves.movements[i]

                if (movement.time < start) {
                    continue
                }
                if (movement.time > end) {
                    break
                }

                if (movement.touchType == TouchType.UP) {
                    previousX = Float.NaN
                    continue
                }

                val x = movement.x - centerX
                val y = y(movement.y) - centerY

                if (!previousX.isNaN() && movement.touchType != TouchType.DOWN) {
                    val length = sqrt(x * x + y * y) * sqrt(previousX * previousX + previousY * previousY)
                    if (length > 0.0001f) {
                        // The sine of the angle turned, as the game counts it.
                        angle += (x * previousY - y * previousX) / length
                    }
                }

                previousX = x
                previousY = y
            }

            return angle
        }
    }

    private companion object {

        // The follow circle is twice the size of the object.
        const val FOLLOW_RADIUS = 2f

        // A slider head missed is judged 13ms after its 50 hit window, as the game does.
        const val LATE_MISS_DELAY = 13.0

        // How long before its end a slider's end is judged, in milliseconds.
        const val TAIL_LENIENCY = 36.0
    }
}
