package com.osudroid.ui.scenes.setup

import com.osudroid.OsuGameHost
import com.osudroid.library.OsuDroidImport
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.scenes.ScaffoldScene
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.shape.Circle
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformSequence

/**
 * The setup guide, as osu!lazer's first-run setup: a page at a time, it tells the player that rimu!
 * is in early development and walks them through the language, importing osu!droid's beatmaps and
 * skins (when its folder is on the device), getting beatmaps and the audio.
 *
 * It's shown once, after the menu's intro on the first run ([showIfFirstRun]); closing it at any
 * page counts as having seen it. The settings open it again (General → Setup).
 *
 * @param initialPage The index of the page shown first.
 * @param showsOsuDroidPage Whether the guide has the page importing osu!droid's beatmaps and skins, by default
 * when osu!droid's folder is on the device, or when that can't be told without access to the storage.
 * @param showsCrashReports Whether the first page has the setting to send crash reports, by default where the host can.
 */
class SetupGuide(
    initialPage: Int = 0,
    showsOsuDroidPage: Boolean = !OsuGameHost.current.canSeeSharedFolders || OsuDroidImport.isFolderPresent(),
    showsCrashReports: Boolean = OsuGameHost.current.canReportCrashes,
) : ScaffoldScene() {

    private val pages: List<SetupPage> = buildList {
        add(EarlyDevelopmentPage(showsCrashReports))
        add(LanguagePage())
        if (showsOsuDroidPage) {
            add(OsuDroidPage())
        }
        add(BeatmapsPage(offersOsuDroidImport = !showsOsuDroidPage))
        add(AudioPage())
    }

    private var pageIndex = initialPage.coerceIn(pages.indices)

    private lateinit var stepText: Text
    private lateinit var scroll: ScrollableContainer
    private lateinit var pageSlot: Container
    private lateinit var backButton: TextButton
    private lateinit var nextButton: TextButton
    private lateinit var dots: List<Circle>


    init {
        topBar {
            linearContainer {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                orientation = Orientation.Vertical

                text {
                    text = "Setup guide"
                    color = themed { palette.accent }
                    fontSettings = themed { typography.h3 }
                }

                stepText = text {
                    color = themed { palette.accent }
                    alpha = 0.6f
                    fontSettings = themed { typography.caption }
                }
            }

            textButton {
                anchor = Anchor.CenterRight
                origin = Anchor.CenterRight
                text = "Close"
                leadingIcon = faSolidIcon(FAIcon.Xmark)
                variant = Button.Variant.Ghost
                onActionUp = { close() }
            }
        }

        body {
            scroll = scrollableContainer {
                width = fill()
                height = fill()
                scrollAxes = Axis.Y

                pageSlot = container {
                    anchor = Anchor.TopCenter
                    origin = Anchor.TopCenter
                    width = fill()
                    maxWidth = 640f.dip
                    padding = themed { Padding(gap.lg) }
                }
            }
        }

        bottomBar {
            backButton = textButton {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                text = "Back"
                leadingIcon = faSolidIcon(FAIcon.ArrowLeft)
                onActionUp = { showPage(pageIndex - 1) }
            }

            linearContainer {
                anchor = Anchor.Center
                origin = Anchor.Center
                orientation = Orientation.Horizontal
                spacing = 8f.dip

                dots = pages.map {
                    Circle().apply {
                        width = 8f.dip
                        height = 8f.dip
                        color = themed { palette.accent }
                    }.also { +it }
                }
            }

            nextButton = textButton {
                anchor = Anchor.CenterRight
                origin = Anchor.CenterRight
                variant = Button.Variant.Solid
                onActionUp = { if (pageIndex == pages.lastIndex) close() else showPage(pageIndex + 1) }
            }
        }

        attachPage(pageIndex)
    }


    // Back goes back a page, and closes the guide from the first one, once no component consumed it.
    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event is KeyboardEvent && event.isBackPress) {
            if (pageIndex > 0) showPage(pageIndex - 1) else close()
            return true
        }
        return false
    }

    override fun onEnter() {
        super.onEnter()

        // Over the beatmap's background, as bright as in the menu.
        BeatmapBackground.fadeBrightness(1f)

        // Entrance: the top bar slides down, the page rises and the bottom bar slides up.
        listOf(topBar to -20f, body to 32f, bottomBar to 20f).forEachIndexed { i, (part, offset) ->
            part ?: return@forEachIndexed
            part.clearTransforms()
            part.alpha = 0f
            part.translationY = offset.dip
            part.transformSequence(i * 0.05f) {
                fadeIn(0.4f, Easing.OutCubic)
                translateToY(0f, 0.55f, Easing.OutCubic)
            }
        }

        pages[pageIndex].onShown()
    }


    /**
     * Shows the page at [index], sliding it in from the side it comes from.
     */
    fun showPage(index: Int) {
        if (index !in pages.indices || index == pageIndex) {
            return
        }

        val direction = if (index > pageIndex) 1f else -1f
        pageIndex = index
        attachPage(index)

        val page = pages[index]
        page.alpha = 0f
        page.translationX = (direction * 64f).dip
        page.transformSequence {
            fadeIn(0.3f, Easing.OutQuint)
            translateToX(0f, 0.4f, Easing.OutQuint)
        }

        page.onShown()
    }

    // Puts the page at [index] in place of the one shown and updates the bars for it.
    private fun attachPage(index: Int) {
        val page = pages[index]

        pageSlot.clearChildren()
        pageSlot += page
        scroll.scrollY = 0f

        stepText.text = "${index + 1} / ${pages.size} · ${page.title}"
        backButton.isVisible = index > 0
        nextButton.text = if (index == pages.lastIndex) "Finish" else "Next"
        nextButton.trailingIcon = faSolidIcon(if (index == pages.lastIndex) FAIcon.Check else FAIcon.ArrowRight)

        dots.forEachIndexed { i, dot -> dot.alpha = if (i == index) 1f else 0.3f }
    }

    /**
     * Closes the guide, which then isn't shown again by itself.
     */
    fun close() {
        Settings[OsuSettings.SetupGuideShown] = true
        Verktex.withTreeLock {
            if (Verktex.scene == this) {
                Verktex.popScene()
            }
        }
    }


    companion object {

        /**
         * Shows the guide above the current scene if it was never shown.
         */
        fun showIfFirstRun() {
            if (Settings[OsuSettings.SetupGuideShown]) {
                return
            }

            Verktex.withTreeLock { Verktex.pushScene(SetupGuide()) }
        }
    }
}
