package com.osudroid.ui.storyboard

import com.osudroid.storyboard.Storyboard
import com.osudroid.storyboard.StoryboardTextureLookup
import com.osudroid.game.Playfield
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.Component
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

    // Its width, wider than the 640x480 space when widescreen.
    private val spaceWidth = if (storyboard.isWidescreen) Storyboard.WIDESCREEN_WIDTH else Storyboard.WIDTH

    init {
        anchor = Anchor.Center
        origin = Anchor.Center
        scaleOrigin = Anchor.Center

        setSize(spaceWidth, Storyboard.HEIGHT)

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

    /**
     * Converts a position in the playfield, in osu!pixels, to the scene. Given, the storyboard is placed over the
     * playfield as osu!stable places it, its point (64, 48) on the playfield's top left corner and scaled as osu!pixels
     * are, following the playfield's size and position. Otherwise it's centered in its parent, scaled to its height.
     */
    var playfieldToScene: ((x: Float, y: Float) -> Vec2)? = null

    override fun onUpdate(clock: FrameClock) {
        val parent = parent
        val toScene = playfieldToScene

        if (parent != null && toScene != null) {
            placeOverPlayfield(parent, toScene)
        } else {
            // Scaled to the height of its parent, as osu!lazer's DrawScale.
            val parentHeight = parent?.bounds?.height ?: 0f
            if (parentHeight > 0f) {
                scale = parentHeight / Storyboard.HEIGHT
            }
        }
        super.onUpdate(clock)
    }

    private fun placeOverPlayfield(parent: Component, toScene: (Float, Float) -> Vec2) {
        val topLeftInScene = toScene(0f, 0f)
        val bottomLeftInScene = toScene(0f, Playfield.HEIGHT)
        val topLeft = parent.toLocalSpaceFromScene(topLeftInScene.x, topLeftInScene.y)
        val bottomLeft = parent.toLocalSpaceFromScene(bottomLeftInScene.x, bottomLeftInScene.y)

        val factor = (bottomLeft.y - topLeft.y) / Playfield.HEIGHT
        if (!factor.isFinite() || factor <= 0f) {
            return
        }

        // The 640x480 space is centered in a widescreen storyboard.
        val offsetX = PLAYFIELD_OFFSET_X + (spaceWidth - Storyboard.WIDTH) / 2f
        val x = topLeft.x - offsetX * factor
        val y = topLeft.y - PLAYFIELD_OFFSET_Y * factor

        if (anchor != Anchor.TopLeft) {
            anchor = Anchor.TopLeft
            origin = Anchor.TopLeft
            scaleOrigin = Anchor.TopLeft
        }
        if (scaleX != factor || scaleY != factor) {
            scale = factor
        }
        if (this.x != x.px || this.y != y.px) {
            this.x = x.px
            this.y = y.px
        }
    }

    private companion object {
        // Where the playfield's top left corner is in the storyboard's 640x480 space, as osu!lazer centers it.
        const val PLAYFIELD_OFFSET_X = (Storyboard.WIDTH - Playfield.WIDTH) / 2f
        const val PLAYFIELD_OFFSET_Y = (Storyboard.HEIGHT - Playfield.HEIGHT) / 2f
    }
}
