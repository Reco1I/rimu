package com.osudroid.ui.game.overlays

import com.osudroid.game.play.Player
import com.osudroid.resources.Res
import com.osudroid.skinning.SkinSounds
import com.osudroid.ui.CarrouselLinearContainer
import com.osudroid.ui.MenuButton
import com.osudroid.ui.ModsIndicator
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.coverParentPadding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.math.toFixed
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.gridContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformSequence
import kotlin.math.max

/**
 * A menu shown on top of the frozen gameplay, as osu!lazer's `GameplayMenuOverlay`: [PauseOverlay] and [FailOverlay].
 * Laid out as the main menu: the play so far at the left (its beatmap, mods, score and progress) and big buttons at
 * the right, in a column leaning as a wheel. Each menu adds its own buttons first ([addLeadingItems]), then Retry and
 * Quit, which every menu has, then its last ones ([addTrailingItems]). It takes the presses, none reaching the
 * gameplay below while it's shown.
 *
 * @param title What the menu says of the play, over its information.
 * @param icon The icon of the [title].
 */
sealed class GameplayMenuOverlay(protected val player: Player, title: CharSequence, icon: Int) : Container() {

    private val dim: Box

    private val info: LinearContainer

    private val buttonsScroll: ScrollableContainer

    private lateinit var buttons: CarrouselLinearContainer

    private lateinit var scoreText: Text
    private lateinit var accuracyText: Text
    private lateinit var comboText: Text
    private lateinit var missesText: Text
    private lateinit var progressText: Text
    private lateinit var progressFill: Box


    init {
        width = fill()
        height = fill()
        // Over the safe area too, which the dim covers and the content stays out of.
        padding = coverParentPadding()

        dim = box {
            width = fill()
            height = fill()
            color = Colors.Black
        }

        val content = container {
            width = fill()
            height = fill()
            // The other scenes' margin: with a wider one the safe area looks added twice.
            padding = Padding(16f.dip, 24f.dip).extendIntoSafeArea()
        }

        info = content.linearContainer {
            orientation = LinearContainer.Orientation.Vertical
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            width = 340f.dip
            spacing = 12f.dip

            text {
                text = title
                leadingIcon = faSolidIcon(icon)
                iconSpacing = 12f.dip
                fontSettings = themed { typography.h1 }
                color = themed { palette.accent }
            }

            addBeatmapCard()
            addStatistics()
            addProgress()
        }

        buttonsScroll = content.scrollableContainer {
            scrollAxes = Axis.Y
            showVerticalIndicator = false
            anchor = Anchor.CenterRight
            origin = Anchor.CenterRight
        }

        buttonsScroll += CarrouselLinearContainer(buttonsScroll).apply {
            orientation = LinearContainer.Orientation.Vertical
            spacing = 4.6f.dip
            padding = Padding(32f.dip, 96f.dip)
            // Leaning right, as a wheel at the right edge.
            shear = (-32f).dip
            buttons = this
        }

        @Suppress("LeakingThis")
        addLeadingItems()

        addItem(FAIcon.RotateRight, Res.string.gameplay_menu_retry) {
            SkinSounds["failsound"]?.stop()
            SkinSounds["menuhit"]?.play()
            player.loader.retry()
        }

        @Suppress("LeakingThis")
        addTrailingItems()

        addItem(FAIcon.ArrowRightFromBracket, Res.string.gameplay_menu_quit) {
            SkinSounds["menuback"]?.play()
            player.loader.quit()
        }
    }


    private fun Container.addBeatmapCard() = linearContainer {
        val beatmapInfo = player.loaded.beatmapInfo

        orientation = LinearContainer.Orientation.Vertical
        width = fill()
        spacing = 2f.dip
        padding = Padding(16f.dip, 12f.dip)
        radius = themed { CornerRadius(radius.lg) }
        background = Background.Color(themed { palette.surface.alpha(0.82f) })

        text {
            text = beatmapInfo.titleText
            fontSettings = themed { typography.h3 }
            color = themed { palette.accent }
        }

        text {
            text = beatmapInfo.artistText
            fontSettings = themed { typography.body }
            color = themed { palette.accent }
            alpha = 0.8f
        }

        text {
            text = "[${beatmapInfo.version}] " + Res.string.gameplay_menu_mapped_by.format(beatmapInfo.creator)
            fontSettings = themed { typography.caption }
            color = themed { palette.accent }
            alpha = 0.65f
        }

        val mods = player.loaded.mods.values
        if (mods.isNotEmpty()) {
            +ModsIndicator().apply {
                this.mods = mods
                iconSize = 24f.dip
                spacing = (-4f).px
                padding = Padding(top = 6f.dip)
            }
        }
    }

    private fun Container.addStatistics() = gridContainer {
        width = fill()
        columns = 2
        columnSpacing = 8f.dip
        rowSpacing = 8f.dip

        scoreText = statistic(Res.string.gameplay_menu_score)
        accuracyText = statistic(Res.string.gameplay_menu_accuracy)
        comboText = statistic(Res.string.gameplay_menu_max_combo)
        missesText = statistic(Res.string.gameplay_menu_misses)
    }

    // A value under its label, sharing the row's width with the others; returns the value's text.
    private fun Container.statistic(label: CharSequence): Text {
        lateinit var value: Text

        linearContainer {
            orientation = LinearContainer.Orientation.Vertical
            width = fill()
            spacing = 2f.dip
            padding = Padding(12f.dip, 10f.dip)
            radius = themed { CornerRadius(radius.md) }
            background = Background.Color(themed { palette.surface.alpha(0.82f) })

            text {
                text = label
                fontSettings = themed { typography.smallCaption }
                color = themed { palette.accent }
                alpha = 0.65f
            }

            value = text {
                fontSettings = themed { typography.h3 }
                color = themed { palette.accent }
                wrapText = false
            }
        }
        return value
    }

    private fun Container.addProgress() = linearContainer {
        orientation = LinearContainer.Orientation.Vertical
        width = fill()
        spacing = 6f.dip
        padding = Padding(16f.dip, 12f.dip)
        radius = themed { CornerRadius(radius.lg) }
        background = Background.Color(themed { palette.surface.alpha(0.82f) })

        progressText = text {
            fontSettings = themed { typography.caption }
            color = themed { palette.accent }
            alpha = 0.8f
        }

        container {
            width = fill()
            height = 6f.dip
            radius = CornerRadius(3f.dip)
            background = Background.Color(Color4.White.alpha(0.08f))

            progressFill = box {
                width = fill(0f)
                height = fill()
                radius = CornerRadius(3f.dip)
                color = themed { palette.accent }
            }
        }
    }


    /**
     * Adds the buttons of this menu shown above Retry, with [addItem]. Called as the menu is made.
     */
    protected abstract fun addLeadingItems()

    /**
     * Adds the buttons of this menu shown between Retry and Quit, with [addItem]. Called as the menu is made.
     */
    protected open fun addTrailingItems() = Unit

    /**
     * Adds a button, its [icon] before its [title], calling [onClick] when pressed.
     */
    protected fun addItem(icon: Int, title: CharSequence, onClick: () -> Unit): MenuButton =
        MenuButton(icon, title.toString()).apply {
            onActionUp = { onClick() }
            buttons += this
        }

    /**
     * Shows the menu, with the play as it is now.
     */
    fun show() {
        updateInformation()

        Verktex.addOverlay(this)

        dim.alpha = 0f
        dim.fadeTo(0.7f, 0.3f, Easing.OutQuad)

        info.alpha = 0f
        info.translationX = (-48f).dip
        info.transformSequence {
            fadeIn(0.4f, Easing.OutCubic)
            translateToX(0f, 0.55f, Easing.OutCubic)
        }

        buttonsScroll.translationX = 64f.dip
        buttonsScroll.transformSequence {
            translateToX(0f, 0.55f, Easing.OutCubic)
        }

        // The buttons come in one after another; their own translation is the wheel's.
        var index = 0
        buttons.forEach { button ->
            button.alpha = 0f
            button.transformSequence(index++ * 0.05f) {
                fadeIn(0.4f, Easing.OutCubic)
            }
        }
    }

    fun hide() {
        Verktex.removeOverlay(this)
    }

    private fun updateInformation() {
        val score = player.scoreProcessor

        scoreText.text = formatString("%,d", score.totalScore.value)
        accuracyText.text = (score.accuracy.value * 100f).toFixed(2) + "%"
        comboText.text = "${score.highestCombo.value}x"
        missesText.text = score.misses.value.toString()

        val start = player.firstObjectStartTime
        val end = player.lastObjectEndTime
        val elapsed = (player.elapsedTime - start).coerceIn(0f, max(0f, end - start))
        val length = max(0f, end - start)

        progressText.text = "${formatTime(elapsed)} / ${formatTime(length)}"
        progressFill.width = fill(if (length > 0f) elapsed / length else 0f)
    }

    override fun onUpdate(clock: FrameClock) {
        if (Verktex.scene != player) {
            hide()
            return
        }

        super.onUpdate(clock)
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        super.onInputEvent(event)

        // The gameplay below must not receive anything while paused.
        return event is PointerEvent
    }


    private companion object {

        // Seconds as m:ss.
        fun formatTime(seconds: Float): String {
            val total = seconds.toInt()
            val remainder = total % 60
            return "${total / 60}:${if (remainder < 10) "0" else ""}$remainder"
        }
    }
}
