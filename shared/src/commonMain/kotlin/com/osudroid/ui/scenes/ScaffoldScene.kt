package com.osudroid.ui.scenes

import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.themed


open class ScaffoldScene : Scene() {

    private val topBarSlot = Container()
    private val bottomBarSlot = Container()

    val body = Container()

    var topBar: Container? = null
        private set

    var bottomBar: Container? = null
        private set


    init {
        background = Background.Color(themed { palette.inset.alpha(0.75f) })

        linearContainer {
            width = fill()
            height = fill()
            orientation = LinearContainer.Orientation.Vertical

            +topBarSlot.apply {
                width = fill()
            }

            +body.apply {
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


    fun body(block: Container.() -> Unit) {
        body.block()
    }


    private fun initializeBar(): Container {
        return Container().apply {
            padding = Padding(16f.px).extendIntoSafeArea()
            width = fill()
            background = Background.Color(themed { palette.inset.alpha(0.5f) })
        }
    }

    private fun initializeTopBar() {
        if (topBar != null) return

        val container = initializeBar().apply {
            border = Border(1f.dip, bottom = themed { palette.accent.alpha(0.15f) })
        }
        topBarSlot += container
        topBar = container
    }

    private fun initializeBottomBar() {
        if (bottomBar != null) return

        val container = initializeBar().apply {
            border = Border(1f.dip, top = themed { palette.accent.alpha(0.15f) })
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