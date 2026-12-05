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
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.Line
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.transformSequence
import com.reco1l.verktex.Verktex
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The handle of an element in the [HUDEditorOverlay]: a tint over the element, and while it's selected its outline,
 * its name, the line to its anchor, its toolbar (delete, restore, properties) and the tips that resize it, all
 * following the element as it's drawn, rotated and skewed. Corner tips keep its proportions, edge tips stretch it.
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
            selection.clearTransforms()
            selection.fadeTo(if (value) 1f else 0f, 0.1f)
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

    private val tips = listOf(
        Tip(Anchor.TopLeft), Tip(Anchor.TopRight), Tip(Anchor.BottomRight), Tip(Anchor.BottomLeft),
        Tip(Anchor.TopCenter), Tip(Anchor.CenterRight), Tip(Anchor.BottomCenter), Tip(Anchor.CenterLeft),
    )

    // What's shown while the element is selected.
    private val selection = Container().apply {
        alpha = 0f
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }


    init {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable

        toolbar += Button(FAIcon.Trash, Color3(0x260000)) {
            Verktex.scheduleOnUpdate { editor.remove(element) }
        }
        toolbar += Button(FAIcon.RotateLeft) { editor.restore(element) }
        propertiesButton = Button(FAIcon.Sliders) { toggleMenu() }
        toolbar += propertiesButton

        selection += connectionLine
        outline.forEach { selection += it }
        selection += toolbar
        selection += nameText
        tips.forEach { selection += it }

        +tint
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
        val matrix = element.localToHUDMatrix()
        val size = element.measuredSize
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

        toolbar.x = centerX.px

        // Kept in the HUD: below the element when there's no room above it.
        if (top - toolbar.measuredSize.y - TOOLBAR_MARGIN < 0f) {
            toolbar.origin = Anchor.TopCenter
            toolbar.y = (bottom + nameText.measuredSize.y + TOOLBAR_MARGIN).px
        } else {
            toolbar.origin = Anchor.BottomCenter
            toolbar.y = (top - TOOLBAR_MARGIN).px
        }

        for (tip in tips) {
            val point = matrix.transform(size.x * tip.point.x, size.y * tip.point.y)
            tip.x = point.x.px
            tip.y = point.y.px
            tip.isVisible = tip.isUsable
        }

        super.onUpdate(clock)
    }


    /**
     * A handle at a [point] of the element (in fractions of its size) that resizes it around its origin: a corner
     * keeps its proportions, the middle of an edge only stretches it across that edge.
     */
    private inner class Tip(val point: Vec2) : Container() {

        private val isCorner = point.x != 0.5f && point.y != 0.5f

        private var pointerId = -1
        private var lastX = 0f
        private var lastY = 0f

        /**
         * Whether resizing from the tip moves it: not at the element's origin, which stays in place.
         */
        val isUsable: Boolean
            get() = if (isCorner) {
                point.x != element.origin.x && point.y != element.origin.y
            } else if (point.x == 0.5f) {
                point.y != element.origin.y
            } else {
                point.x != element.origin.x
            }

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
                width = (if (isCorner) 0.5f else 0.4f).pct
                height = (if (isCorner) 0.5f else 0.4f).pct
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

            // Pointers move in window pixels, the element in the HUD's, and it's resized along its own axes.
            val delta = editor.hud.toLocalDelta(event.x - lastX, event.y - lastY)
            lastX = event.x
            lastY = event.y

            val inverse = element.localToHUDMatrix().apply { invert() }
            val origin = inverse.transform(0f, 0f)
            val local = inverse.transform(delta.x, delta.y) - origin

            val size = element.measuredSize
            if (size.x <= 0f || size.y <= 0f) {
                return true
            }

            // How much the tip moved away from the origin, in fractions of the distance between them.
            fun growth(local: Float, size: Float, point: Float, origin: Float): Float {
                val span = (point - origin) * size
                return if (abs(span) < 0.0001f) 0f else local / span
            }

            val growthX = if (point.x == 0.5f) 0f else growth(local.x, size.x, point.x, element.origin.x)
            val growthY = if (point.y == 0.5f) 0f else growth(local.y, size.y, point.y, element.origin.y)

            editor.transform(element) {
                if (isCorner) {
                    val factor = 1f + (growthX + growthY) / 2f
                    val clamped = factor.coerceIn(
                        max(MIN_SCALE / scaleX, MIN_SCALE / scaleY),
                        min(MAX_SCALE / scaleX, MAX_SCALE / scaleY),
                    )
                    scaleX *= clamped
                    scaleY *= clamped
                } else {
                    scaleX = (scaleX * (1f + growthX)).coerceIn(MIN_SCALE, MAX_SCALE)
                    scaleY = (scaleY * (1f + growthY)).coerceIn(MIN_SCALE, MAX_SCALE)
                }
            }
            return true
        }
    }


    /**
     * A button of the handle's toolbar.
     */
    private inner class Button(icon: Int, back: Color3 = Color3(0x002626), val action: () -> Unit) : Container() {

        private var isPressed = false

        init {
            width = BUTTON_SIZE.px
            height = BUTTON_SIZE.px
            scaleOrigin = Anchor.Center

            +Box().apply {
                radius = CornerRadius(12f.px)
                color = back
                width = Dimension.FillAvailable
                height = Dimension.FillAvailable
            }

            +Icon(icon).apply {
                anchor = Anchor.Center
                origin = Anchor.Center
                iconSize = 22f.px
                color = ACCENT
            }
        }

        override fun onInputEvent(event: InputEvent): Boolean {
            if (event !is PointerEvent) {
                return false
            }

            when (event.action) {
                PointerEvent.Action.Down -> {
                    isPressed = containsScenePoint(event.x, event.y)
                    return isPressed
                }

                PointerEvent.Action.Up -> {
                    if (!isPressed) {
                        return false
                    }
                    isPressed = false

                    action()
                    clearTransforms()
                    transformSequence {
                        scaleTo(0.9f, 0.1f)
                        then()
                        scaleTo(1f, 0.1f)
                    }
                    return true
                }

                else -> return false
            }
        }
    }


    companion object {
        private val ACCENT = Color3(0xF27272)
        private const val TIP_SIZE = 36f
        private const val BUTTON_SIZE = 46f
        private const val TOOLBAR_MARGIN = 10f

        /**
         * The scales an element can be resized to on each axis.
         */
        const val MIN_SCALE = 0.1f
        const val MAX_SCALE = 10f
    }
}
