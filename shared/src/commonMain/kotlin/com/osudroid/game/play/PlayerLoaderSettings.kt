package com.osudroid.game.play

import com.osudroid.resources.Res
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.SkinSounds
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.horizontalPadding
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.settings.SettingKey
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.SeekBar
import com.reco1l.verktex.ui.form.FormControl
import com.reco1l.verktex.ui.icon
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.moveToX
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformSequence
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The settings beside the [PlayerLoader]: the beatmap's offset, the volumes and how the background shows, in one
 * compact panel of three sections, as osu!lazer's player loader settings. It stays faded until touched.
 */
internal class PlayerLoaderSettings(private val host: Host, offset: Int) : ScrollableContainer() {

    /**
     * What the panel needs of the loader it's in.
     */
    interface Host {
        /** Whether gameplay is starting, after which the background's brightness is the player's. */
        val isStarting: Boolean

        /** The attempt's player, once it's made, whose video and storyboard reload as their settings change. */
        val player: Player?

        /** Called on every input over the panel. */
        fun onTouched()

        /** Called as the offset changes, in milliseconds. */
        fun onOffsetChanged(offset: Int)

        /** Called as the music volume changes, from 0 to 1. */
        fun onMusicVolumeChanged(volume: Float)

        /** Called as the background brightness is dragged, from 0 to 1, or with null once it's let go. */
        fun onBrightnessPreview(brightness: Float?)
    }

    // Whether the panel was touched recently, it's faded otherwise.
    private var idleSince = 0f

    /**
     * The offset's control, whose value is the beatmap's offset.
     */
    val offsetControl = OffsetControl(offset)


    init {
        width = 340f.dip
        height = wrap()
        maxHeight = fill()
        anchor = Anchor.CenterRight
        origin = Anchor.CenterRight
        scrollAxes = Axis.Y
        alpha = IDLE_ALPHA

        linearContainer {
            width = fill()
            orientation = Orientation.Vertical
            spacing = themed { gap.xs }
            padding = themed { Padding(gap.sm) }
            radius = themed { CornerRadius(radius.lg) }
            background = Background.Color(themed { palette.surface.alpha(0.85f) })

            sectionHeader(FAIcon.Music, "Beatmap")
            +offsetControl

            divider()
            sectionHeader(FAIcon.VolumeHigh, "Audio")

            slider(Res.string.opt_bgm_volume_title, OsuSettings.MusicVolume) { host.onMusicVolumeChanged(it / 100f) }.apply {
                valueFormatter = { "${it.roundToInt()}%" }
            }

            slider(Res.string.opt_sound_volume_title, OsuSettings.SoundVolume).apply {
                valueFormatter = { "${it.roundToInt()}%" }
                // Heard once let go, the setting already applies to every sample.
                control.onStopDragging = { SkinSounds.getDefault("menuhit")?.play() }
            }

            divider()
            sectionHeader(FAIcon.Image, "Visual")

            slider(Res.string.opt_bgbrightness_title, OsuSettings.BackgroundBrightness) {
                // The video and the storyboard aren't shown while the background is too dark to see them, so
                // they're reloaded.
                host.player?.reloadVideo()
                host.player?.reloadStoryboard()
                host.onBrightnessPreview(it / 100f)
            }.apply {
                control.onStopDragging = { host.onBrightnessPreview(null) }
                valueFormatter = { "${it.roundToInt()}%" }
            }

            slider(Res.string.opt_bgblur_title, Settings[OsuSettings.BackgroundBlur].toFloat(), OsuSettings.BackgroundBlur.default.toFloat()) {
                Settings[OsuSettings.BackgroundBlur] = it.roundToInt()
            }.apply {
                valueFormatter = { "${it.roundToInt()}%" }
            }

            linearContainer {
                width = fill()
                spacing = themed { gap.xs }
                padding = themed { Padding(gap.sm, gap.xs) }

                toggleChip("Video", OsuSettings.EnableVideo) { host.player?.reloadVideo() }
                toggleChip("Storyboard", OsuSettings.EnableStoryboard) { host.player?.reloadStoryboard() }
                toggleChip("Scoreboard", OsuSettings.ShowScoreboard) {}
            }
        }
    }

    /**
     * Slides the panel in from the right, after the loader's content starts rising.
     */
    fun playEntrance() {
        clearTransforms()
        translationX = 24f.dip
        transformSequence(0.1f) {
            moveToX(0f, 0.55f, Easing.OutCubic)
        }
    }

    /**
     * Keeps the panel opaque, as if it was just touched.
     */
    fun wake() {
        alpha = 1f
        idleSince = 0f
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        wake()
        host.onTouched()
        return super.onInputEvent(event)
    }

    override fun onUpdate(clock: FrameClock) {
        idleSince += clock.elapsedFrameTime

        if (alpha > IDLE_ALPHA && idleSince > idleTimeout) {
            alpha = (alpha - clock.elapsedFrameTime * 1.5f).coerceAtLeast(IDLE_ALPHA)
        }

        super.onUpdate(clock)
    }

    /**
     * How long the panel stays opaque after it's touched, in seconds.
     */
    var idleTimeout = 2f


    private fun LinearContainer.sectionHeader(icon: Int, title: String) {
        linearContainer {
            spacing = themed { gap.sm }
            padding = themed { Padding(gap.sm, gap.xs) }

            icon {
                iconCode = icon
                iconSize = themed { typography.caption.size }
                color = themed { palette.contentMuted }
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
            }
            text {
                text = title.uppercase()
                fontSettings = themed { typography.caption }
                color = themed { palette.contentMuted }
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
            }
        }
    }

    private fun LinearContainer.slider(label: CharSequence, setting: SettingKey<Float>, onChanged: (Float) -> Unit = {}) =
        slider(label, Settings[setting], setting.default) {
            Settings[setting] = it
            onChanged(it)
        }

    private fun LinearContainer.slider(label: CharSequence, value: Float, default: Float, onChanged: (Float) -> Unit) =
        CompactSlider(value).apply {
            this.label = label
            defaultValue = default
            onValueChanged = onChanged
        }.also { +it }

    private fun LinearContainer.divider() {
        box {
            width = fill()
            height = 1f.dip
            color = themed { palette.divider }
        }
    }

    // A setting switched on and off by a button, solid while it's on.
    private fun LinearContainer.toggleChip(title: String, setting: SettingKey<Boolean>, onChanged: () -> Unit) {
        textButton {
            width = fill()
            density = Button.Density.Small
            // A third of the panel, too narrow for the padding of a button and the longest label.
            padding = horizontalPadding(4f.dip)
            text = title

            fun update() {
                variant = if (Settings[setting]) Button.Variant.Solid else Button.Variant.Surface
            }
            update()

            onActionUp = {
                SkinSounds["click-short-confirm"]?.play()
                Settings[setting] = !Settings[setting]
                update()
                onChanged()
            }
        }
    }


    /**
     * The beatmap's offset: a slider, and steps of 1 and 5 milliseconds on both sides of its value. 
     */
    inner class OffsetControl(offset: Int) : FormControl<Float, SeekBar>(offset.toFloat()) {

        override val control = SeekBar(offset.toFloat()).apply {
            width = fill()
            height = SLIDER_HEIGHT.dip
            min = -250f
            max = 250f
            step = 1f
        }

        override val isDefault
            get() = abs(value - defaultValue) < 1e-6f

        override val valueText = Text().apply {
            width = 56f.dip
            alignment = Anchor.Center
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            color = themed { palette.accent }
            fontSettings = themed { typography.caption }
        }

        init {
            orientation = Orientation.Vertical
            padding = themed { Padding(gap.sm, gap.xs) }
            defaultValue = 0f
            label = Res.string.opt_category_offset
            valueFormatter = { formatOffset(it.roundToInt()) }

            // The label and the steps, without the reset button the steps leave no room for.
            showResetButton = false
            linearContainer {
                width = fill()
                spacing = themed { gap.sm }

                +labelText

                linearContainer {
                    anchor = Anchor.CenterRight
                    origin = Anchor.CenterRight
                    padding = themed { Padding(gap.xs) }
                    radius = themed { CornerRadius(radius.lg) }
                    background = Background.Color(themed { palette.inset.alpha(0.6f) })

                    stepButton(-5)
                    stepButton(-1)
                    +valueText
                    stepButton(1)
                    stepButton(5)
                }
            }
            +control

            onValueChanged = { host.onOffsetChanged(it.roundToInt()) }
        }

        private fun Container.stepButton(step: Int) = iconButton {
            density = Button.Density.Small
            variant = Button.Variant.Ghost
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            icon = when {
                step <= -5 -> FAIcon.AnglesLeft
                step < 0 -> FAIcon.AngleLeft
                step >= 5 -> FAIcon.AnglesRight
                else -> FAIcon.AngleRight
            }
            onActionUp = { value += step }
        }
    }


    /**
     * A slider of a value from 0 to 100 on one line: its label, the slider and its value.
     */
    private class CompactSlider(initialValue: Float) : FormControl<Float, SeekBar>(initialValue) {

        override val control = SeekBar(initialValue).apply {
            width = fill()
            height = SLIDER_HEIGHT.dip
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            min = 0f
            max = 100f
            step = 1f
        }

        override val isDefault
            get() = abs(value - defaultValue) < 1e-6f

        override val valueText = Text().apply {
            width = 44f.dip
            alignment = Anchor.CenterRight
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            color = themed { palette.accent }
            fontSettings = themed { typography.caption }
        }

        init {
            padding = themed { Padding(gap.sm, gap.xs) }
            showResetButton = false
            labelText.width = LABEL_WIDTH.dip
            labelText.height = wrap()
            labelText.anchor = Anchor.CenterLeft
            labelText.origin = Anchor.CenterLeft
            labelText.wrapText = true

            +labelText
            +control
            +valueText
        }
    }


    companion object {
        private const val IDLE_ALPHA = 0.5f
        private const val SLIDER_HEIGHT = 22f
        private const val LABEL_WIDTH = 104f

        // The offset with its sign, a positive one being later.
        fun formatOffset(offset: Int) = when {
            offset > 0 -> "+$offset ms"
            offset < 0 -> "−${-offset} ms"
            else -> "0 ms"
        }
    }
}
