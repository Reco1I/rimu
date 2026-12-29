package com.osudroid.mods.implementations

import com.osudroid.GameMode
import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.hitobjects.HitCircle
import com.osudroid.beatmaps.hitobjects.Spinner
import com.reco1l.verktex.data.Vec2
import org.junit.Assert
import org.junit.Test

class ModTraceableTest {
    @Test
    fun `Test first adjustable object`() {
        val beatmap = Beatmap(GameMode.Standard).apply {
            hitObjects.add(Spinner(0.0, 500.0, true))
            hitObjects.add(HitCircle(1000.0, Vec2(0f), true, 0))
        }

        val traceable = ModTraceable().apply { applyToBeatmap(beatmap) }

        Assert.assertTrue(traceable.firstObject is HitCircle)
    }
}