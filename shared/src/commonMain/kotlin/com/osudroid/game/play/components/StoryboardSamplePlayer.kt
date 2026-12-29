package com.osudroid.game.play.components

import com.osudroid.storyboard.Storyboard
import com.osudroid.storyboard.StoryboardResources
import com.osudroid.storyboard.StoryboardSample
import com.reco1l.verktex.audio.SampleChannel

/**
 * Plays the samples of a storyboard as the gameplay clock passes them, as osu!lazer's `DrawableStoryboardSample`: a
 * sample plays when the time crosses its start going forward, unless it's more than [ALLOWABLE_LATE_START]
 * milliseconds late (a seek far past it, or a fast-forward, which plays nothing), and stops when the time goes back
 * before it or the play pauses.
 */
class StoryboardSamplePlayer(storyboard: Storyboard, private val resources: StoryboardResources) {

    // The samples, by their start.
    private val samples: List<StoryboardSample> = storyboard.allLayers
        .flatMap { layer -> layer.elements.filterIsInstance<StoryboardSample>() }
        .sortedBy { it.startTime }

    // The channels playing, with the start of their sample.
    private val playing = ArrayList<Pair<Double, SampleChannel>>()

    // The time of the last update, in milliseconds, NaN before the first.
    private var lastTime = Double.NaN

    // The index of the first sample after the last update's time.
    private var nextIndex = 0

    val isEmpty: Boolean
        get() = samples.isEmpty()

    /**
     * Plays the samples crossed since the last update, as the clock is at [time] seconds. While [isFastForwarding],
     * none is played.
     */
    fun update(time: Float, isFastForwarding: Boolean) {
        val now = time * 1000.0
        val last = lastTime
        lastTime = now

        if (last.isNaN() || now < last) {
            // Back in time: what starts after the time stops, and the next sample is found again.
            stopPlayingAfter(now)
            nextIndex = firstIndexAfter(now)
            return
        }

        while (nextIndex < samples.size && samples[nextIndex].startTime <= now) {
            val sample = samples[nextIndex++]

            if (isFastForwarding || now - sample.startTime >= ALLOWABLE_LATE_START) {
                continue
            }

            val channel = resources.sample(sample.path)?.getChannel() ?: continue
            channel.volume = sample.volume / 100f
            channel.play()
            playing += sample.startTime to channel
        }

        playing.removeAll { (_, channel) -> !channel.isPlaying }
    }

    /**
     * Stops every sample playing, as the play pauses or ends: they aren't played again from where they were.
     */
    fun stop() {
        for ((_, channel) in playing) {
            channel.stop()
        }
        playing.clear()
    }

    /**
     * Starts over, as the attempt does: the next update finds its place again.
     */
    fun reset() {
        stop()
        lastTime = Double.NaN
        nextIndex = 0
    }

    private fun stopPlayingAfter(time: Double) {
        playing.removeAll { (start, channel) ->
            (start > time).also { if (it) channel.stop() }
        }
    }

    private fun firstIndexAfter(time: Double): Int {
        var index = 0
        while (index < samples.size && samples[index].startTime <= time) {
            index++
        }
        return index
    }

    private companion object {
        const val ALLOWABLE_LATE_START = 100.0
    }
}
