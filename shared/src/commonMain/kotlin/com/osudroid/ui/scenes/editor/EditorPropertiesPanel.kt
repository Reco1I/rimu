package com.osudroid.ui.scenes.editor

import com.osudroid.beatmaps.constants.SampleBank
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.EditorBreak
import com.osudroid.editor.availablePathTypes
import com.osudroid.editor.breakAt
import com.osudroid.editor.canBeArc
import com.osudroid.editor.document.HitSample
import com.osudroid.editor.document.formatNumber
import com.osudroid.editor.isCorner
import com.osudroid.editor.rotate
import com.osudroid.editor.scale
import com.osudroid.editor.spacingOf
import com.osudroid.editor.withArc
import com.osudroid.editor.withBreaks
import com.osudroid.editor.withCorner
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.document.EditorTimingPoint
import com.osudroid.editor.document.HitSounds
import com.osudroid.editor.snapLengthStep
import com.osudroid.editor.updateHitObjects
import com.osudroid.editor.withAnchors
import com.osudroid.resources.Res.string
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.form.FloatFormInput
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import kotlin.math.max
import kotlin.math.round

/**
 * The properties of what's selected in the beatmap editor, beside the timeline: the hit objects, or the timing point in the
 * list of control points. Changes apply as they're made, to everything selected, and it follows the ones made elsewhere.
 *
 * It's there with nothing selected too, so that the playfield doesn't move under the finger as an object is.
 */
class EditorPropertiesPanel(state: EditorState) : EditorForm(state) {

    // What the controls depend on: they're made again when it changes, and otherwise only show the new values.
    private data class Target(
        val objects: Set<Int>,
        val anchor: Int?,
        val isInBreak: Boolean,
        val timingPoint: Int?,
        val isTimingChange: Boolean,
        val showsControlPoints: Boolean
    )

    private var target: Target? = null

    private var objects: List<EditorHitObject> = emptyList()

    // The edge of the slider selected whose hit sounds are shown, WHOLE_SLIDER for all of them.
    private var edge = WHOLE_SLIDER

    // How much the selection is being turned and scaled by, while the control is dragged.
    private var rotation = 0f
    private var scaling = 1f

    init {
        width = WIDTH.dip
        height = fill()
        background = Background.Color(themed { palette.inset.alpha(0.5f) })
        border = Border(1f.dip, left = themed { palette.accent.alpha(0.15f) }, right = themed { palette.accent.alpha(0.15f) })

        content = linearContainer {
            width = fill()
            orientation = LinearContainer.Orientation.Vertical
            spacing = themed { gap.md }
            padding = Padding(10f.dip)
        }
    }

    override fun onUpdate(clock: FrameClock) {
        val timingPoint = editor.timingPoint.value?.takeIf { state.tab == EditorTab.ControlPoints }?.let { editor.document.timingPoint(it) }
        val now = Target(
            objects = if (state.tab == EditorTab.ControlPoints) emptySet() else editor.selection,
            anchor = state.selectedAnchor,
            isInBreak = state.tab == EditorTab.Playfield && editor.selection.isEmpty() && editor.document.breakAt(state.clock.time) != null,
            timingPoint = timingPoint?.id,
            isTimingChange = timingPoint?.isTimingChange == true,
            showsControlPoints = state.tab == EditorTab.ControlPoints
        )

        if (now != target) {
            endChange()
            if (now.objects != target?.objects) edge = WHOLE_SLIDER
            target = now
            build(now, timingPoint)
            invalidateValues()
        }
        // What was turned or scaled starts over from how it is now.
        if (!editor.isInGesture && (rotation != 0f || scaling != 1f)) {
            rotation = 0f
            scaling = 1f
            invalidateValues()
        }
        super.onUpdate(clock)
    }

    override fun onShowValues() {
        objects = selected()
    }

    private fun selected() = editor.selection.mapNotNull { editor.document.hitObject(it) }

    private fun build(target: Target, timingPoint: EditorTimingPoint?) {
        clearControls()
        objects = selected()

        when {
            timingPoint != null -> buildTimingPoint(timingPoint.id, timingPoint.isTimingChange)
            target.objects.isNotEmpty() -> buildHitObjects(target.anchor)
            target.isInBreak -> buildBreak()
            else -> content.text {
                width = fill()
                text = if (target.showsControlPoints) string.editor_select_control_point else string.editor_select_object
                fontSettings = themed { typography.caption }
                color = themed { palette.accent }
                alpha = 0.6f
            }
        }
    }


    //region Hit objects

    private fun update(change: (EditorHitObject) -> EditorHitObject) = editor.edit { updateHitObjects(editor.selection, change) }

    private fun buildHitObjects(anchor: Int?) {
        val single = objects.singleOrNull()
        val shape = single?.shape

        title(
            when (shape) {
                null -> string.editor_objects_selected.format(objects.size)
                is EditorHitObject.Circle -> string.editor_circle
                is EditorHitObject.Slider -> string.editor_slider
                is EditorHitObject.Spinner -> string.editor_spinner
            }
        )

        toggle(string.editor_new_combo, { objects.all { it.isNewCombo } }) { enabled -> update { it.copy(isNewCombo = enabled) } }
        if (shape is EditorHitObject.Slider) {
            option(string.editor_edge, { listOf(WHOLE_SLIDER) + (0..sliderSlides()) }, { edge }, ::edgeName) {
                edge = it
                invalidateValues()
            }
        }
        sounds()

        if (shape is EditorHitObject.Slider) {
            buildSlider(anchor)
        }
        if (single != null) {
            number(string.editor_time, { objects.firstOrNull()?.time?.toInt() }) { time -> update { it.movedInTime(time - it.time) } }
            if (shape !is EditorHitObject.Spinner) {
                spacing()
            }
        }
        if (shape is EditorHitObject.Spinner) {
            number(string.editor_end_time, { (objects.firstOrNull()?.shape as? EditorHitObject.Spinner)?.endTime?.toInt() }) { end ->
                update { it.copy(shape = EditorHitObject.Spinner(max(it.time + 1, end.toDouble()))) }
            }
        }

        option(string.editor_bank, { SampleBank.entries }, { objects.commonOf { shownSample(it).normalBank } }, ::bankName) { bank ->
            update { it.withShownSample(shownSample(it).copy(normalBank = bank)) }
        }
        option(string.editor_addition_bank, { SampleBank.entries }, { objects.commonOf { shownSample(it).additionBank } }, ::bankName) { bank ->
            update { it.withShownSample(shownSample(it).copy(additionBank = bank)) }
        }
        // 0 is the timing point's in the file.
        slider(string.editor_volume, { objects.firstOrNull()?.sample?.volume?.toFloat() }, 0f, 0f, 100f, 1f, {
            if (it < 1) string.editor_automatic.toString() else formatString("%d%%", it.toInt())
        }) { volume -> update { it.withSample(it.sample.copy(volume = volume.toInt())) } }

        if (single != null) {
            val skipped = slider(string.editor_skipped_colors, { objects.firstOrNull()?.comboOffset?.toFloat() }, 0f, 0f, 7f, 1f, { it.toInt().toString() }) { value ->
                update { it.copy(comboOffset = value.toInt()) }
            }
            // Only what starts a combo skips colors.
            updates += { skipped.isVisible = objects.firstOrNull()?.isNewCombo == true }
        }

        if (shape !is EditorHitObject.Spinner && shape !is EditorHitObject.Circle) {
            buildTransform()
        }
    }

    // Turned and scaled as the control is dragged, from how it was before.
    private fun buildTransform() {
        title(string.editor_transform)

        slider(string.editor_rotation, { rotation }, 0f, -180f, 180f, 5f, { "${it.toInt()}°" }) { value ->
            rotation = value
            editor.edit { editor.gestureDocument.rotate(editor.selection, value) }
        }.showResetButton = false
        slider(string.editor_scale, { scaling }, 1f, 0.5f, 2f, 0.05f, { formatString("%.2fx", it) }) { value ->
            scaling = value
            editor.edit { editor.gestureDocument.scale(editor.selection, value, state.divisor) }
        }.showResetButton = false
    }

    private fun sliderSlides() = (objects.singleOrNull()?.shape as? EditorHitObject.Slider)?.slides ?: 0

    // The edge shown, which the slider may not have anymore.
    private val shownEdge
        get() = edge.takeIf { it in 0..sliderSlides() && sliderSlides() > 0 }

    private fun shownSample(hitObject: EditorHitObject) = shownEdge?.let { hitObject.nodeSampleAt(it) } ?: hitObject.sample

    private fun EditorHitObject.withShownSample(sample: HitSample) = shownEdge?.let { withNodeSample(it, sample) } ?: withSample(sample)

    private fun edgeName(edge: Int): CharSequence = when (edge) {
        WHOLE_SLIDER -> string.editor_edge_all
        0 -> string.editor_edge_start
        sliderSlides() -> string.editor_edge_end
        else -> string.editor_edge_repeat.format(edge)
    }

    private fun buildBreak() {
        fun current() = editor.document.breakAt(state.clock.time)
        // The editor's time may be out of it as it's written.
        var shown = current() ?: return
        fun change(changed: EditorBreak) {
            if (changed.duration > 0) {
                editor.edit { withBreaks(breaks.map { if (it == shown) changed else it }) }
                shown = changed
            }
        }

        title(string.editor_break)
        number(string.editor_start_time, { shown.start.toInt() }) { change(shown.copy(start = it.toDouble())) }
        number(string.editor_end_time, { shown.end.toInt() }) { change(shown.copy(end = it.toDouble())) }
        // Undone, it's another one.
        updates.add(0) { if (shown !in editor.document.breaks) current()?.let { shown = it } }
    }

    private fun buildSlider(anchor: Int?) {
        fun current() = objects.firstOrNull()?.shape as? EditorHitObject.Slider
        fun change(change: (EditorHitObject, EditorHitObject.Slider) -> EditorHitObject.Slider) = update { hitObject ->
            (hitObject.shape as? EditorHitObject.Slider)?.let { hitObject.copy(shape = change(hitObject, it)) } ?: hitObject
        }

        // Longer by steps of the beat's parts, at least one of them long.
        fun resize(steps: Int) = change { hitObject, slider ->
            val step = editor.document.snapLengthStep(hitObject.time, state.divisor)
            slider.copy(length = max(step, slider.length + step * steps))
        }

        option(string.editor_curve, { availablePathTypes(current()?.anchors?.size ?: 0) }, { current()?.pathType }, ::curveName) { type ->
            change { hitObject, slider -> slider.withAnchors(slider.anchors, editor.document, hitObject.time, state.divisor, type) }
        }

        // Of the anchor selected on the playfield.
        if (anchor != null && anchor < (current()?.anchors?.lastIndex ?: 0)) {
            toggle(string.editor_corner, { current()?.anchors?.isCorner(anchor) == true }) { isCorner ->
                objects.firstOrNull()?.let { slider -> state.changeAnchors(slider.id) { it.withCorner(anchor, isCorner) } }
            }
            if (current()?.pathType == SliderPathType.Bezier && current()?.anchors?.canBeArc(anchor) == true) {
                content.textButton {
                    width = fill()
                    variant = Button.Variant.Soft
                    density = Button.Density.Small
                    alignment = Anchor.Center
                    text = string.editor_arc
                    onActionUp = {
                        objects.firstOrNull()?.let { slider -> state.changeAnchors(slider.id) { it.withArc(anchor) } }
                        state.selectedAnchor = null
                    }
                }
            }
        }

        fun repeats() = (current()?.slides ?: 1) - 1f
        slider(string.editor_repeats, ::repeats, 0f, 0f, max(MAX_REPEATS, repeats()), 1f, { it.toInt().toString() }) { repeats ->
            change { hitObject, slider -> slider.withSlides(repeats.toInt() + 1, hitObject.sounds, hitObject.sample) }
        }

        row(string.editor_length) {
            for ((icon, steps) in listOf(FAIcon.Minus to -1, FAIcon.Plus to 1)) {
                iconButton {
                    variant = Button.Variant.Soft
                    density = Button.Density.Small
                    width = STEP_BUTTON_WIDTH.dip
                    this.icon = icon
                    onActionUp = { resize(steps) }
                }
            }
        }
    }

    // From the object before, as the distance snapping counts it.
    private fun spacing() = row(string.editor_spacing) {
        val shown = text {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            fontSettings = themed { typography.caption }
            color = themed { palette.accent }
        }
        updates += { shown.text = objects.firstOrNull()?.let { editor.document.spacingOf(it) }?.let { formatString("%.2fx", it) } ?: "–" }
    }

    // The three together, as they're the ones changed the most.
    private fun sounds() = content.linearContainer {
        width = fill()
        spacing = themed { gap.xs }

        for ((bit, name) in listOf(HitSounds.WHISTLE to string.editor_whistle, HitSounds.FINISH to string.editor_finish, HitSounds.CLAP to string.editor_clap)) {
            val button = textButton {
                variant = Button.Variant.Soft
                density = Button.Density.Small
                width = fill()
                padding = Padding.Zero
                text = name
                onActionUp = {
                    val enable = !isSelected
                    update { hitObject -> shownEdge?.let { hitObject.withNodeSound(it, bit, enable) } ?: hitObject.withSound(bit, enable) }
                }
            }
            updates += { button.isSelected = objects.isNotEmpty() && objects.all { hitObject -> (shownEdge?.let { hitObject.nodeSoundsAt(it) } ?: hitObject.sounds) and bit != 0 } }
        }
    }

    //endregion

    //region Timing points

    private fun buildTimingPoint(id: Int, isTimingChange: Boolean) {
        fun point() = editor.document.timingPoint(id)
        fun change(change: (EditorTimingPoint) -> EditorTimingPoint) = editor.edit {
            timingPoint(id)?.let { withTimingPoint(change(it)) } ?: this
        }

        title(if (isTimingChange) string.editor_add_timing else string.editor_add_velocity)
        toggle(string.editor_kiai, { point()?.isKiai == true }) { enabled -> change { it.withKiai(enabled) } }

        if (isTimingChange) {
            input(FloatFormInput(null, minValue = 0f), string.editor_bpm, { point()?.bpm?.let { formatNumber(round(it * 1000) / 1000) } }) { text ->
                text.toDoubleOrNull()?.takeIf { it >= MIN_BPM }?.let { bpm -> state.changeTiming(id) { it.withBpm(bpm) } }
            }
            toggle(string.editor_move_objects, { state.movesObjectsWithTiming }) { state.movesObjectsWithTiming = it }
            slider(
                string.editor_beats_per_measure, { point()?.meter?.toFloat() }, 4f, 1f, max(12f, point()?.meter?.toFloat() ?: 0f), 1f, { it.toInt().toString() }
            ) { meter -> change { it.copy(meter = meter.toInt()) } }
        } else {
            slider(
                string.editor_slider_velocity, { point()?.sliderVelocity?.toFloat() }, 1f,
                EditorTimingPoint.MIN_SLIDER_VELOCITY.toFloat(), EditorTimingPoint.MAX_SLIDER_VELOCITY.toFloat(), 0.05f, { formatString("%.2fx", it) }
            ) { velocity -> change { it.withSliderVelocity(velocity.toDouble()) } }
        }

        // Before the beatmap's start too, as timing points can be.
        number(string.editor_time, { point()?.time?.toInt() }, minValue = null) { time ->
            if (isTimingChange) state.changeTiming(id) { it.copy(time = time.toDouble()) } else change { it.copy(time = time.toDouble()) }
        }
        slider(string.editor_volume, { point()?.volume?.toFloat() }, 100f, 0f, 100f, 1f, { formatString("%d%%", it.toInt()) }) { volume ->
            change { it.copy(volume = volume.toInt()) }
        }
        option(string.editor_bank, { SampleBank.entries }, { point()?.sampleBank }, ::bankName) { bank -> change { it.copy(sampleBank = bank) } }
        number(string.editor_sample_index, { point()?.sampleIndex }) { index -> change { it.copy(sampleIndex = index) } }
    }

    //endregion

    private fun <T : Any> List<EditorHitObject>.commonOf(value: (EditorHitObject) -> T): T? {
        val first = firstOrNull()?.let(value) ?: return null
        return first.takeIf { all { value(it) == first } }
    }

    private fun curveName(type: SliderPathType): CharSequence = when (type) {
        SliderPathType.Linear -> string.editor_curve_linear
        SliderPathType.PerfectCurve -> string.editor_curve_perfect
        SliderPathType.Bezier -> string.editor_curve_bezier
        SliderPathType.Catmull -> "Catmull"
    }

    companion object {
        /**
         * What a bank of hit sounds is called: with none of its own, a hit object has its timing point's, and a timing
         * point the beatmap's.
         */
        fun bankName(bank: SampleBank): CharSequence = when (bank) {
            SampleBank.None -> string.editor_automatic
            SampleBank.Normal -> string.editor_bank_normal
            SampleBank.Soft -> string.editor_bank_soft
            SampleBank.Drum -> string.editor_bank_drum
        }

        private const val WIDTH = 200f
        private const val WHOLE_SLIDER = -1
        private const val STEP_BUTTON_WIDTH = 40f
        private const val MAX_REPEATS = 10f
        private const val MIN_BPM = 6.0
    }
}
