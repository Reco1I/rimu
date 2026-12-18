package com.osudroid.game.play

import com.osudroid.resources.Res
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.SkinSounds
import com.osudroid.ui.scenes.settings.FloatPreferenceSlider
import com.osudroid.ui.scenes.settings.IntPreferenceSlider
import com.osudroid.ui.scenes.settings.PreferenceCheckbox
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button.Density
import com.reco1l.verktex.ui.Card
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.card
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.textButton
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The settings beside the [PlayerLoader]: the beatmap's offset, the volumes and how the background shows, in
 * collapsible cards, Beatmap, Audio and Visual. It stays faded until touched.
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

    // How long ago the panel was touched, in seconds. It fades once it's longer than idleTimeout.
    private var idleSince = 0f

    /**
     * How long the panel stays opaque after it's touched, in seconds.
     */
    var idleTimeout = 2f

    /**
     * The offset's slider, whose value is the beatmap's offset.
     */
    val offsetSlider = FormSeekBar(offset.toFloat()).apply {
        label = Res.string.opt_category_offset
        control.min = -250f
        control.max = 250f
        defaultValue = offset.toFloat()
        valueFormatter = { "${it.roundToInt()}ms" }
        onValueChanged = { host.onOffsetChanged(it.roundToInt()) }
    }

    /**
     * The buttons stepping the offset, by their step.
     */
    val offsetSteps = mutableMapOf<Int, TextButton>()


    init {
        width = wrap()
        height = fill()
        maxWidth = fill(0.35f)
        // Wide enough for a slider's label, reset button and value on one line, which 35% of a small screen isn't.
        minWidth = 340f.dip
        anchor = Anchor.TopRight
        origin = Anchor.TopRight
        scrollAxes = Axis.Y
        alpha = IDLE_ALPHA

        linearContainer {
            width = fill()
            orientation = Orientation.Vertical
            spacing = 16f.dip

            section("Beatmap", 0) {
                +offsetSlider

                linearContainer {
                    anchor = Anchor.TopCenter
                    origin = Anchor.TopCenter
                    spacing = 12f.dip
                    padding = Padding(8f.dip)

                    for (step in OFFSET_STEPS) {
                        offsetSteps[step] = textButton {
                            text = abs(step).toString()
                            density = Density.Small
                            leadingIcon = faSolidIcon(if (step >= 0) FAIcon.Plus else FAIcon.Minus)
                            onActionUp = { offsetSlider.value += step }
                        }
                    }
                }
            }

            section("Audio", 1) {
                +FloatPreferenceSlider(OsuSettings.MusicVolume).apply {
                    label = Res.string.opt_bgm_volume_title
                    control.min = 0f
                    control.max = 100f
                    control.step = 1f
                    valueFormatter = { "${it.roundToInt()}%" }
                    onValueChanged = { host.onMusicVolumeChanged(it / 100f) }
                }

                +FloatPreferenceSlider(OsuSettings.SoundVolume).apply {
                    label = Res.string.opt_sound_volume_title
                    control.min = 0f
                    control.max = 100f
                    control.step = 1f
                    valueFormatter = { "${it.roundToInt()}%" }
                    // Heard once let go, the setting already applies to every sample.
                    control.onStopDragging = { SkinSounds.getDefault("menuhit")?.play() }
                }
            }

            section("Visual", 2) {
                +FloatPreferenceSlider(OsuSettings.BackgroundDim).apply {
                    label = Res.string.opt_bgdim_title
                    control.min = 0f
                    control.max = 100f
                    control.step = 0.1f
                    control.precision = 1
                    control.onStopDragging = { host.onBrightnessPreview(null) }
                    valueFormatter = { formatString("%.1f%%", it) }
                    onValueChanged = {
                        // The video and the storyboard aren't shown while the background is too dark to see them, so
                        // they're reloaded.
                        host.player?.reloadVideo()
                        host.player?.reloadStoryboard()
                        host.onBrightnessPreview(1f - it / 100f)
                    }
                }

                +IntPreferenceSlider(OsuSettings.BackgroundBlur).apply {
                    label = Res.string.opt_bgblur_title
                    control.min = 0f
                    control.max = 100f
                    control.step = 1f
                    valueFormatter = { "${it.roundToInt()}%" }
                }

                +PreferenceCheckbox(OsuSettings.EnableVideo).apply {
                    label = Res.string.opt_video_title
                    onValueChanged = { host.player?.reloadVideo() }
                }

                +PreferenceCheckbox(OsuSettings.EnableStoryboard).apply {
                    label = Res.string.opt_enableStoryboard_title
                    onValueChanged = { host.player?.reloadStoryboard() }
                }

                +PreferenceCheckbox(OsuSettings.ShowScoreboard).apply {
                    label = Res.string.opt_show_scoreboard_title
                }
            }
        }
    }

    // A collapsible card, which stays collapsed for the next plays once collapsed.
    private fun LinearContainer.section(title: String, index: Int, content: LinearContainer.() -> Unit): Card = card {
        width = fill()
        this.title = title
        isCollapsible = true

        this.content.apply(content)

        onExpandStatusChange = { collapsedSections[index] = !it }

        if (collapsedSections[index]) {
            collapse()
        }
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        alpha = 1f
        idleSince = 0f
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


    companion object {
        private const val IDLE_ALPHA = 0.5f

        private val OFFSET_STEPS = intArrayOf(-5, -1, 1, 5)

        // Which cards were collapsed, by their order, kept for the next plays.
        private val collapsedSections = BooleanArray(3)
    }
}
