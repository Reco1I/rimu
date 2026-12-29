package com.osudroid.ui.scenes.setup

import com.osudroid.ui.scenes.calibration.CalibrationScene
import com.osudroid.OsuGame
import com.osudroid.resources.Res
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.SkinSounds
import com.osudroid.ui.scenes.settings.FloatPreferenceSlider
import com.osudroid.ui.scenes.settings.IntPreferenceSlider
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.form.FormSeekBar

/**
 * The volumes and the audio offset, with the offset's calibration, as the settings' (Audio).
 */
class AudioPage : SetupPage() {

    override val title = "Audio"

    private val offsetSlider: IntPreferenceSlider


    init {
        heading("Sound and timing")
        paragraph("Set the volumes to your liking, then make sure the circles are in time with the music.")

        +FloatPreferenceSlider(OsuSettings.MusicVolume).apply {
            setUp("setupMusicVolume", Res.string.opt_bgm_volume_title, 0f, 100f, 0.1f) { formatString("%.1f%%", it) }
            onValueChanged = { OsuGame.music.volume = it / 100f }
        }

        +FloatPreferenceSlider(OsuSettings.SoundVolume).apply {
            setUp("setupSoundVolume", Res.string.opt_sound_volume_title, 0f, 100f, 0.1f) { formatString("%.1f%%", it) }
            // The sound of the menu's logo, which skins can't silence.
            onValueChanged = { SkinSounds.getDefault("menuhit")?.play() }
        }

        subheading(Res.string.opt_category_offset)
        paragraph(
            "The offset moves the hit objects against the music. Headphones and speakers add their own " +
                "delay, Bluetooth ones most: tap along to the calibration's metronome to measure it."
        )

        offsetSlider = IntPreferenceSlider(OsuSettings.Offset).apply {
            setUp("setupOffset", Res.string.opt_offset_title, -750f, 750f, 1f) { "${it.toInt()}ms" }
        }
        +offsetSlider

        actionButton(Res.string.opt_offset_calibration_title, FAIcon.Stopwatch) {
            CalibrationScene(offsetMin = -750, offsetMax = 750).show()
        }
    }


    // The calibration may have changed the offset.
    override fun onShown() {
        offsetSlider.value = Settings[OsuSettings.Offset].toFloat()
    }

    private fun FormSeekBar.setUp(key: String, label: CharSequence, min: Float, max: Float, step: Float, format: (Float) -> String) {
        width = fill()
        this.key = key
        this.label = label
        // The maximum first: the range starts at 0..1 and a minimum above it is rejected.
        control.max = max
        control.min = min
        control.step = step
        if (step < 1f) {
            control.precision = 1
        }
        valueFormatter = format
    }
}
