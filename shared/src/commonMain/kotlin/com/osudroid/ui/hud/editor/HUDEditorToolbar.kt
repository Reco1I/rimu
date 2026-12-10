package com.osudroid.ui.hud.editor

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
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.safeArea
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed

/**
 * The HUD editor's floating toolbar, as wide as its actions: adding an element, resetting the layout to the default,
 * discarding the changes and saving them. It starts at the center of the window, is dragged by its grip, kept in the
 * window's safe area, and remembers where it was left until the game is closed.
 */
class HUDEditorToolbar(private val editor: HUDEditorOverlay) : Container() {

    /**
     * The action buttons, by what they do.
     */
    val addButton: TextButton
    val resetButton: TextButton
    val discardButton: TextButton
    val saveButton: TextButton

    /**
     * What the toolbar is dragged by.
     */
    val grip = Grip()

    init {
        anchor = Anchor.Center
        origin = Anchor.Center
        background = Background.Color(themed { palette.surface })
        radius = themed { CornerRadius(radius.lg) }
        border = themed { cardStyle.elevation.border }
        shadow = themed { cardStyle.elevation.shadow }

        val row = LinearContainer().apply {
            orientation = LinearContainer.Orientation.Horizontal
            spacing = 2f.dip
            padding = Padding(4f.dip)
        }
        +row

        row += grip

        fun action(text: CharSequence, icon: Int, onClick: () -> Unit) = TextButton().apply {
            this.text = text
            leadingIcon = faSolidIcon(icon)
            density = Button.Density.Small
            variant = Button.Variant.Ghost
            onActionUp = { onClick() }
        }.also { row += it }

        addButton = action(string.hudEditor_toolbar_add, FAIcon.Plus) { editor.showPicker() }
        resetButton = action(string.hudEditor_toolbar_reset, FAIcon.RotateLeft) { editor.confirmReset() }
        discardButton = action(string.hudEditor_toolbar_discard, FAIcon.Xmark) { editor.confirmDiscard() }
        saveButton = action(string.hudEditor_toolbar_save, FAIcon.FloppyDisk) { editor.confirmSave() }

        moveTo(lastOffset)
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

    override fun onUpdate(clock: FrameClock) {
        // Kept in the safe area as the window or the toolbar change size.
        moveTo(lastOffset)
        super.onUpdate(clock)
    }


    /**
     * The handle the toolbar is dragged by.
     */
    inner class Grip : Container() {

        private var pointerId = -1
        private var last = Vec2.Zero

        init {
            padding = Padding(horizontal = 8f.dip, vertical = 6f.dip)
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            +Icon(FAIcon.GripVertical).apply {
                color = themed { palette.accent }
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

        // Where the toolbar was left, for the next time the editor is opened: the center at first.
        private var lastOffset = Vec2.Zero
    }
}
