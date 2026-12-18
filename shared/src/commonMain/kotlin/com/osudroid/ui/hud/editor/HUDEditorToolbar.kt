package com.osudroid.ui.hud.editor

import com.reco1l.verktex.data.fill
import com.osudroid.resources.Res.string
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.safeArea
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed
import kotlin.math.min
import kotlin.math.max
import com.reco1l.verktex.graphics.Renderer

/**
 * The HUD editor's floating toolbar, in three columns after its grip: adding an element and showing the elements' list
 * ([HUDLayerPanel]), the arrow pad that moves the selected element a pixel at a time ([nudgeButtons], repeating while
 * held), then leaving (asking first whether to discard the changes, when there are) and saving. It starts at the center
 * of the window, is dragged by its grip, kept in the window's safe area, and remembers where it was left until the game
 * is closed. Left unused for a while it fades, so it hides less of the HUD, and comes back once it's hovered or pressed.
 */
class HUDEditorToolbar(private val editor: HUDEditorOverlay) : Container() {

    /**
     * The action buttons, by what they do.
     */
    val addButton: TextButton
    val elementsButton: TextButton
    val backButton: TextButton
    val saveButton: TextButton

    /**
     * What the toolbar is dragged by.
     */
    val grip = Grip()

    /**
     * The arrow pad's buttons, by the direction they move the selected element in.
     */
    val nudgeButtons: Map<Vec2, PadButton>

    /**
     * Whether the toolbar is faded, having been left unused for a while.
     */
    var isFaded = false
        private set

    // The arrow held, and for how long, which repeats its move faster and faster.
    private var heldDirection: Vec2? = null
    private var heldTime = 0f
    private var sinceLastRepeat = 0f

    // Seconds since the toolbar was last used.
    private var idleTime = 0f

    private val buttons = mutableListOf<Button>()

    init {
        anchor = Anchor.Center
        origin = Anchor.Center
        background = Background.Color(themed { palette.surface })
        radius = themed { CornerRadius(radius.lg) }
        border = themed { cardStyle.elevation.border }
        shadow = themed { cardStyle.elevation.shadow }

        val row = LinearContainer().apply {
            orientation = LinearContainer.Orientation.Horizontal
            spacing = 6f.dip
            padding = Padding(6f.dip)
        }
        +row

        fun column() = LinearContainer().apply {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            orientation = LinearContainer.Orientation.Vertical
            spacing = COLUMN_SPACING.dip
        }

        fun divider() = Box().apply {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            width = 1f.dip
            height = padSide()
            color = themed { palette.divider }
        }.also { row += it }

        fun action(column: LinearContainer, text: CharSequence, icon: Int, variant: Button.Variant = Button.Variant.Ghost, onClick: () -> Unit) = TextButton().apply {
            this.text = text
            leadingIcon = faSolidIcon(icon)
            this.variant = variant
            width = fill()
            alignment = Anchor.CenterLeft
            onActionUp = { onClick() }
        }.also {
            buttons += it
            column += it
        }

        row += grip

        val elementActions = column()
        row += elementActions
        addButton = action(elementActions, string.hudEditor_toolbar_add, FAIcon.Plus) { editor.showPicker() }
        elementsButton = action(elementActions, string.hudEditor_toolbar_elements, FAIcon.LayerGroup) { editor.toggleLayers() }

        divider()

        // A cross of arrows, as a gamepad's.
        val pad = Container().apply {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            width = padSide()
            height = padSide()
        }
        row += pad

        nudgeButtons = listOf(
            FAIcon.ArrowLeft to Vec2(-1f, 0f),
            FAIcon.ArrowUp to Vec2(0f, -1f),
            FAIcon.ArrowDown to Vec2(0f, 1f),
            FAIcon.ArrowRight to Vec2(1f, 0f),
        ).associate { (icon, direction) ->
            direction to PadButton(direction).apply {
                this.icon = icon
                onActionDown = {
                    nudge(direction)
                    heldDirection = direction
                    heldTime = 0f
                    sinceLastRepeat = 0f
                }
                onActionUp = { heldDirection = null }
                onActionCancel = { heldDirection = null }
            }.also {
                buttons += it
                pad += it
            }
        }

        divider()

        val layoutActions = column()
        row += layoutActions
        backButton = action(layoutActions, string.hudEditor_toolbar_back, FAIcon.ArrowLeft) { editor.leave() }
        saveButton = action(layoutActions, string.hudEditor_toolbar_save, FAIcon.FloppyDisk, Button.Variant.Solid) { editor.confirmSave() }

        moveTo(lastOffset)
    }

    /**
     * Brings the toolbar back if it faded, and counts its idle time from now.
     */
    fun wake() {
        idleTime = 0f
        if (isFaded) {
            isFaded = false
            clearTransforms()
            fadeTo(1f, 0.15f)
        }
    }

    // Where the toolbar is from the center of its parent, its center kept so the toolbar stays in the safe area.
    private fun moveTo(offset: Vec2) {
        val parent = parent
        var clamped = offset

        if (parent != null && measuredSize.x > 0f) {
            val (left, top, right, bottom) = safeArea
            val halfWidth = parent.bounds.width / 2f
            val halfHeight = parent.bounds.height / 2f
            val minX = left + MARGIN + measuredSize.x / 2f - halfWidth
            val maxX = halfWidth - right - MARGIN - measuredSize.x / 2f
            val minY = top + MARGIN + measuredSize.y / 2f - halfHeight
            val maxY = halfHeight - bottom - MARGIN - measuredSize.y / 2f

            clamped = Vec2(
                if (minX <= maxX) offset.x.coerceIn(minX, maxX) else 0f,
                if (minY <= maxY) offset.y.coerceIn(minY, maxY) else 0f,
            )
        }

        lastOffset = clamped
        x = clamped.x.px
        y = clamped.y.px
    }

    // The fingers that pressed the toolbar, so presses between its buttons don't reach the editor below, which would
    // deselect the element.
    private val pressedPointers = mutableSetOf<Int>()

    override fun onInputEvent(event: InputEvent): Boolean {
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
            wake()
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

    private fun nudge(direction: Vec2) {
        val element = editor.selected ?: return
        editor.nudge(element, direction)
    }

    override fun onUpdate(clock: FrameClock) {
        val hasSelection = editor.selected != null
        nudgeButtons.values.forEach { it.isEnabled = hasSelection }

        // Held, an arrow repeats its move after a moment, faster the longer it's held.
        val direction = heldDirection
        if (direction != null && hasSelection) {
            heldTime += clock.elapsedFrameTime
            if (heldTime >= REPEAT_DELAY) {
                sinceLastRepeat += clock.elapsedFrameTime
                val interval = (REPEAT_INTERVAL - (heldTime - REPEAT_DELAY) * REPEAT_ACCELERATION).coerceAtLeast(MIN_REPEAT_INTERVAL)
                while (sinceLastRepeat >= interval) {
                    sinceLastRepeat -= interval
                    nudge(direction)
                }
            }
        } else {
            heldDirection = null
        }

        // In use while it's hovered, pressed or dragged; otherwise it fades after a while.
        val isInUse = heldDirection != null || grip.isDragging ||
            buttons.any { it.isPressed || it.interaction.isHovered }
        if (isInUse) {
            wake()
        } else if (!isFaded) {
            idleTime += clock.elapsedFrameTime
            if (idleTime >= IDLE_DELAY) {
                isFaded = true
                clearTransforms()
                fadeTo(IDLE_ALPHA, 0.6f)
            }
        }

        // Kept in the safe area as the window or the toolbar change size.
        moveTo(lastOffset)
        super.onUpdate(clock)
    }


    /**
     * A button of the arrow pad, moving the selected element towards [direction]. The pad is a square split along its
     * diagonals around a square in its center, as a gamepad's: each button is the trapezoid between the pad's edge on
     * its side and the center, drawn and pressed in that shape alone, so the corners its bounds share with its
     * neighbours' are split between them.
     */
    class PadButton(val direction: Vec2) : IconButton() {

        // The trapezoid's corners, as x, y pairs in two triangles, for the size they were made for.
        private val vertices = FloatArray(12)
        private var verticesSize = Vec2.Zero

        init {
            // Its trapezoid is its background, the bounds' rectangle has none.
            variant = Variant.Ghost
            density = Density.Medium
            val isHorizontal = direction.x != 0f
            width = if (isHorizontal) padDepth() else padSide()
            height = if (isHorizontal) padSide() else padDepth()
            // Narrower than an icon button is at least, as the pad is as tall as the columns of actions beside it.
            theme.bind(PadMinWidthBinding, { 0 }) { minWidth = null }
            padding = Padding(0f.dip)
            anchor = when {
                direction.x < 0f -> Anchor.CenterLeft
                direction.x > 0f -> Anchor.CenterRight
                direction.y < 0f -> Anchor.TopCenter
                else -> Anchor.BottomCenter
            }
            origin = anchor
        }

        // A point of the button as if it were the up button: u along the pad's edge, v from the edge to the center.
        private fun toUp(x: Float, y: Float): Vec2 = when {
            direction.x < 0f -> Vec2(y, x)
            direction.x > 0f -> Vec2(y, bounds.width - x)
            direction.y > 0f -> Vec2(x, bounds.height - y)
            else -> Vec2(x, y)
        }

        // The inverse of toUp.
        private fun fromUp(u: Float, v: Float): Vec2 = when {
            direction.x < 0f -> Vec2(v, u)
            direction.x > 0f -> Vec2(bounds.width - v, u)
            direction.y > 0f -> Vec2(u, bounds.height - v)
            else -> Vec2(u, v)
        }

        // The length of the pad's edge and the depth of the button from it, whichever its side.
        private val edge get() = max(bounds.width, bounds.height)
        private val depth get() = min(bounds.width, bounds.height)

        override fun containsLocalPoint(x: Float, y: Float): Boolean {
            val (u, v) = toUp(x, y)
            return v >= 0f && v <= depth && u >= v && u <= edge - v
        }

        private fun updateVertices() {
            val size = Vec2(bounds.width, bounds.height)
            if (size == verticesSize) {
                return
            }
            verticesSize = size

            // Half the gap between neighbours, along the diagonals: a 45° edge moved by it moves √2 times along u.
            val inset = PAD_GAP.dip.toPixels() / 2f * SQRT_2
            val corners = listOf(
                fromUp(inset, 0f),
                fromUp(edge - inset, 0f),
                fromUp(edge - depth - inset, depth),
                fromUp(depth + inset, depth),
            )
            var i = 0
            for (corner in listOf(corners[0], corners[1], corners[2], corners[0], corners[2], corners[3])) {
                vertices[i++] = corner.x
                vertices[i++] = corner.y
            }
        }

        override fun drawOverBackground(renderer: Renderer) {
            updateVertices()
            renderer.drawTriangles(vertices, 6, theme.resolved.palette.buttonBackgroundSurface.alpha(1f))
            if (highlight.opacity > 0f) {
                renderer.drawTriangles(vertices, 6, highlightColor.alpha(highlight.opacity))
            }
        }
    }


    private object PadMinWidthBinding


    /**
     * The handle the toolbar is dragged by.
     */
    inner class Grip : Container() {

        private var pointerId = -1
        private var last = Vec2.Zero

        /**
         * Whether the toolbar is being dragged by it.
         */
        val isDragging
            get() = pointerId != -1

        init {
            padding = Padding(horizontal = 8f.dip, vertical = 6f.dip)
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            +Icon(FAIcon.GripVertical).apply {
                color = themed { palette.accent }
                alpha = GRIP_ALPHA
                anchor = Anchor.Center
                origin = Anchor.Center
            }
        }

        override fun onInputEvent(event: InputEvent): Boolean {
            if (event !is PointerEvent) {
                return false
            }

            if (event.action == PointerEvent.Action.Down) {
                if (pointerId != -1 || !containsScenePoint(event.x, event.y)) {
                    return pointerId != -1
                }
                pointerId = event.pointerId
                last = Vec2(event.x, event.y)
                return true
            }

            if (event.pointerId != pointerId) {
                return false
            }

            when (event.action) {
                PointerEvent.Action.Move -> {
                    val parent = this@HUDEditorToolbar.parent ?: return true
                    val from = parent.toLocalSpaceFromScene(last.x, last.y)
                    val to = parent.toLocalSpaceFromScene(event.x, event.y)
                    last = Vec2(event.x, event.y)
                    moveTo(lastOffset + (to - from))
                }
                PointerEvent.Action.Cancel -> {
                    pointerId = -1
                    return false
                }
                else -> pointerId = -1
            }
            return true
        }
    }


    companion object {
        private const val MARGIN = 8f

        // How opaque the grip is, quieter than the actions.
        private const val GRIP_ALPHA = 0.5f

        // The spacing between the actions of a column, and the gap between the arrow pad's buttons.
        private const val COLUMN_SPACING = 6f
        private const val PAD_GAP = 3f

        // The arrow pad's side, as tall as a column of two actions, and the depth of its buttons, a third of it.
        private fun padSide() = themed { (buttonStyle.medium.height.toPixels() * 2f + COLUMN_SPACING.dip.toPixels()).px }
        private fun padDepth() = themed { (padSide().resolve(this).toPixels() / 3f).px }

        private const val SQRT_2 = 1.4142135f

        // Seconds the toolbar is left unused before it fades, and how faded it is.
        private const val IDLE_DELAY = 4f
        private const val IDLE_ALPHA = 0.35f

        // Seconds before a held arrow repeats, between its first repeats, the seconds taken off that interval per
        // second it's held, and the shortest interval.
        private const val REPEAT_DELAY = 0.4f
        private const val REPEAT_INTERVAL = 0.08f
        private const val REPEAT_ACCELERATION = 0.04f
        private const val MIN_REPEAT_INTERVAL = 0.02f

        // Where the toolbar was left, for the next time the editor is opened: the center at first.
        private var lastOffset = Vec2.Zero
    }
}
