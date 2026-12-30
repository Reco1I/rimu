package com.osudroid.skinning

import com.osudroid.beatmaps.sections.BeatmapColor
import com.osudroid.skinning.config.OsuSkin
import com.reco1l.verktex.data.Color4

/**
 * The combo colors a beatmap of these colors is shown with: its own, unless it has none or the skin overrides them.
 */
fun BeatmapColor.resolveComboColors(): List<Color4> =
    if (OsuSkin.current.comboColors.forceOverride || comboColors.isEmpty()) OsuSkin.current.comboColors.resolved
    else comboColors.map { it.color }

/**
 * The color of the borders of its sliders: the skin's, otherwise the beatmap's, otherwise the beatmap skin's.
 */
fun BeatmapColor.resolveSliderBorderColor(): Color4 =
    OsuSkin.current.slider.borderColor ?: sliderBorderColor ?: BeatmapSkinManager.getInstance().sliderColor
