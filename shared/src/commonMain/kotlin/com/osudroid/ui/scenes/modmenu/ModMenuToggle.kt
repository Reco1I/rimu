package com.osudroid.ui.scenes.modmenu

import com.reco1l.verktex.ui.themed
import kotlin.jvm.JvmOverloads
import com.osudroid.OsuGame

import com.osudroid.utils.ModHashMap
import com.osudroid.skinning.SkinSounds
import com.osudroid.mods.*
import com.osudroid.multiplayer.*
import com.osudroid.utils.searchContiguously
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.spans
import com.reco1l.verktex.ui.text.text
import com.osudroid.ui.ModIcon


class ModMenuToggle(var mod: Mod, private val selectedMods: ModHashMap) : Button() {

    /**
     * Whether the [Mod] represented by this [ModMenuToggle] is incompatible with one or more enabled [Mod]s.
     */
    var hasIncompatibility = false
        set(value) {
            if (field != value) {
                field = value
                applyCompatibilityState()
            }
        }


    init {
        width = fill()
        height = wrap()
        padding = Padding(14f.dip)

        linearContainer {
            width = fill()
            spacing = 12f.dip

            +ModIcon(mod).apply {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                width = 21.6f.dip
                height = 21.6f.dip
            }

            text {
                color = themed { palette.accent }
                text = mod.name
                width = fill()
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                spans {
                    font(BuiltIn.Fonts.Fredoka) { weight(Font.Weight.Bold) { +mod.name } }
                    +"\n"
                    size(Verktex.theme.typography.smallCaption.size) { +mod.description }
                }
            }
        }

        onActionUp = {
            if (isSelected) {
                selectedMods.remove(mod::class)
                SkinSounds["check-off"]?.play()
            } else {
                selectedMods.put(mod)
                SkinSounds["check-on"]?.play()
            }
        }

        updateVisibility()
    }

    @JvmOverloads
    fun updateVisibility(searchTerm: String = "") {
        val multiplayer = OsuGame.multiplayer
        val room = multiplayer?.room

        var shouldBeVisible = if (room != null) {
            mod.isValidForMultiplayer && (multiplayer.isRoomHost ||
                (room.gameplaySettings.isFreeMod && mod.isValidForMultiplayerAsFreeMod))
        } else {
            true
        }

        if (searchTerm.isNotBlank()) {
            shouldBeVisible = shouldBeVisible &&
                (mod.acronym.equals(searchTerm, true) ||
                    mod.name.searchContiguously(searchTerm, true))
        }

        isVisible = shouldBeVisible
    }

    fun applyCompatibilityState() {
        // Intentionally not using isEnabled here, otherwise the button will not be clickable.
        clearTransforms()
        fadeTo(if (hasIncompatibility) 0.5f else 1f, 0.2f)
    }

}
