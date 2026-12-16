package com.osudroid.ui.scenes.songselect

import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.px
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.container.RecyclerContainer
import com.reco1l.verktex.ui.transformSequence
import kotlin.math.floor
import kotlin.math.max
import kotlin.time.DurationUnit
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The entrance of the items of a [list]: once [start]ed, the items shown in the next moments swipe in
 * from the side [fromLeft] says and fade in, one after another from the top of the visible area. Items
 * scrolled to later just show.
 *
 * Its components tell it when they're bound ([onBind]) and recycled ([onRecycle]), and the list once it
 * laid them out ([onLayout]): the delay of each follows where it was placed. Only their alpha and
 * translation are animated, so the transitions of their own states go on.
 */
class ListEntrance(private val list: RecyclerContainer<*, *>, private val fromLeft: Boolean) {

    private var startMark: TimeMark? = null

    // Bound during the entrance, hidden until laid out.
    private val pending = mutableListOf<Component>()

    private val elapsed: Float
        get() = startMark?.elapsedNow()?.toDouble(DurationUnit.SECONDS)?.toFloat() ?: Float.POSITIVE_INFINITY

    private val isActive
        get() = elapsed < WINDOW


    /**
     * Plays the entrance of the items shown now and in the next moments.
     */
    fun start() {
        startMark = TimeSource.Monotonic.markNow()
        list.boundComponents.values.forEach(::hide)
    }

    fun onBind(component: Component) {
        if (isActive) {
            hide(component)
        }
    }

    fun onRecycle(component: Component) {
        pending -= component

        // Replaces a running entrance: the component is used again for another item.
        component.alpha = 1f
        component.translationX = 0f.px
        component.transformSequence {
            fadeTo(1f)
            moveToX(0f)
        }
    }

    /**
     * Swipes in the items bound since the last layout, from their place in the visible area.
     */
    fun onLayout() {
        if (pending.isEmpty()) {
            return
        }

        val elapsed = elapsed.coerceAtMost(WINDOW)

        pending.forEach { component ->
            val rank = floor(max(0f, topOf(component)) / max(1f, component.bounds.height))

            // Items laid out a frame later stay in step with the ones before them.
            component.transformSequence(rank * STAGGER - elapsed) {
                fadeIn(FADE_DURATION, Easing.OutQuad)
                moveToX(0f, SWIPE_DURATION, Easing.OutQuint)
            }
        }
        pending.clear()
    }


    private fun hide(component: Component) {
        if (component in pending) {
            return
        }

        val offset = (if (fromLeft) -DISTANCE else DISTANCE).dip.toPixels()

        // Set right away as well, it's drawn before its transforms are next updated.
        component.alpha = 0f
        component.translationX = offset.px
        component.transformSequence {
            fadeTo(0f)
            moveToX(offset)
        }
        pending += component
    }

    // The top of the component in the visible area of the list.
    private fun topOf(component: Component): Float {
        var y = component.bounds.y
        var parent = component.parent

        while (parent != null && parent !== list) {
            y += parent.bounds.y
            parent = parent.parent
        }
        return y
    }


    private companion object {

        // How long after it starts items bound are part of the entrance, in seconds.
        const val WINDOW = 0.4f

        // The delay between an item and the next, in seconds.
        const val STAGGER = 0.05f

        const val FADE_DURATION = 0.3f
        const val SWIPE_DURATION = 0.5f

        // How far the items swipe in from, in dip.
        const val DISTANCE = 120f
    }
}
