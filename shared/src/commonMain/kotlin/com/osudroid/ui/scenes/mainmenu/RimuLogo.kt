package com.osudroid.ui.scenes.mainmenu

import com.reco1l.verktex.data.Colors
import com.osudroid.OsuGame
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.fonts.Font
import com.reco1l.verktex.math.ColorInterpolation
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.math.interpolateFloat
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.TextEffect
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformSequence
import kotlin.math.max

/**
 * The game's name where the menu's logo is: a text tinted by the theme's accent with a thin
 * outline, and a glow under it that pulses with the music's beats, brighter through kiai sections.
 *
 * It also grows a little with the music's loudness and kicks on each beat, more through kiai.
 *
 * The glow is a text of its own under the one shown: [Text.effectsAlpha] fades every effect of a
 * text, the outline would pulse with it.
 */
class RimuLogo(withEffects: Boolean = true) : Container() {

    /**
     * Whether the glow follows the music. Without it, it fades out.
     */
    var playEffects = withEffects


    private val glow = logoText().apply {
        effectsAlpha = if (withEffects) IDLE_GLOW else 0f
    }

    private val label = logoText().apply {
        color = themed { ColorInterpolation.colorAt(MENU_TINT, Colors.White, palette.accent, 0f, 1f) }
    }


    // The logo kicks on each beat, and grows a little with the music's loudness, each in a
    // container of its own so the scale the menu animates on the logo itself is kept.
    private val beatContainer = Container().apply { scaleOrigin = Anchor.Center }
    private val amplitudeContainer = Container().apply { scaleOrigin = Anchor.Center }

    private var lastBeat = -1


    init {
        +beatContainer.apply {
            +amplitudeContainer.apply {
                +glow
                +label
            }
        }
        updateEffects()
    }


    private fun logoText() = Text().apply {
        text = "rimu!"
        fontFamily = BuiltIn.Fonts.Fredoka
        fontWeight = Font.Weight.Bold
        fontSize = 96f.dip
        color = Colors.White
        wrapText = false

        // The effects are drawn past the glyphs, the padding keeps them inside the bounds.
        padding = Padding(GLOW_RADIUS)
    }

    private fun updateEffects() {
        val accent = Verktex.theme.palette.accent
        glow.effects = listOf(TextEffect.Glow(accent.alpha(1f), GLOW_RADIUS, 1.5f))
        label.effects = listOf(TextEffect.Outline(Verktex.theme.palette.contentSubtle.alpha(0.35f), OUTLINE_WIDTH))
    }

    override fun onThemeChanged() {
        super.onThemeChanged()
        updateEffects()
    }

    override fun onUpdate(clock: FrameClock) {
        val target = when {
            !playEffects -> 0f
            !OsuGame.music.isPlaying || RythimManager.beatLength <= 0.0 -> IDLE_GLOW

            else -> {
                // Brightest on the beat, dimming until the next one.
                val progress = (RythimManager.beatElapsed / RythimManager.beatLength).toFloat().coerceIn(0f, 1f)
                val low = if (RythimManager.isKiai) KIAI_LOW_GLOW else LOW_GLOW
                val falloff = 1f - progress
                low + (1f - low) * falloff * falloff
            }
        }

        // Smoothed so the jump on each beat is a quick flash rather than a cut.
        glow.effectsAlpha = clock.interpolateFloat(if (playEffects) 0.05f else 0.4f, glow.effectsAlpha, target)

        updatePulse(clock)

        super.onUpdate(clock)
    }


    // A slight growth past a loudness, damped, and a kick on each beat: felt more than seen.
    private fun updatePulse(clock: FrameClock) {
        val isPlaying = playEffects && OsuGame.music.isPlaying && RythimManager.beatLength > 0.0
        val kiaiFactor = if (RythimManager.isKiai) KIAI_PULSE_FACTOR else 1f

        val amplitudeScale = if (!isPlaying) 1f else
            1f + max(0f, RythimManager.amplitude - AMPLITUDE_CUTOFF) * AMPLITUDE_GROWTH * kiaiFactor
        amplitudeContainer.scale = clock.interpolateFloat(0.1f, amplitudeContainer.scale, amplitudeScale)

        val beat = RythimManager.barIndex * 64 + RythimManager.beatIndex
        if (beat == lastBeat) {
            return
        }
        lastBeat = beat

        if (isPlaying) {
            val beatSeconds = RythimManager.beatLength.toFloat() / 1000f
            beatContainer.transformSequence {
                scaleTo(1f + BEAT_KICK * kiaiFactor, BEAT_IN_DURATION, Easing.OutQuad)
                then()
                scaleTo(1f, beatSeconds * 2f, Easing.OutQuint)
            }
        }
    }


    private companion object {
        val GLOW_RADIUS = 24f.dip
        val OUTLINE_WIDTH = 1.5f.dip


        const val IDLE_GLOW = 0.5f
        const val LOW_GLOW = 0.35f
        const val KIAI_LOW_GLOW = 0.6f

        // The loudness above which the logo grows, and how much it grows at the loudest.
        const val AMPLITUDE_CUTOFF = 0.4f
        const val AMPLITUDE_GROWTH = 0.04f

        // The scale added on each beat, and the time to reach it.
        const val BEAT_KICK = 0.01f
        const val BEAT_IN_DURATION = 0.06f

        const val KIAI_PULSE_FACTOR = 1.5f
    }
}

/**
 * How far the menu's logo and effects (the spectrums, the side flashes and the star fountains) go
 * from white to the theme's accent: tinted, not coloured.
 */
internal const val MENU_TINT = 0.25f
