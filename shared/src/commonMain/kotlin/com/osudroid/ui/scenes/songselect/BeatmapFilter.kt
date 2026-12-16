package com.osudroid.ui.scenes.songselect

import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetInfo
import com.osudroid.difficulty.DifficultyAlgorithm
import com.reco1l.verktex.localization.formatString

/**
 * The order of the beatmaps in the song select.
 *
 * @property isDescendingByDefault The direction picking the order sets: text from A to Z, numeric
 * statistics highest first, as the old song menu did.
 */
enum class BeatmapSortOrder(val label: String, val isDescendingByDefault: Boolean = false) {
    Title("Title"),
    Artist("Artist"),
    Creator("Creator"),
    DateImported("Date imported", true),
    Bpm("BPM", true),
    StarRating("Star rating", true),
    Length("Length", true)
}

/**
 * How the beatmaps are grouped in the song select.
 */
enum class BeatmapGrouping(val label: String) {

    /**
     * Every beatmap set is a panel holding its difficulties.
     */
    BeatmapSet("Sets"),

    /**
     * Every difficulty is a panel of its own.
     */
    Difficulty("Difficulties")
}

/**
 * Which beatmaps the song select shows and how.
 */
data class BeatmapFilter(

    /**
     * The text every shown difficulty must contain, separated by spaces. Terms such as `ar>9`,
     * `star<=5.5`, `bpm>=180` or `length<120` (seconds) compare a statistic of the difficulty
     * instead. `=`, `<`, `>`, `<=` and `>=` are supported.
     */
    val query: String = "",
    val sortOrder: BeatmapSortOrder = BeatmapSortOrder.Title,

    /**
     * Whether [sortOrder] goes from the highest value (or the end of the alphabet) to the lowest.
     */
    val isDescending: Boolean = sortOrder.isDescendingByDefault,
    val grouping: BeatmapGrouping = BeatmapGrouping.BeatmapSet,

    /**
     * Whether only the beatmap sets marked as favorite are shown.
     */
    val favoritesOnly: Boolean = false,

    /**
     * The collection the shown beatmap sets must belong to, or null for any.
     */
    val collection: String? = null
) {

    /**
     * Returns the beatmap sets to show, each with the difficulties matching the filter. When
     * grouped by [BeatmapGrouping.Difficulty], every set holds a single difficulty.
     *
     * @param favoriteDirectories The directories of the favorite beatmap sets.
     * @param collectionDirectories The directories of the beatmap sets in [collection].
     */
    fun apply(
        beatmapSets: List<BeatmapSetInfo>,
        algorithm: DifficultyAlgorithm,
        favoriteDirectories: Set<String> = emptySet(),
        collectionDirectories: Set<String>? = null
    ): List<BeatmapSetInfo> {

        val terms = query.lowercase().split(' ').filter { it.isNotEmpty() }.map(::parseTerm)

        val filtered = beatmapSets.mapNotNull { set ->

            if (favoritesOnly && set.directory !in favoriteDirectories) {
                return@mapNotNull null
            }

            if (collection != null && (collectionDirectories == null || set.directory !in collectionDirectories)) {
                return@mapNotNull null
            }

            val beatmaps = set.beatmaps.filter { beatmap -> terms.all { it.matches(beatmap, algorithm) } }

            when {
                beatmaps.isEmpty() -> null
                beatmaps.size == set.beatmaps.size -> set
                else -> set.copy(beatmaps = beatmaps)
            }
        }

        val grouped = when (grouping) {
            BeatmapGrouping.BeatmapSet -> filtered
            BeatmapGrouping.Difficulty -> filtered.flatMap { set ->
                if (set.beatmaps.size == 1) listOf(set) else set.beatmaps.map { set.copy(beatmaps = listOf(it)) }
            }
        }

        return grouped.sortedWith(comparator(algorithm))
    }


    private fun comparator(algorithm: DifficultyAlgorithm): Comparator<BeatmapSetInfo> {

        fun text(selector: (BeatmapInfo) -> String) =
            compareBy<BeatmapSetInfo, String>(String.CASE_INSENSITIVE_ORDER) { selector(it.beatmaps[0]) }

        // A set's numeric statistic is its highest difficulty's.
        fun <T : Comparable<T>> highest(selector: (BeatmapInfo) -> T) =
            compareBy<BeatmapSetInfo> { set -> set.beatmaps.maxOf(selector) }

        val primary = when (sortOrder) {
            BeatmapSortOrder.Title -> text { it.title }
            BeatmapSortOrder.Artist -> text { it.artist }
            BeatmapSortOrder.Creator -> text { it.creator }
            BeatmapSortOrder.DateImported -> highest { it.dateImported }
            BeatmapSortOrder.Bpm -> highest { it.bpmMax }
            BeatmapSortOrder.StarRating -> highest { it.getStarRating(algorithm) }
            BeatmapSortOrder.Length -> highest { it.length }
        }

        // Ties stay by title, whichever the direction.
        return (if (isDescending) primary.reversed() else primary).then(text { it.title }).thenBy { it.directory }
    }


    /**
     * What the song select shows, in words: "Showing 12 beatmaps from Speed collection, ordered by Date
     * imported (Descending), favorites only".
     *
     * @param beatmapCount How many difficulties pass the filter.
     */
    fun describe(beatmapCount: Int): String = buildString {
        append("Showing ")
        append(formatString("%,d", beatmapCount))
        append(if (beatmapCount == 1) " beatmap" else " beatmaps")

        if (collection != null) {
            append(" from ").append(collection).append(" collection")
        }

        append(", ordered by ").append(sortOrder.label)
        append(if (isDescending) " (Descending)" else " (Ascending)")

        if (favoritesOnly) {
            append(", favorites only")
        }
    }


    private sealed interface Term {
        fun matches(beatmap: BeatmapInfo, algorithm: DifficultyAlgorithm): Boolean
    }

    private class TextTerm(val text: String) : Term {
        override fun matches(beatmap: BeatmapInfo, algorithm: DifficultyAlgorithm) =
            searchableFields(beatmap).any { it.contains(text, ignoreCase = true) }
    }

    private class StatisticTerm(val key: String, val operator: String, val value: Float) : Term {

        override fun matches(beatmap: BeatmapInfo, algorithm: DifficultyAlgorithm): Boolean {
            val statistic = when (key) {
                "ar" -> beatmap.approachRate
                "od" -> beatmap.overallDifficulty
                "cs" -> beatmap.circleSize
                "hp" -> beatmap.hpDrainRate
                "star", "stars" -> beatmap.getStarRating(algorithm)
                "droidstar", "droidstars" -> beatmap.getStarRating(DifficultyAlgorithm.droid)
                "standardstar", "standardstars" -> beatmap.getStarRating(DifficultyAlgorithm.standard)
                "bpm" -> beatmap.mostCommonBPM
                "length" -> beatmap.length / 1000f
                else -> return false
            }

            return when (operator) {
                "=" -> statistic == value
                "<" -> statistic < value
                ">" -> statistic > value
                "<=" -> statistic <= value
                ">=" -> statistic >= value
                else -> false
            }
        }
    }


    private companion object {

        val STATISTIC_TERM = Regex("^(ar|od|cs|hp|stars?|droidstars?|standardstars?|bpm|length)(<=|>=|=|<|>)(\\d+(?:\\.\\d+)?)$")

        fun parseTerm(term: String): Term {
            val match = STATISTIC_TERM.matchEntire(term) ?: return TextTerm(term)
            val (key, operator, value) = match.destructured
            return StatisticTerm(key, operator, value.toFloat())
        }

        fun searchableFields(beatmap: BeatmapInfo) = sequenceOf(
            beatmap.title,
            beatmap.titleUnicode,
            beatmap.artist,
            beatmap.artistUnicode,
            beatmap.creator,
            beatmap.version,
            beatmap.tags,
            beatmap.source,
            beatmap.id?.toString().orEmpty(),
            beatmap.setId?.toString().orEmpty()
        )
    }
}
