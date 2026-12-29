package com.osudroid.ui

import com.osudroid.beatmaps.RankedStatus
import com.osudroid.resources.Res
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.ui.Badge
import com.reco1l.verktex.ui.themed

/**
 * A [Badge] showing the ranked status of a beatmap, in osu!'s colors.
 */
class BeatmapStatusBadge : Badge() {

    /**
     * The status, null for a beatmap the mirrors don't know.
     */
    var status: RankedStatus? = null
        set(value) {
            field = value
            applyStatus()
        }

    init {
        density = Density.Small
        fontSettings = themed { starRatingFont(density) }
        applyStatus()
    }

    private fun applyStatus() {
        text = status?.stringId ?: Res.string.ranked_status_unknown
        color = OsuColors.getStatusTextColor(status)
        background = Background.Color(OsuColors.getStatusColor(status))
    }
}
