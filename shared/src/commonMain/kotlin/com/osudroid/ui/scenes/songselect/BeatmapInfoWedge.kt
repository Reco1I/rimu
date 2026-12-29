package com.osudroid.ui.scenes.songselect

import com.osudroid.GameMode
import com.osudroid.beatmaps.*
import com.osudroid.beatmaps.hitwindows.DroidHitWindow.Companion.hitWindow300ToOverallDifficulty
import com.osudroid.beatmaps.hitwindows.PreciseDroidHitWindow
import com.osudroid.data.*
import com.osudroid.mods.*
import com.osudroid.ui.BeatmapSetStatusBadges
import com.osudroid.ui.StarRatingBadge
import com.osudroid.utils.ModHashMap
import com.osudroid.utils.applyMods
import com.osudroid.utils.calculateRate
import com.reco1l.verktex.localization.formatString
import kotlin.time.Duration.Companion.milliseconds
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.extendIntoSafeArea
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.Badge
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.LabeledBadge
import com.reco1l.verktex.ui.badge
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.labeledBadge
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.themed
import kotlin.math.roundToInt

class BeatmapInfoWedge(
    /**
     * Returns the mods to show the beatmap with.
     */
    private val mods: () -> ModHashMap
) : Container() {


    private lateinit var titleText: Text
    private lateinit var artistText: Text

    private lateinit var statusBadges: BeatmapSetStatusBadges
    private lateinit var lengthText: Badge
    private lateinit var bpmText: Badge

    private lateinit var arText: LabeledBadge
    private lateinit var csText: LabeledBadge
    private lateinit var odText: LabeledBadge
    private lateinit var hpText: LabeledBadge

    private lateinit var circlesBadge: LabeledBadge
    private lateinit var slidersBadge: LabeledBadge
    private lateinit var spinnersBadge: LabeledBadge

    private lateinit var starsText: StarRatingBadge
    private lateinit var versionText: Text


    init {
        width = fill()
        padding = extendIntoSafeArea()

        // Reaches the edges of the window, the outline of those sides is left outside of it.
        // Skewed around its top, the bottom slides to the left: the right side slants and the left one
        // goes past the edge of the window.
        background = Background.Component(Box().apply {
            translationX = (-2f).px
            translationY = (-2f).px
            alpha = 0.7f
            skewOrigin = Anchor.TopLeft
            skewX = -12f

            color = themed { palette.inset }

            alpha = 0.75f
            radius = CornerRadius(bottomRight = 12f.dip)
            border = themed { Border(2f.px, palette.border) }
        })

        linearContainer {
            width = fill()
            orientation = Orientation.Vertical
            padding = Padding(16f.dip, 12f.dip, 32f.dip, 12f.dip)
            spacing = 6f.dip

            linearContainer {
                orientation = Orientation.Horizontal
                spacing = 10f.px
                width = fill()

                linearContainer {
                    width = fill()
                    orientation = Orientation.Vertical

                    artistText = text {
                        text = "Unknown"
                        fontSettings = themed { typography.h3 }
                        fontSize = themed { typography.body.size }
                        color = themed { palette.contentSecondary }
                    }

                    titleText = text {
                        width = fill()
                        text = "No selected beatmap"
                        fontSettings = themed { typography.h3 }
                        fontSize = themed { typography.body.size }
                        color = themed { palette.accent }
                        clipping = ClipMode.Bounds
                    }

                    versionText = text {
                        text = "Unknown"
                        color = themed { palette.contentSecondary }
                    }
                }
                starsText = StarRatingBadge()
                +starsText
            }

            linearContainer {
                orientation = Orientation.Horizontal
                spacing = 8f.dip

                fun statisticBadge(iconCode: Int) = badge {
                    leadingIcon = faSolidIcon(iconCode)
                    density = Badge.Density.Small
                    background = Background.Color(Color4.Transparent)
                    color = themed { palette.accent }
                }

                lengthText = statisticBadge(FAIcon.Clock).apply { text = "00:00" }
                bpmText = statisticBadge(FAIcon.HeartPulse).apply { text = "0" }

                // Last, so that nothing moves as it shows.
                statusBadges = BeatmapSetStatusBadges()
                +statusBadges
            }

            linearContainer {
                orientation = Orientation.Vertical
                spacing = 4f.dip

                linearContainer {
                    orientation = Orientation.Horizontal
                    spacing = 4f.dip

                    circlesBadge = labeledBadge {
                        label = "Circles"
                        value = "0"
                        density = Badge.Density.Small
                    }
                    slidersBadge = labeledBadge {
                        label = "Sliders"
                        value = "0"
                        density = Badge.Density.Small
                    }
                    spinnersBadge = labeledBadge {
                        label = "Spinners"
                        value = "0"
                        density = Badge.Density.Small
                    }
                }

                linearContainer {
                    orientation = Orientation.Horizontal
                    spacing = 4f.dip

                    arText = labeledBadge {
                        label = "AR"
                        value = "00.0"
                        density = Badge.Density.Small
                    }
                    odText = labeledBadge {
                        label = "OD"
                        value = "00.0"
                        density = Badge.Density.Small
                    }
                    csText = labeledBadge {
                        label = "CS"
                        value = "00.0"
                        density = Badge.Density.Small
                    }
                    hpText = labeledBadge {
                        label = "HP"
                        value = "00.0"
                        density = Badge.Density.Small
                    }
                }
            }
        }
    }


    fun onBeatmapSelected(beatmapInfo: BeatmapInfo?) {
        titleText.text = beatmapInfo?.titleText ?: "No selected beatmap"
        artistText.text = beatmapInfo?.artistText ?: "Unknown"
        versionText.text = beatmapInfo?.version ?: "Unknown"
        circlesBadge.value = beatmapInfo?.hitCircleCount?.toString() ?: "0"
        slidersBadge.value = beatmapInfo?.sliderCount?.toString() ?: "0"
        spinnersBadge.value = beatmapInfo?.spinnerCount?.toString() ?: "0"

        setStatus(null)
        setDifficultyStatistics(beatmapInfo)
    }

    /**
     * Shows the ranked status of the beatmap, or none while it isn't known.
     */
    fun setStatus(status: BeatmapSetStatus?) {
        statusBadges.status = status
    }

    /**
     * Change the displayed difficulty statistics.
     */
    fun setDifficultyStatistics(beatmapInfo: BeatmapInfo?) {

        if (beatmapInfo == null) {
            arText.value = "00.0"
            odText.value = "00.0"
            csText.value = "00.0"
            hpText.value = "00.0"
            bpmText.text = "0"
            lengthText.text = "00:00"
            starsText.rating = 0.0
            return
        }

        val mods = mods()
        val isPreciseMod = ModPrecise::class in mods
        val totalSpeedMultiplier = mods.values.calculateRate(Double.POSITIVE_INFINITY)

        val difficulty = beatmapInfo.getBeatmapDifficulty()

        difficulty.applyMods(GameMode.Droid, mods.values, true)

        if (isPreciseMod) {
            // Special case for OD. The Precise mod changes the hit window and not the OD itself, but we must
            // map the hit window back to the original hit window for the user to understand the difficulty
            // increase of the mod.
            val greatWindow = PreciseDroidHitWindow(difficulty.od).greatWindow
            difficulty.od = hitWindow300ToOverallDifficulty(greatWindow).toFloat()
        }

        // Round to 2 decimal places.
        // Using difficulty circle size is quite inaccurate here as the real circle size changes
        // depending on the height of the running device, but for the sake of comparison across
        // players, we assume the height of the device to be fixed.
        difficulty.difficultyCS = (difficulty.difficultyCS * 100).roundToInt() / 100f
        difficulty.ar = (difficulty.ar * 100).roundToInt() / 100f
        difficulty.od = (difficulty.od * 100).roundToInt() / 100f
        difficulty.hp = (difficulty.hp * 100).roundToInt() / 100f

        val minBpm = (beatmapInfo.bpmMin * totalSpeedMultiplier).roundToInt()
        val maxBpm = (beatmapInfo.bpmMax * totalSpeedMultiplier).roundToInt()
        val commonBpm = (beatmapInfo.mostCommonBPM * totalSpeedMultiplier).roundToInt()
        val length = (beatmapInfo.length / totalSpeedMultiplier).toLong()

        lengthText.text = length.milliseconds.toComponents { hours, minutes, seconds, _ ->
            if (hours > 0) formatString("%02d:%02d:%02d", hours, minutes, seconds) else formatString("%02d:%02d", minutes, seconds)
        }

        bpmText.text = (if (minBpm == maxBpm) commonBpm.toString() else "$minBpm-$maxBpm ($commonBpm)")

        arText.value = difficulty.ar.toString()
        odText.value = difficulty.od.toString()
        csText.value = difficulty.difficultyCS.toString()
        hpText.value = difficulty.hp.toString()

        setStarRatingDisplay(beatmapInfo.getStarRating().toDouble())
    }

    /**
     * Change the displayed star rating.
     */
    fun setStarRatingDisplay(value: Double) {
        starsText.rating = value
    }

}

