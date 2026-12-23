package com.osudroid.ui.storyboard

import com.reco1l.verktex.data.LayoutConstraints
import com.osudroid.storyboard.StoryboardCommand
import com.osudroid.storyboard.StoryboardCommandGroup
import com.osudroid.storyboard.StoryboardProperty
import com.osudroid.storyboard.StoryboardSprite
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.px
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.AnimatableFloat
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.TransformSequence
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.ui.resetAnimatedState
import com.reco1l.verktex.ui.transformsAt
import kotlin.math.abs

/**
 * A storyboard sprite, as osu!lazer's `DrawableStoryboardSprite`: placed in storyboard pixels in its layer, its
 * commands played as kept transforms on the clock of the storyboard, in seconds, so its state depends on the time
 * alone. Pooled: [apply] shows an element, [free] makes it ready for another.
 */
open class DrawableStoryboardSprite : Sprite() {

    /**
     * The element shown, null while it's free.
     */
    var element: StoryboardSprite? = null
        private set

    // What the commands change that the sprite can't hold as they are: they make its scale, flips and blending in
    // onUpdate. The scale is the uniform one (S) times the vector one (V), the switches are on above a half.
    private var uniformScale = 1f
    private var vectorScaleX = 1f
    private var vectorScaleY = 1f
    private var flipH = 0f
    private var flipV = 0f
    private var additive = 0f

    private val uniformScaleProperty = animatableFloat({ uniformScale }, { uniformScale = it })
    private val vectorScaleXProperty = animatableFloat({ vectorScaleX }, { vectorScaleX = it })
    private val vectorScaleYProperty = animatableFloat({ vectorScaleY }, { vectorScaleY = it })
    private val flipHProperty = animatableFloat({ flipH }, { flipH = it })
    private val flipVProperty = animatableFloat({ flipV }, { flipV = it })
    private val additiveProperty = animatableFloat({ additive }, { additive = it })


    /**
     * Shows [element] with [texture], placing its commands as kept transforms.
     */
    open fun apply(element: StoryboardSprite, texture: TextureReference?) {
        this.element = element
        this.texture = texture

        // Its own size, whatever the size of its layer.
        val region = texture?.region
        setSize(region?.displayWidth ?: 0f, region?.displayHeight ?: 0f)

        anchor = Anchor.TopLeft
        origin = element.origin
        scaleOrigin = element.origin
        rotationOrigin = element.origin

        translationX = element.initialPosition.x.px
        translationY = element.initialPosition.y.px

        applyCommands(element)
    }

    // Its size is its texture's whatever its layer's, as a storyboard's sprites are often larger than the storyboard
    // (e.g. bars moving in from outside of it): never limited by the size of its parent.
    override fun adjustParentConstraints(constraints: LayoutConstraints) = UNBOUNDED

    /**
     * Forgets the element shown, back to the state of a new sprite.
     */
    open fun free() {
        resetAnimatedState()
        element = null
        texture = null
        uniformScale = 1f
        vectorScaleX = 1f
        vectorScaleY = 1f
        flipH = 0f
        flipV = 0f
        additive = 0f
        isVisible = true
    }

    // Every command, the loops' included, as kept transforms in the order they start, as osu!lazer applies them.
    private fun applyCommands(element: StoryboardSprite) {
        val commands = ArrayList<StoryboardCommand<*>>()
        commands.addAll(element.commands.allCommands)
        for (loop in element.loopingGroups) {
            commands.addAll(loop.allCommands)
        }
        commands.sortBy { it.startTime }

        for (command in commands) {
            applyCommand(command, command.startTime)
        }
    }

    /**
     * Places the transforms of the commands of [group] (a trigger's), which start [time] milliseconds after it
     * fired, in the order they start.
     */
    fun applyTriggeredCommands(group: StoryboardCommandGroup, time: Double) {
        for (command in group.allCommands.sortedBy { it.startTime }) {
            applyCommand(command, time + command.startTime)
        }
    }

    private fun applyCommand(command: StoryboardCommand<*>, startTime: Double) {
        val start = (startTime / 1000).toFloat()
        val duration = (command.duration / 1000).toFloat()
        val easing = command.easing

        // A loop plays every command again each duration of the loop, as osu!framework's Loop.
        val loop = command.loop
        val loopPeriod = ((loop?.duration ?: 0.0) / 1000).toFloat()
        val iterations = if (loop != null && loopPeriod > 0f) loop.totalIterations else 1

        fun TransformSequence.looped() = if (iterations > 1) loop(iterations, loopPeriod) else this

        transformsAt(start) {
            when (command.property) {
                StoryboardProperty.X -> translateToX(command.endFloat, duration, easing).from(command.startFloat).looped()
                StoryboardProperty.Y -> translateToY(command.endFloat, duration, easing).from(command.startFloat).looped()
                StoryboardProperty.Rotation -> rotateTo(command.endFloat, duration, easing).from(command.startFloat).looped()
                StoryboardProperty.Alpha -> fadeTo(command.endFloat, duration, easing).from(command.startFloat).looped()

                StoryboardProperty.Scale ->
                    animate(uniformScaleProperty, command.endFloat, duration, easing).from(command.startFloat).looped()

                StoryboardProperty.VectorScale -> {
                    val from = command.startValue as Vec2
                    val to = command.endValue as Vec2
                    animate(vectorScaleXProperty, to.x, duration, easing).from(from.x).looped()
                    animate(vectorScaleYProperty, to.y, duration, easing).from(from.y).looped()
                }

                StoryboardProperty.Colour ->
                    colorTo(command.endValue as Color3, duration, easing).from(command.startValue as Color3).looped()

                StoryboardProperty.Blending -> applySwitch(additiveProperty, command, duration, iterations, loopPeriod)
                StoryboardProperty.FlipH -> applySwitch(flipHProperty, command, duration, iterations, loopPeriod)
                StoryboardProperty.FlipV -> applySwitch(flipVProperty, command, duration, iterations, loopPeriod)
            }
        }
    }

    // A switch is set to its start value at the start and to its end value at the end, as osu!lazer's TransformTo.
    // Before its first command it's held at the start value only when it has no duration, as ApplyInitialValue.
    private fun TransformSequence.applySwitch(
        property: AnimatableFloat,
        command: StoryboardCommand<*>,
        duration: Float,
        iterations: Int,
        loopPeriod: Float
    ) {
        val startValue = if (command.startValue as Boolean) 1f else 0f
        val endValue = if (command.endValue as Boolean) 1f else 0f

        fun TransformSequence.looped() = if (iterations > 1) loop(iterations, loopPeriod) else this

        if (duration <= 0f) {
            animate(property, startValue).from(startValue).looped()
            return
        }

        animate(property, startValue).from(0f).looped()
        delay(duration)
        animate(property, endValue).looped()
    }

    override fun onUpdate(clock: FrameClock) {
        // In osu!stable an alpha above 1 wraps, which storyboards use for flickering.
        if (alpha > 1f) {
            alpha %= 1f
        }

        val scaleX = uniformScale * vectorScaleX
        val scaleY = uniformScale * vectorScaleY

        // Flipped in place, as osu!lazer's negative scale around a mirrored origin: a flip and a negative scale cancel.
        flippedHorizontal = (flipH >= 0.5f) xor (scaleX < 0f)
        flippedVertical = (flipV >= 0.5f) xor (scaleY < 0f)
        this.scaleX = abs(scaleX)
        this.scaleY = abs(scaleY)

        blendMode = if (additive >= 0.5f) BlendMode.Additive else BlendMode.Alpha

        val x = translationX.resolve(0f)
        val y = translationY.resolve(0f)
        isVisible = !x.isNaN() && !y.isNaN()

        super.onUpdate(clock)
    }

    private val StoryboardCommand<*>.startFloat
        get() = startValue as Float

    private val StoryboardCommand<*>.endFloat
        get() = endValue as Float

    private companion object {
        val UNBOUNDED = LayoutConstraints(0f, Float.POSITIVE_INFINITY, 0f, Float.POSITIVE_INFINITY)
    }
}
