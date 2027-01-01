package com.osudroid.ui.scenes.editor

import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.moveInPlayfield
import com.osudroid.game.samples.GameplayHitSampleInfo
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.game.GameplayPlayfield
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.HoverEvent
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.input.ScrollEvent
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.ManualClock
import com.reco1l.verktex.ui.container.Container
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The playfield of the beatmap editor: it shows the hit objects at the editor's time, and it's where they're placed,
 * selected and moved, always on the grid.
 */
class EditorPlayfield(private val state: EditorState) : Container() {

    /**
     * What a pointer pressed on the playfield is doing.
     */
    private sealed interface Drag {

        /** Placing an object where it's released. */
        data object Place : Drag

        /** Moving the objects selected by the one pressed, [id], or pressing it if it isn't moved. */
        class Move(val id: Int, val start: Vec2, val wasSelected: Boolean) : Drag

        /** Moving the anchor [index] of the slider [id]. */
        class Anchor(val id: Int, val index: Int) : Drag

        /** Adding an anchor to the slider [id] before the one at [index]. */
        class NewAnchor(val id: Int, val index: Int) : Drag

        /** Selecting what's in the box from [start], added to what was [selected]. */
        class Box(val start: Vec2, val selected: Set<Int>) : Drag
    }

    private val playfield = GameplayPlayfield()
    private val renderer = EditorObjectRenderer(playfield)
    private val overlay = PlayfieldOverlay(state, playfield, renderer)

    // The time the pieces of the skin animate by, in seconds.
    private val objectClock = ManualClock()

    private var drag: Drag? = null
    private var dragPointerId = -1
    private var pressedAt = Vec2.Zero
    private var hasMoved = false

    // What the playfield fills, as high as it can be without cutting its sides.
    private val playfieldSpace = Container()
    private var playfieldHeight = 0f

    private var shownObjects = EditorObjects.Empty

    private var lastTime = 0.0
    private var lastSeekCount = 0
    private val hitSamples = ArrayList<GameplayHitSampleInfo>()

    init {
        width = fill()
        height = fill()

        playfield.timing.source = objectClock
        playfield.spinners += PlayfieldGrid(state, playfield)
        playfield.cursors += overlay
        +playfieldSpace.apply {
            width = fill()
            height = fill()
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            +playfield
        }
    }

    /**
     * Forgets the pieces of the skin, which was unloaded or changed.
     */
    fun resetSkin() {
        renderer.reset()
        shownObjects = EditorObjects.Empty
    }


    //region Update

    override fun onUpdate(clock: FrameClock) {
        val time = state.clock.time

        // It scales by its height: a window that isn't wide, as a tablet's, would cut its sides.
        val height = min(bounds.height, bounds.width / SPACE_ASPECT_RATIO)
        if (height > 0f && height != playfieldHeight) {
            playfieldHeight = height
            playfieldSpace.height = height.px
        }

        if (shownObjects !== state.objects) {
            shownObjects = state.objects
            renderer.show(shownObjects)
        }

        objectClock.time = (time / 1000).toFloat()
        state.updateStacking()
        renderer.update(time, state.editor.document, state::shownPositionOf)

        playHitSounds(time)
        super.onUpdate(clock)
    }

    // Plays the sounds of what the music went past since the last update, unless it jumped.
    private fun playHitSounds(time: Double) {
        val from = lastTime
        lastTime = time

        if (!state.clock.isPlaying || state.clock.seekCount != lastSeekCount) {
            lastSeekCount = state.clock.seekCount
            // What's right where it starts from is heard too.
            lastTime = time - 1
            return
        }
        if (!Settings[OsuSettings.EditorPlaysHitSounds]) {
            return
        }

        val hitSounds = shownObjects.hitSounds
        var i = hitSounds.binarySearchBy(from) { it.time }.let { if (it < 0) -it - 1 else it }

        while (i < hitSounds.size && hitSounds[i].time <= time) {
            if (hitSounds[i].time > from) {
                hitSounds[i].samples.forEach { info ->
                    val sample = GameplayHitSampleInfo.obtain()
                    sample.init(info)
                    sample.play()
                    hitSamples += sample
                }
            }
            i++
        }

        hitSamples.forEach { it.release() }
        hitSamples.clear()
    }

    //endregion

    //region Input

    override fun onInputEvent(event: InputEvent): Boolean {
        when (event) {
            is HoverEvent -> {
                overlay.pointer = playfield.toPlayfield(event.x, event.y)
                return true
            }

            is ScrollEvent -> {
                if (event.deltaY != 0f) {
                    state.step(forward = event.deltaY < 0)
                }
                return true
            }

            is PointerEvent -> return onPointerEvent(event)
            else -> return super.onInputEvent(event)
        }
    }

    private fun onPointerEvent(event: PointerEvent): Boolean {
        val point = playfield.toPlayfield(event.x, event.y)

        if (event.action == PointerEvent.Action.Down) {
            if (drag != null) {
                return true
            }

            overlay.pointer = point
            if (event.button == PointerEvent.Button.Right) {
                onSecondaryPress(point)
                return true
            }

            pressedAt = point
            hasMoved = false
            dragPointerId = event.pointerId
            drag = startDrag(point)
            return true
        }

        if (event.pointerId != dragPointerId) {
            return false
        }
        val drag = drag ?: return false

        return when (event.action) {
            PointerEvent.Action.Move -> {
                overlay.pointer = point
                // A tap isn't still: it moves something once it goes far enough.
                hasMoved = hasMoved || point.distance(pressedAt) > overlay.dips(MOVE_THRESHOLD)
                if (hasMoved) {
                    continueDrag(drag, point)
                }
                true
            }

            PointerEvent.Action.Up -> {
                endDrag(drag, point)
                stopDrag()
                true
            }

            else -> {
                state.editor.cancelGesture()
                stopDrag()
                false
            }
        }
    }

    private fun stopDrag() {
        drag = null
        dragPointerId = -1
        overlay.box = null
        overlay.isPlacing = false
    }

    private fun startDrag(point: Vec2): Drag {
        val editor = state.editor

        if (state.tool != EditorTool.Select) {
            overlay.isPlacing = true
            return Drag.Place
        }

        overlay.anchorAt(point)?.let { (slider, index) ->
            state.selectedAnchor = index
            editor.beginGesture()
            return Drag.Anchor(slider, index)
        }
        overlay.newAnchorAt(point)?.let { (slider, index) ->
            state.selectedAnchor = null
            editor.beginGesture()
            return Drag.NewAnchor(slider, index)
        }
        state.selectedAnchor = null

        val pressed = objectAt(point)
        if (pressed != null) {
            val wasSelected = pressed in editor.selection
            if (!wasSelected) {
                editor.select(if (state.addsToSelection) editor.selection + pressed else setOf(pressed))
            }
            editor.beginGesture()
            return Drag.Move(pressed, editor.document.hitObject(pressed)!!.position, wasSelected)
        }

        return Drag.Box(point, if (state.addsToSelection) editor.selection else emptySet())
    }

    private fun continueDrag(drag: Drag, point: Vec2) {
        val editor = state.editor

        when (drag) {
            is Drag.Place -> Unit

            is Drag.Move -> {
                // The object pressed lands on the grid, or as far from the one before
                // as its time gives, and the others stay where they are around it.
                val target = state.dragPosition(drag.id, drag.start + (point - pressedAt), editor.gestureDocument)
                editor.edit { editor.gestureDocument.moveInPlayfield(editor.selection, target - drag.start) }
            }

            is Drag.Anchor -> moveAnchor(drag.id, point) { anchors, at -> anchors.mapIndexed { i, it -> if (i == drag.index) at else it } }

            is Drag.NewAnchor -> {
                moveAnchor(drag.id, point) { anchors, at -> anchors.take(drag.index) + at + anchors.drop(drag.index) }
                state.selectedAnchor = drag.index
            }

            is Drag.Box -> {
                overlay.box = drag.start to point
                editor.select(drag.selected + objectsIn(drag.start, point))
            }
        }
    }

    private inline fun moveAnchor(id: Int, point: Vec2, crossinline change: (anchors: List<Vec2>, at: Vec2) -> List<Vec2>) {
        val head = state.editor.gestureDocument.hitObject(id)?.position ?: return
        val at = state.grid.snap(point - state.stackOffsetOf(id)) - head
        state.changeAnchors(id, state.editor.gestureDocument) { change(it, at) }
    }

    private fun endDrag(drag: Drag, point: Vec2) {
        val editor = state.editor

        when (drag) {
            is Drag.Place -> when (state.tool) {
                EditorTool.Circle -> state.placeCircle(point)
                EditorTool.Slider -> addSliderPoint(if (state.sliderPoints.isEmpty()) state.placementPosition(point) else state.grid.snap(point))
                EditorTool.Spinner -> state.placeSpinner()
                EditorTool.Polygon -> state.placePolygon(point)
                EditorTool.Select -> Unit
            }

            is Drag.Move -> {
                editor.endGesture()
                // A press on what was selected already, without moving it: it's the only one from now on, or it isn't anymore.
                if (!hasMoved && drag.wasSelected) {
                    if (state.addsToSelection) editor.toggleSelected(drag.id) else editor.select(setOf(drag.id))
                }
            }

            is Drag.Anchor, is Drag.NewAnchor -> editor.endGesture()

            is Drag.Box -> if (!hasMoved && !state.addsToSelection) {
                editor.clearSelection()
            }
        }
    }

    // The last point pressed again ends the slider.
    private fun addSliderPoint(at: Vec2) {
        if (state.sliderPoints.size >= 2 && state.sliderPoints.last() == at) {
            state.finishSlider()
        } else if (state.sliderPoints.lastOrNull() != at) {
            state.sliderPoints += at
        }
    }

    // The right button ends the slider being drawn, or deletes the anchor or the object under it, as osu!'s editor.
    private fun onSecondaryPress(point: Vec2) {
        if (state.sliderPoints.isNotEmpty()) {
            state.finishSlider()
            return
        }

        val anchor = overlay.anchorAt(point)
        if (anchor != null) {
            state.deleteAnchor(anchor.first, anchor.second)
            return
        }
        objectAt(point)?.let { id -> state.editor.edit { withoutHitObjects(setOf(id)) } }
    }

    // The object shown at a point: of several, the closest to be hit now.
    private fun objectAt(point: Vec2): Int? {
        val document = state.editor.document
        val time = state.clock.time

        return renderer.visible.filter { item ->
            val position = document.hitObject(item.id)?.let(state::shownPositionOf)
            position != null && item.distanceTo(point, position) == 0f
        }.minByOrNull { item ->
            if (time in item.startTime..item.endTime) 0.0 else min(abs(item.startTime - time), abs(item.endTime - time))
        }?.id
    }

    private fun objectsIn(a: Vec2, b: Vec2): Set<Int> {
        val document: BeatmapDocument = state.editor.document
        val xs = min(a.x, b.x)..max(a.x, b.x)
        val ys = min(a.y, b.y)..max(a.y, b.y)

        return renderer.visible.mapNotNull { document.hitObject(it.id) }
            .filter { hitObject ->
                val position = state.shownPositionOf(hitObject)
                hitObject.shape !is EditorHitObject.Spinner && position.x in xs && position.y in ys
            }
            .mapTo(LinkedHashSet()) { it.id }
    }

    //endregion

    private companion object {
        const val MOVE_THRESHOLD = 6f

        // Of the playfield with room around for the objects at its edges.
        const val SPACE_ASPECT_RATIO = 4f / 3f
    }
}
