package com.osudroid.editor

import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.EditorHitObject
import com.reco1l.verktex.localization.formatString
import kotlin.math.abs

/**
 * A place of a beatmap as it's written to talk about it, `00:12:345 (1,2) -`: its [time] in milliseconds, and the numbers
 * the objects it's about have in their combos.
 */
data class Timestamp(val time: Double, val comboNumbers: List<Int> = emptyList()) {

    companion object {

        private val regex = Regex("(\\d+):(\\d{1,2})[:.](\\d{3})(?:\\s*\\(([\\d,\\s]*)\\))?")

        /**
         * The first one in [text], or the time in milliseconds it is, `null` if it's neither.
         */
        fun parse(text: String): Timestamp? {
            val match = regex.find(text) ?: return text.trim().toDoubleOrNull()?.takeIf { it >= 0 }?.let { Timestamp(it) }
            val (minutes, seconds, milliseconds, numbers) = match.destructured
            val whole = minutes.toLongOrNull() ?: return null

            return Timestamp(
                whole * 60_000.0 + seconds.toInt() * 1000 + milliseconds.toInt(),
                numbers.split(',').mapNotNull { it.trim().toIntOrNull() }
            )
        }
    }
}

/**
 * [time], in milliseconds, as osu!'s editor shows it, `minutes:seconds:milliseconds`.
 */
fun formatTimestamp(time: Double): String {
    val milliseconds = abs(time).toLong()
    return formatString("%s%02d:%02d:%03d", if (time < 0) "-" else "", milliseconds / 60_000, milliseconds / 1000 % 60, milliseconds % 1000)
}

/**
 * The timestamp of the hit objects [ids], or of [time] when there are none, as osu!'s editors copy it.
 */
fun BeatmapDocument.timestampOf(ids: Set<Int>, time: Double): String {
    val numbered = comboNumbers().filter { (hitObject, _) -> hitObject.id in ids }
    if (numbered.isEmpty()) {
        return "${formatTimestamp(time)} - "
    }
    return "${formatTimestamp(numbered.first().first.time)} (${numbered.joinToString(",") { it.second.toString() }}) - "
}

/**
 * The ids of the hit objects [timestamp] is about: from its time on, the next with each of its numbers.
 */
fun BeatmapDocument.objectsOf(timestamp: Timestamp): Set<Int> {
    val following = comboNumbers().dropWhile { it.first.time < timestamp.time - 1 }.iterator()
    val found = LinkedHashSet<Int>()

    for (number in timestamp.comboNumbers) {
        while (following.hasNext()) {
            val (hitObject, comboNumber) = following.next()
            if (comboNumber == number) {
                found += hitObject.id
                break
            }
        }
    }
    return found
}

// Every object with its number in its combo, which starts again after a spinner.
private fun BeatmapDocument.comboNumbers(): List<Pair<EditorHitObject, Int>> {
    var number = 0
    var startsCombo = true

    return hitObjects.map { hitObject ->
        number = if (startsCombo || hitObject.isNewCombo) 1 else number + 1
        startsCombo = hitObject.shape is EditorHitObject.Spinner
        hitObject to number
    }
}
