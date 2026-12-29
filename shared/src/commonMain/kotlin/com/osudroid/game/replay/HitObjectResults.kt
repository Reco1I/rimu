package com.osudroid.game.replay

import com.osudroid.beatmaps.IBeatmap
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.sliderobject.SliderRepeat
import com.osudroid.beatmaps.hitobjects.sliderobject.SliderTick
import com.osudroid.scoring.ScoreInfo
import com.osudroid.utils.BitSet
import kotlin.math.abs
import com.osudroid.game.rules.JudgementResult

/**
 * How an object of a play was hit, as the pp's checks read it (see `com.osudroid.replay`): the offset of a circle or
 * of the head of a slider, in milliseconds, the spins of a spinner and its result in the last two bits, the parts of a
 * slider hit, and the object's result.
 */
class HitObjectResult {

    /**
     * The offset of a circle or of the head of a slider, in milliseconds; for a spinner, its spins times 4 plus its
     * result (0 a miss, 1 a 50, 2 a 100, 3 a 300).
     */
    var accuracy: Short = 0

    /**
     * The parts of a slider hit after its head, in their order: its ticks, repeats and end.
     */
    var tickSet: BitSet? = null

    /**
     * The result of the object, null when it has none.
     */
    var result: JudgementResult? = null
}

/**
 * The [HitObjectResult]s of a play, by object, as a [ReplaySimulator] judges them from its replay's frames. Replays
 * don't record them anymore: they're frames alone, as osu!lazer's.
 *
 * @param count The objects of the beatmap.
 */
class HitObjectResults(count: Int) {

    private val results = arrayOfNulls<HitObjectResult>(count)

    /**
     * How many objects the beatmap has.
     */
    val size: Int
        get() = results.size

    /**
     * Records how object [id] was hit, see [HitObjectResult.accuracy] and [HitObjectResult.tickSet].
     */
    fun addResult(id: Int, accuracy: Short, ticks: BitSet?) {
        val result = obtain(id) ?: return
        result.accuracy = accuracy
        result.tickSet = ticks
    }

    /**
     * Records the result of object [id].
     */
    fun addScore(id: Int, result: JudgementResult) {
        obtain(id)?.result = result
    }

    /**
     * The result of each object, an empty one for those without it.
     */
    fun toArray(): Array<HitObjectResult> = Array(results.size) { results[it] ?: HitObjectResult() }

    private fun obtain(id: Int): HitObjectResult? {
        if (id < 0 || id >= results.size) {
            return null
        }
        return results[id] ?: HitObjectResult().also { results[id] = it }
    }
}

/**
 * [score] with the parts of the sliders of [beatmap] hit, counted from these results, as the performance needs them:
 * unchanged when they don't match the beatmap.
 *
 * @param beatmap The playable beatmap the results are of.
 */
fun Array<HitObjectResult>.populateSliderHits(beatmap: IBeatmap, score: ScoreInfo): ScoreInfo {
    val objects = beatmap.hitObjects.objects

    if (objects.size != size) {
        return score
    }

    var head = 0
    var tick = 0
    var repeat = 0
    var end = 0

    for (i in objects.indices) {
        val slider = objects[i] as? Slider ?: continue
        val result = this[i]

        if (abs(result.accuracy.toInt()) <= slider.hitWindow!!.mehWindow) {
            head++
        }

        val tickSet = result.tickSet ?: continue

        for (j in 1 until slider.nestedHitObjects.size) {
            if (!tickSet[j - 1]) {
                continue
            }

            when (slider.nestedHitObjects[j]) {
                is SliderTick -> tick++
                is SliderRepeat -> repeat++
                else -> end++
            }
        }
    }

    return score.copy(sliderHeadHits = head, sliderTickHits = tick, sliderRepeatHits = repeat, sliderEndHits = end)
}
