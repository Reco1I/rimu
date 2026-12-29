package com.osudroid.beatmaps

import com.osudroid.resources.Res
import com.reco1l.verktex.localization.LocalizedString
import kotlin.jvm.JvmStatic


enum class RankedStatus(
    /**
     * The string resource of the status name, recommended to use this rather than name().
     */
    val stringId: LocalizedString
) {

    Ranked(Res.string.ranked_status_ranked),
    Approved(Res.string.ranked_status_approved),
    Qualified(Res.string.ranked_status_qualified),
    Loved(Res.string.ranked_status_loved),
    Pending(Res.string.ranked_status_pending),
    WorkInProgress(Res.string.ranked_status_wip),
    Graveyard(Res.string.ranked_status_graveyard);

    val value: Int
        get() = when (this) {
            Ranked -> 1
            Approved -> 2
            Qualified -> 3
            Loved -> 4
            Pending -> 0
            WorkInProgress -> -1
            Graveyard -> -2
        }


    companion object {
        @JvmStatic
        fun valueOf(value: Int): RankedStatus {
            return when (value) {
                1 -> Ranked
                2 -> Approved
                3 -> Qualified
                4 -> Loved
                0 -> Pending
                -1 -> WorkInProgress
                -2 -> Graveyard
                else -> throw IllegalArgumentException("Invalid value: $value")
            }
        }
    }
}
