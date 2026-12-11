package com.osudroid.game.objects

/**
 * Which objects can be hit, as osu!lazer's `IHitPolicy`: asked by each object as it judges itself, from the
 * [com.osudroid.game.GameplayContext] it's made with.
 */
interface IHitPolicy {

    /**
     * Whether [obj] can be hit by a press at [time], in seconds since the start of the beatmap.
     */
    fun isHittable(obj: GameObject, time: Double): Boolean

    /**
     * Called as [obj]'s circle (a slider's head) is hit, before its result is given.
     */
    fun handleHit(obj: GameObject) = Unit

    companion object {

        /**
         * Every object can be hit whenever, as the UI tests play them.
         */
        val Always = object : IHitPolicy {
            override fun isHittable(obj: GameObject, time: Double) = true
        }
    }
}

/**
 * osu!lazer's `StartTimeOrderedHitPolicy`, its note lock: only hit circles and slider heads block the objects after
 * them, and only until they're judged or their start time passes. Sliders past their head and spinners never block,
 * there's no slider nor spinner lock. Hitting a circle or a slider's head misses the circles and slider heads before it
 * that weren't judged.
 *
 * Computed on demand from the objects alive at the time, so an object judged in an update unlocks the next one in the
 * same update, as objects judge themselves in the order they start.
 *
 * @param alive The objects alive, in the order they start.
 */
class StartTimeOrderedHitPolicy(private val alive: List<GameObject>) : IHitPolicy {

    override fun isHittable(obj: GameObject, time: Double): Boolean {
        // The last object before it that can block it.
        var blocking: GameObject? = null

        for (i in alive.indices) {
            val other = alive[i]

            if (other === obj) {
                // Hits at the very start time of the blocking object are allowed, for simultaneous objects.
                return blocking == null || blocking.startHit || time >= blocking.hitTime
            }

            if (canBlock(other)) {
                blocking = other
            }
        }

        // Not alive: its lifetime didn't start or ended.
        return false
    }

    override fun handleHit(obj: GameObject) {
        if (!canBlock(obj)) {
            return
        }

        for (i in alive.indices) {
            val other = alive[i]

            if (other === obj) {
                return
            }

            if (canBlock(other) && !other.startHit) {
                other.missForcefully()
            }
        }
    }

    // Whether [obj] can block the objects after it: a hit circle, or a slider by its head.
    private fun canBlock(obj: GameObject) = obj is GameplayHitCircle || obj is GameplaySlider
}
