package com.osudroid.ui.scenes.songselect

import com.osudroid.scoring.ScoreBoardItem
import com.osudroid.BeatmapSelection
import com.osudroid.OsuGame
import com.osudroid.beatmaplisting.BeatmapDownloader
import com.osudroid.beatmaplisting.BeatmapStatusChecker
import com.osudroid.beatmaps.parser.*
import com.osudroid.data.*
import com.osudroid.data.BeatmapSetInfo
import com.osudroid.difficulty.BeatmapDifficultyCalculator.calculateDroidDifficulty
import com.osudroid.difficulty.BeatmapDifficultyCalculator.calculateStandardDifficulty
import com.osudroid.difficulty.DifficultyAlgorithm
import com.osudroid.game.loading.PlayRequest
import com.osudroid.game.play.PlayerLoader
import com.osudroid.library.LibraryManager
import com.osudroid.mods.*
import com.osudroid.multiplayer.*
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.resources.Res
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.SkinSounds
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.scenes.editor.EditorScene
import com.osudroid.ui.ModsIndicator
import com.osudroid.ui.scenes.modmenu.ModMenu
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.audio.AudioStream
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.verticalPadding
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.ui.animate
import com.reco1l.verktex.ui.button
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformSequence
import com.reco1l.verktex.ui.transitionSlot
import kotlin.math.abs
import kotlinx.coroutines.*
import okio.IOException
import kotlin.coroutines.cancellation.CancellationException
import com.osudroid.UpdateDispatcher

/**
 * Song select, created each time it's opened. Its sort order and grouping are settings, and it
 * opens on the selected beatmap; the rest of the filter and the solo mods start over.
 */
class SongSelect : Scene() {

    // Back leaves song select, once no component consumed it.
    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event is KeyboardEvent && event.isBackPress) {
            // A panel's menu closes first.
            val menu = panelMenu?.takeIf { it.isExpanded }
            if (menu != null) menu.hide() else back()
            return true
        }
        return false
    }

    // The options of a set or of a difficulty, shown last.
    private var panelMenu: Dropdown? = null

    /**
     * Whether the leaderboard is showing online scores.
     */
    private val isLeaderboardOnline
        get() = leaderboard.leaderboardType == LeaderboardType.Global

    /**
     * The mods the player selected for solo play.
     */
    private val soloMods = ModHashMap()

    /**
     * The mods song select rates the beatmaps with and plays: the room's in multiplayer.
     */
    val mods: ModHashMap
        get() = OsuGame.multiplayer?.roomScene?.mods ?: soloMods

    private var modMenu: ModMenu? = null

    // The version of the mods the mods indicator shows.
    private var shownModsVersion = -1

    private val beatmapLoadingScope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    private val filterBar = SongSelectFilterBar()
    private val leaderboard = SongSelectLeaderboard()
    private val beatmapCarrousel = BeatmapCarrousel()
    private val beatmapInfoWedge = BeatmapInfoWedge { mods }

    private lateinit var modsIndicator: ModsIndicator

    private lateinit var bottomBar: LinearContainer

    private var beatmapSets = listOf<BeatmapSetInfo>()
    private var filterJob: Job? = null

    // Adds the sets imported since the list loaded, see addImportedBeatmaps.
    private var additionsJob: Job? = null

    // The library whose sets are all in beatmapSets, null when it's yet to be compared.
    private var comparedLibrary: List<BeatmapSetInfo>? = null
    private var hasLoadedBeatmaps = false

    private var currentSongPath: String? = null

    // The preview's fade in, and the filters a cancelled play left on the song opening.
    private val musicFade = transitionSlot()
    private val musicFilters = transitionSlot()
    private val musicVolume = animatableFloat({ OsuGame.music.volume }) { OsuGame.music.volume = it }
    private val musicLowPass = animatableFloat({ OsuGame.music.lowPassCutoff }) { OsuGame.music.lowPassCutoff = it }
    private val musicHighPass = animatableFloat({ OsuGame.music.highPassCutoff }) { OsuGame.music.highPassCutoff = it }
    private var currentBeatmapLoadingJob: Job? = null
    private var currentCalculationJob: Job? = null
    private var currentStatusJob: Job? = null

    // Dims the selection's background behind the lists. The background itself stays at full
    // brightness: a crossfade under a lowered alpha shows the old texture through the new one,
    // brightening while it runs.
    private val backgroundDim = Box().apply {
        width = fill()
        height = fill()
        color = themed { palette.inset }
        alpha = 0f
    }


    init {
        background = Background.Component(backgroundDim)

        filterBar.onFilterChanged = { applyFilter() }

        beatmapCarrousel.apply {
            onBeatmapSelected = { onBeatmapSelected(it) }
            onBeatmapConfirmed = { onBeatmapConfirmed(it) }
            onBeatmapSetLongPress = { showBeatmapSetOptions(it) }
            onBeatmapLongPress = { showBeatmapOptions(it) }
        }

        linearContainer {
            width = fill()
            height = fill()

            // Left side
            linearContainer {
                width = fill()
                height = fill()
                orientation = Orientation.Vertical
                spacing = 4f.dip

                +beatmapInfoWedge
                +leaderboard

                bottomBar = linearContainer {
                    width = fill()
                    orientation = Orientation.Horizontal
                    padding = Padding(16f.dip, 16f.px)
                    spacing = 8f.dip

                    textButton {
                        text = "Back"
                        anchor = Anchor.CenterLeft
                        origin = Anchor.CenterLeft
                        leadingIcon = faSolidIcon(FAIcon.ArrowLeft)

                        onActionUp = { back() }
                    }

                    textButton {
                        leadingIcon = faSolidIcon(FAIcon.Sliders)
                        text = "Mods"
                        onActionUp = { showModMenu() }
                    }

                    textButton {
                        leadingIcon = faSolidIcon(FAIcon.Shuffle)
                        text = "Random"
                        onActionUp = {
                            if (beatmapCarrousel.data.isNotEmpty()) {
                                beatmapCarrousel.applyComponent(beatmapCarrousel.data.random()) { selectRandom() }
                            }
                        }
                    }

                    modsIndicator = ModsIndicator().apply {
                        anchor = Anchor.CenterLeft
                        origin = Anchor.CenterLeft
                        iconSize = 28f.px
                        spacing = (-5f).px
                    }
                    +modsIndicator
                }
            }

            // Right side
            container {
                width = fill()
                height = fill()

                +beatmapCarrousel
                +filterBar
            }
        }


    }


    /**
     * Makes this scene the current one, unless it already is.
     */
    fun show() {
        Verktex.withTreeLock {
            if (Verktex.scene !== this) {
                Verktex.pushScene(this)
            }
        }
    }

    /**
     * Leaves this scene without changing the beatmap of the multiplayer room.
     */
    fun back() {
        val modMenu = modMenu

        if (modMenu != null && modMenu.isShown) {
            modMenu.onBack()
        } else {
            back(true)
        }
    }

    private fun showModMenu() {
        val mods = mods

        // A room's mods go to its server when the menu closes.
        val menu = modMenu?.takeIf { it.mods === mods } ?: ModMenu(mods).apply {
            onDifficultyCalculated = { beatmapInfo, starRating ->
                setDifficultyStatistics(beatmapInfo)
                setStarRatingDisplay(starRating)
            }
            onBack = {
                hide()
                OsuGame.multiplayer?.roomScene?.sendMods()
            }
        }

        modMenu = menu
        menu.show()
    }

    private fun back(resetMultiplayerBeatmap: Boolean) {
        cancelJobs()

        Verktex.withTreeLock { Verktex.popScene() }
        beatmapLoadingScope.cancel()

        // The menu plays the next song at the end of this one.
        OsuGame.music.previewTime = null

        if (OsuGame.multiplayer != null) {
            if (resetMultiplayerBeatmap) {
                resetMultiplayerRoomBeatmap()
            }

            OsuGame.multiplayer?.roomScene?.show()
            return
        }

        OsuGame.music.apply {
            speed = 1f
            setAdjustPitch(false)
        }
    }

    private fun cancelJobs() {
        currentCalculationJob?.cancel(CancellationException("Calculation cancelled, leaving the scene."))
        currentBeatmapLoadingJob?.cancel(CancellationException("Beatmap loading cancelled, leaving the scene."))
    }


    /**
     * Starts playing the given beatmap, or sets it as the beatmap of the room in multiplayer.
     */
    fun onBeatmapConfirmed(beatmapInfo: BeatmapInfo) {
        SkinSounds["menuhit"]?.play()
        cancelJobs()

        if (OsuGame.multiplayer != null) {
            setMultiplayerRoomBeatmap(beatmapInfo)
            back(false)
            return
        }

        PlayerLoader().start(PlayRequest(
            beatmap = beatmapInfo,
            mods = mods,
            leaderboardItems = { leaderboard.scoreBoardItems },
            isLeaderboardOnline = isLeaderboardOnline
        ))
    }

    private fun resetMultiplayerRoomBeatmap() {
        // Locking host from change beatmap before the server responses to beatmapChange
        OsuGame.multiplayer?.roomScene?.isWaitingForBeatmapChange?.store(true)

        if (OsuGame.multiplayer?.isConnected != true) {
            return
        }

        val beatmap = OsuGame.multiplayer?.room?.previousBeatmap

        if (beatmap != null) {
            RoomAPI.changeBeatmap(beatmap.md5, beatmap.title, beatmap.artist, beatmap.version, beatmap.creator)
        } else {
            RoomAPI.changeBeatmap()
        }
    }

    private fun setMultiplayerRoomBeatmap(beatmapInfo: BeatmapInfo) {
        // Locking host from change beatmap before the server responses to beatmapChange
        OsuGame.multiplayer?.roomScene?.isWaitingForBeatmapChange?.store(true)

        if (OsuGame.multiplayer?.isConnected == true) {
            RoomAPI.changeBeatmap(beatmapInfo.md5, beatmapInfo.title, beatmapInfo.artist, beatmapInfo.version, beatmapInfo.creator)
        }
    }


    /**
     * Loads the beatmap sets from the database, showing the ones passing the filter. Called before
     * it's shown, and again when the library changes.
     */
    fun loadBeatmaps() {
        beatmapLoadingScope.launch {
            val sets = DatabaseManager.beatmapInfoTable.getBeatmapSetList()

            withContext(UpdateDispatcher) {
                beatmapSets = sets
                comparedLibrary = null
                hasLoadedBeatmaps = true

                // An update of the set can leave the selected difficulty out.
                val selected = BeatmapSelection.beatmap
                val set = sets.find { it.directory == selected?.setDirectory }

                if (selected != null && set != null && set.beatmaps.none { it.isSameFile(selected) }) {
                    onBeatmapSelected(null)
                }
            }
            applyFilter()
        }
    }

    /**
     * Shows the beatmap sets passing the filter of the filter bar, keeping the selected beatmap if
     * it's still shown.
     */
    fun applyFilter() {
        val filter = filterBar.filter
        val beatmapSets = beatmapSets

        filterJob?.cancel()
        additionsJob?.cancel()
        filterJob = beatmapLoadingScope.launch {
            val models = filteredModels(beatmapSets, filter)
            val beatmapCount = models.sumOf { it.beatmapSetInfo.beatmaps.size }

            ensureActive()
            withContext(UpdateDispatcher) {
                beatmapCarrousel.selectedPanel = null
                beatmapCarrousel.data = models
                beatmapCarrousel.scrollY = 0f
                beatmapCarrousel.entrance.start()
                filterBar.setShownBeatmapCount(beatmapCount)
                BeatmapSelection.beatmap?.let(::showBeatmap)
            }
        }
    }

    // The models of the sets passing the filter, in its order.
    private suspend fun filteredModels(beatmapSets: List<BeatmapSetInfo>, filter: BeatmapFilter): List<BeatmapSetModel> {
        val favorites = if (filter.favoritesOnly) {
            DatabaseManager.beatmapOptionsTable.getFavoriteDirectories().toSet()
        } else emptySet()

        val collection = filter.collection?.let { DatabaseManager.beatmapCollectionsTable.getBeatmaps(it).toSet() }

        currentCoroutineContext().ensureActive()
        return filter.apply(beatmapSets, OsuSettings.difficultyAlgorithm, favorites, collection).map {
            BeatmapSetModel(it, isDifficulty = filter.grouping == BeatmapGrouping.Difficulty)
        }
    }

    /**
     * Adds the sets imported since the list loaded at its end, so that they can be played while the import goes on
     * without the list moving under the player. They take their place once it's filtered or loaded again, as the
     * import's end does.
     */
    private fun addImportedBeatmaps() {
        val library = LibraryManager.getLibrary()

        // The list being filtered replaces the one they'd be added to.
        if (library === comparedLibrary || !hasLoadedBeatmaps || filterJob?.isActive == true || additionsJob?.isActive == true) {
            return
        }
        comparedLibrary = library

        val known = beatmapSets.mapTo(HashSet()) { it.directory }
        val added = library.filter { it.directory !in known }
        if (added.isEmpty()) {
            return
        }

        beatmapSets = beatmapSets + added

        val filter = filterBar.filter
        additionsJob = beatmapLoadingScope.launch {
            val models = filteredModels(added, filter)

            withContext(UpdateDispatcher) {
                beatmapCarrousel.addData(models)
                filterBar.setShownBeatmapCount(beatmapCarrousel.data.sumOf { it.beatmapSetInfo.beatmaps.size })
            }
        }
    }

    /**
     * Selects the given beatmap, showing its panel if the filter lets it.
     */
    private fun select(beatmapInfo: BeatmapInfo) {
        if (beatmapCarrousel.data.any { model -> model.beatmapSetInfo.beatmaps.any { it.isSameFile(beatmapInfo) } }) {
            showBeatmap(beatmapInfo)
        } else {
            onBeatmapSelected(beatmapInfo)
        }
    }

    /**
     * Expands the panel of the given beatmap and shows it right away, if it's shown: called as the scene
     * shows and its list is reloaded, which start from where the selection is instead of scrolling to it.
     */
    private fun showBeatmap(beatmapInfo: BeatmapInfo) {
        val model = beatmapCarrousel.data.find { model -> model.beatmapSetInfo.beatmaps.any { it.isSameFile(beatmapInfo) } } ?: return
        beatmapCarrousel.applyComponent(model) { select(beatmapInfo) }
        beatmapCarrousel.scrollToSelectedPanel(instant = true)
    }

    /**
     * Shows the options of a beatmap set below its panel.
     */
    private fun showBeatmapSetOptions(panel: BeatmapSetPanel) {
        val beatmapSetInfo = panel.boundData?.beatmapSetInfo ?: return
        val directory = beatmapSetInfo.directory

        // The options of the set decide what the dropdown offers.
        beatmapLoadingScope.launch {
            val options = DatabaseManager.beatmapOptionsTable.getOptions(directory) ?: BeatmapOptions(directory)
            withContext(UpdateDispatcher) { showBeatmapSetOptions(panel, beatmapSetInfo, options) }
        }
    }

    private fun showBeatmapSetOptions(panel: BeatmapSetPanel, beatmapSetInfo: BeatmapSetInfo, options: BeatmapOptions) {
        val directory = beatmapSetInfo.directory
        val title = beatmapSetInfo.beatmaps.firstOrNull()?.titleText ?: directory

        panelMenu = Dropdown(panel.button).apply dropdown@{
            maxWidth = 320f.dip
            // The button is as wide as the carrousel: the menu only takes its options' width.
            matchesTriggerWidth = false

            addButton {
                text = if (options.isFavorite) "Remove from favorites" else "Add to favorites"
                leadingIcon = faSolidIcon(FAIcon.Star)
                onActionUp = {
                    options.isFavorite = !options.isFavorite
                    this@dropdown.hide()

                    beatmapLoadingScope.launch {
                        DatabaseManager.beatmapOptionsTable.upsert(options)

                        if (filterBar.filter.favoritesOnly) {
                            applyFilter()
                        }
                    }
                }
            }

            addButton {
                text = "Add to collection"
                leadingIcon = faSolidIcon(FAIcon.FolderOpen)
                onActionUp = {
                    BeatmapCollectionsDialog(directory).apply {
                        onCollectionsChanged = {
                            filterBar.updateCollections()

                            if (filterBar.filter.collection != null) {
                                applyFilter()
                            }
                        }
                    }.show()
                    this@dropdown.hide()
                }
            }

            // A room's beatmap is only chosen here.
            if (OsuGame.multiplayer == null) {
                addButton {
                    text = Res.string.editor_new_difficulty
                    leadingIcon = faSolidIcon(FAIcon.FileCirclePlus)
                    onActionUp = {
                        this@dropdown.hide()
                        createDifficulty(beatmapSetInfo)
                    }
                }
            }

            val setId = beatmapSetInfo.beatmaps.firstNotNullOfOrNull { beatmap -> beatmap.setId?.takeIf { it > 0 } }
            val statuses = BeatmapStatusChecker.shared.known(beatmapSetInfo.beatmaps)

            if (setId != null && statuses.values.any { it.isOutdated }) {
                addButton {
                    text = Res.string.beatmap_update_button
                    leadingIcon = faSolidIcon(FAIcon.ArrowsRotate)
                    // There's one download at a time.
                    isEnabled = !BeatmapDownloader.isDownloading
                    onActionUp = {
                        confirmUpdate(setId.toLong(), directory, title)
                        this@dropdown.hide()
                    }
                }
            }

            addButton {
                text = "Delete"
                leadingIcon = faSolidIcon(FAIcon.Trash)
                color = Color3("#FFBFBF")
                onActionUp = {
                    ConfirmDialog().apply {
                        this.title = "Delete beatmap set"
                        text = "Are you sure you want to delete \"$title\"? Its files will be removed from the device."
                        onConfirm = {
                            OsuGame.scope.launch {
                                LibraryManager.deleteBeatmapSet(beatmapSetInfo)
                                withContext(UpdateDispatcher) { onBeatmapSetDeleted(directory) }
                            }
                        }
                    }.show()
                    this@dropdown.hide()
                }
            }
            show()
        }
    }

    // Shows the editor on a new difficulty of the set, with the files and the timing of its selected one, or its first.
    private fun createDifficulty(beatmapSetInfo: BeatmapSetInfo) {
        val beatmaps = beatmapSetInfo.beatmaps
        val source = beatmaps.find { BeatmapSelection.beatmap?.isSameFile(it) == true } ?: beatmaps.firstOrNull() ?: return

        EditorScene.openNewDifficulty(source) { hasSaved -> if (hasSaved) loadBeatmaps() }
    }

    /**
     * Shows the options of a difficulty, whichever is selected.
     */
    private fun showBeatmapOptions(panel: BeatmapPanel) {
        // A room's beatmap is only chosen here.
        if (OsuGame.multiplayer != null) {
            return
        }

        panelMenu = Dropdown(panel).apply dropdown@{
            maxWidth = 320f.dip
            matchesTriggerWidth = false

            addButton {
                text = Res.string.editor_edit_beatmap
                leadingIcon = faSolidIcon(FAIcon.PenRuler)
                onActionUp = {
                    this@dropdown.hide()
                    // It's the one selected when the editor is left.
                    panel.beatmapSetPanel.selectedPanel = panel
                    EditorScene.open(panel.beatmapInfo) { hasSaved -> if (hasSaved) loadBeatmaps() }
                }
            }

            addButton {
                text = Res.string.beatmap_delete_difficulty
                leadingIcon = faSolidIcon(FAIcon.Trash)
                color = Color3("#FFBFBF")
                onActionUp = {
                    confirmDeletion(panel.beatmapInfo)
                    this@dropdown.hide()
                }
            }
            show()
        }
    }

    private fun confirmDeletion(beatmap: BeatmapInfo) {
        // The filter may hide the others, the library has them all.
        val beatmaps = LibraryManager.getLibrary().find { it.directory == beatmap.setDirectory }?.beatmaps.orEmpty()
        val isLast = beatmaps.size == 1
        // As the ones it's compared with have it: the selected beatmap's is calculated again, see onBeatmapSelected.
        val starRating = (beatmaps.find { it.isSameFile(beatmap) } ?: beatmap).getStarRating()
        val message = if (isLast) Res.string.beatmap_delete_last_difficulty_message else Res.string.beatmap_delete_difficulty_message

        ConfirmDialog().apply {
            title = Res.string.beatmap_delete_difficulty
            text = message.format(beatmap.version, beatmap.titleText)
            onConfirm = {
                OsuGame.scope.launch {
                    LibraryManager.deleteBeatmap(beatmap)
                    withContext(UpdateDispatcher) { onBeatmapDeleted(beatmap, starRating) }
                }
            }
        }.show()
    }

    private fun confirmUpdate(setId: Long, directory: String, title: String) {
        ConfirmDialog().apply {
            this.title = Res.string.beatmap_update_title
            text = Res.string.beatmap_update_message.format(title)
            onConfirm = {
                // The UI test browsers' sets are made up, there's nothing to download.
                if (!OsuGame.isHeadless) {
                    BeatmapDownloader.updateBeatmapSet(setId, directory, title)
                }
            }
        }.show()
    }

    /**
     * Removes a beatmap set from the list after it was deleted.
     */
    fun onBeatmapSetDeleted(directory: String) {
        beatmapSets = beatmapSets.filter { it.directory != directory }

        if (BeatmapSelection.beatmap?.setDirectory == directory) {
            onBeatmapSelected(null)
        }
        applyFilter()
    }

    /**
     * Removes a difficulty from its set in the list after it was deleted. If it was selected, the one closest to it in
     * difficulty is instead.
     */
    private fun onBeatmapDeleted(beatmap: BeatmapInfo, starRating: Float) {
        val set = LibraryManager.getLibrary().find { it.directory == beatmap.setDirectory }
        if (set == null) {
            onBeatmapSetDeleted(beatmap.setDirectory)
            return
        }
        beatmapSets = beatmapSets.map { if (it.directory == set.directory) set else it }

        if (BeatmapSelection.beatmap?.isSameFile(beatmap) == true) {
            onBeatmapSelected(set.beatmaps.minByOrNull { abs(it.getStarRating() - starRating) })
        }
        applyFilter()
    }


    fun onBeatmapSelected(beatmapInfo: BeatmapInfo?) {
        BeatmapSelection.beatmap = beatmapInfo

        currentCalculationJob?.cancel(CancellationException("Calculation cancelled due to new selection."))
        currentBeatmapLoadingJob?.cancel(CancellationException("Beatmap loading cancelled due to new selection."))

        beatmapInfoWedge.onBeatmapSelected(beatmapInfo)
        leaderboard.onBeatmapSelected(beatmapInfo)

        currentStatusJob?.cancel()
        currentStatusJob = beatmapInfo?.let(::listOf)?.let { beatmaps ->
            beatmapLoadingScope.launch {
                BeatmapStatusChecker.shared.statusesOf(beatmaps).collect { statuses ->
                    withContext(UpdateDispatcher) { beatmapInfoWedge.setStatus(BeatmapSetStatus.of(beatmaps, statuses)) }
                }
            }
        }

        currentBeatmapLoadingJob = beatmapLoadingScope.launch {

            ensureActive()
            if (beatmapInfo == null) {
                currentSongPath = null

                ensureActive()
                OsuGame.music.stop()

                return@launch
            }

            if (currentSongPath != beatmapInfo.audioPath) {
                currentSongPath = beatmapInfo.audioPath

                val music = OsuGame.music

                ensureActive()
                music.preLoad(beatmapInfo.audioPath)

                ensureActive()
                OsuGame.applyModsToMusic(mods)

                val previewTime = music.previewPoint(beatmapInfo)

                ensureActive()
                startPreview(previewTime)
            }

            ensureActive()
            currentCalculationJob = beatmapLoadingScope.launch calculationJob@{

                ensureActive()
                // A beatmap whose file was removed or can't be read only shows what the database has.
                val data = try {
                    BeatmapParser(beatmapInfo.path, this@calculationJob).parse(true)
                } catch (e: IOException) {
                    null
                } catch (e: IllegalArgumentException) {
                    null
                }

                if (data == null) {
                    ensureActive()
                    withContext(UpdateDispatcher) { beatmapInfoWedge.setDifficultyStatistics(beatmapInfo) }
                    return@calculationJob
                }

                ensureActive()
                val newBeatmapInfo = BeatmapInfo(data, beatmapInfo.setDirectory, beatmapInfo.filename, beatmapInfo.dateImported, true, this@calculationJob)
                beatmapInfo.apply(newBeatmapInfo)

                ensureActive()
                withContext(UpdateDispatcher) { beatmapInfoWedge.setDifficultyStatistics(beatmapInfo) }

                val mods = mods.deepCopy().values

                ensureActive()
                val attributes = when (OsuSettings.difficultyAlgorithm) {
                    DifficultyAlgorithm.droid -> calculateDroidDifficulty(data, mods, this@calculationJob)
                    DifficultyAlgorithm.standard -> calculateStandardDifficulty(data, mods, this@calculationJob)
                }

                ensureActive()
                withContext(UpdateDispatcher) { beatmapInfoWedge.setStarRatingDisplay(attributes.starRating) }
            }
        }
    }

    /**
     * Plays the song loaded from [time], silent, and fades it in. It starts over there once it ends,
     * see [onUpdate]. Called from any thread.
     */
    private fun startPreview(time: Int) {
        OsuGame.music.playPreview(time)

        Verktex.scheduleOnUpdate {
            musicFade.run { animate(musicVolume, OsuSettings.musicVolume, PREVIEW_FADE_IN, Easing.OutQuad) }
        }
    }

    override fun onUpdate(clock: FrameClock) {
        val mods = mods

        val music = OsuGame.music
        if (music.consumePreviewEnd()) {
            music.previewTime?.let(::startPreview)
        }

        if (mods.version != shownModsVersion) {
            shownModsVersion = mods.version
            modsIndicator.mods = mods.values.toList()
        }

        addImportedBeatmaps()

        super.onUpdate(clock)
    }

    fun setDifficultyStatistics(beatmapInfo: BeatmapInfo?) {
        Verktex.scheduleOnUpdate {
            beatmapInfoWedge.setDifficultyStatistics(beatmapInfo)
        }
    }

    fun setStarRatingDisplay(starRating: Double) {
        Verktex.scheduleOnUpdate {
            beatmapInfoWedge.setStarRatingDisplay(starRating)
        }
    }

    // Scenes are never attached to a parent, onAttached doesn't run for them.
    override fun onEnter() {
        super.onEnter()

        // The selection's background, dimmed behind the lists.
        backgroundDim.alpha = 0f
        backgroundDim.fadeTo(1f - BACKGROUND_BRIGHTNESS, BeatmapBackground.BRIGHTNESS_DURATION)
        BeatmapBackground.fadeBrightness(1f)

        // Entrance: the wedges swing down from their outer top corners as cards dropped in place,
        // the lists' items swipe in from their sides one after another, and the buttons slide in.
        swingIn(beatmapInfoWedge, Anchor.TopLeft, -WEDGE_ANGLE, 0f)
        swingIn(filterBar, Anchor.TopRight, WEDGE_ANGLE, 0.05f)

        beatmapCarrousel.entrance.start()
        leaderboard.playEntrance()

        var index = 0
        bottomBar.forEach { child ->
            child.clearTransforms()
            child.alpha = 0f
            child.translationX = (-BUTTON_SLIDE_DISTANCE).dip
            child.transformSequence(0.1f + index++ * BUTTON_STAGGER) {
                fadeIn(0.3f, Easing.OutQuart)
                translateToX(0f, 0.45f, Easing.OutQuart)
            }
        }

        Verktex.scheduleOnUpdate {
            val currentBeatmapInfo = BeatmapSelection.beatmap

            currentSongPath = currentBeatmapInfo?.audioPath

            // The song playing is the selection's (the menu's, or one a play gave back): it starts
            // over at its preview point from now on.
            val music = OsuGame.music
            if (currentBeatmapInfo != null && music.isPlaying && music.previewTime == null) {
                music.previewTime = music.previewPoint(currentBeatmapInfo)
            }

            // Opens the filters a cancelled play left on the song.
            musicFilters.run {
                animate(musicLowPass, AudioStream.MAX_LOW_PASS_CUTOFF, MUSIC_FILTER_DURATION, Easing.OutQuad)
                animate(musicHighPass, 0f, MUSIC_FILTER_DURATION, Easing.OutQuad)
            }

            filterBar.updateCollections()
            currentBeatmapInfo?.let(::showBeatmap)
        }
    }

    private fun swingIn(wedge: Component, pivot: Vec2, angle: Float, delay: Float) {
        wedge.apply {
            clearTransforms()
            rotationOrigin = pivot
            rotationZ = angle
            alpha = 0f
            transformSequence(delay) {
                fadeIn(0.2f, Easing.OutQuad)
                rotateTo(0f, WEDGE_SWING_DURATION, Easing.OutBack)
            }
        }
    }

    override fun onLeave() {
        super.onLeave()

        // The covers of the panels scrolled past aren't carried into a play.
        SongSelectCovers.trim()

        // The dim goes with the scene: the next one fades the background from how bright it looked.
        BeatmapBackground.setBrightness(BeatmapBackground.brightness * (1f - backgroundDim.alpha))
    }

    companion object {

        /**
         * Shows song select on the easiest beatmap of the library's set [directory], selecting it in the one shown if
         * there's one. Nothing happens while the game is played or in multiplayer, where song select chooses the
         * room's beatmap, nor if the set was deleted.
         */
        fun open(directory: String) {
            OsuGame.scope.launch {
                val beatmap = LibraryManager.getLibrary().find { it.directory == directory }?.beatmaps?.minByOrNull { it.getStarRating() }

                if (beatmap == null || OsuGame.isPlaying || OsuGame.multiplayer != null) {
                    return@launch
                }

                val current = Verktex.scene
                if (current is SongSelect) {
                    withContext(UpdateDispatcher) { current.select(beatmap) }
                    return@launch
                }

                // Which selects it too: song select opens on the song playing.
                OsuGame.music.play(beatmap)

                val songSelect = SongSelect()
                songSelect.loadBeatmaps()
                songSelect.show()
                OsuGame.music.isGaming = true
            }
        }

        private const val BACKGROUND_BRIGHTNESS = 0.4f

        // How long a preview fades in, and the filters of a cancelled play open, in seconds.
        private const val PREVIEW_FADE_IN = 0.3f
        private const val MUSIC_FILTER_DURATION = 0.3f

        // The entrance: how far the wedges are swung up, in degrees, and how long they take to fall in
        // place, in seconds; the buttons' slide, in dip, and the delay between them.
        private const val WEDGE_ANGLE = 25f
        private const val WEDGE_SWING_DURATION = 0.6f
        private const val BUTTON_SLIDE_DISTANCE = 48f
        private const val BUTTON_STAGGER = 0.04f
    }
}
