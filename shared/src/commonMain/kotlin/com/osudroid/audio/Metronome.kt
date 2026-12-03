package com.osudroid.audio

import com.osudroid.beatmaps.timings.TimingControlPoint
import com.reco1l.verktex.audio.Sample

import com.osudroid.skinning.SkinSounds

class Metronome {

    private val kickSound: Sample? = SkinSounds["nightcore-kick"]
    private val finishSound: Sample? = SkinSounds["nightcore-finish"]
    private val clapSound: Sample? = SkinSounds["nightcore-clap"]
    private val hatSound: Sample? = SkinSounds["nightcore-hat"]

    private var volume = 1f

    private var lastBeatIndex = -1

    fun update(elapsedTime: Float, activeTimingPoint: TimingControlPoint) {
        val timingPointTime = activeTimingPoint.time.toFloat() / 1000

        if (elapsedTime - timingPointTime <= 0) {
            return
        }

        val playSeconds = elapsedTime - timingPointTime
        val beatIndex = (playSeconds * 2 / (activeTimingPoint.msPerBeat / 1000)).toInt()

        if (beatIndex < 0) {
            return
        }
        if (beatIndex == lastBeatIndex) {
            return
        }
        lastBeatIndex = beatIndex

        val beatInBar = beatIndex % activeTimingPoint.timeSignature

        // 每隔8小节在第4拍kick+finish
        if (beatIndex % (8 * activeTimingPoint.timeSignature) == 0) {
            play(kickSound)
            if (beatIndex > 0) {
                play(finishSound)
            }
            return
        }
        // 每小节第4拍kick
        if (beatInBar % 4 == 0) {
            play(kickSound)
            return
        }
        // 每小节第2拍clap
        if (beatInBar % 4 == 2) {
            play(clapSound)
            return
        }
        // 每小节奇数拍hat
        play(hatSound)
    }

    fun setVolume(volume: Float) {
        this.volume = volume
    }

    private fun play(sound: Sample?) {
        sound?.getChannel()?.apply {
            volume = this@Metronome.volume
            play()
        }
    }
}
