package com.osudroid.game.objects

/**
 * Which objects can be hit, as osu!lazer's `IHitPolicy`: asked by each object as it judges itself, from the
 * [com.osudroid.game.GameplayContext] it's made with.
 */
fun interface IHitPolicy {

    /**
     * Whether [obj] can be hit now.
     */
    fun isHittable(obj: GameObject): Boolean

    companion object {

        /**
         * Every object can be hit whenever, as the UI tests play them.
         */
        val Always = IHitPolicy { true }
    }
}

/**
 * Objects are hit in the order they start, as osu!lazer's `StartTimeOrderedHitPolicy` (osu!stable's notelock): an
 * object can be hit once every object alive before it was judged. Computed on demand, from the objects alive at the
 * time, so an object judged in an update unlocks the next one in the same update, as objects judge themselves in the
 * order they start.
 *
 * @param alive The objects alive, in the order they start.
 * @param removesSliderLock Whether sliders and spinners stop locking the objects after them once their start is
 * hit (a spinner at once), as multiplayer allows.
 */
class StartTimeOrderedHitPolicy(
    private val alive: List<GameObject>,
    private val removesSliderLock: () -> Boolean
) : IHitPolicy {

    override fun isHittable(obj: GameObject): Boolean {
        val removesSliderLock = removesSliderLock()

        for (i in alive.indices) {
            val other = alive[i]

            if (other === obj) {
                return true
            }

            if (!other.isJudged() && !(removesSliderLock && unlocksOnStart(other))) {
                return false
            }
        }

        // Not alive: its lifetime didn't start or ended.
        return false
    }

    private fun unlocksOnStart(obj: GameObject) = obj is GameplaySpinner || (obj is GameplaySlider && obj.startHit)
}
