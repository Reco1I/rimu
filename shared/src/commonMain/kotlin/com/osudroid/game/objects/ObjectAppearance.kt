package com.osudroid.game.objects

import com.reco1l.verktex.math.Easing

/**
 * How a hit object looks, as the mods of the play set it (see
 * [com.osudroid.mods.hooks.IModApplicableToObjectAppearance]): the objects read it instead of knowing the mods.
 */
class ObjectAppearance {

    /**
     * The approach circles an object can have.
     */
    enum class ApproachCircleStyle {
        Normal,

        /**
         * Traceable's, which the object's circle doesn't hide.
         */
        Traceable
    }

    /**
     * Whether the circles of the object are shown: the circle, a slider's head and tail, a spinner's background. A
     * slider whose circles are hidden only draws the border of its body.
     */
    var isCircleVisible = true

    /**
     * Whether the approach circle is shown.
     */
    var isApproachCircleVisible = true

    var approachCircleStyle = ApproachCircleStyle.Normal

    /**
     * The size the approach circle starts at, relative to the object. Null for 3, adjusted by how much the mods
     * changed the time the object is shown before its start.
     */
    var approachCircleScale: Float? = null

    /**
     * How the approach circle shrinks.
     */
    var approachEasing = Easing.None

    /**
     * How long the object takes to fade out once it has faded in, relative to the time it's shown before its start.
     * Null when it doesn't fade out before it's hit.
     */
    var fadeOutDurationMultiplier: Float? = null

    /**
     * Whether the object bursts when it's hit.
     */
    var showsHitExplosions = true

    /**
     * Whether the object fades out before it's hit.
     */
    val fadesOut: Boolean
        get() = fadeOutDurationMultiplier != null
}
