package com.osudroid.game.session

import com.osudroid.game.objects.GameObject

/**
 * The hit objects of an attempt alive in its playfield, from their spawn until their judgement and its effects end:
 * judged in the order they were spawned, the one that can be hit being the first not yet judged.
 */
class ActiveObjects {
    private val objects = ArrayList<GameObject>()
    private val expired = ArrayList<GameObject>()

    // By identity: GameObject doesn't override equals or hashCode.
    private val processedExpired: MutableSet<GameObject> = HashSet()

    // The object that can be hit, the first not yet judged.
    private var judgeable: GameObject? = null

    /**
     * Whether every object alive got its final judgement, the ones left only showing their effects.
     */
    val areAllJudged: Boolean
        get() {
            for (i in objects.indices) {
                if (!objects[i].hasFinalJudgement()) {
                    return false
                }
            }
            return true
        }

    /**
     * Makes room for [capacity] objects alive at once, and empties the list, as an attempt starts.
     */
    fun reset(capacity: Int) {
        clear()
        objects.ensureCapacity(capacity)
        expired.ensureCapacity(capacity)
    }

    fun add(obj: GameObject) {
        objects.add(obj)
    }

    /**
     * Whether [obj] is the object that can be hit.
     */
    fun isHittable(obj: GameObject?): Boolean = obj === judgeable

    /**
     * Updates the judgement of the objects at [time], in seconds, and finds the ones that expired, removed in the next
     * [removeExpired].
     *
     * @param removeSliderLock Whether the next object can be hit as soon as the one before is, as multiplayer allows.
     */
    fun update(deltaTime: Float, time: Float, removeSliderLock: Boolean) {
        judgeable = findJudgeable(0)

        for (i in 0 until objects.size) {
            val obj = objects[i]
            obj.updateJudgement(deltaTime)

            // The next object can be hit once this one is judged, or hit in remove slider lock mode.
            if (isHittable(obj) && (obj.isJudged() || (removeSliderLock && obj.startHit))) {
                judgeable = findJudgeable(i + 1)
            }

            if (time >= obj.lifetimeEnd) {
                expired.add(obj)
            }
        }
    }

    /**
     * Takes the objects that expired in the last [update] out of the playfield.
     */
    fun removeExpired() {
        processedExpired.clear()

        if (expired.isEmpty()) {
            return
        }

        expire(expired)
        objects.removeAll(expired)
        expired.clear()
    }

    /**
     * Takes every object out of the playfield, as a seek does.
     */
    fun expireAll() {
        expire(objects)
        expire(expired)
        clear()
    }

    /**
     * Calls [action] with the id of each object not judged yet.
     */
    inline fun forEachUnjudged(action: (id: Int) -> Unit) {
        forEach { if (!it.hasFinalJudgement()) action(it.id) }
    }

    inline fun forEach(action: (GameObject) -> Unit) {
        for (i in 0 until size) {
            action(get(i))
        }
    }

    @PublishedApi
    internal val size: Int
        get() = objects.size

    @PublishedApi
    internal fun get(index: Int): GameObject = objects[index]

    fun playLoopingSamples() = forEach { it.playLoopingSamples() }

    fun stopLoopingSamples() = forEach { it.stopLoopingSamples() }

    /**
     * Forgets every object, without taking them out of the playfield.
     */
    fun clear() {
        objects.clear()
        expired.clear()
        processedExpired.clear()
        judgeable = null
    }

    private fun expire(list: List<GameObject>) {
        for (i in list.indices) {
            val obj = list[i]

            if (processedExpired.add(obj)) {
                obj.onExpire()
            }
        }
    }

    private fun findJudgeable(startIndex: Int): GameObject? {
        for (i in startIndex until objects.size) {
            val obj = objects[i]

            if (!obj.isJudged()) {
                return obj
            }
        }
        return null
    }
}
