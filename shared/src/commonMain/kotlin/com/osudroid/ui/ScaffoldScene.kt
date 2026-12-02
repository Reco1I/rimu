package com.osudroid.ui

import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.extendIntoSafeArea
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.themed


open class ScaffoldScene : Scene() {

    private val content = Container()
    private val topBarSlot = Container()
    private val bottomBarSlot = Container()

    private var topBar: Container? = null
    private var bottomBar: Container? = null


    init {
        background = Background.Color(themed { palette.inset.alpha(0.75f) })

        linearContainer {
            width = fill()
            height = fill()
            orientation = LinearContainer.Orientation.Vertical

            +topBarSlot.apply {
                width = fill()
            }

            +content.apply {
                width = fill()
                height = fill()
                padding = Padding(16f.px).extendIntoSafeArea()
                clipping = ClipMode.Bounds
            }

            +bottomBarSlot.apply {
                width = fill()
            }
        }
    }


    fun content(block: Container.() -> Unit) {
        content.block()
    }


    private fun initializeTopBar() {
        if (topBar != null) return

        val container = Container().apply {
            padding = Padding(16f.px).extendIntoSafeArea()
            width = fill()
            background = Background.Color(themed { palette.inset.alpha(0.5f) })
            border = Border(1f.dip, top = Color4.Transparent, bottom = Color4.White.alpha(0.15f))
        }
        topBarSlot += container
        topBar = container
    }

    private fun initializeBottomBar() {
        if (bottomBar != null) return

        val container = Container().apply {
            padding = Padding(16f.px).extendIntoSafeArea()
            width = fill()
            background = Background.Color(themed { palette.inset.alpha(0.5f) })
            border = Border(1f.dip, bottom = Color4.Transparent, top = Color4.White.alpha(0.15f))
        }
        bottomBarSlot += container
        bottomBar = container
    }


    fun topBar(block: Container.() -> Unit) {
        initializeTopBar()
        topBar?.block()
    }

    fun bottomBar(block: Container.() -> Unit) {
        initializeBottomBar()
        bottomBar?.block()
    }

}