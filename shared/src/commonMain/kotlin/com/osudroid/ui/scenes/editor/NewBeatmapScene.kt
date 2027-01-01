package com.osudroid.ui.scenes.editor

import com.osudroid.editor.BeatmapFiles
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.resources.Res.string
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.scenes.ScaffoldScene
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.control.Select
import com.reco1l.verktex.ui.form.FormControl
import com.reco1l.verktex.ui.form.FormFilePicker
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.form.FormSelect
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.toast.Toasts
import com.reco1l.verktex.ui.transformSequence
import okio.IOException
import okio.Path

/**
 * Asks for what a new beatmap needs, a song and how it's called, and shows the editor on it. Nothing is stored until it's
 * saved there.
 */
class NewBeatmapScene : ScaffoldScene() {

    private var audioFile: Path? = null
    private var backgroundFile: Path? = null

    // Whether the editor has the files picked, which are deleted otherwise.
    private var isCreated = false

    /**
     * The control the song is picked with.
     */
    val audioForm = FormFilePicker().apply {
        label = string.editor_audio
        filter = AUDIO_FILES
        placeholder = string.editor_choose_file
        onFilePicked = ::onAudioPicked
    }

    /**
     * The control the background is picked with, which a beatmap doesn't need.
     */
    val backgroundForm = FormFilePicker().apply {
        label = string.editor_background
        filter = IMAGE_FILES
        placeholder = string.editor_choose_file
        onFilePicked = {
            delete(backgroundFile)
            backgroundFile = it
        }
    }

    private val titleForm = input(string.editor_title)
    private val artistForm = input(string.editor_artist)
    private val creatorForm = input(string.editor_creator, Settings[OsuSettings.OnlineUsername])
    private val versionForm = input(string.editor_difficulty_name, "Normal")

    // How large the circles are: it's kept in the beatmap, and can be changed in its attributes.
    private val gameForm = FormSelect(listOf(Settings[OsuSettings.EditorUsesStandardCircleSize])).apply {
        label = string.editor_mapping_for
        options = listOf(true, false).map { Select.Option(it, circleSizeName(it)) }
        showResetButton = false
    }

    init {
        background = Background.Color(themed { palette.surface })

        topBar {
            linearContainer {
                spacing = themed { gap.md }

                textButton {
                    text = "Back"
                    leadingIcon = faSolidIcon(FAIcon.ArrowLeft)
                    onActionUp = { back() }
                }
                text {
                    anchor = Anchor.CenterLeft
                    origin = Anchor.CenterLeft
                    text = string.editor_new_beatmap
                    fontSettings = themed { typography.body }
                    color = themed { palette.accent }
                }
            }
            textButton {
                anchor = Anchor.CenterRight
                origin = Anchor.CenterRight
                text = string.editor_create
                leadingIcon = faSolidIcon(FAIcon.Check)
                variant = Button.Variant.Solid
                onActionUp = { create() }
            }
        }

        body {
            padding = Padding.Zero.extendIntoSafeArea()

            // It may not fit in a phone's height, less so with its keyboard shown.
            scrollableContainer {
                width = fill()
                height = fill()
                scrollAxes = Axis.Y

                linearContainer {
                    width = fill()
                    padding = Padding(24f.dip)
                    spacing = 24f.dip

                    column(audioForm, backgroundForm, gameForm)
                    column(titleForm, artistForm, creatorForm, versionForm)
                }
            }
        }
    }


    override fun onEnter() {
        super.onEnter()

        // Entrance: the top bar slides down, the form rises.
        topBar {
            clearTransforms()
            alpha = 0f
            translationY = (-20f).dip
            transformSequence {
                fadeIn(0.4f, Easing.OutCubic)
                translateToY(0f, 0.55f, Easing.OutCubic)
            }
        }
        body {
            clearTransforms()
            alpha = 0f
            translationY = 32f.dip
            transformSequence(0.05f) {
                fadeIn(0.4f, Easing.OutCubic)
                translateToY(0f, 0.55f, Easing.OutCubic)
            }
        }
    }

    override fun onLeave() {
        super.onLeave()
        if (!isCreated) {
            delete(audioFile)
            delete(backgroundFile)
        }
    }

    // Back leaves it, once no component consumed it.
    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event is KeyboardEvent && event.isBackPress) {
            back()
            return true
        }
        return false
    }

    private fun back() {
        Verktex.withTreeLock { Verktex.popScene() }
    }

    private fun input(name: CharSequence, value: String = "") = FormInput(value).apply {
        label = name
        showResetButton = false
    }

    private fun LinearContainer.column(vararg forms: FormControl<*, *>) = linearContainer {
        orientation = LinearContainer.Orientation.Vertical
        width = fill()
        spacing = themed { gap.md }
        forms.forEach { +it }
    }

    // Songs are often named "artist - title": it's suggested while nothing was written.
    private fun onAudioPicked(file: Path) {
        delete(audioFile)
        audioFile = file

        val parts = file.name.substringBeforeLast('.').split(" - ", limit = 2).map { it.trim() }
        if (titleForm.value.isBlank()) {
            titleForm.value = parts.last()
            if (parts.size == 2 && artistForm.value.isBlank()) {
                artistForm.value = parts.first()
            }
        }
    }

    private fun create() {
        val audio = audioFile
        if (audio == null || titleForm.value.isBlank() || versionForm.value.isBlank()) {
            Toasts.show(string.editor_new_beatmap_incomplete)
            return
        }

        val isStandard = gameForm.value.firstOrNull() == true
        Settings[OsuSettings.EditorUsesStandardCircleSize] = isStandard

        // The set is made first, as its name is where the files are found.
        val document = BeatmapDocument.create(titleForm.value, artistForm.value, creatorForm.value, versionForm.value, audioFilename = "")
            .withStandardCircleSize(isStandard)
        val beatmap = BeatmapFiles.createBeatmap(document)

        var withFiles = document.withAudio(BeatmapFiles.addDraft(beatmap.setDirectory, audio))
        backgroundFile?.let { withFiles = withFiles.withBackground(BeatmapFiles.addDraft(beatmap.setDirectory, it)) }

        isCreated = true
        // Leaving the editor goes back to the menu, not here.
        Verktex.replaceScene(EditorScene(beatmap, withFiles, isSaved = false))
    }

    private fun delete(file: Path?) {
        try {
            file?.let { Platform.fileSystem.delete(it, mustExist = false) }
        } catch (_: IOException) {
            // Left in the cache, which the system clears.
        }
    }
}
