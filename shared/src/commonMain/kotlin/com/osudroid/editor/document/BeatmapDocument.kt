package com.osudroid.editor.document

import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.constants.SampleBank
import com.osudroid.beatmaps.parser.BeatmapParser
import com.osudroid.editor.EditorBreak
import com.osudroid.editor.readBookmarks
import com.osudroid.editor.readBreaks
import com.reco1l.verktex.data.Color4
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import okio.ByteString
import okio.ByteString.Companion.encodeUtf8

/**
 * A `.osu` file as the editor changes it: its [timingPoints] and [hitObjects] read, sorted by their time, and
 * everything else kept as the file has it, so what the editor doesn't know (the storyboard, osu!'s own editor's
 * settings…) is in the file it writes. The game's [Beatmap] can't be written back: it leaves out what it doesn't use.
 *
 * It's immutable: a change makes another document, which shares what it didn't change, so undoing one is going back
 * to the document before it.
 *
 * Times are those of the music. The files of old versions of the format have them shifted ([timeOffset]).
 */
data class BeatmapDocument(
    val formatVersion: Int,
    val sections: List<DocumentSection>,
    val timingPoints: List<EditorTimingPoint>,
    val hitObjects: List<EditorHitObject>,

    /**
     * The id of the next object or timing point added.
     */
    val nextId: Int
) {

    // Unsorted ids to the objects they're of, looked up by the selection on every change of it.
    private val objectsById by lazy { hitObjects.associateBy { it.id } }

    private val timingChanges by lazy { timingPoints.filter { it.isTimingChange } }

    /**
     * What's added to the times of the file for those of the music, in milliseconds.
     */
    internal val timeOffset
        get() = timeOffsetOf(formatVersion)

    //region Contents

    /**
     * The value of [key] in [section], `null` if the file doesn't have it.
     */
    operator fun get(section: String, key: String): String? = sections.firstOrNull { it.name == section }?.get(key)

    /**
     * This document with [key] of [section] set to [value].
     */
    fun with(section: String, key: String, value: String): BeatmapDocument {
        if (this[section, key] == value) {
            return this
        }

        val index = sections.indexOfFirst { it.name == section }
        if (index >= 0) {
            return copy(sections = sections.toMutableList().also { it[index] = it[index].with(key, value) })
        }

        return withNewSection(DocumentSection(section, listOf("")).with(key, value))
    }

    // Before the first section the game reads objects or timing from, as those depend on the others.
    internal fun withNewSection(section: DocumentSection): BeatmapDocument {
        val end = sections.indexOfFirst { it.name == DocumentSection.TIMING_POINTS || it.name == DocumentSection.HIT_OBJECTS }
        return copy(sections = sections.toMutableList().also { it.add(end, section) })
    }

    /**
     * The name of the audio file, empty for none.
     */
    val audioFilename: String
        get() = this[DocumentSection.GENERAL, "AudioFilename"].orEmpty()

    fun withAudio(filename: String) = with(DocumentSection.GENERAL, "AudioFilename", filename)

    /**
     * The name of the background's file, `null` for none.
     */
    val backgroundFilename: String?
        get() = sections.firstOrNull { it.name == DocumentSection.EVENTS }?.lines?.lastOrNull(::isBackground)
            ?.split(',')?.getOrNull(2)?.trim()?.trim('"')?.ifEmpty { null }

    /**
     * This document with the file [filename] as its background, which keeps the position the one it replaces had.
     */
    fun withBackground(filename: String): BeatmapDocument {
        if (backgroundFilename == filename) {
            return this
        }

        val index = sections.indexOfFirst { it.name == DocumentSection.EVENTS }
        if (index < 0) {
            return withNewSection(DocumentSection(DocumentSection.EVENTS, listOf("0,0,\"$filename\",0,0", "")))
        }

        val lines = sections[index].lines.toMutableList()
        // The last one is the one the game shows.
        val replaced = lines.indexOfLast(::isBackground)
        if (replaced >= 0) {
            val fields = lines[replaced].split(',').toMutableList()
            if (fields.size > 2) fields[2] = "\"$filename\"" else fields += "\"$filename\""
            lines[replaced] = fields.joinToString(",")
        } else {
            // Under osu!'s own comment for it, otherwise first.
            lines.add(lines.indexOfFirst { it.startsWith("//Background") } + 1, "0,0,\"$filename\",0,0")
        }
        return copy(sections = sections.toMutableList().also { it[index] = it[index].copy(lines = lines) })
    }

    // As the game reads it, see BeatmapEventsParser.
    private fun isBackground(line: String) = line.startsWith("0,0")

    /**
     * The colours of its combos in the order they're used, empty for the skin's.
     */
    val comboColors: List<Color4>
        get() = sections.firstOrNull { it.name == DocumentSection.COLORS }?.lines.orEmpty().mapNotNull { line ->
            val index = comboColorRegex.find(line)?.groupValues?.get(1)?.toIntOrNull() ?: return@mapNotNull null
            val parts = line.substringAfter(':').split(',').map { it.trim().toIntOrNull() ?: return@mapNotNull null }
            if (parts.size < 3) null else index to Color4(parts[0], parts[1], parts[2])
        }.sortedBy { it.first }.map { it.second }

    /**
     * This document with [colors] for its combos, none for it to have the skin's.
     */
    fun withComboColors(colors: List<Color4>): BeatmapDocument {
        fun part(value: Float) = (value * 255).roundToInt().coerceIn(0, 255)
        val lines = colors.mapIndexed { i, color -> "Combo${i + 1} : ${part(color.red)},${part(color.green)},${part(color.blue)}" }

        val index = sections.indexOfFirst { it.name == DocumentSection.COLORS }
        if (index < 0) {
            return if (colors.isEmpty()) this else withNewSection(DocumentSection(DocumentSection.COLORS, lines + ""))
        }

        val kept = sections[index].lines.filterNot { comboColorRegex.containsMatchIn(it) }
        return copy(sections = sections.toMutableList().also { it[index] = it[index].copy(lines = lines + kept) })
    }

    /**
     * Its breaks in the order they start, read once: a storyboard's events can be thousands of lines.
     */
    val breaks: List<EditorBreak> by lazy { readBreaks() }

    /**
     * The times marked in the editor to go back to them, in order.
     */
    val bookmarks: List<Double> by lazy { readBookmarks() }

    /**
     * Whether its circle size is meant as osu!'s, rather than as osu!droid's, which is larger. `null` if it doesn't tell:
     * only the game's editor writes it.
     */
    val usesStandardCircleSize: Boolean?
        get() = this[DocumentSection.EDITOR, CIRCLE_SIZE_KEY]?.let { it == STANDARD_CIRCLE_SIZE }

    fun withStandardCircleSize(isStandard: Boolean) =
        with(DocumentSection.EDITOR, CIRCLE_SIZE_KEY, if (isStandard) STANDARD_CIRCLE_SIZE else "droid")

    fun hitObject(id: Int): EditorHitObject? = objectsById[id]

    fun timingPoint(id: Int): EditorTimingPoint? = timingPoints.firstOrNull { it.id == id }

    /**
     * This document with [objects] added, or replacing those of the same ids.
     */
    fun withHitObjects(objects: Collection<EditorHitObject>): BeatmapDocument {
        if (objects.isEmpty()) {
            return this
        }
        val changed = objects.associateBy { it.id }
        val kept = hitObjects.map { changed[it.id] ?: it }
        val added = objects.filter { it.id !in objectsById }

        return copy(
            hitObjects = (kept + added).sortedBy { it.time },
            nextId = maxOf(nextId, objects.maxOf { it.id } + 1)
        )
    }

    fun withoutHitObjects(ids: Set<Int>) = copy(hitObjects = hitObjects.filter { it.id !in ids })

    /**
     * This document with [point] added, or replacing the one of the same id. Of those at the same time, a timing
     * change goes first and the others last: the last one of a time is the one that counts.
     */
    fun withTimingPoint(point: EditorTimingPoint): BeatmapDocument {
        val previousIndex = timingPoints.indexOfFirst { it.id == point.id }
        val previous = timingPoints.getOrNull(previousIndex)

        if (previous != null && previous.time == point.time) {
            return copy(timingPoints = timingPoints.toMutableList().also { it[previousIndex] = point })
        }

        val points = timingPoints.filterTo(ArrayList()) { it.id != point.id }
        val index = points.indexOfFirst { it.time > point.time || it.time == point.time && point.isTimingChange }
        points.add(if (index < 0) points.size else index, point)

        return copy(timingPoints = points, nextId = maxOf(nextId, point.id + 1))
    }

    fun withoutTimingPoints(ids: Set<Int>) = copy(timingPoints = timingPoints.filter { it.id !in ids })

    //endregion

    //region Timing

    /**
     * The timing change at [time], the first one before it. `null` for a beatmap without any.
     */
    fun timingChangeAt(time: Double): EditorTimingPoint? =
        timingChanges.getOrNull(timingChanges.lastIndexAt(time)) ?: timingChanges.firstOrNull()

    /**
     * The timing change after the one at [time], `null` if that's the last.
     */
    fun timingChangeAfter(time: Double): EditorTimingPoint? = timingChanges.firstOrNull { it.time > time }

    /**
     * The timing point that counts at [time], of any kind, `null` before the first.
     */
    fun timingPointAt(time: Double): EditorTimingPoint? = timingPoints.getOrNull(timingPoints.lastIndexAt(time))

    /**
     * The length of a beat at [time], in milliseconds.
     */
    fun beatLengthAt(time: Double): Double =
        timingChangeAt(time)?.beatLength?.takeIf { it > 0 } ?: DEFAULT_BEAT_LENGTH

    /**
     * The speed of a slider starting at [time], in osu!pixels per millisecond.
     */
    fun sliderSpeedAt(time: Double): Double {
        val multiplier = this[DocumentSection.DIFFICULTY, "SliderMultiplier"]?.toDoubleOrNull()?.coerceIn(0.4, 3.6) ?: 1.0
        val velocity = timingPointAt(time)?.sliderVelocity ?: 1.0

        return 100 * multiplier * velocity / beatLengthAt(time)
    }

    /**
     * The time [hitObject] ends at, which for a circle is its start.
     */
    fun endTimeOf(hitObject: EditorHitObject): Double = when (val shape = hitObject.shape) {
        is EditorHitObject.Circle -> hitObject.time
        is EditorHitObject.Spinner -> shape.endTime
        is EditorHitObject.Slider -> hitObject.time + shape.slides * shape.length / sliderSpeedAt(hitObject.time)
    }

    // The points are sorted, and the timeline asks for them on every frame.
    private fun List<EditorTimingPoint>.lastIndexAt(time: Double): Int {
        var low = 0
        var high = size - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            if (this[middle].time <= time) low = middle + 1 else high = middle - 1
        }
        return high
    }

    //endregion

    //region File

    /**
     * Whether the game's editor made this beatmap, rather than having been imported: saving it overwrites it.
     */
    val isMadeByEditor: Boolean
        get() = this[DocumentSection.EDITOR, MADE_BY_EDITOR_KEY] != null

    /**
     * This beatmap as another difficulty of its set, [name]: it's not the one online anymore.
     */
    fun asCopy(name: String) = with(DocumentSection.METADATA, "Version", name)
        .with(DocumentSection.METADATA, "BeatmapID", "0")
        .with(DocumentSection.EDITOR, MADE_BY_EDITOR_KEY, "1")

    /**
     * A difficulty to start from nothing in the set of this one, [name]: with its metadata, its settings, its files and its
     * timing, without hit objects, breaks nor slider velocities.
     */
    fun asNewDifficulty(name: String): BeatmapDocument = copy(
        sections = sections.map { section ->
            if (section.name != DocumentSection.EVENTS) section
            else section.copy(lines = section.lines.filterNot { it.startsWith("2,") || it.startsWith("Break,") })
        },
        timingPoints = timingPoints.filter { it.isTimingChange },
        hitObjects = emptyList()
    ).asCopy(name)

    /**
     * The text of the file.
     */
    fun encode(): String {
        val lines = ArrayList<String>(hitObjects.size + timingPoints.size + 128)
        var hasTimingPoints = false
        var hasHitObjects = false

        for (section in sections) {
            if (section.name.isNotEmpty()) {
                lines += "[${section.name}]"
            }

            val contents = when {
                section.name == DocumentSection.TIMING_POINTS && !hasTimingPoints -> {
                    hasTimingPoints = true
                    timingPoints.map { it.encode(timeOffset) }
                }

                section.name == DocumentSection.HIT_OBJECTS && !hasHitObjects -> {
                    hasHitObjects = true
                    hitObjects.map { it.encode(formatVersion, timeOffset) }
                }

                else -> {
                    lines += section.lines
                    continue
                }
            }

            // What isn't an object or a timing point: comments, lines the game can't read, and the blank ones that
            // separate the section from the next.
            section.lines.filterTo(lines) { it.isNotBlank() }
            lines += contents
            section.lines.filterTo(lines) { it.isBlank() }
        }

        return lines.joinToString("\r\n")
    }

    /**
     * The contents of the file.
     */
    fun encodeToBytes(): ByteString = encode().encodeUtf8()

    /**
     * The beatmap the game plays from this document, whose hit objects are in the order of [hitObjects].
     *
     * @param path The path of the file it stands for, which the beatmap's other files are found by.
     */
    fun toBeatmap(path: String, scope: CoroutineScope? = null): Beatmap =
        BeatmapParser(path, encodeToBytes(), scope).parse(true)

    //endregion

    companion object {
        private const val DEFAULT_BEAT_LENGTH = 1000.0

        private const val DEFAULT_BPM = 120

        // Not one of osu!'s, which ignores it and leaves it out as it saves the beatmap.
        private const val MADE_BY_EDITOR_KEY = "RimuEditor"
        private const val CIRCLE_SIZE_KEY = "RimuCircleSize"
        private const val STANDARD_CIRCLE_SIZE = "osu"

        /**
         * Whether the game's editor made the beatmap file of [text], without reading all of it.
         */
        fun isMadeByEditor(text: String): Boolean = text.lineSequence().any { it.startsWith("$MADE_BY_EDITOR_KEY:") }

        private val comboColorRegex = Regex("^Combo(\\d+)\\s*:")
        private val formatVersionRegex = Regex("osu file format v(\\d+)")

        // As Beatmap.getOffsetTime.
        private fun timeOffsetOf(formatVersion: Int) = if (formatVersion < 5) 24 else 0

        /**
         * A beatmap to start from nothing, whose timing is that of [DEFAULT_BPM] until it's set.
         */
        fun create(title: String, artist: String, creator: String, version: String, audioFilename: String): BeatmapDocument = decode(
            """
            osu file format v14

            [General]
            AudioFilename:
            AudioLeadIn: 0
            PreviewTime: -1
            Countdown: 0
            SampleSet: Soft
            StackLeniency: 0.7
            Mode: 0
            LetterboxInBreaks: 0
            WidescreenStoryboard: 1

            [Editor]
            $MADE_BY_EDITOR_KEY: 1

            [Metadata]
            Title:
            TitleUnicode:
            Artist:
            ArtistUnicode:
            Creator:
            Version:
            Source:
            Tags:
            BeatmapID:0
            BeatmapSetID:-1

            [Difficulty]
            HPDrainRate:5
            CircleSize:4
            OverallDifficulty:5
            ApproachRate:5
            SliderMultiplier:1.4
            SliderTickRate:1

            [Events]
            //Background and Video events
            //Break Periods

            [TimingPoints]
            0,${60000 / DEFAULT_BPM},4,2,0,100,1,0

            [HitObjects]

            """.trimIndent()
        )
            .withAudio(audioFilename)
            .with(DocumentSection.METADATA, "Title", title)
            .with(DocumentSection.METADATA, "TitleUnicode", title)
            .with(DocumentSection.METADATA, "Artist", artist)
            .with(DocumentSection.METADATA, "ArtistUnicode", artist)
            .with(DocumentSection.METADATA, "Creator", creator)
            .with(DocumentSection.METADATA, "Version", version)

        /**
         * Reads the text of a `.osu` file.
         *
         * @throws IllegalArgumentException If it isn't one.
         */
        fun decode(text: String): BeatmapDocument {
            val sections = splitSections(text)

            val formatVersion = sections[0].lines.firstNotNullOfOrNull { formatVersionRegex.find(it) }?.groupValues?.get(1)?.toIntOrNull()
                ?: throw IllegalArgumentException("Not a beatmap file")
            val timeOffset = timeOffsetOf(formatVersion)

            val general = sections.firstOrNull { it.name == DocumentSection.GENERAL }
            val defaultBank = SampleBank.parse(general?.get("SampleSet"))
            val defaultVolume = general?.get("SampleVolume")?.toIntOrNull() ?: 100

            var nextId = 1

            val timingPoints = ArrayList<EditorTimingPoint>()
            sections.extract(DocumentSection.TIMING_POINTS) { line ->
                EditorTimingPoint.decode(line, nextId, timeOffset, defaultBank, defaultVolume)?.also {
                    timingPoints += it
                    nextId++
                } != null
            }

            val hitObjects = ArrayList<EditorHitObject>()
            sections.extract(DocumentSection.HIT_OBJECTS) { line ->
                EditorHitObject.decode(line, nextId, formatVersion, timeOffset)?.also {
                    hitObjects += it
                    nextId++
                } != null
            }

            return BeatmapDocument(
                formatVersion, sections,
                timingPoints.sortedBy { it.time },
                hitObjects.sortedBy { it.time },
                nextId
            )
        }

        private fun splitSections(text: String): MutableList<DocumentSection> {
            val sections = ArrayList<DocumentSection>()
            var name = ""
            var lines = ArrayList<String>()

            for (line in text.lines()) {
                val trimmed = line.trim()
                if (!line.startsWith(" ") && trimmed.startsWith("[") && trimmed.endsWith("]")) {
                    sections += DocumentSection(name, lines)
                    name = trimmed.substring(1, trimmed.length - 1)
                    lines = ArrayList()
                } else {
                    lines += line
                }
            }
            sections += DocumentSection(name, lines)

            // Objects and timing points can be added to a file without any.
            if (sections.none { it.name == DocumentSection.HIT_OBJECTS }) {
                sections += DocumentSection(DocumentSection.HIT_OBJECTS, listOf(""))
            }
            if (sections.none { it.name == DocumentSection.TIMING_POINTS }) {
                val index = sections.indexOfFirst { it.name == DocumentSection.HIT_OBJECTS }
                sections.add(index, DocumentSection(DocumentSection.TIMING_POINTS, listOf("")))
            }
            return sections
        }

        // Takes the lines read by decode out of the sections of the given name.
        private inline fun MutableList<DocumentSection>.extract(name: String, decode: (String) -> Boolean) {
            for (i in indices) {
                val section = this[i]
                if (section.name == name) {
                    this[i] = section.copy(lines = section.lines.filterNot { line -> !isIgnored(line) && decode(line) })
                }
            }
        }

        // As the game's parser: lines starting with a space or an underscore, comments and blank ones.
        private fun isIgnored(line: String) =
            line.startsWith(" ") || line.startsWith("_") || line.trim().let { it.isEmpty() || it.startsWith("//") }
    }
}
