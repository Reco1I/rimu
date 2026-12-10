package com.osudroid.ui.hud.editor

import com.osudroid.resources.Res.string
import com.osudroid.ui.FadingEdges
import com.osudroid.ui.hud.HUDElement
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.safeArea
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.moveToY
import com.reco1l.verktex.ui.moveToX
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.delay
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.Verktex
import kotlin.math.floor
import kotlin.math.max

/**
 * The HUD editor's list of the elements, as an image editor's layers: a floating panel at the right of the window, its
 * rows frontmost first. A row selects its element when pressed, and dragged by its grip moves it in the drawing order
 * ([HUDEditorOverlay.reorder]). It follows the HUD: rows are added, removed and moved as its elements are. Its header
 * resets the whole layout to the default ([resetButton]). It slides in and out ([show], [hide]), and its rows glide to
 * their new places as the order changes.
 */
class HUDLayerPanel(private val editor: HUDEditorOverlay) : Container() {

    /**
     * The button that closes the panel.
     */
    val closeButton = IconButton().apply {
        icon = FAIcon.Xmark
        density = Button.Density.Small
        variant = Button.Variant.Ghost
        anchor = Anchor.CenterRight
        origin = Anchor.CenterRight
        onActionUp = { editor.toggleLayers() }
    }

    /**
     * The button that resets the layout to the default, once confirmed.
     */
    val resetButton = IconButton().apply {
        icon = FAIcon.RotateLeft
        density = Button.Density.Small
        variant = Button.Variant.Ghost
        anchor = Anchor.CenterRight
        origin = Anchor.CenterRight
        x = (-RESET_OFFSET).dip
        onActionUp = { editor.confirmReset() }
    }

    /**
     * The rows shown, frontmost element first.
     */
    var rows: List<Row> = emptyList()
        private set

    private val header = Container().apply {
        width = fill()
        padding = Padding(left = 12f.dip, right = 4f.dip, top = 4f.dip, bottom = 4f.dip)

        +Text().apply {
            color = themed { palette.accent }
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            fontSize = 16f.dip
            text = string.hudEditor_elements_title
        }
        +resetButton
        +closeButton
    }

    private val rowsContainer = LinearContainer().apply {
        width = fill()
        orientation = LinearContainer.Orientation.Vertical
        spacing = ROW_SPACING.dip
    }

    private val scroll = ScrollableContainer().apply {
        width = fill()
        height = 0f.px
        scrollAxes = Axis.Y
        fadingEdge = FadingEdges.Vertical
        clipping = ClipMode.Bounds
        +rowsContainer
    }

    private val rowsByElement = mutableMapOf<HUDElement, Row>()

    /**
     * Whether the panel is shown, or showing: it's still attached while it hides.
     */
    var isShown = false
        private set

    // Whether the panel's removal, once hidden, is scheduled.
    private var isRemovalScheduled = false

    // Whether the rows were laid out since the panel showed: the first ones come in staggered, not moved.
    private var isEntering = false

    // The fingers that pressed the panel, so presses on its empty parts don't reach the HUD below.
    private val pressedPointers = mutableSetOf<Int>()


    init {
        anchor = Anchor.CenterRight
        origin = Anchor.CenterRight
        width = PANEL_WIDTH.dip
        background = Background.Color(themed { palette.surface })
        radius = themed { CornerRadius(radius.lg) }
        border = themed { cardStyle.elevation.border }
        shadow = themed { cardStyle.elevation.shadow }
        padding = Padding(4f.dip)

        +LinearContainer().apply {
            width = fill()
            orientation = LinearContainer.Orientation.Vertical
            spacing = 4f.dip
            +header
            +scroll
        }
    }


    /**
     * Shows the panel, sliding in from the right of the window.
     */
    fun show() {
        if (isShown) {
            return
        }
        isShown = true
        isEntering = true
        // Laid out again, so the rows come in.
        rows = emptyList()
        if (parent == null) {
            Verktex.addOverlay(this)
            alpha = 0f
            translationX = SLIDE_DISTANCE.dip
        }
        clearTransforms()
        fadeTo(1f, SHOW_DURATION, Easing.OutCubic)
        moveToX(0f, SHOW_DURATION, Easing.OutCubic)
    }

    /**
     * Hides the panel, sliding out to the right, and removes it once it's hidden.
     */
    fun hide() {
        if (!isShown) {
            return
        }
        isShown = false
        clearTransforms()
        fadeTo(0f, HIDE_DURATION, Easing.OutCubic)
        moveToX(SLIDE_DISTANCE.dip.toPixels(), HIDE_DURATION, Easing.OutCubic)
    }

    /**
     * Removes the panel at once, e.g. as the editor closes.
     */
    fun dismiss() {
        isShown = false
        clearTransforms()
        Verktex.removeOverlay(this)
    }

    // Gives each element a row, in the order they're drawn, frontmost first.
    private fun updateRows() {
        val elements = editor.hud.elements.asReversed()

        val iterator = rowsByElement.entries.iterator()
        while (iterator.hasNext()) {
            val (element, row) = iterator.next()
            if (element !in elements) {
                iterator.remove()
                row.removeSelf()
            }
        }

        val added = mutableSetOf<Row>()
        val expected = elements.map { element -> rowsByElement.getOrPut(element) { Row(element).also { added += it } } }
        if (rows != expected) {
            val previous = rows
            rowsContainer.clearChildren()
            expected.forEach { rowsContainer += it }
            rows = expected

            val pitch = (expected.firstOrNull { it !in added }?.measuredSize?.y ?: 0f) + ROW_SPACING.dip.toPixels()
            expected.forEachIndexed { index, row ->
                val from = previous.indexOf(row)
                when {
                    // The rows the panel shows with come in one after another.
                    isEntering -> row.enter(after = index * ROW_STAGGER)
                    // A row of a new element fades in where it is.
                    row in added || from == -1 -> row.enter(after = 0f)
                    // The others glide from where they were to their new place.
                    from != index -> row.glide(from = (from - index) * pitch)
                }
            }
        }
        isEntering = false

        for (row in expected) {
            row.isSelected = row.element == editor.selected
        }
    }

    override fun onUpdate(clock: FrameClock) {
        updateRows()

        // Removed once it's hidden.
        if (!isShown && alpha <= 0f && !isRemovalScheduled) {
            isRemovalScheduled = true
            Verktex.scheduleOnUpdate {
                isRemovalScheduled = false
                if (!isShown) {
                    Verktex.removeOverlay(this)
                }
            }
        }

        // Against the right of the safe area, as tall as its rows unless the window is shorter.
        val parent = parent
        if (parent != null) {
            val (_, top, right, bottom) = safeArea
            x = (-(right + MARGIN)).px

            val available = parent.bounds.height - top - bottom - MARGIN * 2f
            val chrome = header.measuredSize.y + layoutPadding.y + layoutPadding.w + 4f
            scroll.height = max(0f, minOf(rowsContainer.measuredSize.y, available - chrome)).px
            y = ((top - bottom) / 2f).px
        }

        super.onUpdate(clock)
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        // Hiding, it lets presses through.
        if (!isShown) {
            return false
        }
        if (super.onInputEvent(event)) {
            return true
        }
        if (event !is PointerEvent) {
            return false
        }

        if (event.action == PointerEvent.Action.Down) {
            if (!containsScenePoint(event.x, event.y)) {
                return false
            }
            pressedPointers += event.pointerId
            return true
        }
        if (event.pointerId !in pressedPointers) {
            return false
        }
        if (event.action != PointerEvent.Action.Move) {
            pressedPointers -= event.pointerId
        }
        return true
    }


    /**
     * The row of [element]: its name, selecting it when pressed, and the [grip] that moves it in the order.
     */
    inner class Row(val element: HUDElement) : TextButton() {

        /**
         * What the row is dragged by.
         */
        val grip = Grip()

        init {
            width = fill()
            density = Button.Density.Medium
            variant = Button.Variant.Ghost
            alignment = Anchor.CenterLeft
            text = element.name

            // Room on the right for the grip.
            padding = themed {
                val size = buttonStyle[density]
                Padding(left = size.horizontalPadding, right = (GRIP_WIDTH + 4f).dip)
            }

            this += grip

            onActionUp = { editor.selected = element }
        }

        /**
         * Fades the row in from a little to the right, after [after] seconds.
         */
        fun enter(after: Float) {
            clearTransforms()
            alpha = 0f
            translationX = ROW_ENTER_DISTANCE.dip
            translationY = 0f.px
            delay(after)
            fadeTo(1f, ROW_DURATION, Easing.OutCubic)
            moveToX(0f, ROW_DURATION, Easing.OutCubic)
        }

        /**
         * Moves the row from [from] pixels away from its place to its place.
         */
        fun glide(from: Float) {
            // Starting from wherever it was gliding to before.
            translationY = (translationY.resolve(bounds.height) + from).px
            moveToY(0f, ROW_DURATION, Easing.OutCubic)
        }

        /**
         * The handle the row is dragged by: over another row, the element takes its place in the order.
         */
        inner class Grip : Container() {

            private var pointerId = -1

            init {
                anchor = Anchor.CenterRight
                origin = Anchor.CenterRight
                x = GRIP_WIDTH.dip
                width = GRIP_WIDTH.dip
                height = fill()

                +Icon(FAIcon.GripLines).apply {
                    anchor = Anchor.Center
                    origin = Anchor.Center
                    // Tinted by the button, as its text is.
                    color = Colors.White
                }
            }

            override fun onInputEvent(event: InputEvent): Boolean {
                if (event !is PointerEvent) {
                    return false
                }

                if (event.action == PointerEvent.Action.Down) {
                    if (pointerId != -1 || !containsScenePoint(event.x, event.y)) {
                        return false
                    }
                    pointerId = event.pointerId
                    editor.selected = element
                    // The list doesn't scroll while a row is dragged.
                    scroll.preventScrolling = true
                    return true
                }

                if (event.pointerId != pointerId) {
                    return false
                }

                if (event.action != PointerEvent.Action.Move) {
                    pointerId = -1
                    scroll.preventScrolling = false
                    return event.action != PointerEvent.Action.Cancel
                }

                // The row under the finger, from the top of the list.
                val pitch = this@Row.measuredSize.y + ROW_SPACING.dip.toPixels()
                if (pitch <= 0f) {
                    return true
                }
                val local = rowsContainer.toLocalSpaceFromScene(event.x, event.y).y - rowsContainer.layoutPadding.y
                val count = editor.hud.elements.size
                val rowIndex = floor(local / pitch).toInt().coerceIn(0, count - 1)

                // Rows are frontmost first, the order is backmost first.
                editor.reorder(element, count - 1 - rowIndex)
                return true
            }
        }
    }


    companion object {
        // How far the reset button is from the right of the header, left of the close button.
        private const val RESET_OFFSET = 36f

        private const val MARGIN = 8f

        // How far, and for how long, the panel slides as it shows and hides.
        private const val SLIDE_DISTANCE = 24f
        private const val SHOW_DURATION = 0.25f
        private const val HIDE_DURATION = 0.2f

        // How far the rows come in from, the seconds between them, and how long they move.
        private const val ROW_ENTER_DISTANCE = 16f
        private const val ROW_STAGGER = 0.03f
        private const val ROW_DURATION = 0.25f
        private const val PANEL_WIDTH = 260f
        private const val ROW_SPACING = 2f
        private const val GRIP_WIDTH = 36f
    }
}
