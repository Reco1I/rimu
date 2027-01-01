package com.osudroid.ui.scenes.editor

import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.HitSampleInfo
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.useStandardCircleSize
import com.osudroid.game.GameplaySliderPath
import com.osudroid.game.convertSliderPath
import com.osudroid.game.createSliderRenderPath
import com.osudroid.skinning.resolveComboColors
import com.osudroid.skinning.resolveSliderBorderColor
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.math.Path
import kotlinx.coroutines.CoroutineScope

/**
 * A hit object of the beatmap edited as the game has it, with what the editor shows of it.
 *
 * @property id The id of the object in the beatmap's document.
 */
class EditorObject(val id: Int, val hitObject: HitObject, val comboColor: Color4, scope: CoroutineScope?) {

    val startTime = hitObject.startTime
    val endTime = hitObject.endTime

    val scale = hitObject.gameplayScale
    val radius = hitObject.gameplayRadius.toFloat()

    /**
     * How far from its position in the file gameplay shows it, for the objects stacked on it, or it on others, to be seen.
     */
    val stackOffset: Vec2 = hitObject.gameplayStackOffset

    /**
     * The path of a slider, relative to its head, and the one its body is drawn along.
     */
    val path: GameplaySliderPath? = (hitObject as? Slider)?.let { convertSliderPath(it, scope) }
    val renderPath: Path? = (hitObject as? Slider)?.let { createSliderRenderPath(it, scope) }

    /**
     * Whether it's shown at [time]: from the time it is in gameplay until a while after its end, so that what was just
     * played or placed can still be selected.
     */
    fun isShownAt(time: Double) = time >= startTime - hitObject.timePreempt && time <= endTime + FADE_OUT_DURATION

    /**
     * How opaque it is at [time].
     */
    fun alphaAt(time: Double): Float = when {
        time < startTime -> (time - (startTime - hitObject.timePreempt)) / hitObject.timeFadeIn
        time > endTime -> 1 - (time - endTime) / FADE_OUT_DURATION
        else -> 1.0
    }.toFloat().coerceIn(0f, 1f)

    /**
     * How far [point] is from it, when it's at [position], 0 for a point on it.
     */
    fun distanceTo(point: Vec2, position: Vec2): Float {
        if (hitObject is Spinner) {
            return (point.distance(position) - SPINNER_RADIUS).coerceAtLeast(0f)
        }

        var distance = point.distance(position)
        val path = path
        if (path != null) {
            for (i in 1 until path.anchorCount) {
                val a = Vec2(position.x + path.getX(i - 1), position.y + path.getY(i - 1))
                val b = Vec2(position.x + path.getX(i), position.y + path.getY(i))
                distance = minOf(distance, distanceToSegment(point, a, b))
            }
        }
        return (distance - radius).coerceAtLeast(0f)
    }

    private fun distanceToSegment(point: Vec2, a: Vec2, b: Vec2): Float {
        val segment = b - a
        val lengthSquared = segment.dot(segment)
        val t = if (lengthSquared == 0f) 0f else ((point - a).dot(segment) / lengthSquared).coerceIn(0f, 1f)
        return point.distance(a + segment * t)
    }

    companion object {

        /**
         * How long an object takes to disappear after its end, in milliseconds.
         */
        const val FADE_OUT_DURATION = 700.0

        // The part of a spinner that's pressed to select it, in osu!pixels.
        private const val SPINNER_RADIUS = 80f
    }
}

/**
 * The sounds of a hit object, or of a part of a slider, played at [time].
 */
class EditorHitSound(val time: Double, val samples: List<HitSampleInfo>)

/**
 * The hit objects of a beatmap as the game has them, in the order they start.
 *
 * @property document The beatmap they were read from, `null` for none.
 */
class EditorObjects private constructor(
    val document: BeatmapDocument?,
    val objects: List<EditorObject>,
    val hitSounds: List<EditorHitSound>,
    val sliderBorderColor: Color4
) {

    private val byId by lazy { objects.associateBy { it.id } }

    operator fun get(id: Int): EditorObject? = byId[id]

    companion object {

        val Empty = EditorObjects(null, emptyList(), emptyList(), Color4.White)

        /**
         * The objects of [document], whose file is at [path], as large as osu!standard's with [usesStandardCircleSize]. It
         * reads the whole beatmap: it's called in the background.
         */
        fun of(document: BeatmapDocument, path: String, scope: CoroutineScope, usesStandardCircleSize: Boolean = false): EditorObjects {
            if (document.hitObjects.isEmpty()) {
                return Empty
            }

            val parsed = document.toBeatmap(path, scope)
            if (usesStandardCircleSize) {
                parsed.useStandardCircleSize()
            }
            val beatmap = parsed.createDroidPlayableBeatmap(scope = scope)
            val hitObjects = beatmap.hitObjects.objects
            check(hitObjects.size == document.hitObjects.size) { "The game reads ${hitObjects.size} of ${document.hitObjects.size} objects" }

            val colors = beatmap.colors.resolveComboColors()
            val objects = hitObjects.mapIndexed { i, hitObject ->
                EditorObject(document.hitObjects[i].id, hitObject, colors[hitObject.comboIndexWithOffsets.mod(colors.size)], scope)
            }

            val hitSounds = hitObjects.flatMap { hitObject ->
                if (hitObject is Slider) hitObject.nestedHitObjects.map { EditorHitSound(it.startTime, it.samples) }
                else listOf(EditorHitSound(hitObject.endTime, hitObject.samples))
            }.sortedBy { it.time }

            return EditorObjects(document, objects, hitSounds, beatmap.colors.resolveSliderBorderColor())
        }
    }
}
