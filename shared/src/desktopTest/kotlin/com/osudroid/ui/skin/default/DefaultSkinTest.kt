package com.osudroid.ui.skin.default

import com.osudroid.game.rules.ShownJudgement
import com.osudroid.ui.skin.SkinComponent
import com.reco1l.verktex.data.Dimension
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultSkinTest {

    @Test
    fun `it provides every component`() {
        for (component in listOf(
            SkinComponent.HitCircle, SkinComponent.SliderHeadCircle, SkinComponent.SliderTailCircle,
            SkinComponent.ApproachCircle, SkinComponent.TraceableApproachCircle, SkinComponent.Judgement(ShownJudgement.Great),
            SkinComponent.SliderBody, SkinComponent.SliderBall, SkinComponent.FollowCircle, SkinComponent.ReverseArrow,
            SkinComponent.SliderTick, SkinComponent.Spinner, SkinComponent.FollowPoint, SkinComponent.Cursor,
            SkinComponent.CursorTrail, SkinComponent.HealthBar, SkinComponent.HitLighting,
        )) {
            assertTrue("$component", DefaultSkin.provides(component))
        }
    }

    @Test
    fun `the approach circle has the size of the approachcircle texture`() {
        val piece = DefaultApproachCircle()

        assertEquals(SkinDimensions.APPROACH_CIRCLE.width, (piece.width as Dimension.Fixed).toPixels(), 0f)
        assertEquals(SkinDimensions.APPROACH_CIRCLE.height, (piece.height as Dimension.Fixed).toPixels(), 0f)
    }
}
