package com.osudroid.game.replay

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.game.Playfield
import com.osudroid.math.Vector2
import com.reco1l.verktex.math.Easing
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import ru.nsu.ccfit.zuev.osu.scoring.Replay
import ru.nsu.ccfit.zuev.osu.scoring.TouchType

/**
 * Generates the replay of a perfect play of [objects], as osu!lazer's `OsuAutoGenerator`: one cursor moving to each
 * object as it comes, eased, pressing it at its start, following the ball of a slider and spinning a spinner. It's
 * frames alone, as every replay: the objects judge them as any input, and give a perfect play.
 *
 * Positions are recorded as replays record them: unflipped when the playfield is flipped ([reflectsInput]).
 */
class AutoplayGenerator(
    private val objects: List<HitObject>,
    private val reflectsInput: Boolean
) {

    // The movements, sorted by their time once they're all made.
    private val movements = ArrayList<Movement>()

    private class Movement(val time: Int, val x: Float, val y: Float, val type: TouchType)

    /**
     * The replay of a perfect play: the movements of the cursor, which Autopilot moves it along too.
     */
    fun generate(): Replay {
        movements.clear()

        val position = Vector2(Playfield.WIDTH / 2f, Playfield.HEIGHT / 2f)
        var previousEnd = Int.MIN_VALUE

        for (i in objects.indices) {
            val obj = objects[i]
            val start = obj.startTime.toInt()
            val target = targetOf(obj)

            // From where the previous object left the cursor, from when it was done with it.
            val moveStart = if (previousEnd == Int.MIN_VALUE) (obj.startTime - obj.timePreempt).toInt() else previousEnd
            moveTo(position, target, moveStart, start)
            position.set(target)

            add(start, position, TouchType.DOWN)

            previousEnd = when (obj) {
                is Slider -> followSlider(obj, position)
                is Spinner -> spin(obj, position)
                else -> start
            }

            // Released a moment after the object ends, so that it's still held as it's judged, before the next press.
            val end = ceil(obj.endTime).toInt()
            val next = objects.getOrNull(i + 1)?.startTime?.toInt() ?: Int.MAX_VALUE
            val release = max(start, min(end + KEY_UP_DELAY, next - 1))
            movements += Movement(release, 0f, 0f, TouchType.UP)
        }

        // Stable: what has the same time stays in the order it was added.
        movements.sortBy { it.time }

        val replay = Replay(false)
        val moves = Replay.MoveArray(max(1, movements.size))
        for (movement in movements) {
            moves.add(movement.time, movement.x, movement.y, movement.type)
        }
        replay.cursorMoves.add(moves)
        replay.isGenerated = true
        return replay
    }

    // Where the cursor goes for an object: its position, or where a spinner is spun from.
    private fun targetOf(obj: HitObject): Vector2 = if (obj is Spinner)
        Vector2(SPINNER_CENTER_X, SPINNER_CENTER_Y + SPIN_RADIUS)
    else
        Vector2(obj.gameplayStackedPosition.x, obj.gameplayStackedPosition.y)

    // Moves the cursor from [from] to [to], eased, from [startTime] to [endTime], in milliseconds.
    private fun moveTo(from: Vector2, to: Vector2, startTime: Int, endTime: Int) {
        val duration = endTime - startTime
        if (duration <= 0) {
            return
        }

        var time = startTime + STEP
        while (time < endTime) {
            val progress = Easing.OutQuad.interpolate((time - startTime).toFloat() / duration)
            add(time, from.x + (to.x - from.x) * progress, from.y + (to.y - from.y) * progress, TouchType.MOVE)
            time += STEP
        }
    }

    // Follows the ball of [slider] until its end. Returns its end time, with [position] there.
    private fun followSlider(slider: Slider, position: Vector2): Int {
        val start = slider.startTime
        val end = slider.endTime.toInt()
        val duration = slider.duration
        val stacked = slider.gameplayStackedPosition

        var time = start.toInt() + STEP
        while (time < end) {
            val offset = slider.curvePositionAt((time - start) / duration)
            add(time, stacked.x + offset.x, stacked.y + offset.y, TouchType.MOVE)
            time += STEP
        }

        val endPosition = slider.gameplayStackedEndPosition
        position.set(endPosition.x, endPosition.y)
        add(end, position, TouchType.MOVE)
        return end
    }

    // Spins [spinner] around its centre until its end. Returns its end time, with [position] where the cursor is left.
    private fun spin(spinner: Spinner, position: Vector2): Int {
        val start = spinner.startTime.toInt()
        val end = spinner.endTime.toInt()

        var time = start + STEP
        while (time <= end) {
            val angle = 2 * PI * SPIN_REVOLUTIONS_PER_SECOND * (time - start) / 1000
            position.set(
                SPINNER_CENTER_X + SPIN_RADIUS * sin(angle).toFloat(),
                SPINNER_CENTER_Y + SPIN_RADIUS * cos(angle).toFloat()
            )
            add(time, position, TouchType.MOVE)
            time += STEP
        }

        return end
    }

    private fun add(time: Int, position: Vector2, type: TouchType) = add(time, position.x, position.y, type)

    private fun add(time: Int, x: Float, y: Float, type: TouchType) {
        movements += Movement(time, x, if (reflectsInput) Playfield.HEIGHT - y else y, type)
    }

    private companion object {

        // Between two movements, in milliseconds.
        const val STEP = 16

        // How long an object is held after its end, in milliseconds, as autoplay always held circles.
        const val KEY_UP_DELAY = 50

        // The spins a second a spinner counts, as autoplay always spun.
        const val COUNTED_SPINS_PER_SECOND = 5.0

        // The turns of the cursor a second counting those spins: a spinner counts a quarter of the angle turned, in
        // radians, as a spin (see GameplaySpinner).
        val SPIN_REVOLUTIONS_PER_SECOND = COUNTED_SPINS_PER_SECOND * 4 / (2 * PI)

        // How far from its centre a spinner is spun, 50 pixels of osu!droid's 1280x720 screen.
        const val SPIN_RADIUS = 50 * Playfield.SCREEN_PIXEL

        const val SPINNER_CENTER_X = Playfield.WIDTH / 2f
        const val SPINNER_CENTER_Y = Playfield.HEIGHT / 2f
    }
}
