package com.osudroid.storyboard

import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.math.Easing

/**
 * What a storyboard command changes of its element, as osu!lazer's `StoryboardCommand` subclasses.
 */
enum class StoryboardProperty {
    X,
    Y,
    Scale,
    VectorScale,

    /**
     * In degrees: the radians of the files are converted as they're read.
     */
    Rotation,
    Colour,
    Alpha,

    /**
     * Additive blending, as 1 while it's on.
     */
    Blending,
    FlipH,
    FlipV
}

/**
 * A command: [property] goes from [startValue] to [endValue] between [startTime] and [endTime], in milliseconds, as
 * osu!lazer's `StoryboardCommand`. An end before the start is moved to the start.
 *
 * Values are a `Float` for every property but [StoryboardProperty.VectorScale] (a [Vec2]),
 * [StoryboardProperty.Colour] (a [Color3]) and the switches ([StoryboardProperty.Blending],
 * [StoryboardProperty.FlipH], [StoryboardProperty.FlipV], a `Boolean`).
 */
class StoryboardCommand<T : Any>(
    val property: StoryboardProperty,
    val easing: Easing,
    val startTime: Double,
    endTime: Double,
    val startValue: T,
    val endValue: T,

    /**
     * The loop it's in, whose start [startTime] and [endTime] are offset by, null for one outside of a loop.
     */
    val loop: StoryboardLoopingGroup? = null
) {

    val endTime = maxOf(startTime, endTime)

    val duration
        get() = endTime - startTime

    override fun toString() = "$property $startTime -> $endTime, $startValue -> $endValue"
}

/**
 * The commands of an element, or of one of its loops or triggers, as osu!lazer's `StoryboardCommandGroup`: each
 * property's, sorted by their start and then their end.
 */
open class StoryboardCommandGroup {

    private val byProperty = Array(StoryboardProperty.entries.size) { ArrayList<StoryboardCommand<*>>() }

    /**
     * The earliest start of its commands, [Double.MAX_VALUE] without any.
     */
    var startTime = Double.MAX_VALUE
        private set

    /**
     * The latest end of its commands, -[Double.MAX_VALUE] without any.
     */
    var endTime = -Double.MAX_VALUE
        private set

    val duration
        get() = endTime - startTime

    var hasCommands = false
        private set

    /**
     * The commands changing [property], in order.
     */
    operator fun get(property: StoryboardProperty): List<StoryboardCommand<*>> = byProperty[property.ordinal]

    /**
     * Every command, property by property.
     */
    val allCommands: Sequence<StoryboardCommand<*>>
        get() = byProperty.asSequence().flatMap { it }

    fun <T : Any> add(property: StoryboardProperty, easing: Easing, startTime: Double, endTime: Double, startValue: T, endValue: T) {
        addCommand(createCommand(property, easing, startTime, endTime, startValue, endValue))
    }

    /**
     * Makes the command to add, which a loop offsets by its start.
     */
    protected open fun <T : Any> createCommand(
        property: StoryboardProperty,
        easing: Easing,
        startTime: Double,
        endTime: Double,
        startValue: T,
        endValue: T
    ) = StoryboardCommand(property, easing, startTime, endTime, startValue, endValue)

    private fun addCommand(command: StoryboardCommand<*>) {
        val list = byProperty[command.property.ordinal]

        // Sorted by start then end, the ones equal in the order they were added.
        var index = list.size
        while (index > 0 && compare(list[index - 1], command) > 0) {
            index--
        }
        list.add(index, command)

        hasCommands = true
        startTime = minOf(startTime, command.startTime)
        endTime = maxOf(endTime, command.endTime)
    }

    private fun compare(a: StoryboardCommand<*>, b: StoryboardCommand<*>): Int {
        val result = a.startTime.compareTo(b.startTime)
        return if (result != 0) result else a.endTime.compareTo(b.endTime)
    }
}

/**
 * The commands of a loop (`L`), played [totalIterations] times from [loopStartTime], as osu!lazer's
 * `StoryboardLoopingGroup`. Its commands are offset by [loopStartTime], and each starts again every [duration] of the
 * group.
 */
class StoryboardLoopingGroup(val loopStartTime: Double, repeatCount: Int) : StoryboardCommandGroup() {

    /**
     * How many times it plays, at least once.
     */
    val totalIterations = repeatCount.coerceAtLeast(0) + 1

    override fun <T : Any> createCommand(
        property: StoryboardProperty,
        easing: Easing,
        startTime: Double,
        endTime: Double,
        startValue: T,
        endValue: T
    ) = StoryboardCommand(property, easing, loopStartTime + startTime, loopStartTime + endTime, startValue, endValue, this)

    override fun toString() = "$loopStartTime x$totalIterations"
}

/**
 * The commands of a trigger (`T`): played from the time [triggerName] happens while it's between [triggerStartTime]
 * and [triggerEndTime], as osu!lazer's `StoryboardTriggerGroup`. Its commands' times are relative to the trigger.
 */
class StoryboardTriggerGroup(
    val triggerName: String,
    val triggerStartTime: Double,
    val triggerEndTime: Double,
    val groupNumber: Int
) : StoryboardCommandGroup() {

    fun isActiveAt(time: Double) = time in triggerStartTime..triggerEndTime

    override fun toString() = "$triggerName $triggerStartTime -> $triggerEndTime ($groupNumber)"
}
