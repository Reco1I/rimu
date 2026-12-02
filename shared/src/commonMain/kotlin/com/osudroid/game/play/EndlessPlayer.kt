package com.osudroid.game.play

import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayRequest

/**
 * The HUD editor's play, named after osu!lazer's `EndlessPlayer`, which its skin editor previews gameplay with:
 * Autoplay's replay played again in place while the HUD is edited ([isHUDEditorMode]), back opening the HUD's menu.
 * Once edit mode is left it plays to its end, then goes back to where it was started from, without results.
 */
class EndlessPlayer(loader: PlayerLoader, loaded: LoadedPlay, request: PlayRequest) :
    ReplayPlayer(loader, loaded, request, replayPath = null) {

    init {
        isHUDEditorMode = true
    }

    override val showsReplayControls: Boolean
        get() = false

    // While editing, back opens the HUD's menu.
    internal override fun onBackPressed(): Boolean {
        if (!isHUDEditorMode) {
            return false
        }

        hud.onBackPress()
        return true
    }

    // While editing, it plays again from its start.
    override fun onCompleted(): Boolean {
        if (!isHUDEditorMode) {
            return false
        }

        restartInPlace()
        return true
    }

    internal override fun showResults(replayPath: String?) {
        PlayerLoader.returnToPreviousScene()
    }
}
