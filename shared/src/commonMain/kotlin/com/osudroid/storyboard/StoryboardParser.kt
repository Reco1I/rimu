package com.osudroid.storyboard

import com.reco1l.verktex.Logger
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.math.Easing
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.round
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive

/**
 * Reads a storyboard from the text of a beatmap's `.osu` file and of its set's `.osb`, as osu!lazer's
 * `LegacyStoryboardDecoder`: their `[General]` (`UseSkinSprites`, `WidescreenStoryboard`), `[Variables]` and the
 * sprites, animations, samples and their commands of their `[Events]`. Backgrounds, videos and breaks are the
 * beatmap's, read by its parser. A line it can't read is skipped.
 */
object StoryboardParser {

    private const val TAG = "StoryboardParser"

    private const val LATEST_VERSION = 14

    private val SECTION = Regex("^\\[(.+)]$")
    private val FORMAT_VERSION = Regex("osu file format v(\\d+)")

    /**
     * Reads the storyboard of [beatmapText], the `.osu` file whose events are the beatmap's own, and [sharedText],
     * the set's `.osb`, whose every beatmap shows. Either can be null.
     */
    fun parse(beatmapText: String?, sharedText: String?, scope: CoroutineScope? = null): Storyboard {
        val storyboard = Storyboard()
        val sources = listOfNotNull(
            beatmapText?.let { it to StoryboardElementSource.Beatmap },
            sharedText?.let { it to StoryboardElementSource.Shared }
        )

        // The beatmap's version applies to both, an .osb having none of its own.
        val formatVersion = beatmapText?.let { FORMAT_VERSION.find(it.take(256))?.groupValues?.get(1)?.toIntOrNull() } ?: LATEST_VERSION

        // Variables first, so that an .osb's apply to its events wherever its section is.
        val variables = LinkedHashMap<String, String>()
        for ((text, _) in sources) {
            forEachLine(text) { section, line ->
                if (section == "Variables") {
                    val separator = line.indexOf('=')
                    if (separator > 0) {
                        variables[line.substring(0, separator).trim()] = line.substring(separator + 1).trim()
                    }
                }
            }
        }

        for ((text, source) in sources) {
            val reader = EventReader(storyboard, source, formatVersion, variables)

            forEachLine(text) { section, line ->
                scope?.ensureActive()

                when (section) {
                    "General" -> readGeneral(storyboard, line)
                    "Events" -> try {
                        reader.read(line)
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        Logger.w(TAG, "Skipped the storyboard line \"$line\": ${e.message}")
                    }
                }
            }
        }

        return storyboard
    }

    private fun readGeneral(storyboard: Storyboard, line: String) {
        val separator = line.indexOf(':')
        if (separator < 0) {
            return
        }

        val value = line.substring(separator + 1).trim()
        when (line.substring(0, separator).trim()) {
            "UseSkinSprites" -> storyboard.useSkinSprites = value == "1"
            "WidescreenStoryboard" -> storyboard.isWidescreen = value.toIntOrNull() == 1
        }
    }

    // Calls [action] with the section and each line of [text] that isn't blank nor a comment, the indentation of the
    // events' commands kept.
    private inline fun forEachLine(text: String, action: (section: String, line: String) -> Unit) {
        var section = ""

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trimEnd('\r', '\n', ' ', '\t')
            if (line.isBlank() || line.trimStart().startsWith("//")) {
                continue
            }

            val header = SECTION.matchEntire(line.trim())
            if (header != null) {
                section = header.groupValues[1]
                continue
            }

            action(section, line)
        }
    }


    private class EventReader(
        private val storyboard: Storyboard,
        private val source: StoryboardElementSource,
        private val formatVersion: Int,
        variables: Map<String, String>
    ) {

        // Longest names first, so that $ab isn't replaced as $a followed by "b".
        private val variables = variables.entries.sortedByDescending { it.key.length }

        private var sprite: StoryboardSprite? = null
        private var group: StoryboardCommandGroup? = null

        fun read(rawLine: String) {
            var line = rawLine
            if ('$' in line) {
                // Each variable once, as osu!stable: a variable referring to itself doesn't recurse.
                for ((name, value) in variables) {
                    line = line.replace(name, value)
                }
            }

            var depth = 0
            while (depth < line.length && (line[depth] == ' ' || line[depth] == '_')) {
                depth++
            }

            val split = line.substring(depth).split(',')

            if (depth == 0) {
                readElement(split)
            } else {
                readCommand(split, depth)
            }
        }

        private fun readElement(split: List<String>) {
            sprite = null
            group = null

            when (split[0].trim()) {
                // The beatmap's background, video, breaks and colour are read with it.
                "0", "Background", "1", "Video", "2", "Break", "3", "Colour" -> Unit

                "4", "Sprite" -> {
                    val sprite = StoryboardSprite(
                        source,
                        path = cleanFilename(split[3]),
                        origin = parseOrigin(split[2]),
                        initialPosition = Vec2(parseCoordinate(split[4]), parseCoordinate(split[5]))
                    )
                    storyboard.getLayer(parseLayer(split[1])).add(sprite)
                    this.sprite = sprite
                }

                "6", "Animation" -> {
                    var frameDelay = split[7].trim().toDouble()

                    if (formatVersion < 6) {
                        // As osu!stable, however odd it is.
                        frameDelay = round(0.015 * frameDelay) * 1.186 * (1000 / 60.0)
                    }

                    val animation = StoryboardAnimation(
                        source,
                        path = cleanFilename(split[3]),
                        origin = parseOrigin(split[2]),
                        initialPosition = Vec2(parseCoordinate(split[4]), parseCoordinate(split[5])),
                        frameCount = parseInt(split[6]),
                        frameDelay = frameDelay,
                        loopType = if (split.size > 8) parseLoopType(split[8]) else AnimationLoopType.LoopForever
                    )
                    storyboard.getLayer(parseLayer(split[1])).add(animation)
                    sprite = animation
                }

                "5", "Sample" -> {
                    val sample = StoryboardSample(
                        source,
                        path = cleanFilename(split[3]),
                        startTime = split[1].trim().toDouble(),
                        volume = if (split.size > 4) split[4].trim().toFloat().toInt() else 100
                    )
                    storyboard.getLayer(parseLayer(split[2])).add(sample)
                }

                else -> throw IllegalArgumentException("Unknown event type: ${split[0]}")
            }
        }

        private fun readCommand(split: List<String>, depth: Int) {
            val sprite = sprite ?: return

            // A command at the first level leaves the loop or trigger it followed.
            if (depth < 2) {
                group = sprite.commands
            }

            when (val type = split[0].trim()) {
                "T" -> {
                    val startTime = if (split.size > 2) split[2].trim().toDouble() else -Double.MAX_VALUE
                    val endTime = if (split.size > 3) split[3].trim().toDouble() else Double.MAX_VALUE
                    // Negated as osu!stable does.
                    val groupNumber = if (split.size > 4) -parseInt(split[4]) else 0
                    group = sprite.addTriggerGroup(split[1].trim(), startTime, endTime, groupNumber)
                }

                "L" -> {
                    val startTime = split[1].trim().toDouble()
                    val repeatCount = parseInt(split[2])
                    group = sprite.addLoopingGroup(startTime, max(0, repeatCount - 1))
                }

                else -> readTimedCommand(type, split)
            }
        }

        private fun readTimedCommand(type: String, split: List<String>) {
            val group = group ?: return

            val easing = easing(parseInt(split[1]))
            val startTime = split[2].trim().toDouble()
            val endTime = split.getOrNull(3)?.trim()?.takeIf { it.isNotEmpty() }?.toDouble() ?: startTime

            fun float(index: Int) = split[index].trim().toFloat()
            fun floatOr(index: Int, default: Float) = if (split.size > index) float(index) else default

            when (type) {
                "F", "S", "R", "MX", "MY" -> {
                    val property = when (type) {
                        "F" -> StoryboardProperty.Alpha
                        "S" -> StoryboardProperty.Scale
                        "R" -> StoryboardProperty.Rotation
                        "MX" -> StoryboardProperty.X
                        else -> StoryboardProperty.Y
                    }
                    var start = float(4)
                    var end = floatOr(5, start)

                    if (property == StoryboardProperty.Rotation) {
                        start = toDegrees(start)
                        end = toDegrees(end)
                    }
                    group.add(property, easing, startTime, endTime, start, end)
                }

                "M" -> {
                    val startX = float(4)
                    val startY = float(5)
                    group.add(StoryboardProperty.X, easing, startTime, endTime, startX, floatOr(6, startX))
                    group.add(StoryboardProperty.Y, easing, startTime, endTime, startY, floatOr(7, startY))
                }

                "V" -> {
                    val startX = float(4)
                    val startY = float(5)
                    group.add(
                        StoryboardProperty.VectorScale, easing, startTime, endTime,
                        Vec2(startX, startY), Vec2(floatOr(6, startX), floatOr(7, startY))
                    )
                }

                "C" -> {
                    val startRed = float(4)
                    val startGreen = float(5)
                    val startBlue = float(6)
                    group.add(
                        StoryboardProperty.Colour, easing, startTime, endTime,
                        Color3(startRed / 255f, startGreen / 255f, startBlue / 255f),
                        Color3(floatOr(7, startRed) / 255f, floatOr(8, startGreen) / 255f, floatOr(9, startBlue) / 255f)
                    )
                }

                // Switched on from the start, and back off at the end unless it has no duration.
                "P" -> {
                    val property = when (split[4].trim()) {
                        "A" -> StoryboardProperty.Blending
                        "H" -> StoryboardProperty.FlipH
                        "V" -> StoryboardProperty.FlipV
                        else -> return
                    }
                    group.add(property, easing, startTime, endTime, true, startTime == endTime)
                }

                else -> throw IllegalArgumentException("Unknown command type: $type")
            }
        }
    }

    // Layers, origins and loop types are named or numbered, as osu!'s enums parse.
    private fun parseLayer(value: String) = when (value.trim()) {
        "0", "Background" -> Storyboard.BACKGROUND
        "1", "Fail" -> Storyboard.FAIL
        "2", "Pass" -> Storyboard.PASS
        "3", "Foreground" -> Storyboard.FOREGROUND
        "4", "Overlay" -> Storyboard.OVERLAY
        "5", "Video" -> Storyboard.VIDEO
        else -> throw IllegalArgumentException("Unknown layer: $value")
    }

    private fun parseOrigin(value: String): Vec2 = when (value.trim()) {
        "0", "TopLeft" -> Anchor.TopLeft
        "1", "Centre" -> Anchor.Center
        "2", "CentreLeft" -> Anchor.CenterLeft
        "3", "TopRight" -> Anchor.TopRight
        "4", "BottomCentre" -> Anchor.BottomCenter
        "5", "TopCentre" -> Anchor.TopCenter
        "7", "CentreRight" -> Anchor.CenterRight
        "8", "BottomLeft" -> Anchor.BottomLeft
        "9", "BottomRight" -> Anchor.BottomRight
        // Custom, as osu!lazer.
        "6", "Custom" -> Anchor.TopLeft
        else -> throw IllegalArgumentException("Unknown origin: $value")
    }

    private fun parseLoopType(value: String) = when (value.trim()) {
        "1", "LoopOnce" -> AnimationLoopType.LoopOnce
        else -> AnimationLoopType.LoopForever
    }

    private const val MAX_COORDINATE_VALUE = 131072f

    private fun parseCoordinate(value: String): Float {
        val coordinate = value.trim().toFloat()
        require(coordinate in -MAX_COORDINATE_VALUE..MAX_COORDINATE_VALUE) { "Coordinate out of range: $value" }
        return coordinate
    }

    // Integers written as decimals are read as osu!stable does, truncated.
    private fun parseInt(value: String) = value.trim().toIntOrNull() ?: value.trim().toDouble().toInt()

    private fun cleanFilename(path: String) = path.trim().trim('"').replace("\\\\", "\\")

    private fun toDegrees(radians: Float) = (radians * 180.0 / PI).toFloat()

    /**
     * The easing of osu!'s number [value], in the order of osu!framework's `Easing`. An unknown one is linear.
     */
    fun easing(value: Int): Easing = EASINGS.getOrNull(value) ?: Easing.None

    private val OutPow10 = Easing { x -> (x - 1f).let { it * it.pow(10) } + 1f }

    private val EASINGS = listOf(
        Easing.None, Easing.OutQuad, Easing.InQuad,
        Easing.InQuad, Easing.OutQuad, Easing.InOutQuad,
        Easing.InCubic, Easing.OutCubic, Easing.InOutCubic,
        Easing.InQuart, Easing.OutQuart, Easing.InOutQuart,
        Easing.InQuint, Easing.OutQuint, Easing.InOutQuint,
        Easing.InSine, Easing.OutSine, Easing.InOutSine,
        Easing.InExpo, Easing.OutExpo, Easing.InOutExpo,
        Easing.InCirc, Easing.OutCirc, Easing.InOutCirc,
        Easing.InElastic, Easing.OutElastic, Easing.OutElasticHalf, Easing.OutElasticQuarter, Easing.InOutElastic,
        Easing.InBack, Easing.OutBack, Easing.InOutBack,
        Easing.InBounce, Easing.OutBounce, Easing.InOutBounce,
        OutPow10
    )
}
