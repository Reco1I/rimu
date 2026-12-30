package com.osudroid.ui.scenes.editor

import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.forEachSnap
import com.osudroid.editor.moveInTime
import com.osudroid.editor.snapTime
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.input.ScrollEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Canvas
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * The hit objects around the editor's time, which is at its center, over the ticks of the beats: later below, as a list
 * goes. It's vertical, at a side of the playfield, as what a phone has to spare is width.
 *
 * Dragging it goes through the beatmap, and dragging an object moves those selected in time, or changes how many times a
 * slider repeats or how long a spinner is from their end. A range of objects is selected by dragging while several are
 * being selected, with Shift held, or with the right button.
 */
class EditorTimeline(private val state: EditorState) : Canvas() {

    private sealed interface Drag {

        /** Going through the beatmap, from the time [from]. */
        class Scroll(val from: Double) : Drag

        /** Moving the objects selected by the one pressed, [id], starting at [from]. */
        class Move(val id: Int, val from: Double, val wasSelected: Boolean) : Drag

        /** Moving the end of the object [id]. */
        class End(val id: Int) : Drag

        /** Selecting the objects from [from] to the pointer, added to what was [selected]. */
        class Range(val from: Double, val selected: Set<Int>) : Drag
    }

    private var drag: Drag? = null
    private var dragPointerId = -1
    private var pressedY = 0f
    private var pointerY = 0f
    private var pressedTime = 0.0
    private var hasMoved = false

    private val document: BeatmapDocument
        get() = state.editor.document

    init {
        width = WIDTH.dip
        height = fill()
        clipping = ClipMode.Bounds
    }


    //region Times

    private fun pixels(dips: Float) = dips.dip.toPixels()

    private val pixelsPerMillisecond
        get() = pixels(state.timelineScale) / 1000

    private fun yOf(time: Double) = bounds.height / 2 + ((time - state.clock.time) * pixelsPerMillisecond).toFloat()

    private fun timeAt(y: Float) = state.clock.time + (y - bounds.height / 2) / pixelsPerMillisecond

    //endregion

    //region Input

    override fun onInputEvent(event: InputEvent): Boolean {
        if (event is ScrollEvent) {
            if (state.isCtrlPressed) state.zoomTimeline(closer = event.deltaY > 0)
            else state.step(forward = event.deltaY < 0)
            return true
        }
        if (event !is PointerEvent) {
            return super.onInputEvent(event)
        }

        val y = toLocalSpaceFromScene(event.x, event.y).y

        if (event.action == PointerEvent.Action.Down) {
            if (drag == null) {
                pressedY = y
                pointerY = y
                pressedTime = timeAt(y)
                hasMoved = false
                dragPointerId = event.pointerId
                drag = startDrag(y, event.button == PointerEvent.Button.Right)
            }
            return true
        }

        val drag = drag
        if (drag == null || event.pointerId != dragPointerId) {
            return false
        }

        return when (event.action) {
            PointerEvent.Action.Move -> {
                pointerY = y
                hasMoved = hasMoved || abs(y - pressedY) > pixels(MOVE_THRESHOLD)
                if (hasMoved) {
                    continueDrag(drag)
                }
                true
            }

            PointerEvent.Action.Up -> {
                endDrag(drag)
                this.drag = null
                true
            }

            else -> {
                state.editor.cancelGesture()
                this.drag = null
                false
            }
        }
    }

    private fun startDrag(y: Float, isSecondary: Boolean): Drag {
        val editor = state.editor

        // The end of what's selected, just past it so that it doesn't cover short objects.
        val resizable = state.selectedObject?.takeIf { it.shape !is EditorHitObject.Circle }
        if (!isSecondary && resizable != null) {
            val end = yOf(document.endTimeOf(resizable))
            if (y - end in 0f..pixels(OBJECT_RADIUS + END_HANDLE_WIDTH)) {
                editor.beginGesture()
                return Drag.End(resizable.id)
            }
        }

        if (isSecondary || state.isShiftPressed) {
            return Drag.Range(pressedTime, if (state.addsToSelection) editor.selection else emptySet())
        }

        val pressed = objectAt(y)
        if (pressed != null) {
            val wasSelected = pressed.id in editor.selection
            if (!wasSelected) {
                editor.select(if (state.addsToSelection) editor.selection + pressed.id else setOf(pressed.id))
            }
            state.selectedAnchor = null
            editor.beginGesture()
            return Drag.Move(pressed.id, pressed.time, wasSelected)
        }

        if (state.addsToSelection) {
            return Drag.Range(pressedTime, editor.selection)
        }
        return Drag.Scroll(state.clock.time)
    }

    private fun continueDrag(drag: Drag) {
        val editor = state.editor

        when (drag) {
            is Drag.Scroll -> state.clock.seek(drag.from - (pointerY - pressedY) / pixelsPerMillisecond)

            is Drag.Move -> {
                val target = document.snapTime(drag.from + timeAt(pointerY) - pressedTime, state.divisor)
                editor.edit { editor.gestureDocument.moveInTime(editor.selection, target - drag.from) }
            }

            is Drag.End -> moveEnd(drag.id, timeAt(pointerY - pixels(OBJECT_RADIUS)))

            is Drag.Range -> {
                val times = min(drag.from, timeAt(pointerY))..max(drag.from, timeAt(pointerY))
                editor.select(drag.selected + document.hitObjects.filter { it.time <= times.endInclusive && document.endTimeOf(it) >= times.start }.map { it.id })
            }
        }
    }

    private fun endDrag(drag: Drag) {
        val editor = state.editor

        when (drag) {
            // A press without dragging goes there.
            is Drag.Scroll -> if (!hasMoved) state.clock.seek(document.snapTime(pressedTime, state.divisor))

            is Drag.Move -> {
                editor.endGesture()
                if (!hasMoved && drag.wasSelected) {
                    if (state.addsToSelection) editor.toggleSelected(drag.id) else editor.select(setOf(drag.id))
                }
            }

            is Drag.End -> editor.endGesture()

            is Drag.Range -> Unit
        }
    }

    private fun moveEnd(id: Int, time: Double) {
        val hitObject = state.editor.gestureDocument.hitObject(id) ?: return
        val document = state.editor.gestureDocument

        val shape = when (val shape = hitObject.shape) {
            is EditorHitObject.Circle -> return

            is EditorHitObject.Slider -> {
                val slide = (document.endTimeOf(hitObject) - hitObject.time) / shape.slides
                if (slide <= 0) return
                shape.withSlides(round((time - hitObject.time) / slide).toInt(), hitObject.sounds, hitObject.sample)
            }

            is EditorHitObject.Spinner -> {
                val shortest = hitObject.time + document.beatLengthAt(hitObject.time) / state.divisor
                EditorHitObject.Spinner(max(shortest, document.snapTime(time, state.divisor)))
            }
        }
        state.editor.edit { document.withHitObjects(listOf(hitObject.copy(shape = shape))) }
    }

    // The object at y, the closest of several.
    private fun objectAt(y: Float): EditorHitObject? {
        val radius = pixels(OBJECT_RADIUS)

        return document.hitObjects.filter { y >= yOf(it.time) - radius && y <= yOf(document.endTimeOf(it)) + radius }
            .minByOrNull { if (y > yOf(it.time)) (y - yOf(document.endTimeOf(it))).coerceAtLeast(0f) else yOf(it.time) - y }
    }

    //endregion

    override fun onUpdate(clock: FrameClock) {
        super.onUpdate(clock)

        // What's dragged to an edge goes on past it.
        val drag = drag ?: return
        if (!hasMoved || drag is Drag.Scroll) {
            return
        }
        val edge = pixels(EDGE_WIDTH)
        val past = when {
            pointerY < edge -> pointerY - edge
            pointerY > bounds.height - edge -> pointerY - (bounds.height - edge)
            else -> return
        }
        state.clock.pause()
        state.clock.seek(state.clock.time + (past / edge).coerceIn(-1f, 1f) * EDGE_SPEED * clock.elapsedFrameTime / state.timelineScale)
        continueDrag(drag)
    }

    //region Drawing

    override fun onDraw(renderer: Renderer) {
        val from = timeAt(0f)
        val to = timeAt(bounds.height)

        drawKiai(renderer, from, to)
        drawTicks(renderer, from, to)
        drawTimingPoints(renderer, from, to)

        (drag as? Drag.Range)?.takeIf { hasMoved }?.let { range ->
            val start = yOf(range.from)
            renderer.drawRect(0f, min(start, pointerY), bounds.width, abs(pointerY - start), EditorState.SelectionColor.alpha(0.2f))
        }

        // The earliest above, as in the playfield.
        val margin = pixels(OBJECT_RADIUS * 2) / pixelsPerMillisecond
        val shown = document.hitObjects.filter { it.time <= to + margin && document.endTimeOf(it) >= from - margin }
        for (i in shown.indices.reversed()) {
            drawObject(renderer, shown[i])
        }

        val center = bounds.height / 2
        renderer.drawRect(0f, center - pixels(1f), bounds.width, pixels(2f), theme.resolved.palette.accent)
    }

    private fun drawKiai(renderer: Renderer, from: Double, to: Double) {
        val points = document.timingPoints
        for (i in points.indices) {
            val end = points.getOrNull(i + 1)?.time ?: state.clock.length
            if (points[i].isKiai && end > from && points[i].time < to) {
                val start = yOf(max(from, points[i].time))
                renderer.drawRect(0f, start, bounds.width, yOf(min(to, end)) - start, KIAI_COLOR.alpha(0.15f))
            }
        }
    }

    private fun drawTicks(renderer: Renderer, from: Double, to: Double) {
        val line = pixels(1f)
        val divisor = state.divisor

        document.forEachSnap(max(0.0, from), min(to, state.clock.length), divisor) { time, index, meter ->
            val beat = index.mod(divisor)
            val beatLength = document.beatLengthAt(time) * pixelsPerMillisecond

            // Too close to be told apart, only the beats are drawn, then only the measures.
            val isMeasure = index.mod(divisor * meter) == 0
            if (beat != 0 && beatLength / divisor < line * MIN_TICK_DISTANCE || !isMeasure && beatLength < line * MIN_TICK_DISTANCE) {
                return@forEachSnap
            }

            val width = bounds.width * if (isMeasure) 0.7f else if (beat == 0) 0.45f else 0.25f
            renderer.drawRect(bounds.width - width, yOf(time) - line / 2, width, line, tickColor(beat, divisor))
        }
    }

    // As osu!'s editor colours the parts of a beat.
    private fun tickColor(part: Int, divisor: Int): Color4 {
        if (part == 0) {
            return Color4.White.alpha(0.8f)
        }
        var a = part
        var b = divisor
        while (b != 0) {
            a = b.also { b = a % b }
        }
        return when (divisor / a) {
            2 -> Color4(1f, 0.3f, 0.3f)
            3, 6, 12 -> Color4(0.75f, 0.4f, 1f)
            4 -> Color4(0.35f, 0.6f, 1f)
            else -> Color4(1f, 0.85f, 0.3f)
        }.alpha(0.8f)
    }

    private fun drawTimingPoints(renderer: Renderer, from: Double, to: Double) {
        for (point in document.timingPoints) {
            if (point.time in from..to) {
                val color = if (point.isTimingChange) TIMING_COLOR else VELOCITY_COLOR
                renderer.drawRect(0f, yOf(point.time) - pixels(1f), bounds.width, pixels(2f), color.alpha(0.7f))
            }
        }
    }

    private fun drawObject(renderer: Renderer, hitObject: EditorHitObject) {
        val radius = pixels(OBJECT_RADIUS)
        val centerX = bounds.width / 2
        val color = state.objects[hitObject.id]?.comboColor ?: Color4.White
        val isSelected = hitObject.id in state.editor.selection
        val border = if (isSelected) EditorState.SelectionColor else Color4.White
        val borderWidth = pixels(if (isSelected) 3f else 1.5f)

        val start = yOf(hitObject.time)
        val end = yOf(document.endTimeOf(hitObject))

        if (hitObject.shape !is EditorHitObject.Circle) {
            renderer.drawRect(centerX - radius, start - radius, radius * 2, end - start + radius * 2, color.scale(0.55f).alpha(0.85f), borderWidth, border, radius)
        }
        renderer.drawRect(centerX - radius, start - radius, radius * 2, radius * 2, color.alpha(0.95f), borderWidth, border, radius)

        // Where a combo starts.
        if (hitObject.isNewCombo) {
            renderer.drawRect(centerX - pixels(3f), start - pixels(3f), pixels(6f), pixels(6f), Color4.White, radius = pixels(3f))
        }

        val shape = hitObject.shape
        if (shape is EditorHitObject.Slider) {
            val dot = pixels(3f)
            for (i in 1 until shape.slides) {
                val y = start + (end - start) * i / shape.slides
                renderer.drawRect(centerX - dot, y - dot, dot * 2, dot * 2, Color4.White, radius = dot)
            }
        }

        if (hitObject.shape !is EditorHitObject.Circle && state.selectedObject === hitObject) {
            renderer.drawRect(centerX - radius / 2, end + radius + pixels(3f), radius, pixels(4f), EditorState.SelectionColor, radius = pixels(2f))
        }
    }

    //endregion

    companion object {
        const val WIDTH = 52f

        val KIAI_COLOR = Color4(1f, 0.6f, 0.1f)
        val TIMING_COLOR = Color4(1f, 0.3f, 0.3f)
        val VELOCITY_COLOR = Color4(0.3f, 0.9f, 0.4f)

        private const val OBJECT_RADIUS = 13f
        private const val END_HANDLE_WIDTH = 14f
        private const val MOVE_THRESHOLD = 5f
        private const val MIN_TICK_DISTANCE = 5f

        private const val EDGE_WIDTH = 40f

        // In dips a second, in milliseconds of the beatmap.
        private const val EDGE_SPEED = 500_000f
    }
}

/**
 * The whole beatmap in a bar: where its objects, its kiai times and its timing changes are, and the editor's time, which
 * goes where it's pressed.
 */
class EditorOverview(private val state: EditorState) : Canvas() {

    private var dragPointerId = -1

    init {
        width = WIDTH.dip
        height = fill()
        clipping = ClipMode.Bounds
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        if (event !is PointerEvent) {
            return super.onInputEvent(event)
        }
        val isDragging = event.pointerId == dragPointerId

        when (event.action) {
            PointerEvent.Action.Down -> dragPointerId = event.pointerId
            PointerEvent.Action.Move -> if (!isDragging) return false
            else -> {
                if (isDragging) dragPointerId = -1
                return isDragging && event.action == PointerEvent.Action.Up
            }
        }

        val y = toLocalSpaceFromScene(event.x, event.y).y
        val time = (y / bounds.height).coerceIn(0f, 1f) * state.clock.length
        state.clock.seek(state.editor.document.snapTime(time, state.divisor))
        return true
    }

    override fun onDraw(renderer: Renderer) {
        val document = state.editor.document
        val length = state.clock.length
        fun yOf(time: Double) = (time / length).toFloat().coerceIn(0f, 1f) * bounds.height

        val line = 1f.dip.toPixels()
        val barWidth = bounds.width / 2
        val barX = bounds.width / 4
        renderer.drawRect(barX, 0f, barWidth, bounds.height, Color4.White.alpha(0.12f), radius = barWidth / 2)

        val points = document.timingPoints
        for (i in points.indices) {
            if (points[i].isKiai) {
                val start = yOf(points[i].time)
                renderer.drawRect(barX, start, barWidth, yOf(points.getOrNull(i + 1)?.time ?: length) - start, EditorTimeline.KIAI_COLOR.alpha(0.5f))
            }
        }

        // One mark for the objects at the same place.
        var last = -line * 2
        for (hitObject in document.hitObjects) {
            val y = yOf(hitObject.time)
            if (y - last >= line * 2) {
                last = y
                renderer.drawRect(barX + barWidth / 4, y, barWidth / 2, line, Color4.White.alpha(0.35f))
            }
        }
        for (point in points) {
            if (point.isTimingChange) {
                renderer.drawRect(0f, yOf(point.time), bounds.width, line, EditorTimeline.TIMING_COLOR)
            }
        }

        val y = yOf(state.clock.time)
        renderer.drawRect(0f, y - line * 1.5f, bounds.width, line * 3, theme.resolved.palette.accent, radius = line * 1.5f)
    }

    private companion object {
        const val WIDTH = 16f
    }
}
