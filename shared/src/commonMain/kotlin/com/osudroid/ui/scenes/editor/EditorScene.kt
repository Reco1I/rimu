package com.osudroid.ui.scenes.editor

import com.osudroid.BeatmapSelection
import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.UpdateDispatcher
import com.osudroid.data.BeatmapInfo
import com.osudroid.editor.BeatmapFiles
import com.osudroid.editor.BeatmapIssue
import com.osudroid.editor.EditorRecovery
import com.osudroid.editor.check
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.editor.document.HitSounds
import com.osudroid.editor.toTestBeatmap
import com.osudroid.editor.updateHitObjects
import com.osudroid.game.loading.PlayRequest
import com.osudroid.game.play.PlayerLoader
import com.osudroid.library.LibraryImport
import com.osudroid.library.store.StoreImporter
import com.osudroid.resources.Res.string
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.BeatmapSkinManager
import com.osudroid.skinning.SkinSounds
import com.osudroid.skinning.SkinTextures
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.scenes.ScaffoldScene
import com.osudroid.ui.scenes.mainmenu.MainScene
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.control.TabSelector
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.reco1l.verktex.ui.dialog.MessageDialog
import com.reco1l.verktex.ui.dialog.PromptDialog
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.toast.Toasts
import com.reco1l.verktex.ui.transformSequence
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okio.IOException
import okio.Path

/**
 * The beatmap editor: a light one, for the beatmaps of the library and new ones. It edits their hit objects on a grid,
 * their control points, their metadata and their files, see `docs/beatmap-editor.md`.
 *
 * What it's doing is in its [state], which its parts read as they update; the beatmap itself is a document of its file
 * ([BeatmapDocument]), so that what the editor doesn't know of it is saved as it was. The game reads it again in the
 * background as it changes, to show its objects as gameplay does ([EditorObjects]).
 *
 * @param isSaved Whether the library has [beatmap], false for a new one, which is stored as it's first saved
 * ([BeatmapFiles.createBeatmap], [BeatmapFiles.createDifficulty]).
 * @param recovered What the editor had as the game was closed, `null` to start from [beatmap] as it is.
 * @param onExit Called as it's left, with whether the library's beatmaps changed.
 */
class EditorScene(
    private var beatmap: BeatmapInfo,
    document: BeatmapDocument,
    private var isSaved: Boolean = true,
    recovered: EditorRecovery.Recovered? = null,
    private val onExit: (hasSaved: Boolean) -> Unit = {}
) : ScaffoldScene() {

    val state = EditorState(document, isSaved)

    private val editor
        get() = state.editor

    private val scope = OsuGame.createScope()

    // What wasn't saved is kept in it as it changes, for the game to be closed without losing it.
    private val recovery = recovered?.session ?: EditorRecovery.newSession()
    private var keptDocument: BeatmapDocument? = null
    private var sinceKept = 0f

    // Where it goes once the song is loaded, as the time can't go past it.
    private var initialTime = recovered?.time

    private val playfield = EditorPlayfield(state)
    private val controlPoints = ControlPointList(state).apply { isVisible = false }
    private val attributes = BeatmapAttributes(state, ::addFile).apply { isVisible = false }
    private val tools = EditorToolPanel(state)
    private val properties = EditorPropertiesPanel(state)
    // What's between the tools and the properties: what the tab shows.
    private val workspace = Container()
    private val timelinePanel = Container()
    private val tabs = TabSelector()
    private val metronome = EditorMetronome(state)
    private lateinit var undoButton: IconButton
    private lateinit var redoButton: IconButton

    // The document whose objects are shown, or being read.
    private var readDocument: BeatmapDocument? = null
    private var reading: Job? = null
    private var isStandardSizeRead = false

    // The names of the files shown and played, which follow the document's.
    private var shownSections: List<DocumentSection>? = null
    private var shownAudio = document.audioFilename
    private var shownBackground = document.backgroundFilename
    private var audioLoading: Job? = null
    private var waveformPath: String? = null

    // The files the beatmap had and doesn't anymore, or had for a while.
    private val replacedFiles = LinkedHashSet<String>()

    private var isReady = false
    private var isSaving = false
    private var hasSaved = false
    private var isLeaving = false

    // What's done once the exit's animation ends, null while it isn't playing.
    private var afterExit: (() -> Unit)? = null

    init {
        recovered?.savedDocument?.let { editor.markSaved(it) }

        topBar {
            padding = Padding(BAR_PADDING.dip, 4f.dip).extendIntoSafeArea()

            linearContainer {
                spacing = themed { gap.xs }
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft

                action(FAIcon.Bars) { showMenu(this) }
                +tabs.apply {
                    anchor = Anchor.CenterLeft
                    origin = Anchor.CenterLeft
                    tab(string.editor_tab_playfield, EditorTab.Playfield)
                    tab(string.editor_tab_timing, EditorTab.Timing)
                    tab(string.editor_tab_attributes, EditorTab.Attributes)
                    selectedTab = 0
                }
                undoButton = action(FAIcon.RotateLeft) { editor.undo() }
                redoButton = action(FAIcon.RotateRight) { editor.redo() }
            }
            linearContainer {
                spacing = themed { gap.xs }
                anchor = Anchor.CenterRight
                origin = Anchor.CenterRight

                +EditorSelectionBar(state)
                // At the end, where they stay as the selection's change.
                +EditorPlacementBar(state)
            }
        }

        body {
            padding = Padding.Zero.extendIntoSafeArea()

            linearContainer {
                width = fill()
                height = fill()

                +tools
                +workspace.apply {
                    width = fill()
                    height = fill()
                    scaleOrigin = Anchor.Center
                    clipping = ClipMode.Bounds
                    +playfield
                    +controlPoints
                    +attributes
                }
                +properties
                // At the edge, under the thumb.
                +timelinePanel.apply {
                    height = fill()
                    padding = Padding(6f.dip).extendIntoSafeArea()
                    background = Background.Color(themed { palette.inset.alpha(0.5f) })
                    +EditorTimeline(state)
                }
            }
        }

        bottomBar {
            padding = Padding(BAR_PADDING.dip, 4f.dip).extendIntoSafeArea()
            +EditorBottomBar(state)
        }
    }

    private fun LinearContainer.action(code: Int, onAction: IconButton.() -> Unit) = iconButton {
        variant = Button.Variant.Ghost
        density = Button.Density.Small
        width = EditorSelectionBar.BUTTON_SIZE.dip
        height = EditorSelectionBar.BUTTON_SIZE.dip
        icon = code
        onActionUp = { onAction() }
    }

    // Narrow, for the bar to have room for the selection's buttons on a small phone.
    private fun TabSelector.tab(name: CharSequence, tab: EditorTab) {
        addButton(name.toString()) { showTab(tab) }.padding = Padding(TAB_PADDING.dip, 0f.dip)
    }

    private fun showTab(tab: EditorTab) {
        controlPoints.timingPanel.endTapping()
        tabs.selectedTab = tab.ordinal
        state.tab = tab
        playfield.isVisible = tab == EditorTab.Playfield
        controlPoints.isVisible = tab == EditorTab.Timing
        attributes.isVisible = tab == EditorTab.Attributes
        // They place hit objects, and the properties are of what's selected: the other tabs have their room.
        tools.isVisible = tab == EditorTab.Playfield
        properties.isVisible = tab != EditorTab.Attributes
    }


    //region Lifecycle

    // Also when a test ends, which played the music and unloaded the beatmap's skin.
    override fun onEnter() {
        super.onEnter()
        BeatmapBackground.fadeBrightness(BACKGROUND_BRIGHTNESS)
        BeatmapBackground.show(editedBeatmap())
        // The music stops at its end, whichever scene it was opened from.
        OsuGame.music.isGaming = true
        isLeaving = false
        playEntrance()

        val audioPath = editedBeatmap().audioPath
        val fallbackLength = fallbackLength()

        audioLoading = scope.launch {
            BeatmapSkinManager.getInstance().loadBeatmapSkin(beatmap.setDirectory)
            SkinTextures.preloadGameplay()
            SkinSounds.preloadGameplay()

            state.clock.load(audioPath, fallbackLength)

            withContext(UpdateDispatcher) {
                OsuGame.music.volume = OsuSettings.musicVolume
                playfield.resetSkin()
                isReady = true
                initialTime?.let { state.clock.seek(it) }
                initialTime = null
            }
            readWaveform(audioPath)
        }
    }

    // It's kept while the song is the same, as a test ends.
    private suspend fun readWaveform(path: String) {
        if (path == waveformPath) {
            return
        }
        withContext(UpdateDispatcher) { state.waveform = null }

        val waveform = try {
            Verktex.audio.readWaveform(path, isExternal = true)
        } catch (e: IllegalStateException) {
            Logger.e(TAG, "Failed to read the waveform of $path", e)
            null
        }
        withContext(UpdateDispatcher) {
            state.waveform = waveform
            waveformPath = path
        }
    }

    override fun onLeave() {
        super.onLeave()

        // Another scene was shown meanwhile: what it was going to do isn't for that one.
        afterExit = null
        state.closeMenu()
        state.clock.pause()
        isReady = false
        playfield.resetSkin()
        scope.coroutineContext.cancelChildren()
        readDocument = null

        // The game can be closed in the middle of a test too.
        if (!isLeaving) {
            keepUnsaved()
        }

        if (isLeaving) {
            BeatmapSkinManager.setSkinEnabled(false)
            BeatmapSkinManager.getInstance().clearSkin()
        }
    }

    /**
     * Leaves the editor, asking first if there are changes that weren't saved.
     */
    fun back() = confirmUnsaved { leave() }

    // Calls action once what wasn't saved is, or the player doesn't want it.
    private fun confirmUnsaved(action: () -> Unit) {
        if (!editor.hasChanges) {
            action()
            return
        }

        MessageDialog().apply {
            title = string.editor_unsaved_title
            text = string.editor_unsaved_message
            addButton {
                text = string.editor_save
                variant = Button.Variant.Solid
                onActionUp = {
                    hide()
                    save(action)
                }
            }
            addButton {
                text = string.editor_discard
                onActionUp = {
                    hide()
                    action()
                }
            }
            addButton {
                text = string.editor_cancel
                onActionUp = { hide() }
            }
        }.show()
    }

    private fun leave() = exit {
        isLeaving = true

        // A new beatmap that wasn't saved isn't one to go back to: the one selected before is.
        val selected = if (isSaved) beatmap else BeatmapSelection.beatmap
        val isSameSong = selected != null && selected.audioPath == editedBeatmap().audioPath
        val time = state.clock.time

        Verktex.popScene()

        // The menu plays its song itself as it's entered.
        if (selected != null && Settings[OsuSettings.PlayMusicPreview] && Verktex.scene !is MainScene) {
            OsuGame.music.resumePreviewAfterPlay(selected, if (isSameSong) time.toFloat() else Float.MAX_VALUE)
        }
        BeatmapBackground.show(BeatmapSelection.beatmap)
        cleanUpFiles()
        onExit(hasSaved)
    }

    // Lets go of the files picked that weren't saved, and of those the beatmap's replaced.
    private fun cleanUpFiles() {
        OsuGame.scope.launch { recovery?.close() }
        BeatmapFiles.discardDrafts(beatmap.setDirectory)
        if (!hasSaved) {
            return
        }

        val directory = beatmap.setDirectory
        val replaced = replacedFiles.toList()

        OsuGame.scope.launch {
            try {
                if (replaced.isNotEmpty()) {
                    StoreImporter.removeUnusedFiles(directory, replaced)
                }
            } catch (e: IOException) {
                Logger.e(TAG, "Failed to remove the replaced files of $directory", e)
            }
            // The files saved over aren't of any beatmap anymore.
            LibraryImport.cleanUpStore()
        }
    }

    //endregion

    //region Transitions

    // The bars and the panels slide in from the edges they're at, and the playfield grows between them.
    private fun playEntrance() {
        clearTransforms()
        alpha = 1f

        topBar?.slideIn(0f, -BAR_SLIDE, 0f)
        tools.slideIn(-PANEL_SLIDE, 0f, 0.05f)
        bottomBar?.slideIn(0f, BAR_SLIDE, 0.1f)
        properties.slideIn(PANEL_SLIDE, 0f, 0.05f)
        timelinePanel.slideIn(PANEL_SLIDE, 0f, 0.1f)

        workspace.apply {
            clearTransforms()
            alpha = 0f
            scale = WORKSPACE_SCALE
            transformSequence(0.05f) {
                fadeIn(0.4f, Easing.OutCubic)
                scaleTo(1f, 0.55f, Easing.OutCubic)
            }
        }
    }

    private fun Component.slideIn(fromX: Float, fromY: Float, delay: Float) {
        clearTransforms()
        alpha = 0f
        translationX = fromX.dip
        translationY = fromY.dip
        transformSequence(delay) {
            fadeIn(0.4f, Easing.OutCubic)
            translateToX(0f, 0.55f, Easing.OutCubic)
            translateToY(0f, 0.55f, Easing.OutCubic)
        }
    }

    /**
     * Plays the entrance backwards, faster as nothing is to be read anymore, then does [action], which shows another
     * scene. The editor takes no presses meanwhile.
     */
    private fun exit(action: () -> Unit) {
        if (afterExit != null) {
            return
        }
        afterExit = action
        state.closeMenu()
        state.clock.pause()

        topBar?.slideOut(0f, -BAR_SLIDE)
        bottomBar?.slideOut(0f, BAR_SLIDE)
        tools.slideOut(-PANEL_SLIDE, 0f)
        properties.slideOut(PANEL_SLIDE, 0f)
        timelinePanel.slideOut(PANEL_SLIDE, 0f)

        workspace.clearTransforms()
        workspace.scaleTo(WORKSPACE_SCALE, EXIT_DURATION, Easing.InCubic)

        clearTransforms()
        // Its background with it.
        fadeTo(0f, EXIT_DURATION, Easing.InCubic).after {
            // The scenes don't change in the middle of an update.
            Verktex.scheduleOnUpdate {
                val afterExit = afterExit
                this.afterExit = null
                afterExit?.invoke()
            }
        }
    }

    private fun Component.slideOut(toX: Float, toY: Float) {
        clearTransforms()
        transformSequence {
            translateToX(toX.dip.toPixels(), EXIT_DURATION, Easing.InCubic)
            translateToY(toY.dip.toPixels(), EXIT_DURATION, Easing.InCubic)
        }
    }

    //endregion

    //region Update

    override fun onUpdate(clock: FrameClock) {
        state.clock.update(clock.elapsedFrameTime)
        metronome.update()

        updateHistoryButtons()

        if (isReady) {
            updateFiles()
        }
        sinceKept += clock.elapsedFrameTime
        // At once as the game goes to the background, where Android may close it.
        if (isReady && editor.document !== keptDocument && (!Verktex.isActive.value || sinceKept >= KEEP_INTERVAL && !editor.isInGesture)) {
            keepUnsaved()
        }
        if (isReady && reading?.isActive != true && (editor.document !== readDocument || state.usesStandardCircleSize != isStandardSizeRead)) {
            read(editor.document)
        }
        super.onUpdate(clock)
    }

    private fun keepUnsaved() {
        val recovery = recovery ?: return
        val document = editor.document
        val savedDocument = editor.savedDocument
        val directory = beatmap.setDirectory
        val filename = if (isSaved) beatmap.filename else null
        val time = state.clock.time
        keptDocument = document
        sinceKept = 0f

        // In the game's scope: a test, which leaves this scene, doesn't stop it.
        OsuGame.scope.launch { recovery.write(document, savedDocument, directory, filename, time) }
    }

    // Also as they're undone.
    private fun updateFiles() {
        val document = editor.document
        // Changes of the objects leave the sections as they are.
        if (document.sections === shownSections) {
            return
        }
        shownSections = document.sections

        if (document.backgroundFilename != shownBackground) {
            shownBackground?.let { replacedFiles += it }
            shownBackground = document.backgroundFilename
            BeatmapBackground.show(editedBeatmap())
        }
        if (document.audioFilename != shownAudio) {
            replacedFiles += shownAudio
            shownAudio = document.audioFilename
            loadAudio()
        }
    }

    private fun loadAudio() {
        state.clock.pause()

        val path = editedBeatmap().audioPath
        val fallbackLength = fallbackLength()
        val previous = audioLoading

        audioLoading = scope.launch {
            // In the order they were chosen.
            previous?.join()
            state.clock.load(path, fallbackLength)
            withContext(UpdateDispatcher) {
                OsuGame.music.volume = OsuSettings.musicVolume
                state.clock.seek(state.clock.time)
            }
            readWaveform(path)
        }
    }

    // How long the silent track of a beatmap whose music can't be played is, in milliseconds.
    private fun fallbackLength(): Double {
        val document = editor.document
        return (document.hitObjects.maxOfOrNull { document.endTimeOf(it) } ?: 0.0) + SILENT_TRACK_EXCESS
    }

    // The beatmap with the files the document has now, which may not be saved.
    private fun editedBeatmap() = editor.document.let { beatmap.copy(audioFilename = it.audioFilename, backgroundFilename = it.backgroundFilename) }

    private fun addFile(file: Path) = BeatmapFiles.addDraft(beatmap.setDirectory, file)

    private fun updateHistoryButtons() {
        undoButton.isEnabled = editor.canUndo
        redoButton.isEnabled = editor.canRedo
    }

    // One at a time: what changes meanwhile is read once it ends.
    private fun read(document: BeatmapDocument) {
        readDocument = document
        val usesStandardCircleSize = state.usesStandardCircleSize
        isStandardSizeRead = usesStandardCircleSize

        reading = scope.launch {
            try {
                val objects = EditorObjects.of(document, beatmap.path, this, usesStandardCircleSize)
                ensureActive()
                withContext(UpdateDispatcher) { state.objects = objects }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e(TAG, "Failed to read the beatmap edited", e)
            }
        }
    }

    //endregion

    //region Input

    override fun onInputEvent(event: InputEvent): Boolean {
        // What was pressed before is still released.
        if (afterExit != null && (event is KeyboardEvent || event is PointerEvent && event.action == PointerEvent.Action.Down)) {
            return true
        }

        if (event is KeyboardEvent) {
            state.isCtrlPressed = event.ctrlPressed || event.metaPressed
            state.isShiftPressed = event.shiftPressed
        }

        if (event is PointerEvent && event.action == PointerEvent.Action.Down) {
            // What was being written is a change of its own, before what's pressed makes another or undoes it.
            properties.endChange()
            attributes.endChange()
            controlPoints.timingPanel.onPressed(event.x, event.y)
            updateHistoryButtons()
        }

        if (super.onInputEvent(event)) {
            return true
        }
        if (event !is KeyboardEvent || event.action != KeyboardEvent.Action.Down) {
            return false
        }

        if (event.isBackPress) {
            when {
                state.closeMenu() -> Unit
                state.sliderPoints.isNotEmpty() -> state.sliderPoints = emptyList()
                else -> back()
            }
            return true
        }
        // The keys are the text's while one is being written, in a menu.
        return Verktex.focusedComponent == null && onShortcut(event.key)
    }

    private fun onShortcut(key: KeyboardEvent.Key): Boolean {
        // The selection isn't what's edited there.
        if (state.tab == EditorTab.Attributes && isForObjects(key)) {
            return false
        }

        if (state.isCtrlPressed) {
            when (key) {
                KeyboardEvent.Key.Z -> if (state.isShiftPressed) editor.redo() else editor.undo()
                KeyboardEvent.Key.Y -> editor.redo()
                KeyboardEvent.Key.S -> save()
                KeyboardEvent.Key.A -> editor.select(editor.document.hitObjects.mapTo(LinkedHashSet()) { it.id })
                KeyboardEvent.Key.C -> editor.copySelected()
                KeyboardEvent.Key.X -> {
                    editor.copySelected()
                    editor.deleteSelected()
                }
                KeyboardEvent.Key.V -> editor.paste(state.placementTime)
                KeyboardEvent.Key.B -> state.toggleBookmark()
                KeyboardEvent.Key.Left -> state.goToBookmark(forward = false)
                KeyboardEvent.Key.Right -> state.goToBookmark(forward = true)
                else -> return false
            }
            return true
        }

        when (key) {
            KeyboardEvent.Key.Space -> if (state.clock.isPlaying) state.clock.pause() else state.clock.play()
            KeyboardEvent.Key.Left, KeyboardEvent.Key.Up -> state.step(forward = false)
            KeyboardEvent.Key.Right, KeyboardEvent.Key.Down -> state.step(forward = true)
            KeyboardEvent.Key.Home -> state.clock.seek(0.0)
            KeyboardEvent.Key.End -> state.clock.seek(state.clock.length)
            KeyboardEvent.Key.Delete, KeyboardEvent.Key.Backspace -> state.delete()
            KeyboardEvent.Key.Enter -> state.finishSlider()
            KeyboardEvent.Key.Digit1 -> state.tool = EditorTool.Select
            KeyboardEvent.Key.Digit2 -> state.tool = EditorTool.Circle
            KeyboardEvent.Key.Digit3 -> state.tool = EditorTool.Slider
            KeyboardEvent.Key.Digit4 -> state.tool = EditorTool.Spinner
            KeyboardEvent.Key.Digit5 -> state.tool = EditorTool.Polygon
            KeyboardEvent.Key.Q -> state.toggleNewCombo()
            KeyboardEvent.Key.W -> toggleSound(HitSounds.WHISTLE)
            KeyboardEvent.Key.E -> toggleSound(HitSounds.FINISH)
            KeyboardEvent.Key.R -> toggleSound(HitSounds.CLAP)
            KeyboardEvent.Key.F5 -> test()
            else -> return false
        }
        return true
    }

    private fun isForObjects(key: KeyboardEvent.Key) = when (key) {
        KeyboardEvent.Key.A, KeyboardEvent.Key.C, KeyboardEvent.Key.X, KeyboardEvent.Key.V,
        KeyboardEvent.Key.Q, KeyboardEvent.Key.W, KeyboardEvent.Key.E, KeyboardEvent.Key.R,
        KeyboardEvent.Key.Delete, KeyboardEvent.Key.Backspace -> true
        else -> false
    }

    private fun toggleSound(bit: Int) {
        val enable = editor.selection.any { editor.document.hitObject(it)?.hasSound(bit) == false }
        editor.edit { updateHitObjects(editor.selection) { it.withSound(bit, enable) } }
    }

    //endregion

    //region Menu

    private fun showMenu(trigger: IconButton) {
        state.showMenu(Dropdown(trigger).apply menu@{
            matchesTriggerWidth = false

            fun item(name: CharSequence, icon: Int, onSelect: () -> Unit) = addButton {
                text = name
                fixedWidthIcons = true
                leadingIcon = faSolidIcon(icon)
                onActionUp = {
                    this@menu.hide()
                    onSelect()
                }
            }

            item(string.editor_save, FAIcon.FloppyDisk) { save() }
            // Of one the library has: a new one is only saved.
            if (isSaved) {
                if (!editor.document.isMadeByEditor) {
                    item(string.editor_overwrite, FAIcon.FileImport) { confirmOverwrite() }
                } else {
                    item(string.editor_save_as, FAIcon.Copy) { promptCopy() }
                }
                item(string.editor_new_difficulty, FAIcon.FileCirclePlus) { confirmUnsaved { createDifficulty() } }
            }
            // There's none on the web, whose files are in memory.
            if (Platform.storage.downloadsDirectory != null) {
                item(string.editor_export, FAIcon.FileExport) { export() }
            }
            item(string.editor_test, FAIcon.Play) { test() }
            item(string.editor_check, FAIcon.ListCheck) { check() }
            addSeparator()
            addToggle(string.editor_waveform, FAIcon.WaveSquare, Settings[OsuSettings.EditorShowsWaveform]) {
                Settings[OsuSettings.EditorShowsWaveform] = it
            }
            addToggle(string.editor_play_hit_sounds, FAIcon.VolumeHigh, Settings[OsuSettings.EditorPlaysHitSounds]) {
                Settings[OsuSettings.EditorPlaysHitSounds] = it
            }
            addToggle(string.editor_advance, FAIcon.ForwardStep, Settings[OsuSettings.EditorAdvancesAfterPlacing]) {
                Settings[OsuSettings.EditorAdvancesAfterPlacing] = it
            }
            addSeparator()
            item(string.editor_exit, FAIcon.ArrowLeft) { back() }
        })
    }

    /**
     * Shows what's likely to be a mistake in the beatmap, each leading to where it is.
     */
    fun check() {
        val document = editor.document

        scope.launch {
            val issues = document.check()

            withContext(UpdateDispatcher) {
                if (issues.isEmpty()) Toasts.show(string.editor_check_passed)
                else BeatmapCheckDialog(issues, ::showIssue, state::resnap).show()
            }
        }
    }

    private fun showIssue(issue: BeatmapIssue) {
        showTab(
            when (issue.kind) {
                BeatmapIssue.Kind.NoTiming -> EditorTab.Timing
                BeatmapIssue.Kind.NoObjects -> EditorTab.Playfield
                else -> if (issue.hitObject != null) EditorTab.Playfield else EditorTab.Attributes
            }
        )
        when (issue.kind) {
            BeatmapIssue.Kind.NoAudio, BeatmapIssue.Kind.NoBackground, BeatmapIssue.Kind.NoPreviewTime -> attributes.show(AttributesSection.Files)
            BeatmapIssue.Kind.MissingMetadata, BeatmapIssue.Kind.NotRomanized -> attributes.show(AttributesSection.Metadata)
            else -> Unit
        }
        issue.hitObject?.let { editor.select(setOf(it)) }
        issue.time?.let {
            state.clock.pause()
            state.clock.seek(it)
        }
    }

    /**
     * Plays the beatmap as it is from the editor's time, coming back to it once it ends.
     */
    fun test() {
        state.clock.pause()
        val document = editor.document
        val time = state.clock.time
        val edited = editedBeatmap()
        val usesStandardCircleSize = state.usesStandardCircleSize

        scope.launch {
            val tested = document.toTestBeatmap(beatmap.path, time, usesStandardCircleSize, this)

            withContext(UpdateDispatcher) {
                if (tested == null) Toasts.show(string.editor_no_objects)
                else exit { PlayerLoader().start(PlayRequest.editorTest(edited, tested)) }
            }
        }
    }

    /**
     * Goes on with a new difficulty of the same set, whose name is asked, made from the beatmap as it was last saved.
     */
    private fun createDifficulty() {
        val document = editor.savedDocument ?: return

        promptNewDifficulty(beatmap) { name ->
            val created = document.asNewDifficulty(name)
            val info = BeatmapFiles.createDifficulty(created, beatmap)

            exit {
                isLeaving = true
                cleanUpFiles()
                val hasSavedBefore = hasSaved
                Verktex.replaceScene(EditorScene(info, created, isSaved = false) { onExit(it || hasSavedBefore) })
            }
        }
    }

    /**
     * Writes the beatmap's set to the downloads folder as a `.osz` file, saving what wasn't first.
     */
    private fun export() {
        if (editor.hasChanges) save { exportSaved() } else exportSaved()
    }

    private fun exportSaved() {
        val exported = beatmap

        OsuGame.scope.launch {
            val file = try {
                val folder = Platform.storage.downloadsDirectory
                if (folder != null && OsuGameHost.current.requestStorageAccess()) BeatmapFiles.export(exported, folder) else null
            } catch (e: IOException) {
                Logger.e(TAG, "Failed to export ${exported.setDirectory}", e)
                null
            }

            withContext(UpdateDispatcher) {
                Toasts.showLong(if (file != null) string.editor_exported.format(file.toString()) else string.editor_export_failed)
            }
        }
    }

    //endregion

    //region Saving

    /**
     * Saves the beatmap: over its file if the editor made it, otherwise as another difficulty of its set, whose name is
     * asked. [onSaved] is called once it is.
     */
    fun save(onSaved: () -> Unit = {}) {
        if (editor.document.isMadeByEditor) overwrite(onSaved) else promptCopy(onSaved)
    }

    private fun overwrite(onSaved: () -> Unit = {}) {
        val document = editor.document
        store({ if (isSaved) BeatmapFiles.save(document, beatmap) else BeatmapFiles.saveNew(document, beatmap) }) {
            editor.markSaved(document)
            onSaved()
        }
    }

    private fun confirmOverwrite() {
        ConfirmDialog().apply {
            title = string.editor_overwrite
            text = string.editor_overwrite_message
            onConfirm = { overwrite() }
        }.show()
    }

    private fun promptCopy(onSaved: () -> Unit = {}) {
        val name = editor.document[DocumentSection.METADATA, "Version"].orEmpty()
        // One already renamed keeps its name.
        val suggested = if (BeatmapFiles.hasDifficulty(beatmap, name)) BeatmapFiles.suggestedName(beatmap, name) else name

        promptDifficultyName(string.editor_copy_title, string.editor_copy_message, suggested, string.editor_save, beatmap) { saveCopy(it, onSaved) }
    }

    private fun saveCopy(name: String, onSaved: () -> Unit) {
        val copy = editor.document.asCopy(name)

        store({ BeatmapFiles.saveCopy(copy, beatmap) }) {
            // It's the copy that's edited from now on, whatever is undone.
            editor.changeWithHistory { it.asCopy(name) }
            editor.markSaved(copy)
            onSaved()
        }
    }

    // In the game's scope: leaving the editor doesn't stop it.
    private fun store(write: suspend () -> BeatmapInfo, onStored: () -> Unit) {
        if (isSaving) {
            return
        }
        isSaving = true

        OsuGame.scope.launch {
            val saved = try {
                write()
            } catch (e: IOException) {
                Logger.e(TAG, "Failed to save the beatmap", e)
                null
            }

            withContext(UpdateDispatcher) {
                isSaving = false

                if (saved == null) {
                    Toasts.showLong(string.editor_save_failed)
                } else {
                    beatmap = saved
                    isSaved = true
                    BeatmapSelection.beatmap = saved
                    hasSaved = true
                    Toasts.show(string.editor_saved)
                    onStored()
                    // There's nothing to recover anymore, unless it changed meanwhile.
                    if (!isLeaving) keepUnsaved()
                }
            }
        }
    }

    //endregion

    companion object {
        private const val TAG = "EditorScene"
        private const val BAR_PADDING = 8f
        private const val TAB_PADDING = 10f

        // How far the bars and the panels slide, in dips, and how small the playfield starts.
        private const val BAR_SLIDE = 20f
        private const val PANEL_SLIDE = 32f
        private const val WORKSPACE_SCALE = 0.94f
        private const val EXIT_DURATION = 0.2f

        private const val BACKGROUND_BRIGHTNESS = 0.25f

        // How long after the last time what wasn't saved is kept again, in seconds.
        private const val KEEP_INTERVAL = 5f

        // How long the silent track of a beatmap without music goes on past its last object, in milliseconds.
        private const val SILENT_TRACK_EXCESS = 5000.0

        /**
         * Reads the file of [beatmap] and shows the editor on it, telling the player if it can't be read.
         */
        fun open(beatmap: BeatmapInfo, onExit: (hasSaved: Boolean) -> Unit = {}) = read(beatmap) { document ->
            Verktex.pushScene(EditorScene(beatmap, document, onExit = onExit))
        }

        /**
         * Asks the name of a new difficulty of the set of [beatmap], and shows the editor on it. It has the metadata, the
         * files and the timing of [beatmap].
         */
        fun openNewDifficulty(beatmap: BeatmapInfo, onExit: (hasSaved: Boolean) -> Unit = {}) = promptNewDifficulty(beatmap) { name ->
            read(beatmap) { document ->
                val created = document.asNewDifficulty(name)
                Verktex.pushScene(EditorScene(BeatmapFiles.createDifficulty(created, beatmap), created, isSaved = false, onExit = onExit))
            }
        }

        /**
         * Asks the player what to do with the beatmaps that weren't saved as the game was closed, if there are any: going on
         * with one, deleting it, or being asked the next time.
         */
        fun offerRecovery() {
            OsuGame.scope.launch {
                val pending = EditorRecovery.findPending()
                withContext(UpdateDispatcher) { offerRecovery(pending) }
            }
        }

        private fun offerRecovery(pending: List<EditorRecovery.Pending>) {
            val lost = pending.firstOrNull() ?: return

            MessageDialog().apply {
                title = string.editor_recover_title
                text = string.editor_recover_message.format(lost.name)
                addButton {
                    text = string.editor_recover
                    variant = Button.Variant.Solid
                    onActionUp = {
                        hide()
                        recover(lost)
                    }
                }
                addButton {
                    text = string.editor_discard
                    onActionUp = {
                        hide()
                        OsuGame.scope.launch { lost.discard() }
                        offerRecovery(pending.drop(1))
                    }
                }
                addButton {
                    text = string.editor_recover_later
                    onActionUp = { hide() }
                }
            }.show()
        }

        private fun recover(lost: EditorRecovery.Pending) {
            OsuGame.scope.launch {
                val recovered = try {
                    lost.recover()
                } catch (e: IOException) {
                    Logger.e(TAG, "Failed to recover ${lost.name}", e)
                    null
                } catch (e: IllegalArgumentException) {
                    Logger.e(TAG, "Failed to recover ${lost.name}", e)
                    null
                }

                withContext(UpdateDispatcher) {
                    if (recovered == null) Toasts.showLong(string.editor_open_failed)
                    else Verktex.pushScene(EditorScene(recovered.beatmap, recovered.document, recovered.savedDocument != null, recovered))
                }
            }
        }

        private fun promptNewDifficulty(beatmap: BeatmapInfo, onChosen: (name: String) -> Unit) =
            promptDifficultyName(string.editor_new_difficulty, string.editor_new_difficulty_message, "", string.editor_create, beatmap, onChosen)

        // Asks for a name no difficulty of the beatmap's set has.
        private fun promptDifficultyName(
            title: CharSequence, message: CharSequence, name: String, action: CharSequence, beatmap: BeatmapInfo, onChosen: (name: String) -> Unit
        ) {
            PromptDialog(TextInput()).apply dialog@{
                this.title = title
                text = message
                value = name

                addButton {
                    text = action
                    variant = Button.Variant.Solid
                    onActionUp = action@{
                        val chosen = this@dialog.value.trim()
                        if (chosen.isEmpty() || BeatmapFiles.hasDifficulty(beatmap, chosen)) {
                            Toasts.show(string.editor_name_taken)
                            return@action
                        }
                        this@dialog.hide()
                        onChosen(chosen)
                    }
                }
                addButton {
                    text = string.editor_cancel
                    onActionUp = { this@dialog.hide() }
                }
            }.show()
        }

        // Calls onRead on the update thread, or tells the player that it can't be read.
        private fun read(beatmap: BeatmapInfo, onRead: (BeatmapDocument) -> Unit) {
            OsuGame.scope.launch {
                val document = try {
                    BeatmapFiles.load(beatmap)
                } catch (e: IOException) {
                    Logger.e(TAG, "Failed to read ${beatmap.path}", e)
                    null
                } catch (e: IllegalArgumentException) {
                    Logger.e(TAG, "Failed to read ${beatmap.path}", e)
                    null
                }

                withContext(UpdateDispatcher) {
                    if (document == null) Toasts.showLong(string.editor_open_failed)
                    else onRead(document)
                }
            }
        }
    }
}
