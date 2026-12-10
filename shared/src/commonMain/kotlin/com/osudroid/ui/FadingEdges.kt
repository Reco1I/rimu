package com.osudroid.ui

import com.reco1l.verktex.data.dip

/**
 * How far from their edges the game's scrolling lists fade their content out where more of it is
 * scrolled past (Verktex's `ScrollableContainer.fadingEdge`).
 */
object FadingEdges {

    /**
     * Lists and grids scrolling vertically.
     */
    val Vertical = 24f.dip

    /**
     * Rows scrolling horizontally, such as a row of buttons.
     */
    val Horizontal = 16f.dip
}
