package com.osudroid.ui

import com.osudroid.data.BeatmapSetStatus
import com.osudroid.resources.Res
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.ui.Badge
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed

/**
 * The ranked status of a beatmap or a set of the library ([BeatmapStatusBadge]), and whether it has an
 * update. Hidden while nothing is known.
 *
 * @param isCompact Whether the badges are [COMPACT_HEIGHT] tall.
 */
class BeatmapSetStatusBadges(isCompact: Boolean = false) : LinearContainer() {

    private val statusBadge = BeatmapStatusBadge()

    private val updateBadge = Badge().apply {
        density = Badge.Density.Small
        variant = Badge.Variant.Solid
        fontSettings = themed { starRatingFont(density) }
        leadingIcon = faSolidIcon(FAIcon.ArrowsRotate)
        text = Res.string.beatmap_update_badge
    }

    /**
     * The status shown, null while it isn't known.
     */
    var status: BeatmapSetStatus? = null
        set(value) {
            field = value
            isVisible = value != null

            if (value != null) {
                statusBadge.status = value.status
                updateBadge.isVisible = value.hasUpdate
            }
        }

    init {
        orientation = Orientation.Horizontal
        spacing = 4f.dip
        isVisible = false

        if (isCompact) {
            for (badge in listOf(statusBadge, updateBadge)) {
                badge.padding = Padding(5f.dip, 0f.dip)
                badge.height = COMPACT_HEIGHT
            }
        }

        +statusBadge
        +updateBadge
    }

    companion object {
        /**
         * The height of the compact badges, for what's shown next to them.
         */
        val COMPACT_HEIGHT = 16f.dip
    }
}
