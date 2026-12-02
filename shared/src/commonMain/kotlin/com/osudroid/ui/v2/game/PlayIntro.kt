package com.osudroid.ui.v2.game

import com.osudroid.utils.ModHashMap
import com.osudroid.ui.v2.SkinTextures
import com.osudroid.ui.v2.modmenu.ModIcon
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.transformsAt
import com.reco1l.verktex.ui.transformsNow

/**
 * What a play shows as it starts, over its objects: the icons of its mods in the top right corner, which fade out one
 * after the other, and the sign of an unranked play, until the first object shows.
 */
class PlayIntro(layer: Container, mods: ModHashMap, isUnranked: Boolean) {

    private val modIcons = ArrayList<ModIcon>()
    private var unrankedSprite: Sprite? = null
    private var areModIconsAnimated = false

    init {
        // From the top right corner of the layer, to the left.
        var x = -130f

        for (mod in mods.values) {
            if (!mod.isUserPlayable) {
                continue
            }

            val icon = ModIcon(mod)
            icon.anchor = Anchor.TopRight
            icon.setPosition(x, 130f)
            icon.origin = Anchor.Center
            icon.setSize(68f, 66f)
            icon.scale = 1.2f

            layer += icon
            modIcons.add(icon)

            x -= 25f
        }

        if (isUnranked) {
            val sprite = Sprite(SkinTextures.get("play-unranked"))
            sprite.anchor = Anchor.TopCenter
            sprite.origin = Anchor.Center
            sprite.setPosition(0f, 80f)

            layer += sprite
            unrankedSprite = sprite
        }
    }

    /**
     * Animates the mod icons as the scene first updates: they shrink in, then fade out one after the other.
     */
    fun onSceneUpdate() {
        if (areModIconsAnimated) {
            return
        }
        areModIconsAnimated = true

        for (i in modIcons.indices) {
            val finalTimeOffset = i * 0.25f

            modIcons[i].transformsNow {
                scaleTo(1f, 0.25f)
                    .delay(2 - finalTimeOffset)
                    .fadeOut(0.5f)
                    .scaleTo(1.5f, 0.5f)
            }
        }

        modIcons.clear()
    }

    /**
     * Fades the unranked sign out as the first object shows.
     */
    fun onFirstObject() {
        unrankedSprite?.transformsAt(1.5f) {
            scaleTo(1.5f, 0.5f)
                .fadeOut(0.5f)
        }
        unrankedSprite = null
    }
}
