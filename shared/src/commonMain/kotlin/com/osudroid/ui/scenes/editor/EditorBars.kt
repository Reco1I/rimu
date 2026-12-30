package com.osudroid.ui.scenes.editor

import com.osudroid.editor.BEAT_DIVISORS
import com.osudroid.editor.PlacementGrid
import com.osudroid.editor.updateHitObjects
import com.osudroid.resources.Res.string
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.horizontalPadding
import com.reco1l.verktex.data.verticalPadding
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.button
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import kotlin.math.abs

/**
 * What can be done with what's selected in the beatmap editor, at the right of its top bar: the hit objects, the slider
 * being drawn, or the timing point in the list of control points. Their properties are in the [EditorPropertiesPanel].
 */
class EditorSelectionBar(private val state: EditorState) : LinearContainer() {

    // What the buttons depend on: they're made again when it changes.
    private data class Shown(
        val tab: EditorTab,
        val timingPoint: Int?,
        val drawnPoints: Int,
        val hasSelection: Boolean,
        val canPaste: Boolean
    )

    private var shown: Shown? = null

    init {
        spacing = themed { gap.xs }
        anchor = Anchor.CenterRight
        origin = Anchor.CenterRight
    }

    override fun onUpdate(clock: FrameClock) {
        val editor = state.editor
        val now = Shown(
            tab = state.tab,
            timingPoint = editor.timingPoint.value,
            drawnPoints = state.sliderPoints.size.coerceAtMost(2),
            hasSelection = editor.selection.isNotEmpty(),
            canPaste = editor.clipboard != null
        )
        if (now != shown) {
            shown = now
            build(now)
        }

        super.onUpdate(clock)
    }

    private fun build(shown: Shown) {
        clearChildren()

        when {
            shown.tab == EditorTab.Beatmap -> Unit
            shown.tab == EditorTab.ControlPoints -> if (shown.timingPoint != null) buildTimingPoint()
            shown.drawnPoints > 0 -> buildDrawnSlider(shown.drawnPoints > 1)
            shown.hasSelection -> buildHitObjects(shown.canPaste)
            shown.canPaste -> buildPaste()
        }
    }

    private fun buildTimingPoint() {
        val editor = state.editor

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

    private fun buildHitObjects(canPaste: Boolean) {
        action(FAIcon.Copy) { state.editor.copySelected() }
        if (canPaste) {
            action(FAIcon.Paste) { state.editor.paste(state.placementTime) }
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

    private val buttons: Map<EditorTool, Button>
    private val gridButton: TextButton

    init {
        scrollAxes = Axis.Y
        height = fill()
        // The bar's own rather than its content's, for its background to reach the edge of the window.
        padding = horizontalPadding(8f.dip).extendIntoSafeArea()
        background = Background.Color(themed { palette.inset.alpha(0.5f) })
        border = Border(1f.dip, right = themed { palette.accent.alpha(0.15f) })

        val panel = linearContainer {
            orientation = LinearContainer.Orientation.Vertical
            spacing = themed { gap.xs }
            padding = verticalPadding(8f.dip)
        }

        // Named, and drawn as the hit objects are: what each adds has to be clear at first sight.
        fun tool(tool: EditorTool, name: CharSequence, icon: Component) = tool to panel.button {
            variant = Button.Variant.Ghost
            width = TOOL_WIDTH.dip
            height = TOOL_HEIGHT.dip
            padding = Padding.Zero
            onActionUp = { state.tool = tool }

            linearContainer {
                orientation = LinearContainer.Orientation.Vertical
                spacing = 2f.dip
                anchor = Anchor.Center
                origin = Anchor.Center

                +icon.apply {
                    anchor = Anchor.TopCenter
                    origin = Anchor.TopCenter
                }
                text {
                    anchor = Anchor.TopCenter
                    origin = Anchor.TopCenter
                    text = name
                    fontSettings = themed { typography.smallCaption }
                    color = themed { palette.accent }
                }
            }
        }

        buttons = mapOf(
            tool(EditorTool.Select, string.editor_tool_select, Icon(FAIcon.ArrowPointer).apply {
                iconSize = 20f.dip
                height = ToolIcon.SIZE.dip
                color = themed { palette.accent }
            }),
            tool(EditorTool.Circle, string.editor_circle, ToolIcon(EditorTool.Circle)),
            tool(EditorTool.Slider, string.editor_slider, ToolIcon(EditorTool.Slider)),
            tool(EditorTool.Spinner, string.editor_spinner, ToolIcon(EditorTool.Spinner))
        )

        gridButton = panel.textButton {
            variant = Button.Variant.Soft
            density = Button.Density.Small
            width = TOOL_WIDTH.dip
            height = GRID_HEIGHT.dip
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

        val label = string.editor_grid.format(state.grid.size).toString()
        if (gridButton.text != label) {
            gridButton.text = label
        }
        super.onUpdate(clock)
    }

    private companion object {
        const val TOOL_WIDTH = 60f
        const val TOOL_HEIGHT = 50f
        const val GRID_HEIGHT = 32f
    }
}

/**
 * The bottom bar of the beatmap editor, a single row as low as its buttons: the playback, the whole beatmap to go through
 * it, and how the timeline snaps, zooms and selects.
 */
class EditorBottomBar(private val state: EditorState) : LinearContainer() {

    private val playButton: IconButton
    private val timeText: Text
    private val speedButton: TextButton
    private val divisorButton: TextButton
    private val multiSelectButton: IconButton

    init {
        width = fill()
        spacing = 4f.dip

        action(FAIcon.BackwardStep) { state.step(forward = false) }
        playButton = action(FAIcon.Play) { if (state.clock.isPlaying) state.clock.pause() else state.clock.play() }.apply {
            variant = Button.Variant.Soft
            width = PLAY_WIDTH.dip
        }
        action(FAIcon.ForwardStep) { state.step(forward = true) }

        timeText = text {
            // Its digits change as it plays, and what follows would move with them.
            width = TIME_WIDTH.dip
            alignment = Anchor.Center
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            fontSettings = themed { typography.caption }
            color = themed { palette.accent }
        }
        +EditorOverview(state).apply {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
        }

        speedButton = option {
            choices(SPEEDS, { state.clock.speed }, ::percentage) { state.clock.speed = it }
        }
        divisorButton = option {
            choices(BEAT_DIVISORS.toList(), { state.divisor }, { "1/$it" }) { state.divisor = it }
        }
        action(FAIcon.MagnifyingGlassMinus) { state.zoomTimeline(closer = false) }
        action(FAIcon.MagnifyingGlassPlus) { state.zoomTimeline(closer = true) }
        multiSelectButton = action(FAIcon.ObjectGroup) { state.isMultiSelecting = !state.isMultiSelecting }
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

    private fun action(code: Int, onAction: () -> Unit) = iconButton {
        variant = Button.Variant.Ghost
        density = Button.Density.Small
        width = EditorSelectionBar.BUTTON_SIZE.dip
        height = EditorSelectionBar.BUTTON_SIZE.dip
        icon = code
        onActionUp = onAction
    }

    // A button showing what's chosen in its menu.
    private fun option(menu: Dropdown.() -> Unit) = textButton {
        variant = Button.Variant.Soft
        density = Button.Density.Small
        width = OPTION_WIDTH.dip
        height = OPTION_HEIGHT.dip
        anchor = Anchor.CenterLeft
        origin = Anchor.CenterLeft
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
        private const val PLAY_WIDTH = 52f
        private const val TIME_WIDTH = 84f
        private const val OPTION_WIDTH = 46f
        private const val OPTION_HEIGHT = 28f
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
