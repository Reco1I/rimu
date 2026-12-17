package com.osudroid.storyboard

import com.reco1l.verktex.data.Vec2

/**
 * A beatmap's storyboard: the elements of its `.osu`'s and its set's `.osb`'s events, in layers, as osu!lazer's
 * `Storyboard`.
 */
class Storyboard {

    private val layers = LinkedHashMap<String, StoryboardLayer>()

    // The depth of the front-most layer but the overlay, custom layers going in front of it.
    private var minimumLayerDepth = 0

    /**
     * Whether the skin's textures are preferred to the storyboard's own, `UseSkinSprites` of `[General]`.
     */
    var useSkinSprites = false

    /**
     * Whether it's 854x480 rather than 640x480, `WidescreenStoryboard` of `[General]`.
     */
    var isWidescreen = false

    init {
        layers[VIDEO] = StoryboardLayer(VIDEO, 4, isMasking = false)
        layers[BACKGROUND] = StoryboardLayer(BACKGROUND, 3)
        layers[FAIL] = StoryboardLayer(FAIL, 2, isVisibleWhenPassing = false)
        layers[PASS] = StoryboardLayer(PASS, 1, isVisibleWhenFailing = false)
        layers[FOREGROUND] = StoryboardLayer(FOREGROUND, 0)
        layers[OVERLAY] = StoryboardLayer(OVERLAY, Int.MIN_VALUE)
    }

    /**
     * The layers, from the back to the front.
     */
    val layersInDrawOrder: List<StoryboardLayer>
        get() = layers.values.sortedByDescending { it.depth }

    val allLayers: Collection<StoryboardLayer>
        get() = layers.values

    /**
     * The layer [name], made in front of the others (but the overlay) if it's not one of osu!'s.
     */
    fun getLayer(name: String): StoryboardLayer = layers.getOrPut(name) {
        StoryboardLayer(name, --minimumLayerDepth)
    }

    /**
     * Whether an element is drawn: a sprite or an animation with commands.
     */
    val hasDrawable: Boolean
        get() = layers.values.any { layer -> layer.elements.any { it.isDrawable } }

    /**
     * Whether it has samples.
     */
    val hasSamples: Boolean
        get() = layers.values.any { layer -> layer.elements.any { it is StoryboardSample } }

    /**
     * The earliest time an element exists at, in milliseconds, null without elements. A sample counts its start.
     */
    val earliestEventTime: Double? by lazy {
        timedElements().minOfOrNull { it.startTime }
    }

    /**
     * The latest time an element ends at, in milliseconds, null without elements. A sample counts its start.
     */
    val latestEventTime: Double? by lazy {
        timedElements().maxOfOrNull { it.endTime }
    }

    // The elements with a time: the samples and the sprites with commands.
    private fun timedElements() = layers.values.asSequence().flatMap { it.elements }.filter { it is StoryboardSample || it.isDrawable }

    /**
     * Whether its background layer shows the beatmap's background [backgroundFilename], so the beatmap's background
     * is hidden while it's shown.
     */
    fun replacesBackground(backgroundFilename: String?): Boolean {
        if (backgroundFilename.isNullOrEmpty() || !hasDrawable) {
            return false
        }
        val background = normalizePath(backgroundFilename)
        return getLayer(BACKGROUND).elements.any { it is StoryboardSprite && normalizePath(it.path) == background }
    }

    companion object {
        const val VIDEO = "Video"
        const val BACKGROUND = "Background"
        const val FAIL = "Fail"
        const val PASS = "Pass"
        const val FOREGROUND = "Foreground"
        const val OVERLAY = "Overlay"

        /**
         * The width of a storyboard, 640 or 854 when it's widescreen, and its height.
         */
        const val WIDTH = 640f
        const val WIDESCREEN_WIDTH = 854f
        const val HEIGHT = 480f

        /**
         * [path] as storyboards refer to files whatever their case: relative, with `/` between folders, in lowercase.
         */
        fun normalizePath(path: String) = path.trim().trim('"').replace('\\', '/').trimStart('/').lowercase()
    }
}

/**
 * A layer of a [Storyboard], whose elements are drawn in the order they were read, as osu!lazer's
 * `StoryboardLayer`. A greater [depth] is drawn further back.
 */
class StoryboardLayer(
    val name: String,
    val depth: Int,
    val isMasking: Boolean = true,
    val isVisibleWhenPassing: Boolean = true,
    val isVisibleWhenFailing: Boolean = true
) {
    val elements = ArrayList<StoryboardElement>()

    fun add(element: StoryboardElement) {
        elements += element
    }

    override fun toString() = name
}

/**
 * Something of a storyboard, at a time, in milliseconds.
 */
sealed interface StoryboardElement {

    /**
     * The file it shows or plays, as the storyboard names it.
     */
    val path: String

    val startTime: Double

    val endTime: Double

    /**
     * Whether it's drawn.
     */
    val isDrawable: Boolean
}

/**
 * Where an element was read from: the beatmap's `.osu`, or the set's `.osb`, which every beatmap of the set shares.
 */
enum class StoryboardElementSource {
    Beatmap,
    Shared
}

/**
 * A sprite showing [path] at [initialPosition] (storyboard pixels) from its [origin], as osu!lazer's
 * `StoryboardSprite`.
 */
open class StoryboardSprite(
    val source: StoryboardElementSource,
    override val path: String,
    val origin: Vec2,
    val initialPosition: Vec2
) : StoryboardElement {

    val commands = StoryboardCommandGroup()

    val loopingGroups = ArrayList<StoryboardLoopingGroup>()

    val triggerGroups = ArrayList<StoryboardTriggerGroup>()

    override val isDrawable: Boolean
        get() = hasCommands

    val hasCommands: Boolean
        get() = commands.hasCommands || loopingGroups.any { it.hasCommands }

    /**
     * When it shows: its first alpha command that shows it, when the first one starts it invisible, so a fade from 0
     * to 0 long before doesn't keep it alive, otherwise its first command, as osu!lazer's.
     */
    override val startTime: Double
        get() {
            val alphaCommands = ArrayList<StoryboardCommand<*>>()

            fun addUntilVisible(commands: List<StoryboardCommand<*>>) {
                for (command in commands) {
                    alphaCommands += command
                    if (command.isVisibleAtStartOrEnd()) {
                        break
                    }
                }
            }

            addUntilVisible(commands[StoryboardProperty.Alpha])
            for (loop in loopingGroups) {
                addUntilVisible(loop[StoryboardProperty.Alpha])
            }

            if (alphaCommands.isNotEmpty()) {
                val firstAlpha = alphaCommands.minBy { it.startTime }
                val firstVisibleAlpha = alphaCommands.filter { it.isVisibleAtStartOrEnd() }.minByOrNull { it.startTime }

                if (firstAlpha.startValue as Float == 0f && firstVisibleAlpha != null) {
                    return firstVisibleAlpha.startTime
                }
            }

            return earliestTransformTime
        }

    /**
     * The start of its first command, its loops' included.
     */
    val earliestTransformTime: Double
        get() {
            var earliest = commands.startTime
            for (loop in loopingGroups) {
                earliest = minOf(earliest, loop.startTime)
            }
            return earliest
        }

    /**
     * The end of its last command, a loop counting its first iteration alone, as osu!stable does.
     */
    override val endTime: Double
        get() {
            var latest = commands.endTime
            for (loop in loopingGroups) {
                latest = maxOf(latest, loop.endTime)
            }
            return latest
        }

    /**
     * Until when it's shown: the end of its last command, a loop counting all its iterations.
     */
    val endTimeForDisplay: Double
        get() {
            var latest = commands.endTime
            for (loop in loopingGroups) {
                latest = maxOf(latest, loop.startTime + loop.duration * loop.totalIterations)
            }
            return latest
        }

    fun addLoopingGroup(loopStartTime: Double, repeatCount: Int) =
        StoryboardLoopingGroup(loopStartTime, repeatCount).also { loopingGroups += it }

    fun addTriggerGroup(triggerName: String, startTime: Double, endTime: Double, groupNumber: Int) =
        StoryboardTriggerGroup(triggerName, startTime, endTime, groupNumber).also { triggerGroups += it }

    private fun StoryboardCommand<*>.isVisibleAtStartOrEnd() = startValue as Float > 0f || endValue as Float > 0f

    override fun toString() = path
}

/**
 * How an animation goes on after its last frame.
 */
enum class AnimationLoopType {
    LoopForever,
    LoopOnce
}

/**
 * A sprite showing [frameCount] frames, `name0.png`, `name1.png`… for a [path] `name.png`, each [frameDelay]
 * milliseconds, as osu!lazer's `StoryboardAnimation`.
 */
class StoryboardAnimation(
    source: StoryboardElementSource,
    path: String,
    origin: Vec2,
    initialPosition: Vec2,
    val frameCount: Int,
    val frameDelay: Double,
    val loopType: AnimationLoopType
) : StoryboardSprite(source, path, origin, initialPosition) {

    /**
     * The path of the frame [index].
     */
    fun framePath(index: Int): String {
        val dot = path.lastIndexOf('.')
        return if (dot < 0) "$path$index" else path.substring(0, dot) + index + path.substring(dot)
    }
}

/**
 * A sound played at [startTime], at a [volume] from 0 to 100, as osu!lazer's `StoryboardSampleInfo`.
 */
class StoryboardSample(
    val source: StoryboardElementSource,
    override val path: String,
    override val startTime: Double,
    val volume: Int
) : StoryboardElement {

    override val endTime: Double
        get() = startTime

    override val isDrawable: Boolean
        get() = false

    override fun toString() = path
}
