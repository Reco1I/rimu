package com.osudroid.ui.hud.editor

import com.reco1l.verktex.ui.themed
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.resources.Res.string
import com.osudroid.ui.FadingEdges
import com.osudroid.ui.hud.GameplayState
import com.osudroid.ui.hud.HUDElement
import com.osudroid.ui.hud.HUDElements
import com.osudroid.ui.hud.IGameplayEvents
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.Modal
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.GridContainer
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.text.Text

/**
 * The HUD editor's element picker: a fullscreen grid with a live preview of every kind of element, the one picked is
 * added to the HUD and selected ([HUDEditorOverlay.addElement]). The previews are made as it's shown and dropped once
 * it's hidden, and play the gameplay events the HUD gets meanwhile.
 */
class HUDElementPicker(private val editor: HUDEditorOverlay) : Modal(), IGameplayEvents {

    /**
     * The previews shown, empty while hidden.
     */
    val previews = mutableListOf<HUDElementPreview>()

    /**
     * The button that closes the picker without picking anything.
     */
    val closeButton = IconButton().apply {
        icon = FAIcon.Xmark
        variant = Button.Variant.Ghost
        anchor = Anchor.CenterRight
        origin = Anchor.CenterRight
        onActionUp = { hide() }
    }

    private val grid = GridContainer().apply {
        width = fill()
        minColumnWidth = 220f.dip
        columnSpacing = 12f.dip
        rowSpacing = 12f.dip
        padding = Padding(16f.dip)
    }

    private val elements = mutableListOf<HUDElement>()

    init {
        detachOnHide = true

        card.width = fill()
        card.height = fill()
        card.padding = Padding(8f.dip)

        card += LinearContainer().apply {
            width = fill()
            height = fill()
            orientation = LinearContainer.Orientation.Vertical

            +Container().apply {
                width = fill()
                padding = Padding(horizontal = 12f.dip, vertical = 4f.dip)

                +Text().apply {
                    color = themed { palette.accent }
                    anchor = Anchor.CenterLeft
                    origin = Anchor.CenterLeft
                    fontSize = 20f.dip
                    text = string.hudEditor_picker_title
                }
                +closeButton
            }

            +ScrollableContainer().apply {
                width = fill()
                height = fill()
                scrollAxes = Axis.Y
                fadingEdge = FadingEdges.Vertical
                clipping = ClipMode.Bounds
                +grid
            }
        }
    }

    override fun onShow() {
        val game = editor.hud.game

        for (entry in HUDElements.entries) {
            val element = entry.create(game).also { it.bindTo(game) }
            elements += element

            val preview = HUDElementPreview(element) {
                hide()
                editor.addElement(entry.name)
            }
            previews += preview
            grid += preview
        }
    }

    override fun onHidden() {
        grid.clearChildren()
        previews.clear()
        elements.clear()
        super.onHidden()
    }


    //region Gameplay events

    override fun onBreakStateChange(isBreak: Boolean) = elements.forEach { it.onBreakStateChange(isBreak) }

    override fun onGameplayUpdate(game: GameplayState, secondsElapsed: Float) = elements.forEach { it.onGameplayUpdate(game, secondsElapsed) }

    override fun onGameplayTouchDown(time: Float) = elements.forEach { it.onGameplayTouchDown(time) }

    override fun onHitObjectLifetimeStart(obj: HitObject) = elements.forEach { it.onHitObjectLifetimeStart(obj) }

    override fun onSeek() = elements.forEach { it.onSeek() }

    //endregion
}
