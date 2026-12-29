package com.osudroid.beatmaplisting

import com.osudroid.beatmaplisting.mirrors.BeatmapMirror

/**
 * An `osu://` link to a beatmap or a beatmap set, which opens it in the listing, looked up on the selected
 * [BeatmapMirror]:
 *
 * - `osu://b/{beatmapId}`: the set of the beatmap, with the beatmap selected.
 * - `osu://s/{beatmapSetId}` and `osu://dl/{beatmapSetId}`: the set. A `dl` link doesn't download it, it only opens it.
 *
 * Anything after the id (a `/`, `?` or `#`) is ignored.
 */
sealed interface BeatmapLink {

    /**
     * A link to the beatmap of id [beatmapId].
     */
    data class Beatmap(val beatmapId: Long) : BeatmapLink

    /**
     * A link to the beatmap set of id [beatmapSetId].
     */
    data class BeatmapSet(val beatmapSetId: Long) : BeatmapLink

    companion object {

        /**
         * The scheme of the links.
         */
        const val SCHEME = "osu"

        private val LINK_REGEX = Regex("^osu://(b|s|dl)/(\\d+)(?:[/?#].*)?$", RegexOption.IGNORE_CASE)

        /**
         * Reads the link [uri], or returns null if it isn't a link to a beatmap or a set.
         */
        fun parse(uri: String): BeatmapLink? {
            val match = LINK_REGEX.matchEntire(uri) ?: return null
            val (type, idText) = match.destructured
            val id = idText.toLongOrNull()?.takeIf { it > 0 } ?: return null

            return when (type.lowercase()) {
                "b" -> Beatmap(id)
                else -> BeatmapSet(id)
            }
        }
    }
}
