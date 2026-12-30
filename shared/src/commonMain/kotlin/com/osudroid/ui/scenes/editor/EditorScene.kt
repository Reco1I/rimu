package com.osudroid.ui.scenes.editor

import com.osudroid.BeatmapSelection
import com.osudroid.OsuGame
import com.osudroid.UpdateDispatcher
import com.osudroid.data.BeatmapInfo
import com.osudroid.editor.BeatmapFiles
import com.osudroid.editor.document.BeatmapDocument
import com.osudroid.editor.document.DocumentSection
import com.osudroid.editor.document.HitSounds
import com.osudroid.editor.toTestBeatmap
import com.osudroid.editor.updateHitObjects
import com.osudroid.game.loading.PlayRequest
import com.osudroid.game.play.PlayerLoader
import com.osudroid.library.LibraryImport
import com.osudroid.resources.Res.string
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.BeatmapSkinManager
import com.osudroid.skinning.SkinSounds
import com.osudroid.skinning.SkinTextures
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.scenes.ScaffoldScene
import com.reco1l.verktex.Logger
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

/**
 * The beatmap editor: a light one, for the beatmaps of the library. It edits their hit objects on a grid, their control
 * points and their metadata, see `docs/beatmap-editor.md`.
 *
 * What it's doing is in its [state], which its parts read as they update; the beatmap itself is a document of its file
 * ([BeatmapDocument]), so that what the editor doesn't know of it is saved as it was. The game reads it again in the
 * background as it changes, to show its objects as gameplay does ([EditorObjects]).
 *
 * @param onExit Called as it's left, with whether the library's beatmaps changed.
 */
class EditorScene(
    private var beatmap: BeatmapInfo,
    document: BeatmapDocument,
    private val onExit: (hasSaved: Boolean) -> Unit = {}
) : ScaffoldScene() {

    val state = EditorState(document)

    private val editor
        get() = state.editor

    private val scope = OsuGame.createScope()

    private val playfield = EditorPlayfield(state)
    private val controlPoints = ControlPointList(state).apply { isVisible = false }
    private val details = BeatmapDetails(state).apply { isVisible = false }
    private val tools = EditorToolPanel(state)
    private val properties = EditorPropertiesPanel(state)
    // What's between the tools and the properties: what the tab shows.
    private val workspace = Container()
    private val timelinePanel = Container()
    private lateinit var undoButton: IconButton
    private lateinit var redoButton: IconButton

    // The document whose objects are shown, or being read.
    private var readDocument: BeatmapDocument? = null
    private var reading: Job? = null

    private var isReady = false
    private var isSaving = false
    private var hasSaved = false
    private var isLeaving = false

    // What's done once the exit's animation ends, null while it isn't playing.
    private var afterExit: (() -> Unit)? = null

    init {
        topBar {
            padding = Padding(BAR_PADDING.dip, 4f.dip).extendIntoSafeArea()

            linearContainer {
                spacing = themed { gap.xs }
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft

                action(FAIcon.Bars) { showMenu(this) }
                +TabSelector().apply {
                    anchor = Anchor.CenterLeft
                    origin = Anchor.CenterLeft
                    tab(string.editor_tab_playfield, EditorTab.Playfield)
                    tab(string.editor_tab_control_points, EditorTab.ControlPoints)
                    tab(string.editor_tab_beatmap, EditorTab.Beatmap)
                    selectedTab = 0
                }
                undoButton = action(FAIcon.RotateLeft) { editor.undo() }
                redoButton = action(FAIcon.RotateRight) { editor.redo() }
            }
            +EditorSelectionBar(state)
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
                    +details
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
        state.tab = tab
        playfield.isVisible = tab == EditorTab.Playfield
        controlPoints.isVisible = tab == EditorTab.ControlPoints
        details.isVisible = tab == EditorTab.Beatmap
        // They place hit objects, and the properties are of what's selected: the other tabs have their room.
        tools.isVisible = tab == EditorTab.Playfield
        properties.isVisible = tab != EditorTab.Beatmap
    }


    //region Lifecycle

    // Also when a test ends, which played the music and unloaded the beatmap's skin.
    override fun onEnter() {
        super.onEnter()
        BeatmapBackground.fadeBrightness(BACKGROUND_BRIGHTNESS)
        isLeaving = false
        playEntrance()

        val document = editor.document
        val fallbackLength = (document.hitObjects.maxOfOrNull { document.endTimeOf(it) } ?: 0.0) + SILENT_TRACK_EXCESS

        scope.launch {
            BeatmapSkinManager.getInstance().loadBeatmapSkin(beatmap.setDirectory)
            SkinTextures.preloadGameplay()
            SkinSounds.preloadGameplay()

            state.clock.load(beatmap.audioPath, fallbackLength)

            withContext(UpdateDispatcher) {
                OsuGame.music.volume = OsuSettings.musicVolume
                playfield.resetSkin()
                isReady = true
            }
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

        if (isLeaving) {
            BeatmapSkinManager.setSkinEnabled(false)
            BeatmapSkinManager.getInstance().clearSkin()
        }
    }

    /**
     * Leaves the editor, asking first if there are changes that weren't saved.
     */
    fun back() {
        if (!editor.hasChanges) {
            leave()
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
                    save { leave() }
                }
            }
            addButton {
                text = string.editor_discard
                onActionUp = {
                    hide()
                    leave()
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

        val time = state.clock.time
        Verktex.popScene()

        if (hasSaved) {
            // The files saved over aren't of any beatmap anymore.
            OsuGame.scope.launch { LibraryImport.cleanUpStore() }
        }
        if (Settings[OsuSettings.PlayMusicPreview]) {
            OsuGame.music.resumePreviewAfterPlay(beatmap, time.toFloat())
        }
        onExit(hasSaved)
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

        updateHistoryButtons()

        if (isReady && editor.document !== readDocument && reading?.isActive != true) {
            read(editor.document)
        }
        super.onUpdate(clock)
    }

    private fun updateHistoryButtons() {
        undoButton.isEnabled = editor.canUndo
        redoButton.isEnabled = editor.canRedo
    }

    // One at a time: what changes meanwhile is read once it ends.
    private fun read(document: BeatmapDocument) {
        readDocument = document

        reading = scope.launch {
            try {
                val objects = EditorObjects.of(document, beatmap.path, this)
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
            details.endChange()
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
        if (state.tab == EditorTab.Beatmap && isForObjects(key)) {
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
            if (!editor.document.isMadeByEditor) {
                item(string.editor_overwrite, FAIcon.FileImport) { confirmOverwrite() }
            } else {
                item(string.editor_save_as, FAIcon.Copy) { promptCopy() }
            }
            item(string.editor_test, FAIcon.Play) { test() }
            addSeparator()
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
     * Plays the beatmap as it is from the editor's time, coming back to it once it ends.
     */
    fun test() {
        state.clock.pause()
        val document = editor.document
        val time = state.clock.time

        scope.launch {
            val tested = document.toTestBeatmap(beatmap.path, time, this)

            withContext(UpdateDispatcher) {
                if (tested == null) Toasts.show(string.editor_no_objects)
                else exit { PlayerLoader().start(PlayRequest.editorTest(beatmap, tested)) }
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
        store({ BeatmapFiles.save(document, beatmap) }) {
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

        PromptDialog(TextInput()).apply dialog@{
            title = string.editor_copy_title
            text = string.editor_copy_message
            // One already renamed keeps its name.
            value = if (BeatmapFiles.hasDifficulty(beatmap, name)) BeatmapFiles.suggestedName(beatmap, name) else name

            addButton {
                text = string.editor_save
                variant = Button.Variant.Solid
                onActionUp = action@{
                    val chosen = this@dialog.value.trim()
                    if (chosen.isEmpty() || BeatmapFiles.hasDifficulty(beatmap, chosen)) {
                        Toasts.show(string.editor_name_taken)
                        return@action
                    }
                    this@dialog.hide()
                    saveCopy(chosen, onSaved)
                }
            }
            addButton {
                text = string.editor_cancel
                onActionUp = { this@dialog.hide() }
            }
        }.show()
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
                    BeatmapSelection.beatmap = saved
                    hasSaved = true
                    Toasts.show(string.editor_saved)
                    onStored()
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

        // How long the silent track of a beatmap without music goes on past its last object, in milliseconds.
        private const val SILENT_TRACK_EXCESS = 5000.0

        /**
         * Reads the file of [beatmap] and shows the editor on it, telling the player if it can't be read.
         */
        fun open(beatmap: BeatmapInfo, onExit: (hasSaved: Boolean) -> Unit = {}) {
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
                    else Verktex.pushScene(EditorScene(beatmap, document, onExit))
                }
            }
        }
    }
}
