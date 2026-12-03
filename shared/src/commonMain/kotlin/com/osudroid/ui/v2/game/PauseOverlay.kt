package com.osudroid.ui.v2.game

import com.osudroid.game.play.Player
import com.osudroid.resources.Res
import com.osudroid.skinning.SkinSounds

/**
 * The menu shown when pausing, as osu!lazer's `PauseOverlay`: Continue, over the items of every [GameplayMenuOverlay], and
 * the HUD editor below them.
 */
class PauseOverlay(player: Player) : GameplayMenuOverlay(player, "pause-overlay") {

    override fun addLeadingItems() {
        addItem("pause-continue") {
            SkinSounds["menuback"].play()
            player.resume()
        }
    }

    override fun addTrailingItems() {
        addTextItem(Res.string.hudEditor_modal_title) {
            SkinSounds["menuhit"].play()
            player.openHUDEditor()
        }
    }
}
