package com.osudroid.beatmaps

import com.osudroid.GameMode
import com.osudroid.beatmaps.hitobjects.HitCircle
import com.reco1l.verktex.data.Vec2

sealed class PlayableBeatmapTest {
    protected fun createBasePlayableBeatmap(mode: GameMode) = Beatmap(mode).apply {
        hitObjects.add(HitCircle(1000.0, Vec2(256f, 192f), true, 0))
        hitObjects.add(HitCircle(2000.0, Vec2(320f, 192f), true, 0))
        hitObjects.add(HitCircle(3000.0, Vec2(384f, 192f), true, 0))

        for (obj in hitObjects.objects) {
            obj.applyDefaults(controlPoints, difficulty, mode)
            obj.applySamples(controlPoints)
        }
    }
}