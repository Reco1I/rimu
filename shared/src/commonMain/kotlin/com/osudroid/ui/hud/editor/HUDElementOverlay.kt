package com.osudroid.ui.hud.editor

import com.osudroid.ui.hud.HUDElement
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Dimension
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

/**
 * The handle of an element in the [HUDEditorOverlay]: behind the element ([backdrop]) a tint, and while it's selected
 * its outline and the line to its anchor; in front of it, while it's selected, its name, its toolbar (delete, restore,
 * properties), all following the element as it's drawn, rotated and skewed. It's resized from the properties' menu.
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
        toolbar += Button(FAIcon.Trash, back = Color3(0x342121), tint = Color3(0xFFBFBF)) {
            Verktex.scheduleOnUpdate { editor.remove(element) }
        }
        toolbar += Button(FAIcon.RotateLeft) { editor.restore(element) }
        propertiesButton = Button(FAIcon.Sliders) { toggleMenu() }
        toolbar += propertiesButton

        backdropSelection += connectionLine
        outline.forEach { backdropSelection += it }
        backdrop += tint
        backdrop += backdropSelection

        selection += toolbar
        selection += nameText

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

        super.onUpdate(clock)
    }


    /**
     * A button of the handle's toolbar.
     */
    private inner class Button(
        icon: Int,
        back: Color3 = Color3(0x002626),
        tint: Color3 = Colors.White,
        val action: () -> Unit,
    ) : Container() {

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
                color = tint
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
        private const val BUTTON_SIZE = 46f
        private const val TOOLBAR_MARGIN = 10f
    }
}
