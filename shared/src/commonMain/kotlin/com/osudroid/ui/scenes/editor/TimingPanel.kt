package com.osudroid.ui.scenes.editor

import com.osudroid.editor.TapTempo
import com.osudroid.editor.document.EditorTimingPoint
import com.osudroid.editor.forEachSnap
import com.osudroid.editor.withTempo
import com.osudroid.resources.Res.string
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.graphics.Renderer
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Canvas
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import kotlin.math.max
import kotlin.math.round

/**
 * Sets the timing of the song by ear, below the control points: the tempo by tapping along, then both it and the offset a
 * step at a time, against the metronome and the song's waveform. It's that of the timing change selected, otherwise of the one
 * at the editor's time.
 */
class TimingPanel(private val state: EditorState) : LinearContainer() {

    private val tempo = TapTempo()

    // The timing change being tapped, and how long ago it last was, in seconds.
    private var tapped: Int? = null
    private var sinceTap = 0f

    private val tapButton: TextButton
    private val metronomeButton: IconButton
    private val offsetText: Text
    private val bpmText: Text
    private val steps = ArrayList<IconButton>()

    init {
        width = fill()
        orientation = Orientation.Vertical
        spacing = themed { gap.sm }

        +TimingWaveform(state)

        // Scrolled on the smallest phones.
        val row = scrollableContainer {
            width = fill()
            scrollAxes = Axis.X
        }.linearContainer {
            spacing = themed { gap.xs }
        }

        // Counted as it's pressed rather than released, which is when the beat is felt.
        tapButton = row.textButton {
            text = string.editor_tap
            leadingIcon = faSolidIcon(FAIcon.HandPointer)
            variant = Button.Variant.Solid
            density = Button.Density.Small
            width = TAP_WIDTH.dip
            height = EditorSelectionBar.BUTTON_SIZE.dip
            alignment = Anchor.Center
            padding = Padding.Zero
            onActionDown = ::tap
        }
        metronomeButton = row.step(FAIcon.Bell) { state.playsMetronome = !state.playsMetronome }

        offsetText = row.stepper(OFFSET_STEP, OFFSET_LARGE_STEP) { point, step -> point.copy(time = round(point.time) + step) }
        bpmText = row.stepper(BPM_STEP, BPM_LARGE_STEP) { point, step ->
            // To the multiples of the step: the tempo of a beatmap may not be one.
            point.withBpm(max(MIN_BPM, round((point.bpm + step) / BPM_STEP) * BPM_STEP))
        }
    }

    private fun LinearContainer.step(code: Int, onAction: () -> Unit) = iconButton {
        icon = code
        variant = Button.Variant.Soft
        density = Button.Density.Small
        width = STEP_WIDTH.dip
        height = EditorSelectionBar.BUTTON_SIZE.dip
        onActionUp = onAction
    }

    // A value between the buttons that change it, the larger steps at the ends.
    private fun LinearContainer.stepper(small: Double, large: Double, change: (EditorTimingPoint, step: Double) -> EditorTimingPoint): Text {
        fun button(code: Int, step: Double) {
            steps += step(code) { state.timingChange?.let { point -> state.changeTiming(point.id) { change(it, step) } } }
        }

        button(FAIcon.AnglesLeft, -large)
        button(FAIcon.AngleLeft, -small)
        val shown = text {
            width = VALUE_WIDTH.dip
            alignment = Anchor.Center
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            fontSettings = themed { typography.caption }
            color = themed { palette.accent }
        }
        button(FAIcon.AngleRight, small)
        button(FAIcon.AnglesRight, large)
        return shown
    }

    // The first press plays the song, if it isn't yet. The tempo is known after a few, and then each makes it more precise,
    // all of them a single change to undo.
    private fun tap() {
        if (!state.clock.isPlaying) {
            tempo.reset()
            state.clock.play()
            return
        }

        val id = tapped ?: state.timingChange?.id ?: return
        tapped = id
        sinceTap = 0f
        tempo.tap(state.clock.time)

        if (tempo.beatLength != null) {
            state.editor.beginGesture()
            state.changeTiming(id) { it.withTempo(tempo) }
        }
    }

    /**
     * Keeps the tempo tapped, as something else is done.
     */
    fun endTapping() {
        if (tapped != null) {
            tapped = null
            tempo.reset()
            state.editor.endGesture()
        }
    }

    /**
     * Called as the scene is pressed at a point, before what's there is.
     */
    fun onPressed(x: Float, y: Float) {
        if (!tapButton.containsScenePoint(x, y)) {
            endTapping()
        }
    }

    override fun onUpdate(clock: FrameClock) {
        sinceTap += clock.elapsedFrameTime
        if (tapped != null && sinceTap > TAPPING_TIMEOUT) {
            endTapping()
        }

        val point = state.timingChange
        offsetText.show(if (point == null) "–" else formatString("%d ms", round(point.time).toInt()))
        bpmText.show(if (point == null) "–" else formatString("%.1f BPM", point.bpm))
        tapButton.show(if (tempo.count > 0) "${string.editor_tap} ${tempo.count}" else string.editor_tap.toString())

        metronomeButton.isSelected = state.playsMetronome
        tapButton.isEnabled = point != null
        steps.forEach { it.isEnabled = point != null }
        super.onUpdate(clock)
    }

    private fun Text.show(value: String) {
        if (text != value) text = value
    }

    private fun TextButton.show(value: String) {
        if (text != value) text = value
    }

    private companion object {
        const val TAP_WIDTH = 84f
        const val STEP_WIDTH = 36f
        const val VALUE_WIDTH = 72f

        const val OFFSET_STEP = 1.0
        const val OFFSET_LARGE_STEP = 10.0
        const val BPM_STEP = 0.1
        const val BPM_LARGE_STEP = 1.0
        const val MIN_BPM = 6.0

        // How long after the last tap the tempo is kept, in seconds.
        const val TAPPING_TIMEOUT = 3f
    }
}

/**
 * The song around the editor's time, at its center, with the beats over it: dragging them moves the offset, to where the song
 * is louder.
 */
class TimingWaveform(private val state: EditorState) : Canvas() {

    private var dragPointerId = -1
    private var draggedPoint = 0
    private var pressedX = 0f

    init {
        width = fill()
        height = HEIGHT.dip
        clipping = ClipMode.Bounds
        background = Background.Color(themed { palette.inset.alpha(0.5f) })
        radius = themed { CornerRadius(radius.md) }
    }

    private val pixelsPerMillisecond: Double
        get() = bounds.width / (BEATS * (state.timingChange?.beatLength?.takeIf { it > 0 } ?: 500.0))

    override fun onInputEvent(event: InputEvent): Boolean {
        if (event !is PointerEvent) {
            return super.onInputEvent(event)
        }
        val x = toLocalSpaceFromScene(event.x, event.y).x

        if (event.action == PointerEvent.Action.Down) {
            val point = state.timingChange
            if (dragPointerId == -1 && point != null) {
                dragPointerId = event.pointerId
                draggedPoint = point.id
                pressedX = x
                state.editor.beginGesture()
            }
            return true
        }
        if (event.pointerId != dragPointerId) {
            return false
        }

        when (event.action) {
            PointerEvent.Action.Move -> {
                val moved = (x - pressedX) / pixelsPerMillisecond
                state.changeTiming(draggedPoint) { it.copy(time = round(it.time + moved)) }
            }

            PointerEvent.Action.Up -> {
                dragPointerId = -1
                state.editor.endGesture()
            }

            else -> {
                dragPointerId = -1
                state.editor.cancelGesture()
                return false
            }
        }
        return true
    }

    override fun onDraw(renderer: Renderer) {
        val scale = pixelsPerMillisecond
        val from = state.clock.time - bounds.width / 2 / scale
        val to = state.clock.time + bounds.width / 2 / scale
        val line = 1f.dip.toPixels()

        state.waveform?.let { waveform ->
            val width = line * 2
            var x = 0f
            while (x < bounds.width) {
                val time = from + x / scale
                val height = waveform.peakBetween(time / 1000, (time + width / scale) / 1000) * bounds.height
                if (height > 0f) {
                    renderer.drawRect(x, (bounds.height - height) / 2, width, height, EditorTimeline.WAVEFORM_COLOR.alpha(0.7f))
                }
                x += width
            }
        }

        state.editor.document.forEachSnap(from, to, 1) { time, index, meter ->
            val isMeasure = index.mod(meter) == 0
            val color = if (isMeasure) EditorTimeline.TIMING_COLOR else Color4.White
            renderer.drawRect(((time - from) * scale).toFloat() - line / 2, 0f, line * (if (isMeasure) 2f else 1f), bounds.height, color.alpha(0.9f))
        }

        renderer.drawRect(bounds.width / 2 - line, 0f, line * 2, bounds.height, theme.resolved.palette.accent.alpha(0.5f))
    }

    private companion object {
        const val HEIGHT = 52f

        // How many beats it shows, few enough to see where each sound starts.
        const val BEATS = 4
    }
}
