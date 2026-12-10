package com.osudroid.game.objects

import com.osudroid.game.CursorEvent

/**
 * What the presses of a frame do to a [GameObject], see [GameObject.checkPresses].
 *
 * The [Hit] and [Shake] an object returns are its own, reused on every check so that judging allocates nothing: they're
 * only valid until its next check.
 */
sealed interface PressResult {

    /**
     * No press concerns the object.
     */
    data object Ignore : PressResult

    /**
     * A press landed on the object but can't hit it, being too early or the object being locked behind an earlier one
     * (notelock): the object shakes, as osu!lazer's do.
     */
    class Shake : PressResult {

        /**
         * The time of the press, in seconds since the start of the beatmap.
         */
        var time = 0f
            private set

        internal fun at(time: Float) = apply { this.time = time }
    }

    /**
     * A press hit the object.
     */
    class Hit : PressResult {

        /**
         * The press that hit the object.
         */
        lateinit var event: CursorEvent
            private set

        internal fun with(event: CursorEvent) = apply { this.event = event }
    }
}
