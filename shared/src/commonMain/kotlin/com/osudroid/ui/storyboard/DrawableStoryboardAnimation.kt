package com.osudroid.ui.storyboard

import com.osudroid.storyboard.AnimationLoopType
import com.osudroid.storyboard.StoryboardAnimation
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.time.FrameClock
import kotlin.math.floor

/**
 * A storyboard animation, as osu!lazer's `DrawableStoryboardAnimation`: a [DrawableStoryboardSprite] whose frame
 * follows the clock from the animation's first command, so seeking shows the frame of the time.
 */
class DrawableStoryboardAnimation : DrawableStoryboardSprite() {

    private var frames: List<TextureReference?> = emptyList()
    private var frameDelay = 0.0
    private var loopType = AnimationLoopType.LoopForever
    private var playbackStart = 0.0

    /**
     * Shows [element] with its [frames], in order.
     */
    fun apply(element: StoryboardAnimation, frames: List<TextureReference?>) {
        this.frames = frames
        frameDelay = element.frameDelay
        loopType = element.loopType
        playbackStart = element.earliestTransformTime

        super.apply(element, frames.firstOrNull())
    }

    override fun free() {
        super.free()
        frames = emptyList()
    }

    /**
     * The index of the frame shown [time] milliseconds after the animation started.
     */
    internal fun frameIndexAt(time: Double): Int {
        val count = frames.size
        if (count <= 1 || frameDelay <= 0.0 || time < 0.0) {
            return 0
        }

        val index = floor(time / frameDelay).toLong()
        return when (loopType) {
            AnimationLoopType.LoopForever -> (index % count).toInt()
            AnimationLoopType.LoopOnce -> index.coerceAtMost(count - 1L).toInt()
        }
    }

    override fun onUpdate(clock: FrameClock) {
        if (frames.size > 1) {
            texture = frames[frameIndexAt(timing.time * 1000.0 - playbackStart)]
        }
        super.onUpdate(clock)
    }
}
