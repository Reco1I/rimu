package com.osudroid.game.objects

import com.osudroid.ui.v2.game.FollowPointPool
import com.osudroid.ui.v2.game.SliderTickPool

/**
 * What the objects of a play are made of, reused from one object to the next and from one attempt to the next: the
 * pieces of the hit objects, the follow points and the slider ticks. A play ([com.osudroid.game.Gameplay]) has its
 * own, made for the skin textures of [skinRevision], and drops them as it's left.
 */
class GameplayPools(
    /**
     * The revision of the skin textures the pieces are built with: pools of another one are made again.
     */
    val skinRevision: Int
) {
    val pieces = PiecePool()
    val followPoints = FollowPointPool()
    val sliderTicks = SliderTickPool()

    /**
     * Fills the pools with what a play has alive at once, given by [sizes], keeping what they already have.
     *
     * @param approachCircleStyle The style of the approach circles of the play's objects.
     */
    fun preload(sizes: PoolSizes, approachCircleStyle: ObjectAppearance.ApproachCircleStyle) {
        pieces.preload(sizes, approachCircleStyle)
        followPoints.fill(sizes.followPoints + MARGIN)
        sliderTicks.fill(sizes.sliderTicks + MARGIN)
    }

    /**
     * What had to be created while playing, for the log.
     */
    fun missSummary() =
        pieces.missSummary() + ", follow points: " + followPoints.misses + ", slider ticks: " + sliderTicks.misses

    private companion object {
        const val MARGIN = 4
    }
}
