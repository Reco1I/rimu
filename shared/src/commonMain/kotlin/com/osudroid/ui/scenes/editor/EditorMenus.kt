package com.osudroid.ui.scenes.editor

import com.osudroid.beatmaps.constants.SampleBank
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.editor.availablePathTypes
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.document.EditorTimingPoint
import com.osudroid.editor.document.HitSounds
import com.osudroid.editor.snapLengthStep
import com.osudroid.editor.updateHitObjects
import com.osudroid.editor.withAnchors
import com.osudroid.resources.Res.string
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.form.FloatFormInput
import com.reco1l.verktex.ui.form.FormControl
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.form.IntegerFormInput
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faRegularIcon
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed
import kotlin.math.max

/**
 * The menus of the properties of what's selected in the beatmap editor, opened from its top bar. Changes apply as
 * they're made, to everything selected.
 */
class EditorMenus(private val state: EditorState) {

    private val editor
        get() = state.editor

    private fun selected() = editor.selection.mapNotNull { editor.document.hitObject(it) }

    private fun update(change: (EditorHitObject) -> EditorHitObject) = editor.edit { updateHitObjects(editor.selection, change) }

    /**
     * The hit sounds of the objects selected.
     */
    fun hitSounds(trigger: Component) = Dropdown(trigger).asGesture().apply {
        matchesTriggerWidth = false
        val objects = selected()

        for ((bit, name) in listOf(HitSounds.WHISTLE to string.editor_whistle, HitSounds.FINISH to string.editor_finish, HitSounds.CLAP to string.editor_clap)) {
            addToggle(name, null, objects.all { it.hasSound(bit) }) { enabled -> update { it.withSound(bit, enabled) } }
        }

        addSeparator()
        bankSubmenu(string.editor_bank, objects.map { it.sample.normalBank }.distinct().singleOrNull()) { bank ->
            update { it.withSample(it.sample.copy(normalBank = bank)) }
        }
        bankSubmenu(string.editor_addition_bank, objects.map { it.sample.additionBank }.distinct().singleOrNull()) { bank ->
            update { it.withSample(it.sample.copy(additionBank = bank)) }
        }

        addSubmenu({ text = string.editor_volume }) {
            // 0 is the timing point's in the file.
            slider(string.editor_volume, objects.firstOrNull()?.sample?.volume?.toFloat() ?: 0f, 0f, 0f, 100f, 1f, {
                if (it < 1) string.editor_automatic.toString() else formatString("%d%%", it.toInt())
            }) { volume -> update { it.withSample(it.sample.copy(volume = volume.toInt())) } }
        }
    }

    /**
     * What the only object selected has of its own: when it starts, and its curve, repeats and length, or its end.
     */
    fun properties(trigger: Component): Dropdown? {
        val hitObject = state.selectedObject ?: return null
        val id = hitObject.id

        fun change(change: (EditorHitObject) -> EditorHitObject) = editor.edit { updateHitObjects(setOf(id), change) }
        fun changeSlider(change: (EditorHitObject, EditorHitObject.Slider) -> EditorHitObject.Slider) = change { current ->
            (current.shape as? EditorHitObject.Slider)?.let { current.copy(shape = change(current, it)) } ?: current
        }

        return Dropdown(trigger).asGesture().apply {
            matchesTriggerWidth = false

            addForm(IntegerFormInput(hitObject.time.toInt(), minValue = 0).apply {
                label = string.editor_time
                defaultValue = value
                onValueChanged = { text -> text.toIntOrNull()?.let { time -> change { it.movedInTime(time - it.time) } } }
            })
            if (hitObject.isNewCombo) {
                slider(string.editor_skipped_colors, hitObject.comboOffset.toFloat(), 0f, 0f, 7f, 1f, { it.toInt().toString() }) { value ->
                    change { it.copy(comboOffset = value.toInt()) }
                }
            }

            when (val shape = hitObject.shape) {
                is EditorHitObject.Circle -> Unit

                is EditorHitObject.Spinner -> addForm(IntegerFormInput(shape.endTime.toInt(), minValue = 0).apply {
                    label = string.editor_end_time
                    defaultValue = value
                    onValueChanged = { text ->
                        text.toIntOrNull()?.let { end -> change { it.copy(shape = EditorHitObject.Spinner(max(it.time + 1, end.toDouble()))) } }
                    }
                })

                is EditorHitObject.Slider -> {
                    addSubmenu({ text = string.editor_curve }) {
                        choices(availablePathTypes(shape.anchors.size), { (state.selectedObject?.shape as? EditorHitObject.Slider)?.pathType }, ::nameOf) { type ->
                            changeSlider { current, slider -> slider.withAnchors(slider.anchors, editor.document, current.time, state.divisor, type) }
                        }
                    }
                    slider(string.editor_repeats, shape.slides - 1f, 0f, 0f, max(MAX_REPEATS, shape.slides - 1f), 1f, { it.toInt().toString() }) { repeats ->
                        changeSlider { current, slider -> slider.withSlides(repeats.toInt() + 1, current.sounds, current.sample) }
                    }
                    addButton {
                        text = string.editor_longer
                        leadingIcon = faSolidIcon(FAIcon.Plus)
                        onActionUp = { changeSlider { current, slider -> resized(current, slider, 1) } }
                    }
                    addButton {
                        text = string.editor_shorter
                        leadingIcon = faSolidIcon(FAIcon.Minus)
                        onActionUp = { changeSlider { current, slider -> resized(current, slider, -1) } }
                    }
                }
            }
        }
    }

    // What's changed while the menu is open is undone as a whole: a value written changes the beatmap with each digit.
    private fun Dropdown.asGesture() = apply {
        onExpand = { editor.beginGesture() }
        onCollapse = { editor.endGesture() }
    }

    // Longer by steps of the beat's parts, at least one of them long.
    private fun resized(hitObject: EditorHitObject, slider: EditorHitObject.Slider, steps: Int): EditorHitObject.Slider {
        val step = editor.document.snapLengthStep(hitObject.time, state.divisor)
        return slider.copy(length = max(step, slider.length + step * steps))
    }

    /**
     * The properties of the timing point selected.
     */
    fun timingPoint(trigger: Component): Dropdown? {
        val id = editor.timingPoint.value ?: return null
        val point = editor.document.timingPoint(id) ?: return null

        fun change(change: (EditorTimingPoint) -> EditorTimingPoint) = editor.edit {
            timingPoint(id)?.let { withTimingPoint(change(it)) } ?: this
        }

        return Dropdown(trigger).asGesture().apply {
            matchesTriggerWidth = false

            addForm(IntegerFormInput(point.time.toInt(), minValue = null).apply {
                label = string.editor_time
                defaultValue = value
                onValueChanged = { text -> text.toIntOrNull()?.let { time -> change { it.copy(time = time.toDouble()) } } }
            })

            if (point.isTimingChange) {
                addForm(FloatFormInput(point.bpm.toFloat(), minValue = 0f).apply {
                    label = string.editor_bpm
                    defaultValue = value
                    onValueChanged = { text ->
                        text.toDoubleOrNull()?.takeIf { it >= MIN_BPM }?.let { bpm -> change { it.withBpm(bpm) } }
                    }
                })
                slider(string.editor_beats_per_measure, point.meter.toFloat(), 4f, 1f, max(12f, point.meter.toFloat()), 1f, { it.toInt().toString() }) { meter ->
                    change { it.copy(meter = meter.toInt()) }
                }
            } else {
                slider(
                    string.editor_slider_velocity, point.sliderVelocity.toFloat(), 1f,
                    EditorTimingPoint.MIN_SLIDER_VELOCITY.toFloat(), EditorTimingPoint.MAX_SLIDER_VELOCITY.toFloat(), 0.05f, { formatString("%.2fx", it) }
                ) { velocity -> change { it.withSliderVelocity(velocity.toDouble()) } }
            }

            slider(string.editor_volume, point.volume.toFloat(), 100f, 0f, 100f, 1f, { formatString("%d%%", it.toInt()) }) { volume ->
                change { it.copy(volume = volume.toInt()) }
            }
            bankSubmenu(string.editor_bank, point.sampleBank) { bank -> change { it.copy(sampleBank = bank) } }

            addForm(IntegerFormInput(point.sampleIndex, minValue = 0).apply {
                label = string.editor_sample_index
                defaultValue = value
                onValueChanged = { text -> text.toIntOrNull()?.let { index -> change { it.copy(sampleIndex = index) } } }
            })
        }
    }

    private fun nameOf(type: SliderPathType): CharSequence = when (type) {
        SliderPathType.Linear -> string.editor_curve_linear
        SliderPathType.PerfectCurve -> string.editor_curve_perfect
        SliderPathType.Bezier -> string.editor_curve_bezier
        SliderPathType.Catmull -> "Catmull"
    }

    private fun Dropdown.bankSubmenu(label: CharSequence, selected: SampleBank?, onSelect: (SampleBank) -> Unit) =
        addSubmenu({ text = label }) {
            var current = selected
            choices(SampleBank.entries, { current }, ::nameOf) {
                current = it
                onSelect(it)
            }
        }

    companion object {
        /**
         * What a bank of hit sounds is called: with none of its own, a hit object has its timing point's, and a timing
         * point the beatmap's.
         */
        fun nameOf(bank: SampleBank): CharSequence = when (bank) {
            SampleBank.None -> string.editor_automatic
            SampleBank.Normal -> string.editor_bank_normal
            SampleBank.Soft -> string.editor_bank_soft
            SampleBank.Drum -> string.editor_bank_drum
        }

        private const val MENU_WIDTH = 260f
        private const val CHECK_ROOM = 32f
        private const val MAX_REPEATS = 10f
        private const val MIN_BPM = 6.0

        /**
         * Adds a button for each of [options], the [selected] one highlighted.
         */
        fun <T> Dropdown.choices(options: List<T>, selected: () -> T?, name: (T) -> CharSequence, onSelect: (T) -> Unit) {
            val buttons = options.map { option ->
                option to addButton { text = name(option) }
            }

            fun updateSelected() = buttons.forEach { (option, button) -> button.isSelected = option == selected() }

            buttons.forEach { (option, button) ->
                button.onActionUp = {
                    onSelect(option)
                    updateSelected()
                }
            }
            updateSelected()
        }

        /**
         * Adds an option that's on or off, a row as the others with a check box at its right edge.
         */
        fun Dropdown.addToggle(name: CharSequence, icon: Int?, value: Boolean, onChange: (Boolean) -> Unit) {
            var isOn = value
            val check = Text()

            fun updateCheck() {
                check.leadingIcon = if (isOn) faSolidIcon(FAIcon.SquareCheck) else faRegularIcon(FAIcon.Square)
            }

            addButton {
                text = name
                fixedWidthIcons = true
                leadingIcon = icon?.let(::faSolidIcon)
                // Room for the check box, as a submenu's row has for its arrow.
                padding = themed { buttonStyle[density].let { Padding(left = it.horizontalPadding, right = (it.horizontalPadding.toPixels() + CHECK_ROOM.dip.toPixels()).px) } }

                +check.apply {
                    anchor = Anchor.CenterRight
                    origin = Anchor.CenterRight
                    x = CHECK_ROOM.dip
                    fontSize = themed { buttonStyle[density].fontSize }
                    iconSize = themed { buttonStyle[density].iconSize }
                    color = Colors.White
                }
                onActionUp = {
                    isOn = !isOn
                    updateCheck()
                    onChange(isOn)
                }
            }
            updateCheck()
        }

        /**
         * Adds a form in a row, inset as the buttons are.
         */
        fun <T : FormControl<*, *>> Dropdown.addForm(form: T): T {
            form.width = fill()
            addItem(Container().apply {
                width = MENU_WIDTH.dip
                padding = themed { Padding(gap.sm) }
                +form
            })
            return form
        }

        private fun Dropdown.slider(
            label: CharSequence, value: Float, default: Float, min: Float, max: Float, step: Float, format: (Float) -> String, onChange: (Float) -> Unit
        ) = addForm(FormSeekBar(default).apply {
            this.label = label
            control.min = min
            control.max = max
            control.step = step
            defaultValue = default
            valueFormatter = format
            this.value = value.coerceIn(min, max)
            onValueChanged = onChange
        })
    }
}
