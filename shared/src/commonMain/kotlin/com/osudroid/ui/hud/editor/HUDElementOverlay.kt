package com.osudroid.ui.hud.editor

import com.reco1l.verktex.data.Color3
import com.osudroid.skinning.skinTexture
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.CornerRadius
import com.osudroid.ui.hud.HUDElement
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.shape.Line
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.transformSequence
import com.reco1l.verktex.Verktex

/**
 * The handle of an element in the [HUDEditorOverlay]: a tint over the element, and while it's selected its outline,
 * its name, the line to its anchor, its toolbar (delete, restore) and the tips that resize it.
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
        }


    /**
     * The position of the outline box that represents the element.
     */
    var outlinePosition = Vec2.Zero
        private set


    private val tint = Box().apply {
        color = Color3(0xF27272)
        alpha = 0.15f
    }

    private val connectionLine = Line().apply {
        color = Color3(0xF27272)
        lineWidth = 10f.px
    }

    private val outline = Container().apply {
        border = Border(8f.px, Color4(0xFFF27272))
    }

    private val toolbar = LinearContainer().apply {
        origin = Anchor.BottomCenter
        orientation = LinearContainer.Orientation.Horizontal
        spacing = 4f.px

        // Toolbar buttons:

        +Button("delete", Color3(0x260000)) {
            Verktex.scheduleOnUpdate {
                editor.remove(element)
            }
        }

        +Button("restore") {
            editor.restore(element)
        }

    }

    private val nameText = Text().apply {
        origin = Anchor.TopCenter
        fontSize = 21f.px
        color = Color3(0xF27272)
        text = element.name
    }

    private val tips = listOf(
        Tip(Anchor.BottomLeft),
        Tip(Anchor.BottomRight),
        Tip(Anchor.TopLeft),
        Tip(Anchor.TopRight),
    )


    // What's shown while the element is selected.
    private val selection = Container().apply {
        alpha = 0f
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable

        +connectionLine
        +outline
        +toolbar
        +nameText

        tips.forEach { +it }
    }


    init {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable

        +tint
        +selection
    }


    /**
     * Closes the element's menu if it's open, returning whether it was.
     */
    fun closeMenu(): Boolean = false

    /**
     * Updates the outline box to match the element's position and size.
     */
    fun updateOutline() {
        val size = element.transformedSize

        // We need to cancel scale center
        outlinePosition = element.anchoredPosition + element.position - size * element.origin

        outline.x = outlinePosition.x.px
        outline.y = outlinePosition.y.px
        outline.width = size.x.px
        outline.height = size.y.px

        tint.x = outline.x
        tint.y = outline.y
        tint.width = outline.width
        tint.height = outline.height

        connectionLine.fromPoint = element.anchoredPosition
        connectionLine.toPoint = outlinePosition + size * element.origin
    }


    override fun onInputEvent(event: InputEvent): Boolean {
        if (isSelected) {
            return super.onInputEvent(event)
        }
        return false
    }

    override fun onUpdate(clock: FrameClock) {
        updateOutline()

        val size = element.transformedSize
        val centerX = outlinePosition.x + size.x / 2f

        nameText.x = centerX.px
        nameText.y = (outlinePosition.y + size.y).px

        toolbar.x = centerX.px

        // Ensure that the toolbar does not go out of the screen.
        if (outlinePosition.y - toolbar.measuredSize.y - TOOLBAR_MARGIN < 0f) {
            toolbar.origin = Anchor.TopCenter
            toolbar.y = (outlinePosition.y + size.y + TOOLBAR_MARGIN).px
        } else {
            toolbar.origin = Anchor.BottomCenter
            toolbar.y = (outlinePosition.y - TOOLBAR_MARGIN).px
        }

        tips.forEach { tip ->
            tip.x = (outlinePosition.x + size.x * tip.corner.x).px
            tip.y = (outlinePosition.y + size.y * tip.corner.y).px

            // Show only the tips that are not at the origin.
            tip.isVisible = tip.corner.x != element.origin.x && tip.corner.y != element.origin.y
        }

        super.onUpdate(clock)
    }


    /**
     * Represents a tip in the overlay toolbar.
     */
    private inner class Tip(val corner: Vec2) : Container() {

        private var initialX = 0f
        private var initialY = 0f
        private var isDragging = false


        init {
            origin = Anchor.Center
            width = TIP_SIZE.px
            height = TIP_SIZE.px

            // The tip container is bigger than the actual tip in order to make it easier to touch.
            +Box().apply {
                anchor = Anchor.Center
                origin = Anchor.Center
                color = Color3(0xF27272)
                radius = CornerRadius(TIP_SIZE.px)
                width = 0.5f.pct
                height = 0.5f.pct
            }
        }


        override fun onInputEvent(event: InputEvent): Boolean {

            if (!isVisible || event !is PointerEvent) {
                return false
            }

            when (event.action) {
                PointerEvent.Action.Down -> {
                    if (!containsScenePoint(event.x, event.y)) {
                        return false
                    }

                    initialX = event.x
                    initialY = event.y
                    isDragging = true
                    return true
                }

                PointerEvent.Action.Move -> {
                    if (!isDragging) {
                        return false
                    }

                    // Pointers move in window pixels, the element is sized in the HUD's.
                    val delta = editor.hud.toLocalDelta(event.x - initialX, event.y - initialY)

                    var deltaX = delta.x
                    var deltaY = delta.y

                    initialX = event.x
                    initialY = event.y

                    if (corner.x == 0f) {
                        deltaX = -deltaX
                    }

                    if (corner.y == 0f) {
                        deltaY = -deltaY
                    }

                    val size = element.transformedSize

                    val scaleX = (element.scaleX + deltaX / size.x).coerceIn(0.5f, 5f)
                    val scaleY = (element.scaleY + deltaY / size.y).coerceIn(0.5f, 5f)

                    element.scale = (scaleX + scaleY) / 2f
                    editor.onElementChanged()
                    return true
                }

                else -> {
                    val wasDragging = isDragging
                    isDragging = false
                    return wasDragging
                }
            }
        }
    }


    /**
     * Represents a button in the overlay toolbar.
     */
    private inner class Button(texture: String, back: Color3 = Color3(0x002626), val action: () -> Unit) : Container() {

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

            +Sprite().apply {
                this.texture = skinTexture(texture)
                anchor = Anchor.Center
                origin = Anchor.Center
                width = 0.8f.pct
                height = 0.8f.pct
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
        private const val TIP_SIZE = 36f
        private const val BUTTON_SIZE = 46f
        private const val TOOLBAR_MARGIN = 10f
    }

}
