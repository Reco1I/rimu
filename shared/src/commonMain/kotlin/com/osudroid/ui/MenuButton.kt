package com.osudroid.ui

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.text.buildSpannedText
import com.reco1l.verktex.ui.themed
import kotlin.math.abs

/**
 * A big button of a menu, its [icon] before its [title]: the main menu's and the gameplay menus'.
 */
class MenuButton(icon: Int, title: String) : TextButton() {

    init {
        width = 256f.dip
        height = wrap()
        radius = CornerRadius(10.4f.dip)
        background = Background.Color(themed { palette.buttonBackgroundSurface.alpha(0.6f) })
        density = Density.Large
        padding = Padding(24f.dip)

        textComponent.alignment = Anchor.CenterLeft
        spannedText = buildSpannedText {
            size(20f.dip) { icon(icon) }
            space(16f.dip)
            +title
        }
    }

}


/**
 * A column whose items lean away from the vertical center of [center] the farther they are from it,
 * [shear] at [shearDistance] away: to the left, or to the right with a negative [shear].
 */
class CarrouselLinearContainer(private val center: Component) : LinearContainer() {

    var shear: Dimension.Fixed = 32f.dip

    var shearDistance: Dimension.Fixed = 128f.dip

    override fun onUpdate(clock: FrameClock) {
        val centerHalfHeight = center.bounds.height / 2f
        val shearDistance = shearDistance.toPixels()

        // Before the first layout the center has no size yet.
        if (centerHalfHeight <= 0f || shearDistance <= 0f) {
            super.onUpdate(clock)
            return
        }

        val centerY = center.toSceneSpace(0f, centerHalfHeight).y
        val shear = shear.toPixels()

        forEach { component ->
            val componentMiddleY = component.toSceneSpace(0f, component.bounds.height / 2f).y

            val percentageDistance = (componentMiddleY - centerY) / shearDistance

            component.translationX = (-shear * abs(percentageDistance)).px
        }

        super.onUpdate(clock)
    }

}
