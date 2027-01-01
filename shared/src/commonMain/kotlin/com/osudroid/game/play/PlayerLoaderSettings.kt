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
import com.reco1l.verktex.data.extendIntoSafeArea
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.HoverEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button.Density
import com.reco1l.verktex.ui.Card
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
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
 * The settings of the [PlayerLoader], filling it: an accordion at its right, a card for each [Section], all
 * collapsed at first and expanded one at a time. A press anywhere else, or back, collapses it. What's under it takes
 * every other press. It stays faded until touched.
 */
internal class PlayerLoaderSettings(private val host: Host, offset: Int) : Container() {

    /**
     * The settings, by what they're about.
     */
    enum class Section(val title: CharSequence, val icon: Int) {
        Offset(Res.string.opt_category_offset, FAIcon.Stopwatch),
        Audio("Audio", FAIcon.VolumeHigh),
        Visual("Visual", FAIcon.Image)
    }

    /**
     * What the settings need of the loader it's in.
     */
    interface Host {
        /** Whether gameplay is starting, after which the background's brightness is the player's. */
        val isStarting: Boolean

        /** The attempt's player, once it's made, whose video and storyboard reload as their settings change. */
        val player: Player?

        /** Called while they're used: on every input over them, and on each frame while a section is expanded. */
        fun onTouched()

        /** Called as the offset changes, in milliseconds. */
        fun onOffsetChanged(offset: Int)

        /** Called as the music volume changes, from 0 to 1. */
        fun onMusicVolumeChanged(volume: Float)

        /** Called as the background brightness is dragged, from 0 to 1, or with null once it's let go. */
        fun onBrightnessPreview(brightness: Float?)
    }

    // How long ago it was touched, in seconds. It fades once it's longer than idleTimeout.
    private var idleSince = 0f

    /**
     * How long it stays opaque after it's touched, in seconds.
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


    /**
     * The card of each section.
     */
    val cards: Map<Section, Card>

    /**
     * The section expanded, null for none.
     */
    var openSection: Section? = null
        private set

    private val column = LinearContainer().apply {
        width = fill()
        orientation = Orientation.Vertical
        spacing = 8f.dip
    }


    init {
        width = fill()
        height = fill()
        // Up to the edges of the loader, where a press collapses them too.
        padding = Padding(16f.dip).extendIntoSafeArea()
        alpha = IDLE_ALPHA

        cards = mapOf(
            Section.Offset to card(Section.Offset) {
                +offsetSlider

                linearContainer {
                    width = fill()
                    spacing = 8f.dip

                    for (step in OFFSET_STEPS) {
                        offsetSteps[step] = textButton {
                            // As wide as each other.
                            width = fill()
                            text = abs(step).toString()
                            density = Density.Small
                            leadingIcon = faSolidIcon(if (step >= 0) FAIcon.Plus else FAIcon.Minus)
                            onActionUp = { offsetSlider.value += step }
                        }
                    }
                }
            },

            Section.Audio to card(Section.Audio) {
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
            },

            Section.Visual to card(Section.Visual) {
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
        )

        cards.values.forEach { column += it }

        +ScrollableContainer().apply {
            width = 360f.dip
            maxWidth = fill()
            height = fill()
            anchor = Anchor.TopRight
            origin = Anchor.TopRight
            scrollAxes = Axis.Y
            +column
        }
    }

    private fun card(section: Section, content: LinearContainer.() -> Unit) = Card().apply {
        width = fill()
        title = section.title
        titleIcon = faSolidIcon(section.icon)
        isCollapsible = true
        content(content)
        collapse(animated = false)

        onExpandStatusChange = { isExpanded ->
            if (isExpanded) {
                close()
                openSection = section
            } else if (openSection == section) {
                openSection = null
            }
        }
    }


    /**
     * Collapses the section expanded, if any.
     */
    fun close() {
        openSection?.let { cards.getValue(it).collapse() }
    }


    override fun onInputEvent(event: InputEvent): Boolean {
        if (event is KeyboardEvent && event.isBackPress && openSection != null) {
            close()
            return true
        }

        val isOver = when (event) {
            is PointerEvent -> isOver(event.x, event.y)
            is HoverEvent -> isOver(event.x, event.y)
            else -> false
        }

        if (isOver) {
            alpha = 1f
            idleSince = 0f
            host.onTouched()
        } else if (event is PointerEvent && event.action == PointerEvent.Action.Down && openSection != null) {
            close()
            return true
        }
        // The cards take the presses nothing in them does, e.g. on a label, which would collapse them otherwise.
        return super.onInputEvent(event) || isOver && event is PointerEvent && event.action == PointerEvent.Action.Down
    }

    private fun isOver(sceneX: Float, sceneY: Float) = column.containsScenePoint(sceneX, sceneY)

    override fun onUpdate(clock: FrameClock) {
        // The play waits for it to be collapsed.
        if (openSection != null) {
            host.onTouched()
        }

        idleSince += clock.elapsedFrameTime

        if (alpha > IDLE_ALPHA && idleSince > idleTimeout) {
            alpha = (alpha - clock.elapsedFrameTime * 1.5f).coerceAtLeast(IDLE_ALPHA)
        }

        super.onUpdate(clock)
    }


    private companion object {
        const val IDLE_ALPHA = 0.5f

        val OFFSET_STEPS = intArrayOf(-5, -1, 1, 5)
    }
}
