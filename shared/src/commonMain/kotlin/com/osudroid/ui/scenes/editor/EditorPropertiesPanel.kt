package com.osudroid.ui.scenes.editor

import com.osudroid.beatmaps.constants.SampleBank
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.availablePathTypes
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.document.EditorTimingPoint
import com.osudroid.editor.document.HitSounds
import com.osudroid.editor.snapLengthStep
import com.osudroid.editor.updateHitObjects
import com.osudroid.editor.withAnchors
import com.osudroid.resources.Res.string
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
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
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.form.FloatFormInput
import com.reco1l.verktex.ui.form.FormCheckbox
import com.reco1l.verktex.ui.form.FormControl
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.form.IntegerFormInput
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import kotlin.math.max

/**
 * The properties of what's selected in the beatmap editor, beside the timeline: the hit objects, or the timing point in the
 * list of control points. Changes apply as they're made, to everything selected, and it follows the ones made elsewhere.
 *
 * It's there with nothing selected too, so that the playfield doesn't move under the finger as an object is.
 */
class EditorPropertiesPanel(private val state: EditorState) : ScrollableContainer() {

    // What the controls depend on: they're made again when it changes, and otherwise only show the new values.
    private data class Target(val objects: Set<Int>, val timingPoint: Int?, val isTimingChange: Boolean, val showsControlPoints: Boolean)

    private val editor
        get() = state.editor

    private val content: LinearContainer

    private var target: Target? = null
    private var shownDocument: BeatmapDocument? = null

    // Show the document's values in the controls.
    private val updates = ArrayList<() -> Unit>()

    // Whether the controls are being given the document's values, which isn't the player changing them.
    private var isShowing = false

    // Whether something is being written or dragged, which is undone as a whole.
    private var isChanging = false
    private var isWriting = false

    private var objects: List<EditorHitObject> = emptyList()

    init {
        scrollAxes = Axis.Y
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
        val timingPoint = editor.timingPoint.value?.takeIf { state.showsControlPoints }?.let { editor.document.timingPoint(it) }
        val now = Target(
            objects = if (state.showsControlPoints) emptySet() else editor.selection,
            timingPoint = timingPoint?.id,
            isTimingChange = timingPoint?.isTimingChange == true,
            showsControlPoints = state.showsControlPoints
        )

        if (now != target) {
            endChange()
            target = now
            shownDocument = null
            build(now, timingPoint)
        }
        if (shownDocument !== editor.document) {
            showValues()
        }
        // A value written is over once its field isn't focused.
        if (isWriting && Verktex.focusedComponent !is TextInput) {
            endChange()
        }
        super.onUpdate(clock)
    }

    private fun showValues() {
        shownDocument = editor.document
        objects = selected()
        isShowing = true
        updates.forEach { it() }
        isShowing = false
    }

    private fun selected() = editor.selection.mapNotNull { editor.document.hitObject(it) }

    private fun beginChange() {
        isChanging = true
        editor.beginGesture()
    }

    /**
     * Ends the change under way, a value being written or dragged, which is then undone as a whole.
     */
    fun endChange() {
        if (isChanging) {
            isChanging = false
            isWriting = false
            editor.endGesture()
        }
    }

    private fun build(target: Target, timingPoint: EditorTimingPoint?) {
        content.clearChildren()
        updates.clear()
        objects = selected()

        when {
            timingPoint != null -> buildTimingPoint(timingPoint.id, timingPoint.isTimingChange)
            target.objects.isNotEmpty() -> buildHitObjects()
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

    private fun buildHitObjects() {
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
        sounds()

        if (shape is EditorHitObject.Slider) {
            buildSlider()
        }
        if (single != null) {
            number(string.editor_time, { objects.firstOrNull()?.time?.toInt() }) { time -> update { it.movedInTime(time - it.time) } }
        }
        if (shape is EditorHitObject.Spinner) {
            number(string.editor_end_time, { (objects.firstOrNull()?.shape as? EditorHitObject.Spinner)?.endTime?.toInt() }) { end ->
                update { it.copy(shape = EditorHitObject.Spinner(max(it.time + 1, end.toDouble()))) }
            }
        }

        option(string.editor_bank, { SampleBank.entries }, { objects.commonOf { it.sample.normalBank } }, ::bankName) { bank ->
            update { it.withSample(it.sample.copy(normalBank = bank)) }
        }
        option(string.editor_addition_bank, { SampleBank.entries }, { objects.commonOf { it.sample.additionBank } }, ::bankName) { bank ->
            update { it.withSample(it.sample.copy(additionBank = bank)) }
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
    }

    private fun buildSlider() {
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
                    update { it.withSound(bit, enable) }
                }
            }
            updates += { button.isSelected = objects.isNotEmpty() && objects.all { it.hasSound(bit) } }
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
            input(FloatFormInput(null, minValue = 0f), string.editor_bpm, { point()?.bpm?.toFloat()?.toString() }) { text ->
                text.toDoubleOrNull()?.takeIf { it >= MIN_BPM }?.let { bpm -> change { it.withBpm(bpm) } }
            }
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
        number(string.editor_time, { point()?.time?.toInt() }, minValue = null) { time -> change { it.copy(time = time.toDouble()) } }
        slider(string.editor_volume, { point()?.volume?.toFloat() }, 100f, 0f, 100f, 1f, { formatString("%d%%", it.toInt()) }) { volume ->
            change { it.copy(volume = volume.toInt()) }
        }
        option(string.editor_bank, { SampleBank.entries }, { point()?.sampleBank }, ::bankName) { bank -> change { it.copy(sampleBank = bank) } }
        number(string.editor_sample_index, { point()?.sampleIndex }) { index -> change { it.copy(sampleIndex = index) } }
    }

    //endregion

    //region Controls

    private fun title(name: CharSequence) = content.text {
        width = fill()
        text = name
        fontSettings = themed { typography.body }
        color = themed { palette.accent }
    }

    private fun <V : Any> add(form: FormControl<V, *>, label: CharSequence, value: () -> V?, onChange: (V) -> Unit) {
        form.label = label
        updates += { value()?.let { form.value = it } }
        form.onValueChanged = { if (!isShowing) onChange(it) }
        content += form
    }

    private fun toggle(label: CharSequence, value: () -> Boolean, onChange: (Boolean) -> Unit) =
        add(FormCheckbox().apply {
            showResetButton = false
            // As high as the buttons of the other rows.
            control.density = Button.Density.Small
        }, label, value, onChange)

    private fun number(label: CharSequence, value: () -> Int?, minValue: Int? = 0, onChange: (Int) -> Unit) =
        input(IntegerFormInput(null, minValue), label, { value()?.toString() }) { text -> text.toIntOrNull()?.let(onChange) }

    private fun input(form: FormInput, label: CharSequence, value: () -> String?, onChange: (String) -> Unit) {
        form.showResetButton = false
        // What's being written stays as it is, even if it isn't a value yet.
        add(form, label, { if (form.control.isFocused) null else value() }) { text ->
            isWriting = true
            beginChange()
            onChange(text)
        }
    }

    private fun slider(
        label: CharSequence, value: () -> Float?, default: Float, min: Float, max: Float, step: Float, format: (Float) -> String, onChange: (Float) -> Unit
    ) = FormSeekBar(default).apply {
        control.min = min
        control.max = max
        control.step = step
        control.onStartDragging = ::beginChange
        control.onStopDragging = ::endChange
        defaultValue = default
        valueFormatter = format
        add(this, label, { value()?.coerceIn(min, max) }, onChange)
    }

    /**
     * A button showing what's chosen, in whose menu it is.
     */
    private fun <T> option(label: CharSequence, options: () -> List<T>, value: () -> T?, name: (T) -> CharSequence, onChange: (T) -> Unit) = row(label) {
        val button = textButton {
            variant = Button.Variant.Soft
            density = Button.Density.Small
            onActionUp = {
                state.showMenu(Dropdown(this).apply {
                    matchesTriggerWidth = false
                    choices(options(), value, name) {
                        onChange(it)
                        state.closeMenu()
                    }
                })
            }
        }
        // Several objects can have different ones.
        updates += { button.text = value()?.let(name) ?: "–" }
    }

    private fun row(label: CharSequence, controls: LinearContainer.() -> Unit) = content.linearContainer {
        width = fill()
        spacing = themed { gap.xs }

        text {
            width = fill()
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            text = label
            fontSettings = themed { typography.caption }
            color = themed { palette.accent }
        }
        controls()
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
        private const val STEP_BUTTON_WIDTH = 40f
        private const val MAX_REPEATS = 10f
        private const val MIN_BPM = 6.0
    }
}
