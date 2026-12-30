package com.osudroid.ui.scenes.editor

import com.osudroid.editor.BeatmapEditor
import com.osudroid.editor.document.BeatmapDocument
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.form.FormControl
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.form.IntegerFormInput
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.themed

/**
 * Controls that show and change values of the beatmap edited. Changes apply as they're made, writing a value or dragging a
 * slider being a single one to undo, and the controls follow the ones made elsewhere.
 */
abstract class EditorForm(protected val state: EditorState) : ScrollableContainer() {

    protected val editor: BeatmapEditor
        get() = state.editor

    /**
     * Where the controls are added.
     */
    protected lateinit var content: LinearContainer

    /**
     * Show the document's values in the controls.
     */
    protected val updates = ArrayList<() -> Unit>()

    private var shownDocument: BeatmapDocument? = null

    // Whether the controls are being given the document's values, which isn't the player changing them.
    private var isShowing = false

    // Whether something is being written or dragged, which is undone as a whole.
    private var isChanging = false
    private var isWriting = false

    init {
        scrollAxes = Axis.Y
    }

    override fun onUpdate(clock: FrameClock) {
        if (isVisible && shownDocument !== editor.document) {
            shownDocument = editor.document
            onShowValues()
            isShowing = true
            updates.forEach { it() }
            isShowing = false
        }
        // A value written is over once its field isn't focused.
        if (isWriting && Verktex.focusedComponent !is TextInput) {
            endChange()
        }
        super.onUpdate(clock)
    }

    /**
     * Called before the controls show the values of the document as it is now.
     */
    protected open fun onShowValues() {}

    /**
     * Has the controls show their values again, as they were made again.
     */
    protected fun invalidateValues() {
        shownDocument = null
    }

    protected fun clearControls() {
        content.clearChildren()
        updates.clear()
    }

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

    //region Controls

    protected fun title(name: CharSequence) = content.text {
        width = fill()
        text = name
        fontSettings = themed { typography.body }
        color = themed { palette.accent }
    }

    protected fun <V : Any> add(form: FormControl<V, *>, label: CharSequence, value: () -> V?, onChange: (V) -> Unit) {
        form.label = label
        updates += { value()?.let { form.value = it } }
        form.onValueChanged = { if (!isShowing) onChange(it) }
        content += form
    }

    protected fun number(label: CharSequence, value: () -> Int?, minValue: Int? = 0, onChange: (Int) -> Unit) =
        input(IntegerFormInput(null, minValue), label, { value()?.toString() }) { text -> text.toIntOrNull()?.let(onChange) }

    protected fun input(form: FormInput, label: CharSequence, value: () -> String?, onChange: (String) -> Unit) {
        form.showResetButton = false
        // What's being written stays as it is, even if it isn't a value yet.
        add(form, label, { if (form.control.isFocused) null else value() }) { text ->
            isWriting = true
            beginChange()
            onChange(text)
        }
    }

    protected fun slider(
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

    protected fun row(label: CharSequence, controls: LinearContainer.() -> Unit) = content.linearContainer {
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
}
