package com.osudroid.ui.v2.game

import com.osudroid.game.play.Player
import com.osudroid.ui.v2.SkinSounds

/**
 * The menu shown when pausing, as osu!lazer's `PauseOverlay`: Continue, over the items of every [GameplayMenuOverlay].
 */
class PauseOverlay(player: Player) : GameplayMenuOverlay(player, "pause-overlay") {

    override fun addLeadingItems() {
        addItem("pause-continue") {
            SkinSounds["menuback"].play()
            player.resume()
        }
    }
}
