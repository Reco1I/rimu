package com.osudroid.ui.scenes.editor

import com.osudroid.OsuGame
import com.osudroid.settings.OsuSettings
import kotlin.math.abs
import kotlin.math.max

/**
 * The time of the beatmap editor, in milliseconds: its own while it's paused, so that it can be anywhere, and the
 * music's while it plays.
 */
class EditorClock {

    private val music
        get() = OsuGame.music

    /**
     * The time shown.
     */
    var time = 0.0
        private set

    /**
     * How long the music is.
     */
    var length = 1.0
        private set

    var isPlaying = false
        private set

    /**
     * How many times the clock was sought, for what follows the time as it passes to know that it jumped.
     */
    var seekCount = 0
        private set

    /**
     * How fast the music plays, 1 for its own speed.
     */
    var speed = 1f
        set(value) {
            field = value
            music.speed = value
        }

    /**
     * Loads the music at [path], or a silent track [fallbackLength] milliseconds long if it can't be played. The time
     * stays where it is.
     */
    fun load(path: String, fallbackLength: Double) {
        isPlaying = false

        if (!music.preLoad(path, speed, false)) {
            music.loadVirtual(fallbackLength.toInt(), speed)
        }
        length = max(1.0, music.length.takeIf { it > 0 }?.toDouble() ?: fallbackLength)
    }

    fun play() {
        if (isPlaying) {
            return
        }
        if (time >= length) {
            seek(0.0)
        }

        seekMusic()
        music.play()
        isPlaying = music.isPlaying
    }

    fun pause() {
        if (isPlaying) {
            isPlaying = false
            music.pause()
        }
    }

    fun seek(to: Double) {
        time = to.coerceIn(0.0, length)
        seekCount++

        if (isPlaying) {
            seekMusic()
        }
    }

    /**
     * Follows the music, [elapsed] seconds after the last update.
     */
    fun update(elapsed: Float) {
        if (!isPlaying) {
            return
        }

        if (!music.isPlaying) {
            // It ended, or something else stopped it.
            isPlaying = false
            return
        }

        // The position of the music goes in steps: the time goes on by itself, drawn towards it.
        val target = music.positionPrecise + offset
        val advanced = time + elapsed * 1000 * speed
        val drift = target - advanced

        time = (if (abs(drift) > MAX_DRIFT) target else advanced + drift * DRIFT_CORRECTION).coerceIn(0.0, length)
    }

    // The player's offset, which gameplay adds to the time of the music too.
    private val offset
        get() = OsuSettings.offset * speed

    // The music service doesn't seek to the very start.
    private fun seekMusic() = music.seekTo(max(1, (time - offset).toInt()))

    private companion object {
        const val MAX_DRIFT = 60.0
        const val DRIFT_CORRECTION = 0.1
    }
}
