package com.osudroid.game

import com.reco1l.verktex.ui.Component

/**
 * Something a mod shows over the playfield of a play and keeps up to date with it, such as Flashlight's area (see
 * [com.osudroid.mods.hooks.IModCreatesGameplayOverlay]). It's added below the cursors, in osu!pixels, and told what
 * happens in the play.
 */
interface GameplayOverlay {

    /**
     * What's shown, added to the layer of the cursors.
     */
    val component: Component

    /**
     * Called as a break starts or ends.
     */
    fun onBreak(isBreak: Boolean) {}

    /**
     * Called as the cursor the play follows moves, to a position in the playfield: the one that last hit an object
     * or was pressed, or autoplay's.
     */
    fun onCursorMoved(x: Float, y: Float) {}

    /**
     * Called as a slider starts or stops being followed.
     */
    fun onTrackingSliders(isTracking: Boolean) {}

    /**
     * Called every frame with the combo of the play.
     */
    fun onCombo(combo: Int) {}
}
