package com.osudroid.ui.scenes.editor

import com.osudroid.editor.BEAT_DIVISORS
import com.osudroid.editor.PlacementGrid
import com.osudroid.editor.Timestamp
import com.osudroid.editor.availableBreakAt
import com.osudroid.editor.bookmarkAt
import com.osudroid.editor.breakAt
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.editor.document.formatNumber
import com.osudroid.editor.flip
import com.osudroid.editor.formatTimestamp
import com.osudroid.editor.nextBookmark
import com.osudroid.editor.objectsOf
import com.osudroid.editor.resnapped
import com.osudroid.editor.reverse
import com.osudroid.editor.rotate
import com.osudroid.editor.spacingOf
import com.osudroid.editor.timestampOf
import com.osudroid.editor.toggleBookmark
import com.osudroid.editor.updateHitObjects
import com.osudroid.editor.withBreaks
import com.osudroid.resources.Res.string
import com.reco1l.verktex.Platform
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
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.dialog.PromptDialog
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.toast.Toasts
import kotlin.math.round

/**
 * What can be done with what's selected in the beatmap editor, in its top bar: the hit objects, the slider
 * being drawn, or the timing point in the list of control points. Their properties are in the [EditorPropertiesPanel].
 */
class EditorSelectionBar(private val state: EditorState) : LinearContainer() {

    // What the buttons depend on: they're made again when it changes.
    private data class Shown(
        val tab: EditorTab,
        val timingPoint: Int?,
        val drawnPoints: Int,
        val isCornerDrawn: Boolean,
        val hasSelection: Boolean,
        val canPaste: Boolean,
        val breakAction: BreakAction
    )

    // What can be done with the break at the editor's time, with nothing selected.
    private enum class BreakAction { None, Add, Remove }

    private var breakDocument: BeatmapDocument? = null
    private var breakTime = Double.NaN
    private var breakAction = BreakAction.None

    private var shown: Shown? = null

    init {
        spacing = themed { gap.xs }
        anchor = Anchor.CenterLeft
        origin = Anchor.CenterLeft
    }

    override fun onUpdate(clock: FrameClock) {
        val editor = state.editor
        val now = Shown(
            tab = state.tab,
            timingPoint = editor.timingPoint.value,
            drawnPoints = state.sliderPoints.size.coerceAtMost(2),
            isCornerDrawn = state.isCornerDrawn,
            hasSelection = editor.selection.isNotEmpty(),
            canPaste = editor.clipboard != null,
            breakAction = if (state.tab == EditorTab.Playfield && editor.selection.isEmpty()) findBreakAction() else BreakAction.None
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
            shown.tab == EditorTab.Attributes -> Unit
            shown.tab == EditorTab.Timing -> if (shown.timingPoint != null) buildTimingPoint()
            shown.drawnPoints > 0 -> buildDrawnSlider(shown.drawnPoints > 1, shown.isCornerDrawn)
            else -> {
                if (shown.hasSelection) buildHitObjects(shown.canPaste)
                else {
                    if (shown.breakAction != BreakAction.None) buildBreak(shown.breakAction)
                    if (shown.canPaste) buildPaste()
                }
                // Always at the edge, as some of it needs no selection.
                action(FAIcon.WandMagicSparkles) { showPatterns(this) }
            }
        }
    }

    // Looked for again only as the beatmap or the time change.
    private fun findBreakAction(): BreakAction {
        val document = state.editor.document
        val time = state.clock.time
        if (document !== breakDocument || time != breakTime) {
            breakDocument = document
            breakTime = time
            breakAction = when {
                document.breakAt(time) != null -> BreakAction.Remove
                document.availableBreakAt(time) != null -> BreakAction.Add
                else -> BreakAction.None
            }
        }
        return breakAction
    }

    private fun buildBreak(breakAction: BreakAction) = textButton {
        val isAdded = breakAction == BreakAction.Remove
        style()
        text = if (isAdded) string.editor_remove_break else string.editor_add_break
        leadingIcon = faSolidIcon(FAIcon.MugHot)
        onActionUp = {
            val time = state.clock.time
            state.editor.edit {
                if (isAdded) withBreaks(breaks - listOfNotNull(breakAt(time)).toSet())
                else withBreaks(breaks + listOfNotNull(availableBreakAt(time)))
            }
        }
    }

    // What's done to several objects at once.
    private fun showPatterns(trigger: IconButton) = state.showMenu(Dropdown(trigger).apply {
        matchesTriggerWidth = false
        val editor = state.editor

        fun TextButton.show(name: CharSequence, icon: Int) {
            text = name
            fixedWidthIcons = true
            leadingIcon = faSolidIcon(icon)
        }
        fun item(name: CharSequence, icon: Int, onSelect: () -> Unit) = addButton {
            show(name, icon)
            onActionUp = {
                state.closeMenu()
                onSelect()
            }
        }

        if (editor.selection.isNotEmpty()) {
            item(string.editor_flip_horizontally, FAIcon.LeftRight) { editor.edit { flip(editor.selection, horizontally = true) } }
            item(string.editor_flip_vertically, FAIcon.UpDown) { editor.edit { flip(editor.selection, horizontally = false) } }
            item(string.editor_rotate_left, FAIcon.ArrowRotateLeft) { editor.edit { rotate(editor.selection, -90f) } }
            item(string.editor_rotate_right, FAIcon.ArrowRotateRight) { editor.edit { rotate(editor.selection, 90f) } }
            item(string.editor_reverse, FAIcon.Backward) { editor.edit { reverse(editor.selection) } }
            if (state.selectedObject?.shape is EditorHitObject.Slider) {
                item(string.editor_to_stream, FAIcon.Ellipsis) { state.convertToStream() }
            }
            addSeparator()
        }
        item(string.editor_resnap, FAIcon.Magnet) { state.resnap() }
    })

    private fun buildTimingPoint() {
        val editor = state.editor

        action(FAIcon.LocationCrosshairs) { editor.timingPoint.value?.let { editor.document.timingPoint(it) }?.let { state.clock.seek(it.time) } }
        action(FAIcon.Trash) { editor.timingPoint.value?.let { id -> editor.edit { withoutTimingPoints(setOf(id)) } } }
    }

    private fun buildDrawnSlider(canFinish: Boolean, isCornerDrawn: Boolean) {
        textButton {
            style()
            text = string.editor_done
            leadingIcon = faSolidIcon(FAIcon.Check)
            isEnabled = canFinish
            onActionUp = { state.finishSlider() }
        }
        textButton {
            style()
            text = string.editor_corner
            isEnabled = canFinish && !isCornerDrawn
            onActionUp = { state.addCorner() }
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
 * Copies where the objects selected are, or the editor's time, as it's written to talk about a beatmap.
 */
fun EditorState.copyTimestamp() {
    val timestamp = editor.document.timestampOf(editor.selection, clock.time)
    Platform.copyToClipboard(timestamp)
    Toasts.show(string.editor_copied.format(timestamp.trimEnd(' ', '-')))
}

/**
 * Goes to [timestamp], and selects the objects it's about.
 */
fun EditorState.goTo(timestamp: Timestamp) {
    clock.pause()
    clock.seek(timestamp.time)
    editor.select(editor.document.objectsOf(timestamp))
}

fun EditorState.toggleBookmark() = editor.edit { toggleBookmark(clock.time) }

fun EditorState.goToBookmark(forward: Boolean) {
    editor.document.nextBookmark(clock.time, forward)?.let { clock.seek(it) }
}

/**
 * Moves everything that isn't on the beat to it.
 */
fun EditorState.resnap() {
    editor.edit { resnapped(divisor) }
    Toasts.show(string.editor_resnapped)
}

/**
 * Makes the objects selected start a combo, or not to when all do.
 */
fun EditorState.toggleNewCombo() {
    val enable = editor.selection.any { editor.document.hitObject(it)?.isNewCombo == false }
    editor.edit { updateHitObjects(editor.selection) { it.copy(isNewCombo = enable) } }
}

/**
 * The tools of the beatmap editor, at the left of the playfield: selecting, and adding each kind of hit object and polygons
 * of them. Where they're placed is in the [EditorPlacementBar].
 */
class EditorToolPanel(private val state: EditorState) : ScrollableContainer() {

    private val buttons: Map<EditorTool, Button>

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

        fun glyph(code: Int) = Icon(code).apply {
            iconSize = 20f.dip
            height = ToolIcon.SIZE.dip
            color = themed { palette.accent }
        }

        buttons = mapOf(
            tool(EditorTool.Select, string.editor_tool_select, glyph(FAIcon.ArrowPointer)),
            tool(EditorTool.Circle, string.editor_circle, ToolIcon(EditorTool.Circle)),
            tool(EditorTool.Slider, string.editor_slider, ToolIcon(EditorTool.Slider)),
            tool(EditorTool.Spinner, string.editor_spinner, ToolIcon(EditorTool.Spinner)),
            tool(EditorTool.Polygon, string.editor_polygon, glyph(FAIcon.DrawPolygon))
        )
    }

    override fun onUpdate(clock: FrameClock) {
        buttons.forEach { (tool, button) -> button.isSelected = tool == state.tool }
        super.onUpdate(clock)
    }

    private companion object {
        const val TOOL_WIDTH = 60f
        const val TOOL_HEIGHT = 50f
    }
}

/**
 * Where the tools of the beatmap editor place hit objects, at the right end of its top bar: the grid, how far from each
 * other, and how many circles a polygon has while that's the tool.
 */
class EditorPlacementBar(private val state: EditorState) : LinearContainer() {

    private val polygonButton: TextButton
    private val gridButton: TextButton
    private val distanceButton: TextButton

    init {
        spacing = themed { gap.xs }
        anchor = Anchor.CenterLeft
        origin = Anchor.CenterLeft

        polygonButton = option(FAIcon.DrawPolygon) {
            choices(POLYGON_CORNERS.toList(), { state.polygonCount }, { string.editor_polygon_corners.format(it) }) {
                state.polygonCount = it
                state.closeMenu()
            }
        }
        gridButton = option(FAIcon.BorderAll) {
            choices(PlacementGrid.SIZES, { state.grid.size }, { string.editor_grid_size.format(it) }) { state.grid = PlacementGrid(it) }
        }
        distanceButton = option(FAIcon.Ruler) { showDistances() }
    }

    // Its value beside an icon rather than its name, for a small phone to have room for them all.
    private fun option(icon: Int, choices: Dropdown.() -> Unit) = textButton {
        leadingIcon = faSolidIcon(icon)
        variant = Button.Variant.Soft
        density = Button.Density.Small
        height = EditorSelectionBar.BUTTON_SIZE.dip
        onActionUp = {
            state.showMenu(Dropdown(this).apply {
                matchesTriggerWidth = false
                choices()
            })
        }
    }

    override fun onUpdate(clock: FrameClock) {
        isVisible = state.tab == EditorTab.Playfield
        polygonButton.isVisible = state.tool == EditorTool.Polygon
        // A slider's points are only placed on the grid once it's started.
        distanceButton.isVisible = state.sliderPoints.isEmpty()
        distanceButton.isSelected = state.distanceSpacing > 0

        polygonButton.show(state.polygonCount.toString())
        gridButton.show(state.grid.size.toString())
        distanceButton.show(distanceName(state.distanceSpacing).toString())
        super.onUpdate(clock)
    }

    private fun TextButton.show(value: String) {
        if (text != value) text = value
    }

    private fun Dropdown.showDistances() {
        choices(DISTANCES, { state.distanceSpacing }, ::distanceName) {
            state.distanceSpacing = it
            state.closeMenu()
        }

        // Going on with the spacing of what was just placed.
        val document = state.editor.document
        val spacing = document.hitObjects.lastOrNull { it.time < state.placementTime }?.let { document.spacingOf(it) }
        if (spacing != null && spacing > 0) {
            addSeparator()
            addButton {
                text = string.editor_distance_match
                onActionUp = {
                    state.distanceSpacing = (round(spacing * 100) / 100).toFloat()
                    state.closeMenu()
                }
            }
        }
    }

    private fun distanceName(spacing: Float): CharSequence =
        if (spacing <= 0) string.editor_distance_off else formatNumber(round(spacing * 100.0) / 100) + "x"

    private companion object {
        val POLYGON_CORNERS = 3..8

        // 0 places objects on the grid.
        val DISTANCES = listOf(0f, 0.6f, 0.8f, 1f, 1.2f, 1.5f, 1.8f, 2f, 2.5f)
    }
}

/**
 * The bottom bar of the beatmap editor, a single row as low as its buttons: the playback, the whole beatmap to go through
 * it, and how the timeline snaps, zooms and selects.
 */
class EditorBottomBar(private val state: EditorState) : LinearContainer() {

    private val playButton: IconButton
    private val timeButton: TextButton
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

        // Its digits change as it plays, and what follows would move with them.
        timeButton = option { showPlaces() }.apply {
            variant = Button.Variant.Ghost
            width = TIME_WIDTH.dip
            height = EditorSelectionBar.BUTTON_SIZE.dip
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

        timeButton.show(formatTime(state.clock.time))
        speedButton.show(percentage(state.clock.speed))
        divisorButton.show("1/${state.divisor}")
        super.onUpdate(clock)
    }

    // Where to go in the beatmap, and how to tell others.
    private fun Dropdown.showPlaces() {
        val editor = state.editor

        fun item(name: CharSequence, icon: Int, isEnabled: Boolean = true, closes: Boolean = true, onSelect: () -> Unit) = addButton {
            text = name
            fixedWidthIcons = true
            leadingIcon = faSolidIcon(icon)
            this.isEnabled = isEnabled
            onActionUp = {
                if (closes) state.closeMenu()
                onSelect()
            }
        }

        item(string.editor_copy_timestamp, FAIcon.Copy) { state.copyTimestamp() }
        item(string.editor_go_to, FAIcon.LocationCrosshairs) { promptTime() }
        addSeparator()

        val isMarked = editor.document.bookmarkAt(state.clock.time) != null
        item(if (isMarked) string.editor_remove_bookmark else string.editor_add_bookmark, FAIcon.Bookmark) { state.toggleBookmark() }
        // The menu stays, to go through several.
        val hasBookmarks = editor.document.bookmarks.isNotEmpty()
        item(string.editor_previous_bookmark, FAIcon.ChevronLeft, hasBookmarks, closes = false) { state.goToBookmark(forward = false) }
        item(string.editor_next_bookmark, FAIcon.ChevronRight, hasBookmarks, closes = false) { state.goToBookmark(forward = true) }
    }

    private fun promptTime() {
        PromptDialog(TextInput()).apply dialog@{
            title = string.editor_go_to
            text = string.editor_go_to_message

            addButton {
                text = string.editor_go
                variant = Button.Variant.Solid
                onActionUp = action@{
                    val timestamp = Timestamp.parse(this@dialog.value)
                    if (timestamp == null) {
                        Toasts.show(string.editor_go_to_invalid)
                        return@action
                    }
                    this@dialog.hide()
                    state.goTo(timestamp)
                }
            }
            addButton {
                text = string.editor_cancel
                onActionUp = { this@dialog.hide() }
            }
        }.show()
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
        fun formatTime(time: Double): String = formatTimestamp(time)
    }
}
