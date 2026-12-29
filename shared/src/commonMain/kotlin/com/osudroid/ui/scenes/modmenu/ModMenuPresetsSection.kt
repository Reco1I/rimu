package com.osudroid.ui.scenes.modmenu

import com.osudroid.mods.deserializeMods
import com.reco1l.verktex.ui.themed
import com.osudroid.OsuGame

import com.osudroid.data.*
import com.osudroid.multiplayer.clearPlayerMods
import com.osudroid.utils.*
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.dialog.MessageDialog
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.osudroid.ui.ModsIndicator
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.osudroid.UpdateDispatcher

class ModMenuPresetsSection(val menu: ModMenu) : ModMenuSection("Presets") {


    private val addButton: TextButton

    private var modPresets = listOf<ModPreset>()


    init {
        minWidth = 192f.dip

        addButton = TextButton().apply {
            width = fill()
            leadingIcon = faSolidIcon(FAIcon.Plus)
            text = "Add preset"
            onActionUp = {
                ModPresetsForm(this@ModMenuPresetsSection).show()
            }
        }
        toggleContainer += addButton
    }


    fun saveModPreset(name: String) {

        if (name.isEmpty()) {
            return
        }

        val modPreset = ModPreset(
            name = name,
            serializedMods = menu.mods.serializeMods(includeIrrelevantMods = true)
        )

        OsuGame.scope.launch {
            DatabaseManager.modPresetTable.insert(modPreset)
            loadPresets()
        }
    }

    /**
     * Reads the presets from the database and shows them, then updates which one is selected.
     */
    fun loadPresets() {
        OsuGame.scope.launch {
            val presets = DatabaseManager.modPresetTable.getAll()
            presets.forEach { it.mods = deserializeMods(it.serializedMods) }

            withContext(UpdateDispatcher) {
                toggleContainer.filterIsInstance<ModPresetToggle>().forEach { it.removeSelf() }

                modPresets = presets

                for (preset in presets) {
                    toggleContainer += ModPresetToggle(preset)
                }

                onModsChanged()
            }
        }
    }


    fun onModsChanged() {
        val enabledMods = menu.mods

        addButton.isEnabled = enabledMods.isNotEmpty()

        toggleContainer.forEach { toggle ->
            if (toggle is ModPresetToggle) {
                toggle.isSelected = toggle.preset.mods == enabledMods
            }
        }
    }

    override fun onSearchTermUpdate(searchTerm: String) {
        toggleContainer.forEach { toggle ->
            if (toggle is ModPresetToggle) {
                toggle.isVisible = toggle.preset.name.searchContiguously(searchTerm)
            }
        }
    }

    inner class ModPresetToggle(val preset: ModPreset) : Button() {

        init {
            width = fill()
            height = wrap()
            padding = Padding(12f.dip)

            onActionUp = {
                if (isSelected) {
                    menu.mods.clearPlayerMods(OsuGame.multiplayer)
                } else {
                    menu.modToggles.forEach { toggle ->
                        val presetMod = preset.mods[toggle.mod::class]

                        if (presetMod != null) {
                            // Prevent operations from modifying mods in the preset.
                            menu.mods.put(presetMod.deepCopy())
                        } else {
                            menu.mods.remove(toggle.mod::class)
                        }
                    }
                }
            }

            onActionLongPress = {
                MessageDialog().apply {
                    title = "Delete preset"
                    text = "Delete preset \"${preset.name}\"?"

                    addButton(TextButton().apply {
                        text = "Delete"
                        variant = Variant.Solid
                        onActionUp = {
                            hide()
                            OsuGame.scope.launch {
                                DatabaseManager.modPresetTable.delete(preset)
                                loadPresets()
                            }
                        }
                    })

                    addButton(TextButton().apply {
                        text = "Cancel"
                        onActionUp = {
                            hide()
                        }
                    })
                    show()
                }
            }

            linearContainer {
                orientation = Orientation.Vertical
                spacing = 8f.px

                text {
                    color = themed { palette.accent }
                    text = preset.name
                    fontSize = 14f.dip
                }

                +ModsIndicator().apply {
                    iconSize = 16f.dip
                    spacing = (-5f).px
                    mods = preset.mods.values
                }
            }
        }

    }
}