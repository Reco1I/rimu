package com.osudroid.ui.game

import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.transformsAt

/**
 * How long one movement of a shake takes, in seconds: osu!lazer's hit objects' `ShakeDuration`.
 */
const val SHAKE_DURATION = 0.03f

/**
 * How far a hit object shakes, in its own space, in which a hit circle is 128 units wide: osu!lazer's
 * `ShakeContainer.ShakeMagnitude`.
 */
const val SHAKE_MAGNITUDE = 8f

/**
 * Shakes this component horizontally from [time], as osu!lazer's `ShakeContainer`, through its translation, which
 * leaves its position alone. A shake takes four times [duration].
 *
 * It's played in kept transforms (see [transformsAt]): its state depends on the time alone, so it's shown as it was
 * after a seek. A newer shake replaces the one before it.
 *
 * @param time When the shake starts, on the clock of the component.
 * @param magnitude How far it moves either way, in the units of its parent.
 */
fun Component.shake(time: Float, magnitude: Float, duration: Float = SHAKE_DURATION) {
    transformsAt(time) {
        translateToX(magnitude, duration / 2, Easing.OutSine)
            .then().translateToX(-magnitude, duration, Easing.InOutSine)
            .then().translateToX(magnitude, duration, Easing.InOutSine)
            .then().translateToX(-magnitude, duration, Easing.InOutSine)
            .then().translateToX(0f, duration / 2, Easing.InSine)
    }
}
