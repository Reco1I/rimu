package com.osudroid.game.rules

import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.math.Vector2

/**
 * A judgement of a hit object, as osu!lazer's `HitEvent`: what [ScoreProcessor] tells its listeners
 * ([ScoreProcessor.onNewJudgement]) once it applied it.
 *
 * Positions are in the playfield, in osu!pixels.
 *
 * @param objectId The id of the object judged.
 * @param type The kind of object judged.
 * @param result The result of the judgement: a part of a slider is [JudgementResult.Great] when hit, a
 * [JudgementResult.Miss] otherwise.
 * @param sliderPart The part of a slider judged, null for an object judged as a whole.
 * @param timeOffset How early (negative) or late the object was hit, in seconds, 0 when it isn't timed.
 * @param position Where the object, or its part, was judged.
 * @param cursorPosition Where the cursor that hit it was, null when none is tracked (a miss, or a mod aiming).
 * @param objectRadius The radius of the object in the playfield.
 */
class HitEvent(
    val objectId: Int,
    val type: HitObjectType,
    val result: JudgementResult,
    val sliderPart: SliderPart?,
    val timeOffset: Float,
    val position: Vector2,
    val cursorPosition: Vector2?,
    val objectRadius: Float
) {

    /**
     * Whether the object, or its part, was hit.
     */
    val isHit: Boolean
        get() = result != JudgementResult.Miss
}
