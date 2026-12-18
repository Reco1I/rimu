package com.osudroid.ui.scenes.modmenu

import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.data.fill
import com.osudroid.ui.ModsIndicator
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.dialog.Dialog
import com.reco1l.verktex.ui.form.*

class ModPresetsForm(section: ModMenuPresetsSection) : Dialog<LinearContainer>(innerContent = LinearContainer().apply {
    orientation = LinearContainer.Orientation.Vertical
    width = fill()
    padding = themed { Padding(gap.md) }
}) {

    init {
        title = "New mod preset"
        staticBackdrop = true

        val nameInput = FormInput().apply {
            label = "Name"
            width = fill()
            showResetButton = false
        }

        innerContent.apply {
            +nameInput

            +ModsIndicator().apply {
                mods = section.menu.mods.values
                padding = Padding(24f.px, 24f.px, 24f.px, 12f.px)
            }
        }

        addButton(TextButton().apply {
            text = "Save"
            variant = Button.Variant.Solid
            onActionUp = {
                section.saveModPreset(nameInput.value)
                hide()
            }
        })

        addButton(TextButton().apply {
            text = "Cancel"
            onActionUp = {
                hide()
            }
        })
    }
}