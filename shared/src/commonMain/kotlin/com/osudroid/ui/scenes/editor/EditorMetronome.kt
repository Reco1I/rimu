package com.osudroid.ui.scenes.editor

import com.osudroid.editor.forEachSnap
import com.osudroid.skinning.SkinSounds

/**
 * Clicks at each beat of the beatmap edited as its song plays, while [EditorState.playsMetronome], for its timing to be heard.
 */
class EditorMetronome(private val state: EditorState) {

    private var lastTime = 0.0
    private var lastSeekCount = 0

    /**
     * Plays the beats the song went past since the last update, unless it jumped.
     */
    fun update() {
        val time = state.clock.time
        val from = lastTime
        lastTime = time

        if (!state.clock.isPlaying || state.clock.seekCount != lastSeekCount) {
            lastSeekCount = state.clock.seekCount
            // A beat right where it starts from is heard too.
            lastTime = time - 1
            return
        }
        if (!state.playsMetronome || time <= from) {
            return
        }

        state.editor.document.forEachSnap(from, time, 1) { beat, index, meter ->
            if (beat > from) {
                SkinSounds[if (index.mod(meter) == 0) "click-short-confirm" else "click-short"]?.play()
            }
        }
    }
}
