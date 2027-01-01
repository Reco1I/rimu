package com.osudroid.ui.scenes.editor

import com.osudroid.beatmaps.hitobjects.CircleSizeCalculator
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.BeatmapEditor
import com.osudroid.editor.PlacementGrid
import com.osudroid.editor.addHitObject
import com.osudroid.editor.addSlider
import com.osudroid.editor.addSpinner
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.snapTime
import com.osudroid.editor.stepTime
import com.osudroid.editor.withAnchors
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.control.Dropdown
import kotlin.math.abs

/**
 * The tabs of the beatmap editor.
 */
enum class EditorTab {
    Playfield,
    ControlPoints,

    /**
     * The metadata and the difficulty settings.
     */
    Beatmap
}

/**
 * What a press on the playfield does.
 */
enum class EditorTool {
    Select,
    Circle,
    Slider,
    Spinner
}

/**
 * What the parts of the beatmap editor's scene share: the beatmap edited, the time, and how it's being edited.
 *
 * @param isSaved Whether the library has the beatmap.
 */
class EditorState(document: BeatmapDocument, isSaved: Boolean = true) {

    val editor = BeatmapEditor(document, isSaved)
    val clock = EditorClock()

    private var menu: Dropdown? = null

    /**
     * Shows a menu of the editor, `null` for none, in place of the one open.
     */
    fun showMenu(menu: Dropdown?) {
        closeMenu()
        this.menu = menu
        menu?.show()
    }

    /**
     * Closes the menu open, and returns whether there was one.
     */
    fun closeMenu(): Boolean {
        val menu = menu?.takeIf { it.isExpanded }
        this.menu = null
        menu?.hideAll()
        return menu != null
    }

    /**
     * What's shown between the bars.
     */
    var tab = EditorTab.Playfield

    /**
     * What a press on the playfield does.
     */
    var tool = EditorTool.Select
        set(value) {
            field = value
            sliderPoints = emptyList()
            selectedAnchor = null
        }

    /**
     * The grid hit objects are placed on. It's not the beatmap's: what's already placed doesn't change with it.
     */
    var grid = PlacementGrid(Settings[OsuSettings.EditorGridSize])
        set(value) {
            field = value
            Settings[OsuSettings.EditorGridSize] = value.size
        }

    /**
     * The part of a beat times snap to: 4 for a quarter.
     */
    var divisor = Settings[OsuSettings.EditorBeatDivisor]
        set(value) {
            field = value
            Settings[OsuSettings.EditorBeatDivisor] = value
        }

    /**
     * Whether pressing an object adds it to the selection, and dragging on the timeline selects a range of it, chosen with
     * a button for touch. The Ctrl key does it while it's held ([addsToSelection]).
     */
    var isMultiSelecting = false

    var isCtrlPressed = false
    var isShiftPressed = false

    val addsToSelection: Boolean
        get() = isMultiSelecting || isCtrlPressed

    /**
     * How wide a second is on the timeline, in dips.
     */
    var timelineScale = 160f
        private set

    /**
     * The points of the slider being drawn, its head first, in the playfield.
     */
    var sliderPoints: List<Vec2> = emptyList()

    /**
     * The anchor selected of the only slider selected, by its index in [EditorHitObject.Slider.anchors].
     */
    var selectedAnchor: Int? = null

    /**
     * The hit objects as the game shows them, which follow the beatmap a moment after it changes.
     */
    var objects = EditorObjects.Empty

    // The objects whose stacking is shown.
    private var stackedObjects = EditorObjects.Empty

    /**
     * Shows the stacking of the beatmap as it is now, once it was read. What's dragged keeps the one it had until it's
     * let go: the beatmap is read a moment after it changes, so the object would jump under the finger as it goes past
     * others.
     */
    fun updateStacking() {
        if (stackedObjects !== objects && !editor.isInGesture && objects.document === editor.document) {
            stackedObjects = objects
        }
    }

    /**
     * How far the object [id] is shown from its position, see [EditorObject.stackOffset]. It's only shown: objects are
     * placed and saved without it.
     */
    fun stackOffsetOf(id: Int): Vec2 = stackedObjects[id]?.stackOffset ?: Vec2.Zero

    /**
     * Where [hitObject] is shown, stacked as in gameplay.
     */
    fun shownPositionOf(hitObject: EditorHitObject): Vec2 = hitObject.position + stackOffsetOf(hitObject.id)

    /**
     * The radius of the objects placed, in osu!pixels, for a beatmap without any to take it from.
     */
    val placementRadius: Float
        get() {
            val circleSize = editor.document[DocumentSection.DIFFICULTY, "CircleSize"]?.toFloatOrNull()?.coerceIn(0f, 10f) ?: 5f
            val droidSize = if (usesStandardCircleSize) CircleSizeCalculator.standardCSToDroidCS(circleSize) else circleSize
            return HitObject.OBJECT_RADIUS * CircleSizeCalculator.droidCSToDroidScale(droidSize)
        }

    /**
     * Whether objects are shown, and tested, as large as osu!standard has them, rather than as the game's gameplay does.
     */
    var usesStandardCircleSize = Settings[OsuSettings.EditorUsesStandardCircleSize]
        set(value) {
            field = value
            Settings[OsuSettings.EditorUsesStandardCircleSize] = value
        }

    /**
     * The time an object placed now is at.
     */
    val placementTime: Double
        get() = editor.document.snapTime(clock.time, divisor)

    /**
     * The only object selected, `null` for none or several.
     */
    val selectedObject: EditorHitObject?
        get() = editor.selection.singleOrNull()?.let { editor.document.hitObject(it) }

    fun zoomTimeline(closer: Boolean) {
        timelineScale = (if (closer) timelineScale * ZOOM_STEP else timelineScale / ZOOM_STEP).coerceIn(MIN_SCALE, MAX_SCALE)
    }

    /**
     * Goes to the next or the previous snap.
     */
    fun step(forward: Boolean) = clock.seek(editor.document.stepTime(clock.time, divisor, forward))

    fun placeCircle(position: Vec2) = place { addHitObject(it, grid.snap(position), EditorHitObject.Circle) }

    /**
     * Places a spinner lasting a measure.
     */
    fun placeSpinner() = place { time ->
        val beats = timingChangeAt(time)?.meter ?: 4
        addSpinner(time, time + beatLengthAt(time) * beats)
    }

    /**
     * Places the slider drawn, if it has more than its head.
     */
    fun finishSlider() {
        val points = sliderPoints
        sliderPoints = emptyList()

        if (points.size >= 2) {
            place { addSlider(it, points.first(), points.drop(1), divisor, curveOf(points.size)) }
        }
    }

    /**
     * The curve a slider through [points] points is drawn with.
     */
    fun curveOf(points: Int) = when (points) {
        2 -> SliderPathType.Linear
        3 -> SliderPathType.PerfectCurve
        else -> SliderPathType.Bezier
    }

    // Adds an object at the time snapped, instead of one starting then, and goes on to where the next would be.
    private inline fun place(add: BeatmapDocument.(time: Double) -> BeatmapDocument) {
        val time = placementTime
        val id = editor.document.nextId

        editor.edit {
            val replaced = hitObjects.filter { abs(it.time - time) < 1 }.mapTo(HashSet()) { it.id }
            (if (replaced.isEmpty()) this else withoutHitObjects(replaced)).add(time)
        }
        editor.select(setOf(id))

        if (Settings[OsuSettings.EditorAdvancesAfterPlacing] && !clock.isPlaying) {
            val placed = editor.document.hitObject(id) ?: return
            clock.seek(editor.document.stepTime(editor.document.endTimeOf(placed), divisor, forward = true))
        }
    }

    /**
     * Changes the anchors of the slider [id] with [change], in the beatmap [from].
     */
    fun changeAnchors(id: Int, from: BeatmapDocument = editor.document, change: (List<Vec2>) -> List<Vec2>) {
        val hitObject = from.hitObject(id) ?: return
        val slider = hitObject.shape as? EditorHitObject.Slider ?: return
        val anchors = change(slider.anchors)

        if (anchors.isNotEmpty()) {
            editor.edit { from.withHitObjects(listOf(hitObject.copy(shape = slider.withAnchors(anchors, from, hitObject.time, divisor)))) }
        }
    }

    /**
     * Deletes the anchor selected, otherwise the objects selected.
     */
    fun delete() {
        val anchor = selectedAnchor
        val slider = selectedObject

        if (anchor != null && slider != null) {
            deleteAnchor(slider.id, anchor)
        } else {
            editor.deleteSelected()
        }
    }

    /**
     * Deletes an anchor of a slider, which keeps at least one after its head.
     */
    fun deleteAnchor(id: Int, index: Int) {
        selectedAnchor = null
        changeAnchors(id) { anchors -> anchors.filterIndexed { i, _ -> i != index } }
    }

    companion object {
        private const val ZOOM_STEP = 1.4f
        private const val MIN_SCALE = 30f
        private const val MAX_SCALE = 900f

        /**
         * What shows an object selected.
         */
        val SelectionColor = Color4(1f, 0.8f, 0.2f)
    }
}
