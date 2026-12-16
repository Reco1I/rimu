package com.osudroid.ui.scenes.setup

import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed

/**
 * A page of the [SetupGuide]: a column of what the player reads and does at one step.
 */
abstract class SetupPage : LinearContainer() {

    /**
     * The page's name, in the guide's top bar.
     */
    abstract val title: CharSequence


    init {
        orientation = Orientation.Vertical
        width = fill()
        spacing = themed { gap.md }
    }


    /**
     * Called each time the page is shown, and when the guide shows again with it (e.g. back from the
     * calibration or the beatmap listing), for values that may have changed meanwhile.
     */
    open fun onShown() = Unit


    protected fun heading(value: CharSequence): Text = text {
        width = fill()
        text = value
        color = themed { palette.accent }
        fontSettings = themed { typography.h2 }
    }

    protected fun subheading(value: CharSequence): Text = text {
        width = fill()
        text = value
        color = themed { palette.accent }
        fontSettings = themed { typography.h3 }
        padding = themed { Padding(top = gap.sm) }
    }

    protected fun paragraph(value: CharSequence): Text = text {
        width = fill()
        wrapText = true
        text = value
        color = themed { palette.accent }
        alpha = 0.8f
        fontSettings = themed { typography.body }
    }

    protected fun actionButton(label: CharSequence, icon: Int, onClick: () -> Unit): TextButton = textButton {
        width = fill()
        text = label
        leadingIcon = faSolidIcon(icon)
        onActionUp = { onClick() }
    }
}
