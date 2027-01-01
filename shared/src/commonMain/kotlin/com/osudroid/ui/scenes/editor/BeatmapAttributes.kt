package com.osudroid.ui.scenes.editor

import com.osudroid.beatmaps.constants.SampleBank
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.editor.document.formatNumber
import com.osudroid.resources.Res.string
import com.reco1l.verktex.FileFilter
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.form.FormColorPicker
import com.reco1l.verktex.ui.form.FormFilePicker
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.text.faSolidIcon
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
 * The game whose circle size a beatmap is made for.
 */
internal fun circleSizeName(isStandard: Boolean): CharSequence = if (isStandard) string.editor_mapping_for_osu else string.editor_mapping_for_droid

/**
 * The sections of the beatmap's attributes.
 */
enum class AttributesSection(val title: CharSequence, val icon: Int) {
    Metadata(string.editor_metadata, FAIcon.Tags),

    /**
     * The song and the background, and how they're used.
     */
    Files(string.editor_files, FAIcon.PhotoFilm),
    Difficulty(string.editor_difficulty, FAIcon.GaugeHigh),
    Gameplay(string.editor_gameplay, FAIcon.Gamepad),
    Colors(string.editor_colors, FAIcon.Palette)
}

/**
 * What's set of the whole beatmap edited, in sections as the game's settings are: they're at the left, and what the one
 * selected has is beside them.
 *
 * @param addFile Adds a file picked to the beatmap's set, returning its name there.
 */
class BeatmapAttributes(state: EditorState, addFile: (Path) -> String) : LinearContainer() {

    private val form = AttributesForm(state, addFile)
    private val buttons: Map<AttributesSection, TextButton>

    init {
        width = fill()
        height = fill()

        val sidebar = scrollableContainer {
            width = SIDEBAR_WIDTH.dip
            height = fill()
            scrollAxes = Axis.Y
            padding = Padding(8f.dip).extendIntoSafeArea()
            background = Background.Color(themed { palette.inset.alpha(0.5f) })
            border = Border(1f.dip, right = themed { palette.accent.alpha(0.15f) })
        }.linearContainer {
            width = fill()
            orientation = Orientation.Vertical
            spacing = themed { gap.xs }
        }

        buttons = AttributesSection.entries.associateWith { section ->
            sidebar.textButton {
                width = fill()
                text = section.title
                leadingIcon = faSolidIcon(section.icon)
                // The icons are of different widths, the names line up after them.
                fixedWidthIcons = true
                variant = Button.Variant.Ghost
                alignment = Anchor.CenterLeft
                onActionUp = { show(section) }
            }
        }
        +form
        show(AttributesSection.Metadata)
    }

    /**
     * Shows [section], from its top.
     */
    fun show(section: AttributesSection) {
        buttons.forEach { (other, button) -> button.isSelected = other == section }
        form.show(section)
    }

    /**
     * Ends the change under way, see [EditorForm.endChange].
     */
    fun endChange() = form.endChange()

    private companion object {
        const val SIDEBAR_WIDTH = 180f
    }
}

/**
 * The controls of a section of the [BeatmapAttributes], grouped by what they're about.
 */
private class AttributesForm(state: EditorState, private val addFile: (Path) -> String) : EditorForm(state) {

    private val categories: LinearContainer
    private var section: AttributesSection? = null

    init {
        width = fill()
        height = fill()

        categories = linearContainer {
            width = fill()
            orientation = LinearContainer.Orientation.Vertical
            spacing = themed { gap.lg }
            padding = Padding(16f.dip)
        }
    }

    fun show(section: AttributesSection) {
        if (this.section == section) {
            return
        }
        endChange()
        picking = null
        this.section = section

        categories.clearChildren()
        updates.clear()

        when (section) {
            AttributesSection.Metadata -> {
                category(string.editor_category_song) {
                    metadata("Title", string.editor_title_romanized)
                    metadata("TitleUnicode", string.editor_title)
                    metadata("Artist", string.editor_artist_romanized)
                    metadata("ArtistUnicode", string.editor_artist)
                    metadata("Source", string.editor_source)
                    metadata("Tags", string.editor_tags)
                }
                category(string.editor_difficulty) {
                    metadata("Creator", string.editor_creator)
                    metadata("Version", string.editor_difficulty_name)
                }
            }

            AttributesSection.Files -> {
                category(string.editor_category_song) {
                    file(string.editor_audio, AUDIO_FILES, { editor.document.audioFilename }) { withAudio(it) }
                    previewTime()
                    option(string.editor_bank, { SampleBank.entries.drop(1) }, { SampleBank.parse(general("SampleSet")) }, EditorPropertiesPanel::bankName) {
                        setGeneral("SampleSet", it.name)
                    }
                }
                category(string.editor_background) {
                    file(string.editor_background, IMAGE_FILES, { editor.document.backgroundFilename.orEmpty() }) { withBackground(it) }
                    generalToggle("WidescreenStoryboard", string.editor_widescreen)
                    generalToggle("EpilepsyWarning", string.editor_epilepsy_warning)
                }
            }

            AttributesSection.Difficulty -> {
                category(string.editor_difficulty) {
                    option(string.editor_mapping_for, { listOf(true, false) }, { state.usesStandardCircleSize }, ::circleSizeName) {
                        state.usesStandardCircleSize = it
                        // It isn't in the document of a beatmap the editor didn't make.
                        invalidateValues()
                    }
                    difficulty("CircleSize", string.editor_circle_size, 5f, 0f, 10f, 0.1f)
                    // A beatmap without it takes the overall difficulty's.
                    difficulty("ApproachRate", string.editor_approach_rate, difficulty("OverallDifficulty") ?: 5f, 0f, 10f, 0.1f)
                    difficulty("OverallDifficulty", string.editor_overall_difficulty, 5f, 0f, 10f, 0.1f)
                    difficulty("HPDrainRate", string.editor_hp_drain, 5f, 0f, 10f, 0.1f)
                }
                category(string.editor_category_sliders) {
                    difficulty("SliderMultiplier", string.editor_slider_multiplier, 1.4f, 0.4f, 3.6f, 0.1f)
                    difficulty("SliderTickRate", string.editor_tick_rate, 1f, 0.5f, 4f, 0.5f)
                }
            }

            AttributesSection.Gameplay -> {
                category(string.editor_category_objects) {
                    slider(string.editor_stack_leniency, { general("StackLeniency")?.toFloatOrNull() ?: 0.7f }, 0.7f, 0f, 1f, 0.1f, { formatString("%.1f", it) }) {
                        setGeneral("StackLeniency", formatNumber((it * 10).roundToInt() / 10.0))
                    }
                }
                category(string.editor_category_screen) {
                    option(string.editor_countdown, { COUNTDOWNS.indices.toList() }, { general("Countdown")?.toIntOrNull() ?: 1 }, { COUNTDOWNS.getOrElse(it) { COUNTDOWNS[0] } }) {
                        setGeneral("Countdown", it.toString())
                    }
                    generalToggle("LetterboxInBreaks", string.editor_letterbox)
                }
            }

            AttributesSection.Colors -> category(string.editor_combo_colors) { comboColors() }
        }

        scrollY = 0f
        invalidateValues()
    }

    // Under a title, and apart from the one before, as the categories of the game's settings.
    private fun category(name: CharSequence, controls: () -> Unit) {
        if (updates.isNotEmpty()) {
            categories.box {
                width = fill()
                height = 2f.dip
                color = themed { palette.divider }
            }
        }
        content = categories.linearContainer {
            width = fill()
            orientation = LinearContainer.Orientation.Vertical
            spacing = themed { gap.md }

            text {
                width = fill()
                text = name
                fontSettings = themed { typography.h3 }
                color = themed { palette.accent }
            }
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

    private fun general(key: String) = editor.document[DocumentSection.GENERAL, key]
    private fun setGeneral(key: String, value: String) = editor.edit { with(DocumentSection.GENERAL, key, value) }

    private fun generalToggle(key: String, name: CharSequence) =
        toggle(name, { general(key) == "1" }) { setGeneral(key, if (it) "1" else "0") }

    // Of as many as there can be, those there are. Without any, the skin's are used.
    private fun comboColors() {
        row(string.editor_combo_colors_count) {
            val count = text {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                fontSettings = themed { typography.caption }
                color = themed { palette.accent }
            }
            fun button(code: Int, change: (List<Color4>) -> List<Color4>) = iconButton {
                icon = code
                variant = Button.Variant.Soft
                density = Button.Density.Small
                onActionUp = { editor.edit { withComboColors(change(comboColors)) } }
            }
            // osu! needs two at least.
            val remove = button(FAIcon.Minus) { if (it.size <= 2) emptyList() else it.dropLast(1) }
            val add = button(FAIcon.Plus) { colors -> if (colors.isEmpty()) DEFAULT_COLORS.take(2) else colors + DEFAULT_COLORS[colors.size % DEFAULT_COLORS.size] }

            updates += {
                val size = editor.document.comboColors.size
                count.text = if (size == 0) string.editor_combo_colors_skin else size.toString()
                remove.isEnabled = size > 0
                add.isEnabled = size < MAX_COLORS
            }
        }

        repeat(MAX_COLORS) { i ->
            val form = FormColorPicker()
            form.showResetButton = false
            form.showAlpha = false
            add(form, string.editor_combo_color.format(i + 1), { editor.document.comboColors.getOrNull(i) }) { color ->
                // Picked by dragging: it's a single change until the picker closes.
                picking = form
                beginChange()
                editor.edit { withComboColors(comboColors.mapIndexed { j, other -> if (j == i) color else other }) }
            }
            updates += { form.isVisible = i < editor.document.comboColors.size }
        }
    }

    private var picking: FormColorPicker? = null

    override fun onUpdate(clock: FrameClock) {
        if (picking?.dropdown?.isExpanded == false) {
            picking = null
            endChange()
        }
        super.onUpdate(clock)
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

    private companion object {
        const val MAX_COLORS = 8

        // osu!'s own.
        val DEFAULT_COLORS = listOf(Color4(255, 192, 0), Color4(0, 202, 0), Color4(18, 124, 255), Color4(242, 24, 57))

        // In the order of their values in the file.
        val COUNTDOWNS = listOf(string.editor_countdown_none, string.editor_countdown_normal, string.editor_countdown_half, string.editor_countdown_double)
    }
}
