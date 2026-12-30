package com.osudroid.ui.scenes.editor

import com.osudroid.editor.BEAT_DIVISORS
import com.osudroid.editor.PlacementGrid
import com.osudroid.editor.updateHitObjects
import com.osudroid.resources.Res.string
import com.osudroid.ui.scenes.editor.EditorMenus.Companion.choices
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
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import kotlin.math.abs

/**
 * The options of what's selected in the beatmap editor, at the right of its top bar: the hit objects, the slider being
 * drawn, or the timing point in the list of control points.
 */
class EditorSelectionBar(private val state: EditorState) : LinearContainer() {

    // What the buttons depend on: they're made again when it changes.
    private data class Shown(
        val isTiming: Boolean,
        val timingPoint: Int?,
        val drawnPoints: Int,
        val count: Int,
        val hasProperties: Boolean,
        val isAnchorSelected: Boolean,
        val canPaste: Boolean
    )

    /**
     * Whether the control points are shown rather than the playfield.
     */
    var showsControlPoints = false

    private val menus = EditorMenus(state)
    private var shown: Shown? = null

    private var newComboButton: IconButton? = null
    private var kiaiButton: IconButton? = null

    init {
        spacing = themed { gap.xs }
        anchor = Anchor.CenterRight
        origin = Anchor.CenterRight
    }

    override fun onUpdate(clock: FrameClock) {
        val editor = state.editor
        val now = Shown(
            isTiming = showsControlPoints,
            timingPoint = editor.timingPoint.value,
            drawnPoints = state.sliderPoints.size.coerceAtMost(2),
            count = editor.selection.size,
            hasProperties = state.selectedObject != null,
            isAnchorSelected = state.selectedAnchor != null,
            canPaste = editor.clipboard != null
        )
        if (now != shown) {
            shown = now
            build(now)
        }

        newComboButton?.isSelected = editor.selection.isNotEmpty() && editor.selection.all { editor.document.hitObject(it)?.isNewCombo == true }
        kiaiButton?.isSelected = editor.timingPoint.value?.let { editor.document.timingPoint(it)?.isKiai } == true

        super.onUpdate(clock)
    }

    private fun build(shown: Shown) {
        clearChildren()
        newComboButton = null
        kiaiButton = null

        when {
            shown.isTiming -> if (shown.timingPoint != null) buildTimingPoint()
            shown.drawnPoints > 0 -> buildDrawnSlider(shown.drawnPoints > 1)
            shown.count > 0 -> buildHitObjects(shown)
            shown.canPaste -> buildPaste()
        }
    }

    private fun buildTimingPoint() {
        val editor = state.editor

        textButton {
            style()
            text = string.editor_properties
            leadingIcon = faSolidIcon(FAIcon.Sliders)
            onActionUp = { state.showMenu(menus.timingPoint(this)) }
        }
        kiaiButton = action(FAIcon.Fire) {
            editor.edit { editor.timingPoint.value?.let { timingPoint(it) }?.let { withTimingPoint(it.withKiai(!it.isKiai)) } ?: this }
        }
        action(FAIcon.LocationCrosshairs) { editor.timingPoint.value?.let { editor.document.timingPoint(it) }?.let { state.clock.seek(it.time) } }
        action(FAIcon.Trash) { editor.timingPoint.value?.let { id -> editor.edit { withoutTimingPoints(setOf(id)) } } }
    }

    private fun buildDrawnSlider(canFinish: Boolean) {
        textButton {
            style()
            text = string.editor_done
            leadingIcon = faSolidIcon(FAIcon.Check)
            isEnabled = canFinish
            onActionUp = { state.finishSlider() }
        }
        action(FAIcon.RotateLeft) { state.sliderPoints = state.sliderPoints.dropLast(1) }
        action(FAIcon.Xmark) { state.sliderPoints = emptyList() }
    }

    private fun buildHitObjects(shown: Shown) {
        val editor = state.editor

        // How many alone, and only of several: phones barely have room for the buttons.
        if (shown.count > 1) {
            text {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                text = shown.count.toString()
                fontSettings = themed { typography.caption }
                color = EditorState.SelectionColor.rgb
            }
        }
        newComboButton = action(FAIcon.Star) { state.toggleNewCombo() }
        action(FAIcon.Drum) { state.showMenu(menus.hitSounds(this)) }
        if (shown.hasProperties) {
            action(FAIcon.Sliders) { state.showMenu(menus.properties(this)) }
        }
        action(FAIcon.Copy) { editor.copySelected() }
        if (shown.canPaste) {
            action(FAIcon.Paste) { editor.paste(state.placementTime) }
        }
        action(FAIcon.Trash) { state.delete() }
    }

    private fun buildPaste() {
        textButton {
            style()
            text = string.editor_paste
            leadingIcon = faSolidIcon(FAIcon.Paste)
            onActionUp = { state.editor.paste(state.placementTime) }
        }
    }

    private fun Button.style() {
        variant = Button.Variant.Soft
        density = Button.Density.Small
        height = BUTTON_SIZE.dip
    }

    private fun action(code: Int, onAction: IconButton.() -> Unit) = iconButton {
        style()
        variant = Button.Variant.Ghost
        icon = code
        onActionUp = { onAction() }
    }

    companion object {

        /**
         * The height of the buttons of the editor's bars, in dips.
         */
        const val BUTTON_SIZE = 36f
    }
}

/**
 * Makes the objects selected start a combo, or not to when all do.
 */
fun EditorState.toggleNewCombo() {
    val enable = editor.selection.any { editor.document.hitObject(it)?.isNewCombo == false }
    editor.edit { updateHitObjects(editor.selection) { it.copy(isNewCombo = enable) } }
}

/**
 * The tools of the beatmap editor, at the left of the playfield: selecting, adding each kind of hit object, and the size of
 * the grid they're placed on.
 */
class EditorToolPanel(private val state: EditorState) : ScrollableContainer() {

    private val buttons: Map<EditorTool, IconButton>
    private val gridButton: TextButton

    init {
        scrollAxes = Axis.Y
        height = fill()
        background = Background.Color(themed { palette.inset.alpha(0.5f) })
        border = Border(1f.dip, right = themed { palette.accent.alpha(0.15f) })

        val panel = linearContainer {
            orientation = LinearContainer.Orientation.Vertical
            spacing = themed { gap.xs }
            padding = Padding(8f.dip).extendIntoSafeArea()
        }

        fun tool(tool: EditorTool, code: Int) = tool to panel.iconButton {
            variant = Button.Variant.Ghost
            width = TOOL_SIZE.dip
            height = TOOL_SIZE.dip
            icon = code
            onActionUp = { state.tool = tool }
        }

        buttons = mapOf(
            tool(EditorTool.Select, FAIcon.ArrowPointer),
            tool(EditorTool.Circle, FAIcon.Circle),
            tool(EditorTool.Slider, FAIcon.BezierCurve),
            tool(EditorTool.Spinner, FAIcon.Rotate)
        )

        gridButton = panel.textButton {
            variant = Button.Variant.Soft
            density = Button.Density.Small
            width = TOOL_SIZE.dip
            height = TOOL_SIZE.dip
            padding = Padding.Zero
            onActionUp = {
                state.showMenu(Dropdown(this).apply {
                    matchesTriggerWidth = false
                    choices(PlacementGrid.SIZES, { state.grid.size }, { string.editor_grid_size.format(it) }) { state.grid = PlacementGrid(it) }
                })
            }
        }
    }

    override fun onUpdate(clock: FrameClock) {
        buttons.forEach { (tool, button) -> button.isSelected = tool == state.tool }

        val label = "# ${state.grid.size}"
        if (gridButton.text != label) {
            gridButton.text = label
        }
        super.onUpdate(clock)
    }

    private companion object {
        const val TOOL_SIZE = 40f
    }
}

/**
 * The panel at the right of the playfield: the timeline, the whole beatmap beside it, and at the edge, under the thumb,
 * the playback and how the timeline snaps, zooms and selects.
 *
 * It takes width rather than height, which the playfield needs all of on a phone.
 */
class EditorTimelinePanel(private val state: EditorState) : LinearContainer() {

    private lateinit var playButton: IconButton
    private lateinit var speedButton: TextButton
    private lateinit var divisorButton: TextButton
    private lateinit var multiSelectButton: IconButton
    private lateinit var timeText: Text

    init {
        height = fill()
        spacing = themed { gap.xs }
        padding = Padding(8f.dip).extendIntoSafeArea()
        background = Background.Color(themed { palette.inset.alpha(0.5f) })
        border = Border(1f.dip, left = themed { palette.accent.alpha(0.15f) })

        +EditorTimeline(state)
        +EditorOverview(state)

        linearContainer {
            orientation = Orientation.Vertical
            spacing = 4f.dip
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft

            timeText = text {
                width = CONTROLS_WIDTH.dip
                alignment = Anchor.Center
                fontSettings = themed { typography.smallCaption }
                color = themed { palette.accent }
            }
            playButton = action(FAIcon.Play) { if (state.clock.isPlaying) state.clock.pause() else state.clock.play() }.apply {
                variant = Button.Variant.Soft
                width = CONTROLS_WIDTH.dip
            }
            row {
                action(FAIcon.BackwardStep) { state.step(forward = false) }
                action(FAIcon.ForwardStep) { state.step(forward = true) }
            }
            row {
                speedButton = option {
                    choices(SPEEDS, { state.clock.speed }, ::percentage) { state.clock.speed = it }
                }
                divisorButton = option {
                    choices(BEAT_DIVISORS.toList(), { state.divisor }, { "1/$it" }) { state.divisor = it }
                }
            }
            row {
                action(FAIcon.MagnifyingGlassMinus) { state.zoomTimeline(closer = false) }
                action(FAIcon.MagnifyingGlassPlus) { state.zoomTimeline(closer = true) }
            }
            multiSelectButton = action(FAIcon.ObjectGroup) { state.isMultiSelecting = !state.isMultiSelecting }.apply { width = CONTROLS_WIDTH.dip }
        }
    }

    override fun onUpdate(clock: FrameClock) {
        playButton.icon = if (state.clock.isPlaying) FAIcon.Pause else FAIcon.Play
        multiSelectButton.isSelected = state.isMultiSelecting

        timeText.show(formatTime(state.clock.time))
        speedButton.show(percentage(state.clock.speed))
        divisorButton.show("1/${state.divisor}")
        super.onUpdate(clock)
    }

    private fun Text.show(value: String) {
        if (text != value) text = value
    }

    private fun TextButton.show(value: String) {
        if (text != value) text = value
    }

    private fun LinearContainer.row(content: LinearContainer.() -> Unit) = linearContainer {
        spacing = 4f.dip
        content()
    }

    private fun Container.action(code: Int, onAction: () -> Unit) = iconButton {
        variant = Button.Variant.Ghost
        density = Button.Density.Small
        width = OPTION_WIDTH.dip
        height = EditorSelectionBar.BUTTON_SIZE.dip
        icon = code
        onActionUp = onAction
    }

    // A button showing what's chosen in its menu.
    private fun Container.option(menu: Dropdown.() -> Unit) = textButton {
        variant = Button.Variant.Soft
        density = Button.Density.Small
        width = OPTION_WIDTH.dip
        height = OPTION_HEIGHT.dip
        padding = Padding.Zero
        onActionUp = {
            state.showMenu(Dropdown(this).apply {
                matchesTriggerWidth = false
                menu()
            })
        }
    }

    private fun percentage(speed: Float) = formatString("%d%%", (speed * 100).toInt())

    companion object {
        private const val OPTION_WIDTH = 42f
        private const val OPTION_HEIGHT = 28f
        private const val CONTROLS_WIDTH = OPTION_WIDTH * 2 + 4f
        private val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f)

        /**
         * A time in milliseconds as osu!'s editor shows it, `minutes:seconds:milliseconds`.
         */
        fun formatTime(time: Double): String {
            val milliseconds = abs(time).toLong()
            return formatString("%s%02d:%02d:%03d", if (time < 0) "-" else "", milliseconds / 60_000, milliseconds / 1000 % 60, milliseconds % 1000)
        }
    }
}
