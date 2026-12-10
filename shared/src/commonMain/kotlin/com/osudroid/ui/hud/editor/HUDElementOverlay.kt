package com.osudroid.ui.hud.editor

import com.osudroid.ui.hud.HUDElement
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.Line
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.Verktex
import kotlin.math.abs
import kotlin.math.max

/**
 * The handle of an element in the [HUDEditorOverlay]: behind the element ([backdrop]) a tint, and while it's selected
 * its outline and the line to its anchor; in front of it, while it's selected, its name, its toolbar (delete, restore,
 * properties) and the tips that size it ([tips]), all following the element as it's drawn, rotated and skewed, but
 * for the toolbar while the element's menu is open. A tip
 * moves its corner or edge while the opposite one stays in place: the element is laid out in its new size, or stretched
 * to it (see [HUDElement.isLaidOutInBox]).
 */
class HUDElementOverlay(private val element: HUDElement, private val editor: HUDEditorOverlay) : Container() {

    /**
     * Whether the element is selected: only then is the handle's selection shown and does it take presses.
     */
    var isSelected = false
        set(value) {
            if (field == value) {
                return
            }
            field = value

            tint.alpha = if (value) 0.5f else 0.15f
            for (part in listOf(selection, backdropSelection)) {
                part.clearTransforms()
                part.fadeTo(if (value) 1f else 0f, 0.1f)
            }
            if (!value) closeMenu()
        }

    /**
     * The button that opens the element's properties.
     */
    val propertiesButton: Container

    /**
     * The properties of the element while they're shown, see [propertiesButton].
     */
    var menu: Dropdown? = null
        private set


    // Drawn as the element is, transformed the same way.
    private val tint = Box().apply {
        color = ACCENT
        alpha = 0.15f
    }

    private val connectionLine = Line().apply {
        color = ACCENT
        lineWidth = 6f.px
    }

    private val outline = List(4) {
        Line().apply {
            color = ACCENT
            lineWidth = 4f.px
        }
    }

    private val toolbar = LinearContainer().apply {
        origin = Anchor.BottomCenter
        orientation = LinearContainer.Orientation.Horizontal
        spacing = 4f.px
    }

    private val nameText = Text().apply {
        origin = Anchor.TopCenter
        fontSize = 21f.px
        color = ACCENT
        text = element.name
    }

    /**
     * The tips that size the element, by the point of it they're at (in fractions of its size): its corners, then
     * the middles of its edges.
     */
    val tips: Map<Vec2, Container> = listOf(
        Anchor.TopLeft, Anchor.TopRight, Anchor.BottomRight, Anchor.BottomLeft,
        Anchor.TopCenter, Anchor.CenterRight, Anchor.BottomCenter, Anchor.CenterLeft,
    ).associateWith { Tip(it) }

    // What's shown in front of the element while it's selected.
    private val selection = Container().apply {
        alpha = 0f
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    // What's shown behind the element while it's selected.
    private val backdropSelection = Container().apply {
        alpha = 0f
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    /**
     * What's drawn behind the element, which the editor adds behind the HUD's elements: the tint, and while it's
     * selected the outline and the line to the anchor.
     */
    val backdrop = Container().apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }


    init {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable

        // Red, as the mod menu's Clear.
        toolbar += toolbarButton(FAIcon.Trash) { Verktex.scheduleOnUpdate { editor.remove(element) } }.apply {
            color = Color3(0xFFBFBF)
            background = Background.Color(Color4(0xFF342121))
        }
        toolbar += toolbarButton(FAIcon.RotateLeft) { editor.restore(element) }
        propertiesButton = toolbarButton(FAIcon.Sliders) { toggleMenu() }
        toolbar += propertiesButton

        backdropSelection += connectionLine
        outline.forEach { backdropSelection += it }
        backdrop += tint
        backdrop += backdropSelection

        selection += toolbar
        selection += nameText
        tips.values.forEach { selection += it }

        +selection
    }


    /**
     * Closes the element's menu if it's open, returning whether it was.
     */
    fun closeMenu(): Boolean {
        val menu = menu?.takeIf { it.isExpanded } ?: return false
        menu.hideAll()
        return true
    }

    private fun toggleMenu() {
        if (closeMenu()) {
            return
        }
        menu = HUDElementMenu.create(propertiesButton, element, editor).also { it.show() }
    }


    override fun onInputEvent(event: InputEvent): Boolean {
        if (isSelected) {
            return super.onInputEvent(event)
        }
        return false
    }

    override fun onUpdate(clock: FrameClock) {
        val size = element.size
        val corners = element.transformedCorners()

        // The tint is the element's shape, transformed as it is.
        val topLeft = element.anchoredPosition + element.position - size * element.origin
        tint.x = topLeft.x.px
        tint.y = topLeft.y.px
        tint.width = size.x.px
        tint.height = size.y.px
        tint.scaleX = element.scaleX
        tint.scaleY = element.scaleY
        tint.skewX = element.skewX
        tint.skewY = element.skewY
        tint.rotationX = element.rotationX
        tint.rotationY = element.rotationY
        tint.rotationZ = element.rotationZ
        tint.scaleOrigin = element.origin
        tint.skewOrigin = element.origin
        tint.rotationOrigin = element.origin

        for (i in outline.indices) {
            outline[i].fromPoint = corners[i]
            outline[i].toPoint = corners[(i + 1) % corners.size]
        }

        connectionLine.fromPoint = element.anchoredPosition
        connectionLine.toPoint = element.anchoredPosition + element.position

        val left = corners.minOf { it.x }
        val right = corners.maxOf { it.x }
        val top = corners.minOf { it.y }
        val bottom = corners.maxOf { it.y }
        val centerX = (left + right) / 2f

        nameText.x = centerX.px
        nameText.y = bottom.px

        // The menu opens from the toolbar and follows it: while it's open the toolbar holds still, so the menu doesn't
        // slip from under the finger as what it changes (e.g. the rotation) moves the element. It catches up once the
        // menu is closed.
        if (menu?.isExpanded != true) {
            // Kept in the HUD horizontally too, so its buttons can be pressed when the element is at an edge.
            val halfToolbar = toolbar.measuredSize.x / 2f
            val hudWidth = editor.hud.measuredSize.x
            toolbar.x = (if (hudWidth > halfToolbar * 2f) centerX.coerceIn(halfToolbar, hudWidth - halfToolbar) else centerX).px

            // Kept in the HUD: below the element when there's no room above it.
            if (top - toolbar.measuredSize.y - TOOLBAR_MARGIN < 0f) {
                toolbar.origin = Anchor.TopCenter
                toolbar.y = (bottom + nameText.measuredSize.y + TOOLBAR_MARGIN).px
            } else {
                toolbar.origin = Anchor.BottomCenter
                toolbar.y = (top - TOOLBAR_MARGIN).px
            }
        }

        // Placed on a box at least two tips wide and tall around the element's center, so on a small element the tips
        // don't cover one another nor the element itself, which can still be dragged.
        val matrix = element.localToHUDMatrix()
        val drawn = element.transformedSize
        val minimum = TIP_SIZE * 2f
        val spreadX = if (element.scaleX != 0f) max(abs(drawn.x), minimum) / abs(element.scaleX) else size.x
        val spreadY = if (element.scaleY != 0f) max(abs(drawn.y), minimum) / abs(element.scaleY) else size.y
        for ((point, tip) in tips) {
            val position = matrix.transform(
                size.x / 2f + (point.x - 0.5f) * spreadX,
                size.y / 2f + (point.y - 0.5f) * spreadY,
            )
            tip.x = position.x.px
            tip.y = position.y.px
        }

        super.onUpdate(clock)
    }


    /**
     * A tip at a [point] of the element (in fractions of its size) that sizes it, the opposite point staying in place.
     */
    private inner class Tip(val point: Vec2) : Container() {

        // The point that stays in place: the opposite corner, or the middle of the opposite edge.
        private val fixed = Vec2(
            if (point.x == 0.5f) 0.5f else 1f - point.x,
            if (point.y == 0.5f) 0.5f else 1f - point.y,
        )

        private var pointerId = -1
        private var lastX = 0f
        private var lastY = 0f

        init {
            origin = Anchor.Center
            width = TIP_SIZE.px
            height = TIP_SIZE.px

            // Bigger than it's drawn, to be easier to touch.
            +Box().apply {
                anchor = Anchor.Center
                origin = Anchor.Center
                color = ACCENT
                radius = CornerRadius(TIP_SIZE.px)
                width = 0.5f.pct
                height = 0.5f.pct
            }
        }

        override fun onInputEvent(event: InputEvent): Boolean {
            if (!isVisible || event !is PointerEvent) {
                return false
            }

            if (event.action == PointerEvent.Action.Down) {
                if (pointerId != -1 || !containsScenePoint(event.x, event.y)) {
                    return false
                }
                pointerId = event.pointerId
                lastX = event.x
                lastY = event.y
                return true
            }

            if (event.pointerId != pointerId) {
                return false
            }

            if (event.action != PointerEvent.Action.Move) {
                pointerId = -1
                return event.action != PointerEvent.Action.Cancel
            }

            // Pointers move in window pixels, the element in the HUD's, and it's sized along its own axes.
            val delta = editor.hud.toLocalDelta(event.x - lastX, event.y - lastY)
            lastX = event.x
            lastY = event.y

            val inverse = element.localToHUDMatrix().apply { invert() }
            val local = inverse.transform(delta.x, delta.y) - inverse.transform(0f, 0f)

            // Moved in the element's space before its scale, it's sized as it's drawn.
            fun grow(point: Float, delta: Float, scale: Float) = when (point) {
                1f -> delta * scale
                0f -> -delta * scale
                else -> 0f
            }

            val drawn = element.transformedSize
            var target = Vec2(
                drawn.x + grow(point.x, local.x, element.scaleX),
                drawn.y + grow(point.y, local.y, element.scaleY),
            )

            // A corner keeps the element's proportions when asked to, grown by the average of both axes.
            val isCorner = point.x != 0.5f && point.y != 0.5f
            if (editor.keepsAspectRatio && isCorner && drawn.x > 0f && drawn.y > 0f) {
                target = drawn * ((target.x / drawn.x + target.y / drawn.y) / 2f)
            }

            editor.resize(element, target, fixed)
            return true
        }
    }


    // A button of the handle's toolbar, themed.
    private fun toolbarButton(icon: Int, action: () -> Unit) = IconButton().apply {
        this.icon = icon
        density = Button.Density.Small
        onActionUp = { action() }
    }


    companion object {
        private val ACCENT = Color3(0xF27272)
        private const val TOOLBAR_MARGIN = 10f
        private const val TIP_SIZE = 36f
    }
}
