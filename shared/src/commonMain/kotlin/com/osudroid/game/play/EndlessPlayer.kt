package com.osudroid.game.play

import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayRequest

/**
 * The HUD editor's preview, named after osu!lazer's `EndlessPlayer`, which its skin editor previews gameplay with:
 * Autoplay's replay played again and again under the HUD editor, opened as it starts. Once the editor is closed, it
 * goes back to where it was started from.
 */
class EndlessPlayer(loader: PlayerLoader, loaded: LoadedPlay, request: PlayRequest) :
    ReplayPlayer(loader, loaded, request, replayPath = null) {

    override val showsReplayControls: Boolean
        get() = false

    override fun onStarted() {
        super.onStarted()
        openHUDEditor()
    }

    // It plays again from its start.
    override val waitsForStoryboardOutro: Boolean
        get() = false

    override fun onCompleted(): Boolean {
        restartInPlace()
        return true
    }

    override fun onHUDEditorClosed() {
        super.onHUDEditorClosed()
        loader.quit()
    }

    internal override fun showResults(replayPath: String?) {
        loader.quit()
    }
}
