package com.osudroid.ui.v2.game

import com.osudroid.game.play.Player
import com.osudroid.resources.Res
import com.reco1l.verktex.ui.toast.Toasts

/**
 * The menu shown when failing, as osu!lazer's `FailOverlay`: Save replay, unless a replay is watched, over the items
 * of every [GameplayMenuOverlay].
 */
class FailOverlay(player: Player) : GameplayMenuOverlay(player, "fail-background") {

    private var isReplaySaved = false


    override fun addLeadingItems() {
        if (!player.isReplaying) {
            addItem("pause-save-replay", ::saveReplay)
        }
    }

    private fun saveReplay() {
        if (!isReplaySaved && !player.isReplaying && player.saveFailedReplay()) {
            Toasts.showLong(Res.string.message_save_replay_successful)
            isReplaySaved = true
        }
    }
}
