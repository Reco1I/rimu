package com.osudroid.ui.storyboard

import com.osudroid.storyboard.Storyboard
import com.osudroid.storyboard.StoryboardTextureLookup
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container

/**
 * A storyboard drawn, as osu!lazer's `DrawableStoryboard`: its layers in a space of 640x480 storyboard pixels (854x480
 * when it's widescreen), centered in its parent and scaled to its height. Its time is the one of its clock, the
 * gameplay's, in seconds.
 */
class DrawableStoryboard(val storyboard: Storyboard, textures: StoryboardTextureLookup) : Container() {

    /**
     * Its layers, from the back to the front.
     */
    val layers: List<DrawableStoryboardLayer> = storyboard.layersInDrawOrder.map { DrawableStoryboardLayer(it, textures) }

    /**
     * The overlay layer, drawn over the playfield through a proxy.
     */
    val overlayLayer: DrawableStoryboardLayer = layers.first { it.layer.name == Storyboard.OVERLAY }

    /**
     * Plays its sprites' triggers.
     */
    val triggers = StoryboardTriggerController(this)

    /**
     * The end of its last element, in milliseconds, null when it has none.
     */
    val lastEventEndTime: Double? = storyboard.latestEventTime

    /**
     * Whether the player is passing, which shows the pass layer, or failing, which shows the fail layer.
     */
    var isPassing = true
        set(value) {
            if (field == value) return
            field = value
            for (layer in layers) {
                layer.isEnabled = if (value) layer.layer.isVisibleWhenPassing else layer.layer.isVisibleWhenFailing
            }
            triggers.onPassingChanged(value)
        }

    /**
     * Whether its last element ended.
     */
    val hasEnded: Boolean
        get() = lastEventEndTime == null || timing.time * 1000.0 >= lastEventEndTime

    init {
        anchor = Anchor.Center
        origin = Anchor.Center
        scaleOrigin = Anchor.Center

        val width = if (storyboard.isWidescreen) Storyboard.WIDESCREEN_WIDTH else Storyboard.WIDTH
        setSize(width, Storyboard.HEIGHT)

        for (layer in layers) {
            this += layer
        }
    }

    /**
     * Shows its sprites again from their commands alone, as a play starts over: what the triggers played is dropped,
     * and the player is passing again.
     */
    fun reapply() {
        isPassing = true
        for (layer in layers) {
            layer.reapply()
        }
    }

    override fun onUpdate(clock: FrameClock) {
        // Scaled to the height of its parent, as osu!lazer's DrawScale.
        val parentHeight = parent?.bounds?.height ?: 0f
        if (parentHeight > 0f) {
            scale = parentHeight / Storyboard.HEIGHT
        }
        super.onUpdate(clock)
    }
}
