package com.osudroid.editor

import com.osudroid.game.Playfield
import com.reco1l.verktex.data.Vec2
import kotlin.math.round

/**
 * The grid objects are placed on, whose points are [size] osu!pixels apart from the playfield's top left corner. It's
 * a tool of the editor, not of the beatmap: the objects already placed stay where they are when it changes.
 */
data class PlacementGrid(val size: Int) {

    /**
     * The point of the grid in the playfield closest to [position].
     */
    fun snap(position: Vec2) = Vec2(snap(position.x, Playfield.WIDTH.toInt()), snap(position.y, Playfield.HEIGHT.toInt()))

    private fun snap(value: Float, max: Int): Float =
        (round(value / size) * size).coerceIn(0f, (max / size * size).toFloat())

    companion object {

        /**
         * The sizes to choose from, which all divide the playfield evenly.
         */
        val SIZES = listOf(4, 8, 16, 32, 64)

        val Default = PlacementGrid(16)
    }
}
