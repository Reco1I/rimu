package com.osudroid.ui.game

import com.osudroid.game.play.Player
import com.osudroid.resources.Res
import com.osudroid.skinning.SkinSounds
import com.reco1l.verktex.ui.FAIcon

/**
 * The menu shown when pausing, as osu!lazer's `PauseOverlay`: Continue, over the buttons of every
 * [GameplayMenuOverlay], and the HUD editor before Quit.
 */
class PauseOverlay(player: Player) :
    GameplayMenuOverlay(player, Res.string.gameplay_menu_paused, FAIcon.Pause) {

    override fun addLeadingItems() {
        addItem(FAIcon.Play, Res.string.gameplay_menu_continue) {
            SkinSounds["menuback"]?.play()
            player.resume()
        }
    }

    override fun addTrailingItems() {
        addItem(FAIcon.PenRuler, Res.string.gameplay_menu_edit_hud) {
            SkinSounds["menuhit"]?.play()
            player.openHUDEditor()
        }
    }
}
