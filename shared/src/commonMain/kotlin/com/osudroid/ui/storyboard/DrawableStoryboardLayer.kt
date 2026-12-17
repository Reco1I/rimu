package com.osudroid.ui.storyboard

import com.osudroid.storyboard.Storyboard
import com.reco1l.verktex.data.Anchor
import com.osudroid.storyboard.StoryboardAnimation
import com.osudroid.storyboard.StoryboardLayer
import com.osudroid.storyboard.StoryboardSprite
import com.osudroid.storyboard.StoryboardTextureLookup
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.lifetime.LifetimeEntry
import com.reco1l.verktex.ui.lifetime.LifetimeEntryManager

/**
 * A layer of a storyboard, as osu!lazer's `DrawableStoryboardLayer`: its sprites shown while they live, on the clock
 * of the storyboard, a pooled [DrawableStoryboardSprite] applied to each as its lifetime starts and freed as it ends,
 * drawn in the order the storyboard has them.
 */
class DrawableStoryboardLayer(val layer: StoryboardLayer, private val textures: StoryboardTextureLookup) : Container() {

    private class Entry(val element: StoryboardSprite, val drawOrder: Int) : LifetimeEntry() {
        var drawable: DrawableStoryboardSprite? = null
    }

    private val entries = LifetimeEntryManager<Entry>()

    private val freeSprites = ArrayList<DrawableStoryboardSprite>()
    private val freeAnimations = ArrayList<DrawableStoryboardAnimation>()

    // The storyboard's 640x480 space, centered in a widescreen storyboard as osu!lazer's, so its elements' positions
    // are the same either way: a widescreen storyboard only shows more around it.
    private val content = SpriteSpace().apply {
        setSize(Storyboard.WIDTH, Storyboard.HEIGHT)
        anchor = Anchor.Center
        origin = Anchor.Center
    }

    // The order of each sprite shown, matching the content's children.
    private val shownOrder = ArrayList<Int>()

    /**
     * Whether it's shown, as the player is passing or failing.
     */
    var isEnabled = layer.isVisibleWhenPassing
        set(value) {
            field = value
            isVisible = value
        }

    /**
     * The sprites shown, in the order they're drawn.
     */
    val shownSprites: List<DrawableStoryboardSprite>
        @Suppress("UNCHECKED_CAST")
        get() = content.sprites as List<DrawableStoryboardSprite>

    init {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
        isVisible = isEnabled
        this += content

        if (layer.isMasking) {
            clipping = ClipMode.Bounds
        }

        var order = 0
        for (element in layer.elements) {
            if (element is StoryboardSprite && element.isDrawable) {
                val entry = Entry(element, order++)
                entry.setLifetime(element.startTime, element.endTimeForDisplay)
                entries.addEntry(entry)
            }
        }

        entries.onEntryBecameAlive = ::show
        entries.onEntryBecameDead = ::hide
    }

    private fun show(entry: Entry) {
        val element = entry.element

        val drawable = if (element is StoryboardAnimation) {
            (freeAnimations.removeLastOrNull() ?: DrawableStoryboardAnimation()).also {
                it.apply(element, List(element.frameCount) { index -> textures.texture(element.framePath(index)) })
            }
        } else {
            (freeSprites.removeLastOrNull() ?: DrawableStoryboardSprite()).also {
                it.apply(element, textures.texture(element.path))
            }
        }
        entry.drawable = drawable

        // Among the others shown, in the order of the storyboard.
        var index = shownOrder.size
        while (index > 0 && shownOrder[index - 1] > entry.drawOrder) {
            index--
        }
        shownOrder.add(index, entry.drawOrder)
        content.add(index, drawable)
    }

    private fun hide(entry: Entry) {
        val drawable = entry.drawable ?: return
        entry.drawable = null

        val index = content.sprites.indexOf(drawable)
        if (index >= 0) {
            shownOrder.removeAt(index)
        }
        content -= drawable

        drawable.free()
        if (drawable is DrawableStoryboardAnimation) freeAnimations += drawable else freeSprites += drawable
    }

    /**
     * Calls [action] with each sprite shown and its element, e.g. to play a trigger on it.
     */
    inline fun forEachShown(action: (DrawableStoryboardSprite) -> Unit) {
        val shown = shownSprites
        for (i in shown.indices) {
            action(shown[i])
        }
    }

    /**
     * Shows the sprites again from their commands alone, as a play starts over: what triggers added is dropped.
     */
    fun reapply() {
        val alive = entries.aliveEntries.toList()
        for (entry in alive) {
            hide(entry)
            show(entry)
        }
    }

    override fun onUpdate(clock: FrameClock) {
        // Before the children's update, so a sprite shown now is placed at the time right away.
        entries.update(timing.time * 1000.0)
        super.onUpdate(clock)
    }

    // A container whose sprites are read, in the order they're drawn.
    private class SpriteSpace : Container() {
        val sprites: List<Component>
            get() = children
    }
}
