package com.osudroid.game.objects

import com.osudroid.GameMode
import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.hitobjects.HitCircle
import com.osudroid.game.GameplayContext
import com.osudroid.math.Vector2
import com.osudroid.mods.Mod
import com.osudroid.mods.ModApproachDifferent
import com.osudroid.mods.ModHidden
import com.osudroid.mods.ModTraceable
import com.osudroid.mods.ModWithVisibilityAdjustment
import com.osudroid.utils.ModHashMap
import com.reco1l.verktex.math.Easing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectAppearanceTest {

    private val first = HitCircle(0.0, Vector2(0), true, 0)
    private val second = HitCircle(1000.0, Vector2(0), true, 0)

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
        assertTrue(appearance.showsBursts)
    }

    @Test
    fun `Hidden hides the approach circles and fades the objects out`() {
        val appearance = context(ModHidden()).appearanceOf(first)

        assertFalse(appearance.isApproachCircleVisible)
        assertTrue(appearance.isCircleVisible)
        assertEquals(ModHidden.FADE_OUT_DURATION_MULTIPLIER.toFloat(), appearance.fadeOutDurationMultiplier)
        assertFalse(appearance.showsBursts)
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
        assertTrue(appearance.showsBursts)
    }

    @Test
    fun `Traceable hides the circles but the first one's when it stays visible`() {
        val context = context(ModTraceable(), increaseFirstObjectVisibility = true)

        assertTrue(context.appearanceOf(first).isCircleVisible)
        assertFalse(context.appearanceOf(second).isCircleVisible)
        assertEquals(ObjectAppearance.ApproachCircleStyle.Traceable, context.appearanceOf(second).approachCircleStyle)
        assertFalse(context.appearanceOf(second).showsBursts)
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
