package com.osudroid.ui.scenes.results

import com.reco1l.verktex.data.Color3
import com.osudroid.resources.Res.string
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.loadingIndicator
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.themed
import kotlin.math.abs
import kotlin.math.round
import com.reco1l.verktex.Verktex

/**
 * The submission of a score to the server, with the player's ranking before it ([overallRank],
 * [score], [accuracy], [pp]): it says it's being submitted until [show] gives the ranking after it, or
 * [setFail] says it failed. Both can be called from any thread.
 */
class ScoreSubmissionCard(
    private val overallRank: Long,
    private val score: Long,
    private val accuracy: Float,
    private val pp: Float,
) : ResultsSection(string.results_submission, FAIcon.CloudArrowUp) {

    private var status: LinearContainer
    private lateinit var statusText: Text
    private var ranking: LinearContainer

    init {
        status = linearContainer {
            spacing = 10f.dip

            loadingIndicator {
                width = 18f.dip
                height = 18f.dip
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
            }

            statusText = text {
                color = themed { palette.accent }
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                text = string.results_submitting
                fontSettings = themed { typography.body }
            }
        }

        ranking = linearContainer {
            orientation = Orientation.Vertical
            width = fill()
            spacing = 12f.dip
            isVisible = false
        }
    }


    /**
     * Shows the ranking after the score.
     *
     * @param isPPPending Whether the server hasn't calculated the score's pp yet, so [newPP] is without it.
     */
    fun show(newMapRank: Long, newOverallRank: Long, newScore: Long, newAccuracy: Float, newPP: Float, isPPPending: Boolean = false) {
        Verktex.scheduleOnUpdate { showRanking(newMapRank, newOverallRank, newScore, newAccuracy, newPP, isPPPending) }
    }

    private fun showRanking(newMapRank: Long, newOverallRank: Long, newScore: Long, newAccuracy: Float, newPP: Float, isPPPending: Boolean) {
        status.isVisible = false
        ranking.isVisible = true
        ranking.clearChildren()

        ranking.linearContainer {
            width = fill()
            spacing = 8f.dip

            resultsTile(string.results_map_rank, "#${formatString("%,d", newMapRank)}") {
                // As tall as the other, which may show a change.
                height = fill()

                // Gold when the score beats the player's best on the beatmap.
                if (newScore > score) {
                    valueText.color = Color3("#FFCC22")
                }
            }

            resultsTile(string.results_overall_rank, "#${formatString("%,d", newOverallRank)}") {
                height = fill()

                if (newOverallRank != overallRank) {
                    val isGain = newOverallRank < overallRank

                    text {
                        text = (if (isGain) "+" else "-") + formatString("%,d", abs(newOverallRank - overallRank))
                        fontSettings = themed { typography.smallCaption }
                        color = if (isGain) GAIN else LOSS
                    }
                }
            }
        }

        // In rows of the whole width, as the values are too long for tiles side by side on a phone.
        ranking.linearContainer {
            orientation = Orientation.Vertical
            width = fill()
            spacing = 6f.dip

            rankingRow(
                string.results_ranked_score,
                formatString("%,d", newScore),
                if (newScore == score) null else (if (newScore > score) "+" else "-") + formatString("%,d", abs(newScore - score)),
                if (newScore > score) GAIN else LOSS
            )

            rankingRow(
                string.results_accuracy,
                formatString("%.2f%%", newAccuracy * 100f),
                if (abs(newAccuracy - accuracy) < 0.0001f) null else formatString("%+.2f%%", (newAccuracy - accuracy) * 100f),
                if (newAccuracy > accuracy) GAIN else LOSS
            )

            // Only significant changes of pp are shown.
            rankingRow(
                string.results_performance,
                formatString("%.0fpp", round(newPP)),
                when {
                    isPPPending -> "Pending"
                    round(newPP) - round(pp) < 1 -> null
                    else -> formatString("+%.0fpp", round(newPP) - round(pp))
                },
                if (isPPPending) null else GAIN
            )
        }
    }

    fun setFail() {
        Verktex.scheduleOnUpdate { showFailure() }
    }

    private fun showFailure() {
        status.isVisible = true
        ranking.isVisible = false
        status.forEach { if (it !is Text) it.isVisible = false }
        statusText.text = string.results_submission_failed
        statusText.color = LOSS
    }

    /**
     * A row with a [label] at its left and, at its right, the [value] with its [change] before it, in
     * [changeColor] or the theme's secondary color.
     */
    private fun Container.rankingRow(label: CharSequence, value: String, change: String?, changeColor: Color3?) = linearContainer {
        width = fill()
        spacing = 8f.dip

        text {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            text = label
            fontSettings = themed { typography.smallCaption }
            color = themed { palette.accent }
            alpha = 0.65f
        }

        // Pushes the values to the right.
        container { width = fill() }

        if (change != null) {
            text {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                text = change
                fontSettings = themed { typography.smallCaption }
                wrapText = false

                if (changeColor != null) {
                    color = changeColor
                } else {
                    color = themed { palette.contentSecondary }
                }
            }
        }

        text {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            text = value
            fontSettings = themed { typography.body }
            color = themed { palette.accent }
            wrapText = false
        }
    }

    private companion object {
        val GAIN = Color3("#88DA20")
        val LOSS = Color3("#ED1121")
    }
}
