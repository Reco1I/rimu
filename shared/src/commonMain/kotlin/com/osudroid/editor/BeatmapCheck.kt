package com.osudroid.editor

import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.editor.document.EditorHitObject
import com.reco1l.verktex.data.Vec2

/**
 * Something to look at in a beatmap before sharing it, found by [check].
 *
 * @property time When it is, `null` for the whole beatmap.
 * @property hitObject The id of the object it's about, `null` for none.
 */
data class BeatmapIssue(val kind: Kind, val time: Double? = null, val hitObject: Int? = null) {

    enum class Kind {
        NoTiming,
        NoObjects,
        NoAudio,
        NoBackground,
        NoPreviewTime,

        /** A title, an artist, a creator or a difficulty name that's empty. */
        MissingMetadata,

        /** A romanized title or artist with characters osu! doesn't take in them. */
        NotRomanized,

        /** An object that doesn't start on a part of a beat. */
        UnsnappedStart,

        /** A slider or a spinner that doesn't end on a part of a beat. */
        UnsnappedEnd,

        /** An object that starts before the one before it ends, or with it. */
        Overlapping,

        /** An object, or a part of a slider, that the edges of the screen cut. */
        OffScreen
    }
}

/**
 * Looks for what's likely to be a mistake in this beatmap, what's about all of it first and then in the order of its time.
 */
fun BeatmapDocument.check(): List<BeatmapIssue> {
    val issues = ArrayList<BeatmapIssue>()
    fun metadata(key: String) = this[DocumentSection.METADATA, key].orEmpty()

    val hasTiming = timingPoints.any { it.isTimingChange }
    if (!hasTiming) issues += BeatmapIssue(BeatmapIssue.Kind.NoTiming)
    if (hitObjects.isEmpty()) issues += BeatmapIssue(BeatmapIssue.Kind.NoObjects)
    if (audioFilename.isEmpty()) issues += BeatmapIssue(BeatmapIssue.Kind.NoAudio)
    if (backgroundFilename == null) issues += BeatmapIssue(BeatmapIssue.Kind.NoBackground)
    if ((this[DocumentSection.GENERAL, "PreviewTime"]?.toDoubleOrNull() ?: -1.0) < 0) issues += BeatmapIssue(BeatmapIssue.Kind.NoPreviewTime)
    if (REQUIRED_METADATA.any { metadata(it).isBlank() }) issues += BeatmapIssue(BeatmapIssue.Kind.MissingMetadata)
    if (ROMANIZED_METADATA.any { key -> metadata(key).any { it !in ' '..'~' } }) issues += BeatmapIssue(BeatmapIssue.Kind.NotRomanized)

    val radius = 54.4f - 4.48f * (this[DocumentSection.DIFFICULTY, "CircleSize"]?.toFloatOrNull() ?: 5f).coerceIn(0f, 10f)
    fun isOffScreen(point: Vec2) =
        point.x - radius < SCREEN_LEFT || point.x + radius > SCREEN_RIGHT || point.y - radius < SCREEN_TOP || point.y + radius > SCREEN_BOTTOM

    hitObjects.forEachIndexed { i, hitObject ->
        fun add(kind: BeatmapIssue.Kind, time: Double = hitObject.time) {
            issues += BeatmapIssue(kind, time, hitObject.id)
        }
        val shape = hitObject.shape

        if (hasTiming && !isSnapped(hitObject.time)) add(BeatmapIssue.Kind.UnsnappedStart)

        val previous = hitObjects.getOrNull(i - 1)
        if (previous != null && hitObject.time <= endTimeOf(previous) + OVERLAP_TOLERANCE) add(BeatmapIssue.Kind.Overlapping)

        if (hasTiming && shape !is EditorHitObject.Circle) {
            val end = endTimeOf(hitObject)
            if (!isSnapped(end)) add(BeatmapIssue.Kind.UnsnappedEnd, end)
        }

        val isCut = when (shape) {
            is EditorHitObject.Circle -> isOffScreen(hitObject.position)
            is EditorHitObject.Spinner -> false
            is EditorHitObject.Slider -> isOffScreen(hitObject.position) || shape.toPath().calculatedPath.any { isOffScreen(hitObject.position + it) }
        }
        if (isCut) add(BeatmapIssue.Kind.OffScreen)
    }
    return issues
}

private val ROMANIZED_METADATA = listOf("Title", "Artist")
private val REQUIRED_METADATA = ROMANIZED_METADATA + listOf("Creator", "Version")

// What a slider's end is rounded by, in milliseconds.
private const val OVERLAP_TOLERANCE = 1.0

// What a 4:3 screen shows of osu!standard, in osu!pixels of its playfield.
private const val SCREEN_LEFT = -67f
private const val SCREEN_TOP = -60f
private const val SCREEN_RIGHT = 579f
private const val SCREEN_BOTTOM = 428f
