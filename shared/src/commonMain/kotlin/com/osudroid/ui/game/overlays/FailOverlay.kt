package com.osudroid.ui.game.overlays

import com.osudroid.game.play.Player
import com.osudroid.resources.Res
import com.reco1l.verktex.ui.FAIcon
import com.osudroid.ui.MenuButton
import com.reco1l.verktex.ui.toast.Toasts

/**
 * The menu shown when failing, as osu!lazer's `FailOverlay`: Save replay, when the player's input is recorded
 * ([Player.canSaveFailedReplay]), over the buttons of every [GameplayMenuOverlay].
 */
class FailOverlay(player: Player) :
    GameplayMenuOverlay(player, Res.string.gameplay_menu_failed, FAIcon.HeartCrack) {

    private var saveReplayButton: MenuButton? = null


    override fun addLeadingItems() {
        if (player.canSaveFailedReplay) {
            saveReplayButton = addItem(FAIcon.FloppyDisk, Res.string.gameplay_menu_save_replay, ::saveReplay)
        }
    }

    private fun saveReplay() {
        val button = saveReplayButton ?: return

        if (button.isEnabled && player.saveFailedReplay()) {
            Toasts.showLong(Res.string.message_save_replay_successful)
            button.isEnabled = false
        }
    }
}
