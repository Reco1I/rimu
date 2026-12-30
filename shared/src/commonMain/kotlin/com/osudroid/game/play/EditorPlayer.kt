package com.osudroid.game.play

import com.osudroid.game.loading.LoadedPlay
import com.osudroid.game.loading.PlayRequest
import com.osudroid.skinning.SkinSounds
import com.reco1l.verktex.Verktex

/**
 * A test of a beatmap from the beatmap editor, named after osu!lazer's `EditorPlayer`: it starts right before the first
 * object, never fails, and goes back to the editor once it ends or back is pressed. Nothing of it is saved.
 */
class EditorPlayer(loader: PlayerLoader, loaded: LoadedPlay, request: PlayRequest) : Player(loader, loaded, request) {

    private var isQuitting = false

    override val waitsForStoryboardOutro: Boolean
        get() = false

    internal override val keepsPlayingOnFail: Boolean
        get() = true

    override fun onStarted() {
        super.onStarted()
        skip()
    }

    internal override fun onBackPressed(): Boolean {
        quit()
        return true
    }

    override fun onCompleted(): Boolean {
        quit()
        return true
    }

    internal override fun showResults(replayPath: String?) = quit()

    // The editor plays its music itself, from where the test started.
    internal override fun performExit() {
        SkinSounds.get("failsound")?.stop()
        PlayerLoader.returnToPreviousScene()
        dispose()
    }

    // Once the update under way is over, which is of the objects the play lets go.
    private fun quit() {
        if (!isQuitting) {
            isQuitting = true
            Verktex.scheduleOnUpdate { loader.quit() }
        }
    }
}
