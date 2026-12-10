package com.osudroid.ui.hud.editor

import com.osudroid.ui.hud.HUDElement
import com.osudroid.ui.hud.HUDElementSkinData
import com.osudroid.ui.hud.HUDElements
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.text.Text
import kotlin.math.min

/**
 * A card of the [HUDElementPicker], a themed button: a live preview of [element], fit in it, and its name. Pressing it
 * calls [onPick].
 */
class HUDElementPreview(val element: HUDElement, onPick: () -> Unit) : Button() {

    private val label = Text().apply {
        fontSize = 14f.dip
        anchor = Anchor.BottomLeft
        origin = Anchor.BottomLeft
        text = element.name
        color = highlightColor
    }

    // The element is only a preview, so it never takes input.
    private val preview = object : Container() {
        override fun onInputEvent(event: InputEvent) = false
    }.apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
        +element
    }

    init {
        width = Dimension.FillAvailable
        height = 140f.dip
        padding = Padding(12f.dip)

        +preview
        +label

        element.setSkinData(
            HUDElementSkinData(
                type = HUDElements[element::class].name,
                anchor = Anchor.TopLeft,
                origin = Anchor.TopLeft,
            )
        )

        onActionUp = onPick
    }

    override fun onUpdate(clock: FrameClock) {
        label.color = highlightColor

        // Fit in the card, above the name.
        val elementSize = element.measuredSize

        if (elementSize.x > 0f && elementSize.y > 0f) {
            val inner = layoutPadding

            element.scale = if (elementSize.x > elementSize.y) {
                min(1f, (bounds.width - inner.x - inner.z) / elementSize.x)
            } else {
                min(1f, (bounds.height - inner.y - inner.w - label.measuredSize.y) / elementSize.y)
            }
        }

        super.onUpdate(clock)
    }
}
