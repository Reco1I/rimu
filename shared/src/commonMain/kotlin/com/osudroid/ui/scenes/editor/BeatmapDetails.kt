package com.osudroid.ui.scenes.editor

import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.editor.document.formatNumber
import com.osudroid.resources.Res.string
import com.reco1l.verktex.FileFilter
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.form.FormFilePicker
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import kotlin.math.roundToInt
import okio.Path

/**
 * The audio files a beatmap can have.
 */
internal val AUDIO_FILES = FileFilter(extensions = listOf("mp3", "ogg", "wav"))

/**
 * The images a beatmap can have as its background.
 */
internal val IMAGE_FILES = FileFilter(extensions = listOf("jpg", "jpeg", "png"))

/**
 * The metadata of the beatmap edited and, beside it as phones are wide, its files, its difficulty settings and its preview
 * time.
 *
 * @param addFile Adds a file picked to the beatmap's set, returning its name there.
 */
class BeatmapDetails(state: EditorState, private val addFile: (Path) -> String) : EditorForm(state) {

    init {
        width = fill()
        height = fill()

        linearContainer {
            width = fill()
            spacing = 24f.dip
            padding = Padding(16f.dip)

            column {
                title(string.editor_metadata)
                metadata("Title", string.editor_title_romanized)
                metadata("TitleUnicode", string.editor_title)
                metadata("Artist", string.editor_artist_romanized)
                metadata("ArtistUnicode", string.editor_artist)
                metadata("Creator", string.editor_creator)
                metadata("Version", string.editor_difficulty_name)
                metadata("Source", string.editor_source)
                metadata("Tags", string.editor_tags)
            }
            column {
                title(string.editor_files)
                file(string.editor_audio, AUDIO_FILES, { editor.document.audioFilename }) { withAudio(it) }
                file(string.editor_background, IMAGE_FILES, { editor.document.backgroundFilename.orEmpty() }) { withBackground(it) }
                title(string.editor_difficulty)
                difficulty("CircleSize", string.editor_circle_size, 5f, 0f, 10f, 0.1f)
                // A beatmap without it takes the overall difficulty's.
                difficulty("ApproachRate", string.editor_approach_rate, difficulty("OverallDifficulty") ?: 5f, 0f, 10f, 0.1f)
                difficulty("OverallDifficulty", string.editor_overall_difficulty, 5f, 0f, 10f, 0.1f)
                difficulty("HPDrainRate", string.editor_hp_drain, 5f, 0f, 10f, 0.1f)
                difficulty("SliderMultiplier", string.editor_slider_multiplier, 1.4f, 0.4f, 3.6f, 0.1f)
                difficulty("SliderTickRate", string.editor_tick_rate, 1f, 0.5f, 4f, 0.5f)
                previewTime()
            }
        }
    }

    private fun LinearContainer.column(controls: () -> Unit) {
        content = linearContainer {
            width = fill()
            orientation = LinearContainer.Orientation.Vertical
            spacing = themed { gap.md }
        }
        controls()
    }

    // The file picked replaces the one the beatmap has, which can be undone as any change.
    private fun file(name: CharSequence, files: FileFilter, value: () -> String, change: BeatmapDocument.(String) -> BeatmapDocument) {
        val form = FormFilePicker().apply {
            filter = files
            placeholder = string.editor_choose_file
            onFilePicked = { file ->
                endChange()
                val added = addFile(file)
                editor.edit { change(added) }
            }
        }
        // Its value is the document's, which the file picked may have another name in.
        add(form, name, value) {}
    }

    private fun difficulty(key: String) = editor.document[DocumentSection.DIFFICULTY, key]?.toFloatOrNull()

    private fun metadata(key: String, name: CharSequence) =
        input(FormInput(""), name, { editor.document[DocumentSection.METADATA, key].orEmpty() }) { text ->
            editor.edit { with(DocumentSection.METADATA, key, text) }
        }

    private fun difficulty(key: String, name: CharSequence, default: Float, min: Float, max: Float, step: Float) {
        val current = difficulty(key) ?: default

        // What the file has can be out of what's usual.
        slider(name, { difficulty(key) ?: default }, current, minOf(min, current), maxOf(max, current), step, { formatString("%.1f", it) }) { value ->
            editor.edit { with(DocumentSection.DIFFICULTY, key, formatNumber((value * 100).roundToInt() / 100.0)) }
        }
    }

    // Where the song select starts the song.
    private fun previewTime() = row(string.editor_preview_time) {
        val shown = text {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            fontSettings = themed { typography.caption }
            color = themed { palette.accent }
        }
        textButton {
            text = string.editor_set_preview_time
            variant = Button.Variant.Soft
            density = Button.Density.Small
            onActionUp = { editor.edit { with(DocumentSection.GENERAL, "PreviewTime", state.clock.time.toInt().toString()) } }
        }
        updates += {
            val time = editor.document[DocumentSection.GENERAL, "PreviewTime"]?.toDoubleOrNull()?.takeIf { it >= 0 }
            shown.text = time?.let(EditorBottomBar::formatTime) ?: "–"
        }
    }
}
