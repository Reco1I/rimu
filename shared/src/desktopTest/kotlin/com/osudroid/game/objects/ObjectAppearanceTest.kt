package com.osudroid.game.objects

import com.osudroid.mods.implementations.ModApproachDifferent
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.mods.implementations.ModTraceable
import com.osudroid.mods.implementations.ModWithVisibilityAdjustment
import com.osudroid.mods.ModHashMap
import com.osudroid.GameMode
import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.hitobjects.HitCircle
import com.osudroid.game.GameplayContext
import com.reco1l.verktex.data.Vec2
import com.osudroid.mods.Mod
import com.reco1l.verktex.math.Easing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectAppearanceTest {

    private val first = HitCircle(0.0, Vec2(0f), true, 0)
    private val second = HitCircle(1000.0, Vec2(0f), true, 0)

    private fun context(mod: Mod, increaseFirstObjectVisibility: Boolean = false): GameplayContext {
        if (mod is ModWithVisibilityAdjustment) {
            mod.applyToBeatmap(Beatmap(GameMode.Droid).apply {
                hitObjects.add(first)
                hitObjects.add(second)
            })
        }
        return GameplayContext(
            mods = ModHashMap().apply { put(mod) },
            increaseFirstObjectVisibility = increaseFirstObjectVisibility
        )
    }

    @Test
    fun `Objects look as they are without mods`() {
        val appearance = GameplayContext().appearanceOf(first)

        assertTrue(appearance.isCircleVisible)
        assertTrue(appearance.isApproachCircleVisible)
        assertEquals(ObjectAppearance.ApproachCircleStyle.Normal, appearance.approachCircleStyle)
        assertNull(appearance.approachCircleScale)
        assertNull(appearance.fadeOutDurationMultiplier)
        assertTrue(appearance.showsHitExplosions)
    }

    @Test
    fun `Hidden hides the approach circles and fades the objects out`() {
        val appearance = context(ModHidden()).appearanceOf(first)

        assertFalse(appearance.isApproachCircleVisible)
        assertTrue(appearance.isCircleVisible)
        assertEquals(ModHidden.FADE_OUT_DURATION_MULTIPLIER.toFloat(), appearance.fadeOutDurationMultiplier)
        assertFalse(appearance.showsHitExplosions)
    }

    @Test
    fun `Hidden keeps the first approach circle when the first object stays visible`() {
        val context = context(ModHidden(), increaseFirstObjectVisibility = true)

        assertTrue(context.appearanceOf(first).isApproachCircleVisible)
        assertFalse(context.appearanceOf(second).isApproachCircleVisible)
        // The objects fade out all the same.
        assertTrue(context.appearanceOf(first).fadesOut)
    }

    @Test
    fun `Hidden only fading the approach circles leaves the objects`() {
        val appearance = context(ModHidden().apply { onlyFadeApproachCircles = true }).appearanceOf(second)

        assertFalse(appearance.isApproachCircleVisible)
        assertFalse(appearance.fadesOut)
        assertTrue(appearance.showsHitExplosions)
    }

    @Test
    fun `Traceable hides the circles but the first one's when it stays visible`() {
        val context = context(ModTraceable(), increaseFirstObjectVisibility = true)

        assertTrue(context.appearanceOf(first).isCircleVisible)
        assertFalse(context.appearanceOf(second).isCircleVisible)
        assertEquals(ObjectAppearance.ApproachCircleStyle.Traceable, context.appearanceOf(second).approachCircleStyle)
        assertFalse(context.appearanceOf(second).showsHitExplosions)
        assertTrue(context.appearanceOf(second).isApproachCircleVisible)
    }

    @Test
    fun `Approach Different sizes and eases the approach circles`() {
        val mod = ModApproachDifferent().apply {
            scale = 5f
            style = ModApproachDifferent.AnimationStyle.Accelerate1
        }
        val appearance = context(mod).appearanceOf(first)

        assertEquals(5f, appearance.approachCircleScale)
        assertEquals(Easing.InQuad, appearance.approachEasing)
    }
}
