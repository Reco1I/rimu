package com.osudroid.game.samples

import com.osudroid.beatmaps.hitobjects.BankHitSampleInfo
import com.osudroid.beatmaps.hitobjects.HitSampleInfo
import com.osudroid.skinning.SkinSounds
import com.osudroid.utils.IPoolable
import com.osudroid.utils.SynchronizedPool
import com.reco1l.verktex.audio.Sample
import com.reco1l.verktex.audio.SampleChannel
import kotlin.math.max
import com.osudroid.skinning.config.OsuSkin
import kotlin.jvm.JvmStatic

/**
 * A wrapper for [HitSampleInfo]s to allow for additional gameplay-specific information to be stored.
 */
class GameplayHitSampleInfo : IGameplayHitSampleInfo, IPoolable {
    override var isRecycled = false

    /**
     * The time at which this [GameplayHitSampleInfo] should be played, in seconds.
     *
     * Used when this [GameplayHitSampleInfo] is played in sequence (see [GameplaySequenceHitSampleInfo]).
     */
    var time = 0.0

    override var frequency = 1f
        set(value) {
            field = value

            channel?.pitch = value
        }

    override var isLooping = false
        set(value) {
            field = value

            channel?.looping = value
        }

    override var volume = 1f
        set(value) {
            field = value

            channel?.volume = getFinalVolume(value)
        }

    private var sampleInfo: HitSampleInfo? = null
    private var sample: Sample? = null

    // The play of the sample, which follows the frequency, volume and looping set while it plays.
    private var channel: SampleChannel? = null

    override val isInitialized
        get() = sampleInfo != null

    /**
     * The sample it plays, null before it's initialized.
     */
    val hitSampleInfo: HitSampleInfo?
        get() = sampleInfo

    /**
     * Initializes this [GameplayHitSampleInfo].
     *
     * @param sampleInfo The [HitSampleInfo] to use this [GameplayHitSampleInfo] with.
     */
    fun init(sampleInfo: HitSampleInfo) {
        reset()

        this.sampleInfo = sampleInfo

        for (i in sampleInfo.lookupNames.indices) {
            val name = sampleInfo.lookupNames[i]
            val sample =
                if (sampleInfo.useBeatmapSample) SkinSounds.getBeatmapOrNull(name)
                else SkinSounds.getOrNull(name)

            if (sample != null) {
                this.sample = sample
                break
            }
        }
    }

    override fun play() {
        if (!OsuSkin.current.utils.layeredHitSounds && (sampleInfo as? BankHitSampleInfo)?.isLayered == true) {
            return
        }

        val sample = sample ?: return

        // A loop never plays twice at once.
        if (isLooping) {
            channel?.stop()
        }

        channel = sample.getChannel().also {
            it.pitch = frequency
            it.looping = isLooping
            it.volume = getFinalVolume(volume)
            it.play()
        }
    }

    override fun stop() {
        channel?.stop()
    }

    override fun reset() {
        // Nothing stops a loop once it's let go.
        if (isLooping) {
            channel?.stop()
        }
        channel = null
        sample = null

        time = 0.0
        frequency = 1f
        volume = 1f
        isLooping = false
        sampleInfo = null
    }

    /**
     * Releases this [GameplayHitSampleInfo] back to the pool.
     */
    fun release() {
        reset()

        pool.release(this)
    }

    private fun getFinalVolume(volume: Float) = volume * max(0.05f, sampleInfo!!.volume / 100f)

    companion object {
        private val pool = SynchronizedPool<GameplayHitSampleInfo>(25).apply { release(GameplayHitSampleInfo()) }

        /**
         * Obtains a [GameplayHitSampleInfo] from the pool or creates a new one if the pool is empty.
         */
        @JvmStatic
        fun obtain() = pool.acquire() ?: GameplayHitSampleInfo()
    }
}