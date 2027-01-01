package com.osudroid.ui.test

import com.osudroid.mods.implementations.ModDifficultyAdjust
import com.osudroid.mods.implementations.ModDoubleTime
import com.osudroid.mods.implementations.ModHardRock
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.ui.scenes.calibration.CalibrationScene
import com.osudroid.mods.ModHashMap
import com.osudroid.beatmaplisting.BeatmapSetModel
import com.osudroid.beatmaplisting.BeatmapSearchSource
import com.osudroid.beatmaplisting.BeatmapSearch
import com.osudroid.beatmaplisting.BeatmapLink
import com.reco1l.verktex.ui.themed
import kotlinx.coroutines.launch
import com.osudroid.multiplayer.api.MultiplayerIdentity
import com.osudroid.multiplayer.MultiplayerClient
import com.osudroid.OsuGame
import com.osudroid.BeatmapSelection
import com.osudroid.UpdateDispatcher
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.debug.MockRoom
import com.osudroid.game.play.PlayerLoader
import com.osudroid.game.play.PlayerLoaderSettings
import com.osudroid.ui.scenes.settings.PreferenceCheckbox
import com.osudroid.settings.OsuSettings
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.multiplayer.api.model.PlayerStatus
import com.osudroid.scoring.ScoreInfo
import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetInfo
import com.osudroid.ui.scenes.ScaffoldScene
import com.osudroid.ui.scenes.results.RankText
import com.osudroid.ui.scenes.results.ResultsLeaderboard
import com.osudroid.ui.scenes.results.ResultsScene
import com.osudroid.ui.scenes.results.ScoreSubmissionCard
import com.osudroid.ui.scenes.mainmenu.MainScene
import com.osudroid.ui.scenes.setup.SetupGuide
import com.osudroid.ui.scenes.mainmenu.PlayerButton
import com.osudroid.ui.scenes.mainmenu.MusicPlayer
import com.osudroid.ui.scenes.modmenu.ModMenu
import com.osudroid.ui.scenes.beatmaplisting.BeatmapListingScene
import com.osudroid.ui.scenes.multiplayer.LobbyScene
import kotlinx.coroutines.delay
import com.osudroid.ui.scenes.multiplayer.RoomChat
import com.osudroid.data.StoredSkin
import com.osudroid.ui.scenes.settings.SettingsMenu
import com.osudroid.ui.scenes.settings.SkinSelectScene
import com.osudroid.ui.scenes.settings.graphicsSection
import com.osudroid.ui.BeatmapSetStatusBadges
import com.osudroid.ui.scenes.songselect.SongSelect
import com.osudroid.ui.scenes.songselect.SongSelectFilterBar
import com.osudroid.ui.scenes.songselect.BeatmapGrouping
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.testing.UITestStage
import com.reco1l.verktex.testing.UITestSuite
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.text.faSolidIcon
import com.osudroid.ui.scenes.mainmenu.RhythmManager
import com.reco1l.verktex.ui.text.text
import com.osudroid.ui.game.GameplayPlayfield
import com.osudroid.editor.addHitObject
import com.osudroid.editor.BeatmapFiles
import com.osudroid.editor.EditorRecovery
import com.osudroid.editor.addSlider
import com.osudroid.editor.breakAt
import com.osudroid.editor.document.DocumentSection
import com.osudroid.editor.document.EditorHitObject
import com.osudroid.ui.scenes.editor.BeatmapAttributes
import com.osudroid.ui.scenes.editor.ControlPointList
import com.osudroid.ui.scenes.editor.EditorPlayfield
import com.osudroid.ui.scenes.editor.EditorScene
import com.osudroid.ui.scenes.editor.EditorPropertiesPanel
import com.osudroid.ui.scenes.editor.EditorTimeline
import com.osudroid.ui.scenes.editor.EditorToolPanel
import com.osudroid.ui.scenes.editor.NewBeatmapScene
import com.reco1l.verktex.ui.Button
import com.osudroid.library.LibraryManager
import com.osudroid.mods.Mod
import com.osudroid.resources.Res
import com.osudroid.ui.notifications.NotificationCenter
import com.osudroid.ui.scenes.beatmaplisting.BeatmapSetCard
import com.osudroid.ui.scenes.beatmaplisting.BeatmapSetDetails
import com.osudroid.ui.MenuButton
import com.osudroid.ui.scenes.modmenu.ModMenuSearchInput
import com.osudroid.ui.scenes.modmenu.ModMenuToggle
import com.osudroid.ui.scenes.songselect.BeatmapCarrousel
import com.osudroid.ui.scenes.songselect.BeatmapPanel
import com.osudroid.ui.scenes.songselect.BeatmapSetPanel
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.testing.findComponent
import com.osudroid.editor.document.HitSounds
import com.osudroid.editor.isSnapped
import com.osudroid.editor.spacingOf
import com.osudroid.editor.updateHitObjects
import com.osudroid.editor.withBreaks
import com.osudroid.ui.scenes.editor.BeatmapCheckDialog
import com.osudroid.ui.scenes.editor.EditorBottomBar
import com.osudroid.ui.scenes.editor.EditorSelectionBar
import com.osudroid.ui.scenes.editor.EditorPlacementBar
import com.osudroid.ui.scenes.editor.TimingPanel
import com.osudroid.ui.scenes.editor.TimingWaveform
import com.reco1l.verktex.ui.form.FormFilePicker
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.container.RecyclerContainer
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.control.SeekBar
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Color4
import okio.Path.Companion.toPath
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.reco1l.verktex.ui.dialog.PromptDialog
import com.reco1l.verktex.ui.control.TabSelector
import com.reco1l.verktex.ui.dialog.MessageDialog
import com.reco1l.verktex.ui.form.FormCheckbox
import com.reco1l.verktex.ui.form.FormColorPicker
import kotlin.math.abs
import kotlin.time.Clock
import kotlinx.coroutines.withContext

/**
 * Tests for the scenes of the game and the components that need the game around them, which runs
 * made up here, see [TestGameContext].
 *
 * Each scene is tested on its own inside the stage: the scenes it would open (e.g. song select from
 * the main menu) and going back from it are only logged, except in the tests that start plays (song
 * select and the room), which allow navigating so gameplay is shown: the made up beatmaps are copies
 * of a real one, played without sound. Overlays a scene opens, like the mod menu,
 * are shown. Settings changed here are the game's.
 */
object OsuSceneUITests : UITestSuite("Scenes") {

    init {
        test("Scaffold scene") {

            scene(ScaffoldScene().apply {

                topBar {
                    text { color = themed { palette.accent }; text = "Top bar" }
                }

                body {
                    text { color = themed { palette.accent }; text = "Content" }
                }

                bottomBar {
                    text { color = themed { palette.accent }; text = "Bottom bar" }
                }
            })
        }

        test("Main menu") {
            useGameContext()
            subsection("Menu") { mainMenu(MainScene()) }
            subsection("Intro") { mainMenu(MainScene(playIntro = true)) }
        }

        test("Setup guide") {
            useGameContext()
            // With osu!droid's page, which only shows where osu!droid is installed, and the crash reports' checkbox,
            // which only shows where the host can send them.
            listOf("Early development", "Language", "osu!droid", "Beatmaps", "Audio").forEachIndexed { i, name ->
                subsection(name) { scene(SetupGuide(initialPage = i, showsOsuDroidPage = true, showsCrashReports = true)) }
            }
        }

        test("Offset calibration") {
            useGameContext()
            val calibration = scene(CalibrationScene())

            // Z taps as a press left of the panel does.
            step("Tap") { input.press(KeyboardEvent.Key.Z) }
            step("Tap on the field") { input.click(calibration) }
            step("BPM +10") { input.click { findComponent<TextButton>(calibration) { it.text.toString() == "+10" } } }
        }

        test("Music panel") {
            useGameContext()

            // Played as the main menu does, which isn't shown here.
            onEachFrame { RhythmManager.onUpdate(it.elapsedFrameTime) }
            if (BeatmapSelection.beatmap == null) {
                OsuGame.music.next()
            }

            // The button the panel opens from, as the main menu's.
            lateinit var player: MusicPlayer
            val trigger = textButton {
                anchor = Anchor.TopRight
                origin = Anchor.TopRight
                x = (-16f).dip
                y = 16f.dip
                text = "Music"
                leadingIcon = faSolidIcon(FAIcon.Music)
                onActionUp = { player.show() }
            }
            player = MusicPlayer(trigger)
            player.show()
            onDispose { player.hide() }

            fun button(vararg icons: Int) = input.click { findComponent<IconButton>(player) { it.icon in icons } }

            step("Pause or play") { button(FAIcon.Play, FAIcon.Pause) }
            step("Next song") { button(FAIcon.ForwardFast) }
            step("Previous song") { button(FAIcon.BackwardFast) }
            step("Seek to the middle") { input.click { findComponent<SeekBar>(player) } }
            step("Close") { clickBackdrop { player } }
            step("Open") { input.click(trigger) }
        }

        test("Game loader") {
            subsection("First play") { gameLoader(isRestart = false, epilepsyWarning = false) }
            subsection("Restart") { gameLoader(isRestart = true, epilepsyWarning = false) }
            subsection("Epilepsy warning") { gameLoader(isRestart = false, epilepsyWarning = true) }
        }

        test("Settings") {
            useGameContext()
            val settings = scene(SettingsMenu())

            // Graphics has nothing to show where the platform offers neither a backend nor a resolution scale.
            for (section in listOfNotNull("Gameplay", "Graphics".takeIf { graphicsSection.isNotEmpty() }, "Audio", "Input", "General", "Skin")) {
                step("Open $section") { clickButton(section) { settings } }
            }
            step("Scroll down") {
                input.scroll(findComponents<ScrollableContainer>(settings).lastOrNull() ?: return@step log("Nothing to scroll"), -8f)
            }
            step("Search \"snaking\"") {
                input.click { findComponent<TextInput>(settings) }
                input.type("snaking")
                // Searched once the query stays the same for a moment.
                input.wait(0.5f)
            }
            step("Search \"frame limiter\"") {
                input.click { findComponent<TextInput>(settings) }
                input.erase()
                input.type("frame limiter")
                input.wait(0.5f)
            }
            step("Search \"accent\"") {
                input.click { findComponent<TextInput>(settings) }
                input.erase()
                input.type("accent")
                input.wait(0.5f)
            }
            step("Search something no setting has") {
                input.click { findComponent<TextInput>(settings) }
                input.erase()
                input.type("zzz")
                input.wait(0.5f)
            }
            step("Clear the search") {
                input.click { findComponent<TextInput>(settings) }
                input.erase()
            }
            step("Go back") { input.press(KeyboardEvent.Key.Escape) }
        }

        test("Skin select") {
            useGameContext()

            // Made up skins, without files: they're previewed as the default skin. Picking one only logs it.
            var skins = List(12) { StoredSkin("Skin ${it + 1}", "made-up-$it", Clock.System.now().toEpochMilliseconds()) }
            val select = scene(SkinSelectScene(
                skins = { skins },
                onSelected = { log("Selected \"$it\"") },
                onRemoved = { removed ->
                    skins = skins - removed
                    log("Removed \"${removed.name}\"")
                }
            ))

            fun removeButton() = findComponent<IconButton>(select) { it.icon == FAIcon.Trash && it.isVisible }

            step("Pick the first skin") { input.click { removeButton()?.parent } }
            step("Remove the first skin") { input.click { removeButton() } }
            step("Confirm") {
                clickButton("Yes") { findOverlay<ConfirmDialog>() }
                input.waitUntil {
                    if (skins.size != 11) log("Input failed: ${skins.size} skins left instead of 11")
                    true
                }
            }
            step("Scroll down") { input.scroll(select, -8f) }
            step("Go back") { input.press(KeyboardEvent.Key.Escape) }
        }

        test("Song select during an import") {
            useGameContext()
            onDispose { OsuGame.scope.launch { LibraryManager.loadFromDatabase() } }

            val songSelect = scene(SongSelect().apply { loadBeatmaps() })
            fun carrousel() = findComponent<BeatmapCarrousel>(songSelect)

            // Copies of the first set, which only the library has.
            val imported = mutableListOf<BeatmapSetInfo>()

            stepLabel("The game")
            step("Import a beatmap set") {
                val index = imported.size + 1
                val directory = "Imported $index"
                val set = TestData.beatmapSets().first().let { set ->
                    set.copy(directory = directory, beatmaps = set.beatmaps.map { it.copy(setDirectory = directory, title = "A set imported $index", titleUnicode = "") })
                }
                val list = carrousel()
                val size = list?.data?.size ?: 0
                val scroll = list?.scrollY

                imported += set
                OsuGame.scope.launch { LibraryManager.addBeatmapSet(set) }
                input.waitUntil {
                    if ((list?.data?.size ?: 0) <= size) return@waitUntil false
                    log("From $size to ${list?.data?.size} sets, the last one ${list?.data?.lastOrNull()}, ${if (list?.scrollY == scroll) "without scrolling" else "scrolled"}")
                    true
                }
            }

            stepLabel("The player")
            step("Open it from its notification") {
                val directory = imported.lastOrNull()?.directory ?: return@step log("Nothing was imported")
                SongSelect.open(directory)
                input.waitUntil {
                    if (BeatmapSelection.beatmap?.setDirectory != directory) return@waitUntil false
                    log("Selected $directory")
                    true
                }
            }
        }

        test("Song select carrousel") {
            useGameContext()
            val songSelect = scene(SongSelect().apply { loadBeatmaps() })

            fun carrousel() = findComponent<BeatmapCarrousel>(songSelect)
            // The panel of the first set with several difficulties.
            fun setPanel() = carrousel()?.let { c -> c.data.firstOrNull { it.beatmapSetInfo.count > 3 }?.let(c.boundComponents::get) }

            step("Expand a set") {
                input.waitUntil { setPanel() != null }
                input.click { setPanel()?.button }
                input.wait(1f)
            }
            step("Select one of its difficulties") {
                input.click { setPanel()?.let { findComponents<BeatmapPanel>(it).getOrNull(2) } }
                input.wait(1f)
            }
            step("Check only collapsed sets overlap") {
                val panel = setPanel() ?: return@step log("Input failed: no set is shown")
                val list = carrousel() ?: return@step log("Input failed: no beatmaps")
                fun gaps(components: List<Component>) = components.zipWithNext { a, b -> b.bounds.y - a.bounds.w }

                val difficulties = gaps(findComponents<BeatmapPanel>(panel))
                // The buttons, in the list: the expanded set has a margin around its own.
                val sets = list.componentWrapper.map { it as BeatmapSetPanel }
                val setGaps = sets.zipWithNext { a, b -> b.bounds.y + b.button.parent!!.bounds.y - (a.bounds.y + a.bounds.height - a.layoutPadding.w) }
                val isRight = difficulties.all { it > 0f } && setGaps.withIndex().all { (i, gap) ->
                    if (sets[i].isExpanded || sets[i + 1].isExpanded) gap > 0f else gap < 0f
                }
                log(if (isRight) "OK: $difficulties, sets $setGaps" else "Input failed: the gaps are $difficulties, the sets' $setGaps")
            }
            step("Scroll down") { input.scroll(carrousel() ?: return@step log("No beatmaps"), -6f) }
            step("Scroll back") { input.scroll(carrousel() ?: return@step log("No beatmaps"), 6f) }
        }

        test("Song select") {
            useGameContext()
            // Confirming a beatmap plays it.
            allowsNavigation = true
            val songSelect = scene(SongSelect().apply { loadBeatmaps() })

            fun carrousel() = findComponent<BeatmapCarrousel>(songSelect)
            // The panel of the set at [index] of the carrousel, once it's shown.
            fun setPanel(index: Int) = carrousel()?.let { c ->
                val directory = c.data.getOrNull(index)?.beatmapSetInfo?.directory
                findComponent<BeatmapSetPanel>(c) { it.boundData?.beatmapSetInfo?.directory == directory }
            }
            fun beatmapPanel(index: Int, beatmap: Int) = setPanel(index)?.let { findComponents<BeatmapPanel>(it).let { panels -> panels.getOrNull(if (beatmap < 0) panels.size + beatmap else beatmap) } }

            step("Select the second set") { input.click { setPanel(1)?.button } }
            step("Select its hardest beatmap") {
                // Once the set expanded.
                input.wait(0.5f)
                input.click { beatmapPanel(1, -1) }
            }
            step("The options of a difficulty that isn't selected") {
                input.longPress(beatmapPanel(1, 0) ?: return@step log("The set isn't expanded"))
                input.wait(1f)
                input.press(KeyboardEvent.Key.Escape)
            }
            // The first set with several difficulties.
            var set = -1
            var beatmapCount = 0
            // The hardest one left, known before: the ratings of the selected ones are calculated again.
            var closest: BeatmapInfo? = null
            step("Select the hardest difficulty of a set with several") {
                set = carrousel()?.data?.indexOfFirst { it.beatmapSetInfo.count > 2 } ?: -1
                beatmapCount = carrousel()?.data?.getOrNull(set)?.beatmapSetInfo?.count ?: 0
                closest = carrousel()?.data?.getOrNull(set)?.beatmapSetInfo?.beatmaps?.sortedByDescending { it.getStarRating() }?.getOrNull(1)
                input.click { setPanel(set)?.button }
                input.wait(1f)
                input.click { beatmapPanel(set, -1) }
            }
            step("Delete it") {
                input.longPress(beatmapPanel(set, -1) ?: return@step log("The set isn't expanded"))
                input.wait(0.5f)
                input.click { findComponent<TextButton>(Verktex.overlayHost ?: songSelect) { it.text.toString() == Res.string.beatmap_delete_difficulty.toString() } }
                input.wait(1f)
                input.click { findComponent<ConfirmDialog>(Verktex.overlayHost ?: songSelect)?.let { dialog -> findComponent<TextButton>(dialog) { it.text.toString() == "Yes" } } }
                input.wait(1f)
            }
            step("Check the hardest one left is selected") {
                val left = carrousel()?.data?.getOrNull(set)?.beatmapSetInfo
                val isRight = left?.count == beatmapCount - 1 && closest?.let { BeatmapSelection.beatmap?.isSameFile(it) } == true
                log(if (isRight) "OK: it's gone, the closest one is selected" else "Input failed: ${left?.count} of $beatmapCount, ${BeatmapSelection.beatmap?.version} selected")
                // Back to the sets the next steps use.
                carrousel()?.let { input.scroll(it, 30f) }
                input.wait(1f)
            }
            step("Update a set") {
                val outdated = findComponent<BeatmapSetPanel>(songSelect) { findComponent<BeatmapSetStatusBadges>(it)?.status?.hasUpdate == true }
                input.longPress(outdated?.button ?: return@step log("No set has an update"))
                input.wait(0.5f)
                input.click { findComponent<TextButton>(Verktex.overlayHost ?: songSelect) { it.text.toString() == Res.string.beatmap_update_button.toString() } }
                input.wait(1.5f)
                input.press(KeyboardEvent.Key.Escape)
                input.wait(0.5f)
            }
            step("Scroll down") { input.scroll(carrousel() ?: return@step log("No beatmaps"), -6f) }
            step("Search \"blue\"") {
                input.click { findComponent<TextInput>(songSelect) }
                input.type("blue")
            }
            step("Clear the search") {
                input.click { findComponent<TextInput>(songSelect) }
                input.erase()
            }
            // The filter bar's buttons: sort, collections and favorites.
            fun filterButton(index: Int) = findComponent<SongSelectFilterBar>(songSelect)?.let { findComponents<IconButton>(it).getOrNull(index) }
            // Menus open in the overlays' host, or the scene.
            fun menuButton(text: String) = (Verktex.overlayHost ?: songSelect).let { host ->
                findComponent<TextButton>(host) { it.text.toString() == text }
            }

            step("Sort by star rating, descending") {
                input.click { filterButton(0) }
                input.wait(0.3f)
                input.click { menuButton("Star rating") }
                input.wait(0.3f)
                // A press out of the menu closes it.
                input.click { findComponent<TextInput>(songSelect) }
            }
            step("Show each difficulty") {
                input.click { filterButton(0) }
                input.wait(0.3f)
                input.click { menuButton(BeatmapGrouping.Difficulty.label) }
                input.wait(0.3f)
                input.click { findComponent<TextInput>(songSelect) }
            }
            step("Show favorites only") { input.click { filterButton(2) } }
            step("Show every beatmap") { input.click { filterButton(2) } }
            step("Open the collections") {
                input.click { filterButton(1) }
                input.wait(0.4f)
                input.click { findComponent<TextInput>(songSelect) }
            }
            step("Show the sets by title again") {
                input.click { filterButton(0) }
                input.wait(0.3f)
                input.click { menuButton(BeatmapGrouping.BeatmapSet.label) }
                input.click { menuButton("Title") }
                input.wait(0.3f)
                input.click { findComponent<TextInput>(songSelect) }
            }
            step("Select the first set") {
                // Its center can be past the edge of the screen, at the ends of the curve.
                input.click(Vec2(0.2f, 0.5f)) { setPanel(0)?.button }
            }
            step("Play its first beatmap") {
                // Pressing the beatmap selected confirms it.
                input.click { beatmapPanel(0, 0) }
                input.wait(0.3f)
                input.click { beatmapPanel(0, 0) }
            }
        }

        test("Beatmap editor") {
            useGameContext()
            // Testing the beatmap plays it.
            allowsNavigation = true

            val beatmap = LibraryManager.getLibrary().first().beatmaps.first()
            BeatmapSelection.beatmap = beatmap
            val editor = scene(EditorScene(beatmap, BeatmapFiles.load(beatmap)))
            val state = editor.state
            fun document() = state.editor.document
            fun playfield() = findComponent<EditorPlayfield>(editor)
            fun timeline() = findComponent<EditorTimeline>(editor)
            fun tool(index: Int) = findComponent<EditorToolPanel>(editor)?.let { findComponents<Button>(it).getOrNull(index) }
            // Where in the editor's playfield a point of the osu!pixels is.
            fun inPlayfield(point: Vec2): Vec2 {
                val shown = playfield()!!
                val scene = findComponent<GameplayPlayfield>(shown)!!.toScene(point.x, point.y)
                val local = shown.toLocalSpaceFromScene(scene.x, scene.y)
                return Vec2(local.x / shown.bounds.width, local.y / shown.bounds.height)
            }
            // The checks of the steps, which show in the log.
            fun expect(what: String, isMet: () -> Boolean) = input.waitUntil { true.also { log(if (isMet()) "OK: $what" else "Input failed: $what") } }

            step("Go to 20 s") {
                // The time can't go past the song, which is being loaded.
                input.waitUntil { state.clock.length > 1 }
                // Its bars slide in.
                input.wait(1f)
                input.waitUntil { state.clock.seek(20_000.0); true }
            }
            step("Place a circle") {
                val count = document().hitObjects.size
                input.click { tool(1) }
                input.click(Vec2(0.4f, 0.4f)) { playfield() }
                input.wait(0.3f)
                expect("a circle was added or replaced one, on the grid") {
                    val placed = state.selectedObject
                    document().hitObjects.size >= count && placed?.shape == EditorHitObject.Circle &&
                        placed.position == state.grid.snap(placed.position)
                }
            }
            step("Draw a slider") {
                input.click { tool(2) }
                input.click(Vec2(0.35f, 0.6f)) { playfield() }
                input.click(Vec2(0.5f, 0.3f)) { playfield() }
                input.click(Vec2(0.65f, 0.6f)) { playfield() }
                input.click(Vec2(0.65f, 0.6f)) { playfield() }
                input.wait(0.3f)
                expect("a slider through three points was added") {
                    (state.selectedObject?.shape as? EditorHitObject.Slider)?.anchors?.size == 2
                }
            }
            step("Move it") {
                input.click { tool(0) }
                input.waitUntil { state.selectedObject?.let { state.clock.seek(it.time) }; true }
                input.wait(0.3f)
                var before: Vec2? = null
                input.waitUntil { before = state.selectedObject?.position; true }
                playfield()?.let { input.drag(it, Vec2(0.35f, 0.6f), Vec2(0.4f, 0.7f)) }
                input.wait(0.3f)
                expect("it moved on the grid") {
                    val position = state.selectedObject?.position
                    position != null && position != before && position == state.grid.snap(position)
                }
            }
            fun properties() = findComponent<EditorPropertiesPanel>(editor)
            fun property(name: CharSequence) = properties()?.let { panel -> findComponent<TextButton>(panel) { it.text.toString() == name.toString() } }

            step("Its hit sounds") {
                input.click { property(Res.string.editor_clap) }
                input.wait(0.2f)
                expect("it has a clap") { state.selectedObject?.hasSound(HitSounds.CLAP) == true }
            }
            step("Its time") {
                var before = 0.0
                input.waitUntil { before = state.selectedObject?.time ?: 0.0; true }
                input.click { properties()?.let { findComponent<TextInput>(it) } }
                input.type("0")
                input.wait(0.2f)
                expect("it moved in time") { state.selectedObject?.time == before.toInt() * 10.0 }
                // The press that undoes it is also what ends the writing.
                input.click { findComponents<IconButton>(editor).getOrNull(1) }
                input.wait(0.2f)
                expect("it's back where it was") { state.selectedObject?.time == before }
            }
            step("Its curve") {
                input.click { property(Res.string.editor_curve_perfect) }
            }
            step("The menu") {
                input.press(KeyboardEvent.Key.Escape)
                input.click { findComponent<IconButton>(editor) }
            }
            step("Undo") {
                input.press(KeyboardEvent.Key.Escape)
                input.click { findComponents<IconButton>(editor).getOrNull(1) }
                expect("it can be redone") { state.editor.canRedo }
            }
            step("Drag the timeline from an object, then the object") {
                var before = document()
                var time = 0.0
                input.waitUntil {
                    state.editor.edit { withoutHitObjects(hitObjects.mapTo(HashSet()) { it.id }).addHitObject(20_000.0, Vec2(128f, 128f), EditorHitObject.Circle) }
                    state.editor.clearSelection()
                    state.clock.seek(20_000.0)
                    before = document()
                    true
                }
                timeline()?.let { input.drag(it, Vec2(0.5f, 0.5f), Vec2(0.5f, 0.3f)) }
                input.wait(0.2f)
                expect("it went through the beatmap, leaving the object") {
                    state.clock.time > 20_000.0 && document() === before && state.editor.selection.isEmpty()
                }
                input.waitUntil { state.clock.seek(20_000.0); time = document().hitObjects.single().time; true }
                input.wait(0.2f)
                timeline()?.let { input.click(it, Vec2(0.5f, 0.5f)) }
                input.wait(0.2f)
                expect("a tap selects it") { state.editor.selection.size == 1 && document() === before && state.clock.time == 20_000.0 }
                // Slow enough for it to be held before the first move.
                timeline()?.let { input.drag(it, Vec2(0.5f, 0.5f), Vec2(0.5f, 0.7f), 5f) }
                input.wait(0.2f)
                expect("held, it's moved") { document().hitObjects.single().time > time && state.clock.time == 20_000.0 }
                input.waitUntil { state.editor.undo(); state.editor.undo(); true }
                input.wait(0.2f)
            }
            step("Select a range on the timeline") {
                state.isMultiSelecting = true
                timeline()?.let { input.drag(it, Vec2(0.95f, 0.45f), Vec2(0.95f, 0.8f)) }
                input.waitUntil { state.isMultiSelecting = false; true }
                expect("several objects are selected") { state.editor.selection.size > 1 }
            }
            step("Copy and paste") {
                var count = 0
                input.waitUntil {
                    count = document().hitObjects.size
                    state.editor.copySelected()
                    state.editor.paste(100_000.0)
                    true
                }
                expect("they were added") { document().hitObjects.size == count + state.editor.selection.size }
            }
            step("Stack two circles") {
                var ids = emptyList<Int>()
                input.waitUntil {
                    state.editor.edit { withoutHitObjects(hitObjects.mapTo(HashSet()) { it.id }) }
                    val first = document().nextId
                    state.editor.edit { addHitObject(20_000.0, Vec2(128f, 128f), EditorHitObject.Circle).addHitObject(20_300.0, Vec2(128f, 128f), EditorHitObject.Circle) }
                    ids = listOf(first, first + 1)
                    state.editor.clearSelection()
                    state.clock.seek(19_900.0)
                    true
                }
                input.wait(1f)
                expect("the first is shown away from its position, which stays on the grid") {
                    val hitObject = document().hitObject(ids[0])!!
                    state.stackOffsetOf(ids[0]).length > 0f && hitObject.position == Vec2(128f, 128f) && state.stackOffsetOf(ids[1]).length == 0f
                }
                playfield()?.let { input.drag(it, inPlayfield(Vec2(128f, 128f)), inPlayfield(Vec2(256f, 192f))) }
                input.wait(1f)
                expect("it moved on the grid, and neither is stacked") {
                    document().hitObject(ids[0])?.position == Vec2(256f, 192f) && ids.all { state.stackOffsetOf(it).length == 0f }
                }
                input.waitUntil { state.editor.undo(); true }
                input.wait(1f)
                expect("they're stacked again") { state.stackOffsetOf(ids[0]).length > 0f }
            }
            step("Play") { state.clock.play() }
            step("Pause") { state.clock.pause() }
            step("Control points") {
                input.click { findComponent<TextButton>(editor) { it.text.toString() == Res.string.editor_tab_timing.toString() } }
                input.wait(0.3f)
                input.click { findComponent<ControlPointList>(editor)?.let { list -> findComponents<Button>(list).getOrNull(2) } }
                expect("a control point is selected") { state.editor.timingPoint.value != null }
            }
            step("Its volume") {
                var before: Any? = null
                input.waitUntil { before = document(); true }
                input.waitUntil { state.editor.timingPoint.value?.let { document().timingPoint(it) } != null }
                input.click(Vec2(0.3f, 0.5f)) { properties()?.let { findComponents<FormSeekBar>(it).lastOrNull()?.control } }
                input.wait(0.2f)
                expect("the control point changed") { document() !== before }
            }
            step("The attributes") {
                var before = document()
                input.click { findComponent<TextButton>(editor) { it.text.toString() == Res.string.editor_tab_attributes.toString() } }
                input.wait(0.3f)
                input.click { findComponent<BeatmapAttributes>(editor)?.let { findComponent<TextButton>(it) { button -> button.text.toString() == Res.string.editor_difficulty.toString() } } }
                input.wait(0.3f)
                input.waitUntil { before = document(); true }
                input.click(Vec2(0.8f, 0.5f)) { findComponent<BeatmapAttributes>(editor)?.let { findComponents<FormSeekBar>(it).firstOrNull()?.control } }
                input.wait(0.3f)
                expect("the circle size changed") { document() !== before }
                input.waitUntil { state.editor.undo(); true }
                expect("undone at once") { document() === before }
                input.click { findComponent<BeatmapAttributes>(editor)?.let { findComponent<TextButton>(it) { button -> button.text.toString() == Res.string.editor_files.toString() } } }
                input.wait(0.3f)
                input.click { findComponent<TextButton>(editor) { it.text.toString() == Res.string.editor_set_preview_time.toString() } }
                input.wait(0.3f)
                expect("the preview time is set") { document()[DocumentSection.GENERAL, "PreviewTime"] == state.clock.time.toInt().toString() }
                input.click { findComponent<TextButton>(editor) { it.text.toString() == Res.string.editor_tab_playfield.toString() } }
            }
            step("Test from here") {
                state.clock.seek(20_000.0)
                editor.test()
            }
        }

        test("Beatmap editor transitions") {
            useGameContext()
            allowsNavigation = true

            val beatmap = LibraryManager.getLibrary().first().beatmaps.first()
            BeatmapSelection.beatmap = beatmap
            var exits = 0
            val editor = scene(EditorScene(beatmap, BeatmapFiles.load(beatmap)) { exits++ })
            fun expect(what: String, isMet: () -> Boolean) = input.waitUntil { true.also { log(if (isMet()) "OK: $what" else "Input failed: $what") } }

            step("Enter") {
                input.waitUntil { editor.onEnter(); true }
                input.wait(1f)
                expect("it's shown") { editor.alpha == 1f }
            }
            step("Leave") {
                // Twice, as an impatient player would.
                input.waitUntil { editor.back(); editor.back(); true }
                expect("it's still there while it's animated") { exits == 0 }
                input.wait(1f)
                expect("it left once") { exits == 1 }
            }
        }

        test("Beatmap editor timing") {
            useGameContext()
            val beatmap = LibraryManager.getLibrary().first().beatmaps.first()
            val editor = scene(EditorScene(beatmap, BeatmapFiles.load(beatmap)))
            val state = editor.state
            fun document() = state.editor.document
            fun panel() = findComponent<TimingPanel>(editor)
            fun icon(code: Int) = panel()?.let { findComponents<IconButton>(it).firstOrNull { button -> button.icon == code } }
            fun expect(what: String, isMet: () -> Boolean) = input.waitUntil { true.also { log(if (isMet()) "OK: $what" else "Input failed: $what") } }
            var before = document()

            step("The control points") {
                // The time can't go past the song, which is being loaded.
                input.waitUntil { state.clock.length > 1 }
                // Its bars slide in.
                input.wait(1f)
                // The made up beatmaps have no song: one of the game's sounds stands for it.
                OsuGame.scope.launch {
                    val waveform = Verktex.audio.readWaveform("sfx/nightcore-finish.ogg", isExternal = false)
                    withContext(UpdateDispatcher) { state.waveform = waveform }
                }
                input.click { findComponent<TextButton>(editor) { it.text.toString() == Res.string.editor_tab_timing.toString() } }
                input.wait(0.5f)
            }
            step("The offset") {
                input.waitUntil { before = document(); true }
                input.click { icon(FAIcon.AngleRight) }
                input.wait(0.2f)
                expect("the beats and the objects are a millisecond later") {
                    document().timingPoints.first().time == before.timingPoints.first().time + 1 && document().hitObjects.first().time == before.hitObjects.first().time + 1
                }
                input.waitUntil { state.editor.undo(); before = document(); true }
                findComponent<TimingWaveform>(editor)?.let { input.drag(it, Vec2(0.5f, 0.5f), Vec2(0.55f, 0.5f)) }
                input.wait(0.2f)
                expect("dragging the beats moves them") { document().timingPoints.first().time > before.timingPoints.first().time }
                input.waitUntil { state.editor.undo(); true }
                expect("undone at once") { document() === before }
            }
            step("Tap the tempo") {
                repeat(8) {
                    input.click { panel()?.let { findComponent<TextButton>(it) } }
                    input.wait(0.4f)
                }
                expect("the tempo is what was tapped") { state.editor.isInGesture && document().timingPoints.first().beatLength != before.timingPoints.first().beatLength }
                input.click { icon(FAIcon.Bell) }
                input.waitUntil { state.clock.pause(); true }
                input.wait(0.2f)
                expect("the metronome is on") { state.playsMetronome }
                input.waitUntil { state.editor.undo(); true }
                expect("undone at once") { document() === before }
                input.waitUntil { state.clock.seek(300.0); true }
            }
        }

        test("Beatmap editor patterns") {
            useGameContext()
            val beatmap = LibraryManager.getLibrary().first().beatmaps.first()
            val editor = scene(EditorScene(beatmap, BeatmapFiles.load(beatmap)))
            val state = editor.state
            val spacing = state.distanceSpacing
            fun document() = state.editor.document
            fun playfield() = findComponent<EditorPlayfield>(editor)
            fun tool(index: Int) = findComponent<EditorToolPanel>(editor)?.let { findComponents<Button>(it).getOrNull(index) }
            fun expect(what: String, isMet: () -> Boolean) = input.waitUntil { true.also { log(if (isMet()) "OK: $what" else "Input failed: $what") } }
            fun openPatterns() {
                input.click { findComponent<EditorSelectionBar>(editor)?.let { findComponents<IconButton>(it).lastOrNull() } }
                input.wait(0.3f)
            }
            fun choose(name: CharSequence) {
                input.click { findComponent<TextButton>(Verktex.overlayHost ?: editor) { it.text.toString() == name.toString() } }
                input.wait(0.3f)
            }
            fun property(name: CharSequence) = findComponent<EditorPropertiesPanel>(editor)?.let { panel -> findComponent<Component>(panel) { it is FormCheckbox && it.label.toString() == name.toString() || it is TextButton && it.text.toString() == name.toString() } }

            step("Place by distance") {
                // The time can't go past the song, which is being loaded.
                input.waitUntil { state.clock.length > 1 }
                // Its bars slide in.
                input.wait(1f)
                input.waitUntil {
                    state.editor.edit { withoutHitObjects(hitObjects.mapTo(HashSet()) { it.id }).withBreaks(emptyList()).addHitObject(20_000.0, Vec2(128f, 192f), EditorHitObject.Circle) }
                    state.distanceSpacing = 1f
                    state.clock.seek(20_500.0)
                    true
                }
                input.click { tool(1) }
                input.click(Vec2(0.6f, 0.4f)) { playfield() }
                input.wait(0.3f)
                expect("it's as far as its time gives") { state.selectedObject?.let { document().spacingOf(it) }?.let { abs(it - 1) < 0.03 } == true }
            }
            step("A break") {
                input.waitUntil {
                    state.editor.edit { addHitObject(40_000.0, Vec2(128f, 192f), EditorHitObject.Circle) }
                    state.editor.clearSelection()
                    state.clock.seek(30_000.0)
                    true
                }
                input.click { tool(0) }
                input.wait(0.3f)
                input.click { findComponent<TextButton>(editor) { it.text.toString() == Res.string.editor_add_break.toString() } }
                input.wait(0.3f)
                expect("it's added") { document().breakAt(30_000.0) != null }
                input.click { findComponent<TextButton>(editor) { it.text.toString() == Res.string.editor_remove_break.toString() } }
                input.wait(0.3f)
                expect("it's removed") { document().breaks.isEmpty() }
            }
            step("A polygon") {
                input.click { tool(4) }
                input.wait(0.3f)
                input.click { findComponent<EditorPlacementBar>(editor)?.let { findComponent<TextButton>(it) } }
                input.wait(0.3f)
                choose(Res.string.editor_polygon_corners.format(5))
                input.click(Vec2(0.6f, 0.5f)) { playfield() }
                input.wait(0.3f)
                expect("its circles are selected") { state.editor.selection.size == 5 }
                // With as many buttons as it can have.
                input.waitUntil { state.editor.copySelected(); true }
                input.wait(0.3f)
                input.waitUntil {
                    val bar = findComponent<EditorPlacementBar>(editor)!!.parent as Component
                    val tabs = findComponent<TabSelector>(editor)!!.parent as Component
                    val needed = (bar.bounds.width + tabs.bounds.width) / 1f.dip.toPixels()
                    log(if (needed < 740f) "OK: the top bar fits a phone ($needed)" else "Input failed: the top bar doesn't fit a phone ($needed)")
                    true
                }
            }
            step("Turn it") {
                var before = document()
                input.waitUntil { before = document(); true }
                input.click(Vec2(0.7f, 0.5f)) { findComponent<EditorPropertiesPanel>(editor)?.let { panel -> findComponents<FormSeekBar>(panel).first { it.label.toString() == Res.string.editor_rotation.toString() }.control } }
                input.wait(0.3f)
                expect("it turned") { document() !== before && document().hitObjects.size == before.hitObjects.size }
                expect("the control is back in the middle") { findComponent<EditorPropertiesPanel>(editor)?.let { panel -> findComponents<FormSeekBar>(panel).first { it.label.toString() == Res.string.editor_rotation.toString() }.value } == 0f }
                input.waitUntil { state.editor.undo(); true }
                expect("undone at once") { document() === before }
                openPatterns()
                choose(Res.string.editor_flip_vertically)
                expect("it's flipped") { document() !== before }
            }
            step("A slider with a corner and an arc") {
                input.waitUntil {
                    state.editor.edit {
                        addSlider(30_000.0, Vec2(100f, 200f), listOf(Vec2(200f, 200f), Vec2(200f, 200f), Vec2(260f, 120f), Vec2(320f, 200f)), 4, SliderPathType.Bezier)
                    }
                    state.editor.select(setOf(document().nextId - 1))
                    state.clock.seek(30_000.0)
                    state.selectedAnchor = 2
                    true
                }
                input.wait(0.5f)
                input.click { property(Res.string.editor_arc) }
                input.wait(0.3f)
                expect("it has an arc") { (state.selectedObject?.shape as? EditorHitObject.Slider)?.anchors.orEmpty().size > 4 }
            }
            step("The sound of its start") {
                input.click { property(Res.string.editor_edge_all) }
                input.wait(0.3f)
                choose(Res.string.editor_edge_start)
                input.click { property(Res.string.editor_finish) }
                input.wait(0.3f)
                expect("only its start has it") { state.selectedObject?.let { it.nodeSoundsAt(0) == HitSounds.FINISH && it.nodeSoundsAt(1) == 0 && it.sounds == 0 } == true }
                input.waitUntil { state.distanceSpacing = spacing; true }
            }
        }

        test("Beatmap editor check") {
            useGameContext()
            val beatmap = LibraryManager.getLibrary().first().beatmaps.first()
            val editor = scene(EditorScene(beatmap, BeatmapFiles.load(beatmap)))
            val state = editor.state
            fun expect(what: String, isMet: () -> Boolean) = input.waitUntil { true.also { log(if (isMet()) "OK: $what" else "Input failed: $what") } }
            fun button(name: CharSequence) = findOverlay<BeatmapCheckDialog>()?.let { dialog -> findComponent<TextButton>(dialog) { name.toString() in it.text.toString() } }
            var moved = 0

            step("Check it") {
                // The time can't go past the song, which is being loaded.
                input.waitUntil { state.clock.length > 1 }
                // Its bars slide in.
                input.wait(1f)
                input.waitUntil {
                    val first = state.editor.document.hitObjects.first()
                    moved = first.id
                    state.editor.edit { updateHitObjects(setOf(first.id)) { it.copy(time = it.time + 9) } }
                    editor.check()
                    true
                }
                input.waitUntil { findOverlay<BeatmapCheckDialog>() != null }
                input.wait(0.5f)
                input.click { button(Res.string.editor_issue_unsnapped) }
                input.waitUntil { findOverlay<BeatmapCheckDialog>() == null }
                expect("it goes to what's wrong") { state.editor.selection == setOf(moved) && findOverlay<BeatmapCheckDialog>() == null }
            }
            step("Fix it") {
                input.waitUntil { editor.check(); true }
                input.wait(1f)
                input.click { button(Res.string.editor_check_resnap) }
                input.wait(0.5f)
                expect("it's on the beat") { state.editor.document.let { it.isSnapped(it.hitObject(moved)!!.time) } }
            }
            step("Combo colors") {
                input.click { findComponent<TextButton>(editor) { it.text.toString() == Res.string.editor_tab_attributes.toString() } }
                input.wait(0.5f)
                input.waitUntil { state.editor.edit { withComboColors(listOf(Color4(255, 192, 0), Color4(0, 202, 0), Color4(18, 124, 255))) }; true }
                input.wait(0.3f)
            }
            step("Show them") {
                input.click { findComponent<BeatmapAttributes>(editor)?.let { findComponent<TextButton>(it) { button -> button.text.toString() == Res.string.editor_colors.toString() } } }
                input.wait(0.3f)
                expect("there's a control for each") { findComponent<BeatmapAttributes>(editor)?.let { findComponents<FormColorPicker>(it).count { form -> form.isVisible } } == 3 }
            }
        }

        test("Beatmap editor places") {
            useGameContext()
            val beatmap = LibraryManager.getLibrary().first().beatmaps.first()
            val editor = scene(EditorScene(beatmap, BeatmapFiles.load(beatmap)))
            val state = editor.state
            fun expect(what: String, isMet: () -> Boolean) = input.waitUntil { true.also { log(if (isMet()) "OK: $what" else "Input failed: $what") } }
            fun openMenu() {
                input.click { findComponent<EditorBottomBar>(editor)?.let { findComponent<TextButton>(it) } }
                input.wait(0.3f)
            }

            step("Add a bookmark") {
                input.waitUntil { state.clock.length > 1 }
                // Its bars slide in.
                input.wait(1f)
                input.waitUntil { state.clock.seek(20_000.0); true }
                openMenu()
                clickButton(Res.string.editor_add_bookmark) { Verktex.overlayHost }
                input.wait(0.3f)
                expect("it's there") { state.editor.document.bookmarks == listOf(20_000.0) }
            }
            step("Go back to it") {
                input.waitUntil { state.clock.seek(40_000.0); true }
                openMenu()
                clickButton(Res.string.editor_previous_bookmark) { Verktex.overlayHost }
                input.wait(0.3f)
                expect("it's there") { state.clock.time == 20_000.0 }
                input.waitUntil { state.closeMenu(); true }
            }
            step("Go to a timestamp") {
                openMenu()
                clickButton(Res.string.editor_go_to) { Verktex.overlayHost }
                input.wait(0.5f)
                input.click { findOverlay<PromptDialog<*>>()?.input }
                input.type("00:30:000 (1)")
                clickButton(Res.string.editor_go) { findOverlay<PromptDialog<*>>() }
                input.wait(0.5f)
                expect("its object is selected") { state.clock.time == 30_000.0 && (state.selectedObject?.time ?: 0.0) >= 29_999 }
                openMenu()
            }
        }

        test("Beatmap recovery") {
            useGameContext()
            allowsNavigation = true
            val beatmap = LibraryManager.getLibrary().first().beatmaps.first()
            BeatmapSelection.beatmap = beatmap
            scene(MainScene())
            val folder = Platform.storage.cacheDirectory / "recovery-ui-test"
            fun expect(what: String, isMet: () -> Boolean) = input.waitUntil { true.also { log(if (isMet()) "OK: $what" else "Input failed: $what") } }
            onDispose { EditorRecovery.folder = null }

            step("Lose a beatmap") {
                var isKept = false
                OsuGame.scope.launch {
                    Platform.fileSystem.deleteRecursively(folder, mustExist = false)
                    EditorRecovery.folder = folder
                    val saved = BeatmapFiles.load(beatmap)
                    val edited = saved.withoutHitObjects(setOf(saved.hitObjects.first().id))
                    EditorRecovery.newSession()?.write(edited, saved, beatmap.setDirectory, beatmap.filename, 20_000.0)
                    isKept = true
                }
                input.waitUntil { isKept }
                input.waitUntil { EditorScene.offerRecovery(); true }
                input.waitUntil { findOverlay<MessageDialog>() != null }
                input.wait(0.5f)
            }
            step("Recover it") {
                clickButton(Res.string.editor_recover) { findOverlay<MessageDialog>() }
                input.waitUntil { Verktex.scene is EditorScene }
                input.wait(1.5f)
                expect("it's as it was, not saved yet") { (Verktex.scene as EditorScene).state.let { it.editor.hasChanges && it.clock.time == 20_000.0 } }
            }
        }

        test("New beatmap") {
            useGameContext()
            allowsNavigation = true

            val source = LibraryManager.getLibrary().first().beatmaps.first()
            BeatmapSelection.beatmap = source
            scene(MainScene())

            // A copy, as the picker gives it: it's deleted once it isn't used.
            fun picked(path: String, name: String): okio.Path {
                val folder = Platform.storage.cacheDirectory / "picked" / "ui-test"
                Platform.fileSystem.createDirectories(folder)
                return (folder / name).also { Platform.fileSystem.copy(path.toPath(), it) }
            }
            fun form() = Verktex.scene as? NewBeatmapScene
            fun editor() = Verktex.scene as? EditorScene
            fun expect(what: String, isMet: () -> Boolean) = input.waitUntil { true.also { log(if (isMet()) "OK: $what" else "Input failed: $what") } }

            step("Press Create") { input.click { findComponent<MenuButton>(Verktex.scene) { "Create" in it.text.toString() } } }
            step("Create it without a song") {
                input.waitUntil { form() != null }
                input.wait(1f)
                clickButton(Res.string.editor_create.toString()) { form() }
                expect("it's still asked for") { form() != null }
            }
            step("Pick the files") {
                input.waitUntil {
                    form()?.audioForm?.control?.setFile(picked(source.audioPath, "Artist - Title.mp3"))
                    form()?.backgroundForm?.control?.setFile(picked(source.backgroundPath!!, "background.png"))
                    form() != null
                }
            }
            step("Create it") {
                clickButton(Res.string.editor_create.toString()) { form() }
                input.waitUntil { editor() != null }
                input.wait(1f)
                expect("it has the song and its title") {
                    val document = editor()?.state?.editor?.document
                    document?.audioFilename == "Artist - Title.mp3" && document[DocumentSection.METADATA, "Title"] == "Title"
                }
                expect("it isn't in the library") { LibraryManager.getLibrary().none { it.directory == "Artist - Title" } }
            }
            step("Show its files") {
                clickButton(Res.string.editor_tab_attributes.toString()) { editor() }
                input.wait(0.5f)
                input.click { findComponent<BeatmapAttributes>(editor()!!)?.let { findComponent<TextButton>(it) { button -> button.text.toString() == Res.string.editor_files.toString() } } }
                input.wait(0.3f)
            }
            step("Replace the background, and undo it") {
                input.waitUntil {
                    findComponents<FormFilePicker>(editor()!!).last().control.setFile(picked(source.backgroundPath!!, "background.png"))
                    true
                }
                expect("the new one is used") { editor()?.state?.editor?.document?.backgroundFilename == "background 2.png" }
                input.waitUntil { editor()?.state?.editor?.undo(); true }
                expect("the first one is back") { editor()?.state?.editor?.document?.backgroundFilename == "background.png" }
            }
        }

        test("New difficulty") {
            useGameContext()
            allowsNavigation = true
            val songSelect = scene(SongSelect().apply { loadBeatmaps() })
            var beatmaps = emptyList<BeatmapInfo>()

            step("Open the menu of a set") {
                val panel = findComponent<BeatmapSetPanel>(songSelect) ?: return@step log("Input failed: no set is shown")
                beatmaps = panel.boundData?.beatmapSetInfo?.beatmaps.orEmpty()
                input.longPress(panel.button)
                input.wait(0.5f)
            }
            step("Choose a new difficulty") {
                clickButton(Res.string.editor_new_difficulty.toString()) { Verktex.overlayHost ?: songSelect }
                input.wait(1f)
                input.click { findOverlay<PromptDialog<*>>()?.input }
                input.type("Mine")
                clickButton(Res.string.editor_create.toString()) { findOverlay<PromptDialog<*>>() }
                input.waitUntil { Verktex.scene is EditorScene }
                input.wait(1f)
                input.waitUntil {
                    val document = (Verktex.scene as EditorScene).state.editor.document
                    val isRight = document[DocumentSection.METADATA, "Version"] == "Mine" && document.hitObjects.isEmpty() &&
                        document.audioFilename == beatmaps.firstOrNull()?.let { BeatmapFiles.load(it).audioFilename }
                    log(if (isRight) "OK: it's empty, with the set's song" else "Input failed: it isn't the set's new difficulty")
                    true
                }
            }
        }

        test("Mod menu") {
            useGameContext()
            BeatmapSelection.beatmap = firstBeatmap()

            subsection("No mods") { modMenu(ModHashMap()) }

            subsection("Selected mods") {
                // Mods with settings, and one without, so that the customization has a few to list.
                modMenu(ModHashMap().apply {
                    listOf(ModDoubleTime(), ModHidden(), ModDifficultyAdjust()).forEach { put(it::class, it) }
                })
            }

            subsection("Multiplayer") {
                // A free mod room this player doesn't host, so only the mods of the player can change.
                val player = TestData.roomPlayer(MultiplayerIdentity.current.userId)
                MultiplayerClient.enter()
                OsuGame.multiplayer?.player = player
                OsuGame.multiplayer?.room = MockRoom().apply {
                    host = player.id + 1
                    addPlayer(player)
                    addPlayer(TestData.roomPlayer(player.id + 1))
                }
                modMenu(ModHashMap())
            }
        }

        test("Results") {
            subsection("Score") { results() }

            subsection("Ranks") {
                linearContainer {
                    anchor = Anchor.Center
                    origin = Anchor.Center

                    for (mark in listOf("XH", "X", "SH", "S", "A", "B", "C", "D")) {
                        +RankText(mark, 112f.dip)
                    }
                }
            }

            subsection("SS") { results(isPerfect = true) }

            subsection("Replay") { results(action = ResultsAction.WatchReplay, isFreshPlay = false) }

            subsection("Submission") {
                val card = ScoreSubmissionCard(1234, 98_000_000, 0.97f, 4321f)
                results { it.showSubmission(card) }
                step("Submitted") { card.show(52, 1201, 98_845_210, 0.9712f, 4352f) }
                step("Submitted, long values") { card.show(12_345, 123_456, 12_398_845_210, 0.9412f, 4321f, isPPPending = true) }
            }

            subsection("Multiplayer") {
                MultiplayerClient.enter()
                OsuGame.multiplayer?.room = MockRoom()

                results(action = ResultsAction.None) { scene ->
                    val stats = Array(8) { i ->
                        testStatistic(400, false, "Player ${i + 1}").copy(
                            rawScore = 900_000L - i * 61_000L,
                            totalScore = 900_000L - i * 61_000L,
                            isAlive = i != 5
                        )
                    }

                    scene.showLeaderboard(ResultsLeaderboard(stats, stats[2]) { log("Selected ${it.playerName}") })
                }
            }
        }

        test("Lobby") {
            useGameContext()
            MultiplayerClient.enter()
            scene(LobbyScene())
        }

        test("Room") {
            useGameContext()
            MultiplayerClient.enter()
            // Starting the match plays the beatmap.
            allowsNavigation = true

            // The mock socket of debug builds answers as the server would, it ends up showing the
            // room scene, the first scene pushed into the stage.
            OsuGame.scope.launch { RoomAPI.connectToRoom(1) }

            roomEvents()
        }

        test("Room chat") {
            useGameContext()

            // Expanded to show the messages, the bar collapses and expands it again.
            val chat = RoomChat(MultiplayerClient.enter())
            chat.show()
            chat.expand()
            onDispose { chat.hide() }

            val players = List(3) { TestData.roomPlayer(it + 10L) }
            var elapsed = 0f
            var index = 0
            var isChattering = true

            fun message() = chat.onRoomChatMessage(players[index % players.size], SAMPLE_MESSAGES[index++ % SAMPLE_MESSAGES.size])
            fun ready() = chat.onSystemChatMessage("${players[index++ % players.size].name} is ready", "#FFD966")

            onEachFrame {
                if (!isChattering) return@onEachFrame
                elapsed += it.elapsedFrameTime
                if (elapsed < 1.5f) return@onEachFrame
                elapsed = 0f
                if (index % 4 == 3) ready() else message()
            }

            stepLabel("The room")
            toggleStep("Chatter", isChattering) { isChattering = it }
            step("A player talks") { message() }
            step("A player gets ready") { ready() }

            stepLabel("The player")
            step("Collapse") { if (chat.isExpanded) input.click(chat, Vec2(0.5f, 0.05f)) }
            step("Expand") { if (!chat.isExpanded) input.click { findComponent<RoomChat.ChatButton>(chat) } }
            step("Send a message") {
                input.click { findComponent<TextInput>(chat) }
                input.type("gl hf")
                input.confirm()
            }
        }

        test("Beatmap listing") {
            useGameContext()

            // Made up sets instead of a mirror's, 200 of them, filtered as a mirror would.
            val sets = TestData.listingSets(count = 200)

            scene(BeatmapListingScene { search, offset, limit ->
                delay(300)
                sets.filter { set ->
                    (search.query.isEmpty() || set.title.contains(search.query, ignoreCase = true)) &&
                        (search.status == null || set.status == search.status)
                }.drop(offset).take(limit)
            })

            log("200 made up sets in pages of 50, without covers")
            listingSteps()
        }

        test("Beatmap listing from a link") {
            useGameContext()

            // As if opened from osu://b/ with the second difficulty of the first made up set; osu://s/0 isn't found.
            val sets = TestData.listingSets(count = 50)
            val source = object : BeatmapSearchSource {
                override suspend fun search(search: BeatmapSearch, offset: Int, limit: Int) =
                    sets.filter { search.query.isEmpty() || it.title.contains(search.query, ignoreCase = true) }.drop(offset).take(limit)

                override suspend fun lookup(link: BeatmapLink): BeatmapSetModel? {
                    delay(300)
                    return when (link) {
                        is BeatmapLink.Beatmap -> sets.find { set -> set.beatmaps.any { it.id == link.beatmapId } }
                        is BeatmapLink.BeatmapSet -> sets.find { it.id == link.beatmapSetId }
                    }
                }
            }

            val linked = sets.first().beatmaps.let { it.getOrNull(1) ?: it.first() }
            val listing = scene(BeatmapListingScene(BeatmapLink.Beatmap(linked.id), source))

            log("Opened from osu://b/${linked.id} (${linked.version})")
            step("Open a set that isn't found") { listing.lookup(BeatmapLink.BeatmapSet(0)) }
            listingSteps()
        }

        test("Beatmap listing (mirror)") {
            useGameContext()
            scene(BeatmapListingScene())
            log("Searches the selected mirror, it needs a connection")
            listingSteps()
        }
    }


    // The loader inside the stage, over a game scene that isn't loading the beatmap, so the loader
    // stays on.
    private fun UITestStage.gameLoader(isRestart: Boolean, epilepsyWarning: Boolean) {
        useGameContext()

        val beatmap = firstBeatmap()?.copy()?.also { it.epilepsyWarning = epilepsyWarning }
        if (beatmap == null) {
            log("No beatmaps in the library")
            return
        }

        val loader = scene(PlayerLoader().showingOnly(beatmap, testMods(), isRestart))

        fun settings() = findComponent<PlayerLoaderSettings>(loader)
        fun offset() = settings()?.offsetSlider
        // Expands a section with its title, unless it is, which collapses the one expanded.
        fun open(section: PlayerLoaderSettings.Section) {
            // Once the content rose into place, the cards move until then.
            input.wait(0.7f)
            if (settings()?.openSection != section) {
                input.click { settings()?.cards?.get(section) }
            }
            input.wait(0.3f)
            input.waitUntil {
                val expanded = settings()?.cards?.filterValues { it.isExpanded }?.keys
                if (expanded != setOf(section)) log("Input failed: expanded $expanded instead of $section")
                true
            }
        }
        // Checked once the gestures queued before it played.
        fun expect(message: String, condition: () -> Boolean) = input.waitUntil {
            if (!condition()) log("Input failed: $message")
            true
        }
        fun storyboard() = findComponent<PreferenceCheckbox>(loader) { it.label.toString() == Res.string.opt_enableStoryboard_title.toString() }

        if (settings()?.cards?.values?.any { it.isExpanded } != false) log("Input failed: a section starts expanded")

        step("Step the offset by +5 and -1") {
            val before = offset()?.value ?: return@step log("Input failed: no offset control")
            open(PlayerLoaderSettings.Section.Offset)
            input.click { settings()?.offsetSteps?.get(5) }
            input.click { settings()?.offsetSteps?.get(-1) }
            expect("the offset didn't move by 4") { offset()?.value == before + 4f }
        }
        step("Toggle the storyboard off and on") {
            val before = Settings[OsuSettings.EnableStoryboard]
            open(PlayerLoaderSettings.Section.Visual)
            input.click { storyboard()?.control }
            expect("it didn't toggle") { Settings[OsuSettings.EnableStoryboard] != before }
            input.click { storyboard()?.control }
            expect("it isn't back") { Settings[OsuSettings.EnableStoryboard] == before }
        }
        step("Drag the music volume, then restore it") {
            val before = Settings[OsuSettings.MusicVolume]
            open(PlayerLoaderSettings.Section.Audio)
            val slider = findComponent<SeekBar>(loader) { it.max == 100f } ?: return@step log("Input failed: no slider")
            // Toward the end it's furthest from, so it changes whatever it was.
            if (before > 50f) input.drag(slider, Anchor.CenterRight, Anchor.CenterLeft)
            else input.drag(slider, Anchor.CenterLeft, Anchor.CenterRight)
            expect("the volume didn't change") { Settings[OsuSettings.MusicVolume] != before }
            input.waitUntil { Settings[OsuSettings.MusicVolume] = before; true }
        }
        step("Press an empty part of a card") {
            open(PlayerLoaderSettings.Section.Offset)
            // The padding below its buttons.
            input.click(Vec2(0.5f, 0.98f)) { settings()?.cards?.get(PlayerLoaderSettings.Section.Offset) }
            input.wait(0.3f)
            expect("it collapsed") { settings()?.openSection == PlayerLoaderSettings.Section.Offset }
        }
        step("Collapse it pressing outside of it") {
            open(PlayerLoaderSettings.Section.Visual)
            input.click(loader, Anchor.CenterLeft)
            expect("it's still expanded") { settings()?.openSection == null }
        }
        step("Leave it alone until it fades") {
            open(PlayerLoaderSettings.Section.Audio)
            expect("it's faded while it's used") { settings()?.alpha == 1f }
            // Resting over it keeps it opaque.
            input.click(loader, Anchor.CenterLeft)
            input.wait(3f)
            expect("it didn't fade") { settings()?.alpha == 0.5f }
        }
        step("Expand the visual settings") { open(PlayerLoaderSettings.Section.Visual) }
        step("Expand the offset settings") { open(PlayerLoaderSettings.Section.Offset) }
    }

    // What the results of the tests offer beside going back.
    private enum class ResultsAction { None, Retry, WatchReplay }

    // Results of a made up score, as the results of a mode show it, but without saving, submitting or leaving. The
    // button is chosen by the class, as the base makes it before the fields of a subclass are set.
    private open class TestResultsScene(
        stat: ScoreInfo,
        beatmap: BeatmapInfo,
        isFreshPlay: Boolean,
        private val log: (String) -> Unit,
    ) : ResultsScene(stat, beatmap, isFreshPlay, true, null, null, null, null) {
        override fun back() = log("Back")

        fun onAction(name: String) = log(name)
    }

    private class TestRetryResultsScene(stat: ScoreInfo, beatmap: BeatmapInfo, isFreshPlay: Boolean, log: (String) -> Unit) :
        TestResultsScene(stat, beatmap, isFreshPlay, log) {
        override fun LinearContainer.actionButton() {
            retryButton { onAction("Retry") }
        }
    }

    private class TestReplayResultsScene(stat: ScoreInfo, beatmap: BeatmapInfo, isFreshPlay: Boolean, log: (String) -> Unit) :
        TestResultsScene(stat, beatmap, isFreshPlay, log) {
        override fun LinearContainer.actionButton() {
            watchReplayButton { onAction("Watch replay") }
        }
    }

    // Results of a made up score on the first beatmap.
    private fun UITestStage.results(
        action: ResultsAction = ResultsAction.Retry,
        isFreshPlay: Boolean = true,
        isPerfect: Boolean = false,
        block: (ResultsScene) -> Unit = {},
    ) {
        useGameContext()

        val beatmap = firstBeatmap()
        if (beatmap == null) {
            log("No beatmaps in the library")
            return
        }

        val stat = testStatistic(beatmap.totalHitObjectCount, isPerfect)
        val log: (String) -> Unit = { log(it) }
        val scene = when (action) {
            ResultsAction.Retry -> TestRetryResultsScene(stat, beatmap, isFreshPlay, log)
            ResultsAction.WatchReplay -> TestReplayResultsScene(stat, beatmap, isFreshPlay, log)
            ResultsAction.None -> TestResultsScene(stat, beatmap, isFreshPlay, log)
        }

        scene(scene)
        block(scene)

        when (action) {
            ResultsAction.Retry -> step("Retry") { clickButton(Res.string.results_retry) { scene } }
            ResultsAction.WatchReplay -> step("Watch the replay") { clickButton(Res.string.results_watch_replay) { scene } }
            ResultsAction.None -> {}
        }
        step("Go back") { input.click { findComponent<IconButton>(scene) { it.icon == FAIcon.ArrowLeft } } }
    }

    private fun testStatistic(notes: Int, isPerfect: Boolean, name: String = "Player"): ScoreInfo {
        if (isPerfect) {
            return ScoreInfo(
                playerName = name,
                time = Clock.System.now().toEpochMilliseconds(),
                hit300 = notes,
                hit300k = notes / 2,
                mods = ModHashMap().apply { put(ModHidden::class) },
                rawScore = 1_234_567L,
                maxCombo = notes
            )
        }

        // Hits a bit early or late, for an unstable rate.
        val hits = ScoreProcessor()
        for (i in 0 until 200) {
            hits.addHitOffset(((i * 7) % 21 - 9) * 0.0021)
        }
        val timing = hits.populateScore()

        val hit100 = notes / 10
        val hit50 = notes / 30
        val misses = notes / 50
        val hit300 = notes - hit100 - hit50 - misses

        return ScoreInfo(
            playerName = name,
            time = Clock.System.now().toEpochMilliseconds(),
            hit300 = hit300,
            hit300k = hit300 / 3,
            hit100 = hit100,
            hit100k = hit100 / 4,
            hit50 = hit50,
            misses = misses,
            mods = testMods().apply { put(ModDifficultyAdjust::class, ModDifficultyAdjust(ar = 9.5f, od = 8f)) },
            rawScore = 845_210L,
            maxCombo = notes - misses * 20,
            unstableRate = timing.unstableRate,
            averageHitOffset = timing.averageHitOffset,
            negativeHitError = timing.negativeHitError,
            positiveHitError = timing.positiveHitError
        )
    }

    private fun testMods() = ModHashMap().apply {
        put(ModHidden::class)
        put(ModDoubleTime::class)
    }

    private fun firstBeatmap() = LibraryManager.getLibrary().firstOrNull()?.beatmaps?.firstOrNull()

    // The menu, pressed as the player would. Opening another scene is only logged.
    private fun UITestStage.mainMenu(menu: MainScene) {
        scene(menu)

        fun menuButton(title: String) = input.click { findComponent<MenuButton>(menu) { title in it.text.toString() } }

        step("Open the notifications") { input.click { findComponent<IconButton>(menu) { it.icon == FAIcon.Bell } } }
        step("Close them") { clickBackdrop { findOverlay<NotificationCenter>() } }
        step("Press Solo") { menuButton("Solo") }
        step("Press Exit") { menuButton("Exit") }
        step("Stay") { clickButton("No") { findOverlay<ConfirmDialog>() } }
        step("Select a song with a long title") {
            val title = "A song whose title is so long that it would cover the button of the player if it wasn't cut short"
            BeatmapSelection.beatmap = firstBeatmap()?.copy(title = title, titleUnicode = title)
        }
        // Offline in the browser, it shows the login form, or that there's no server in a build without one.
        step("Open the player panel") { input.click { findComponent<PlayerButton>(menu) } }
    }

    // The mod menu over the stage, as song select shows it, and steps choosing mods in it.
    private fun UITestStage.modMenu(mods: ModHashMap) {
        val menu = ModMenu(mods)
        onDispose { menu.hide() }
        menu.show()

        // A mod the menu doesn't offer (e.g. in a free mod room) is skipped.
        fun toggle(name: String, predicate: (Mod) -> Boolean) = step("Choose $name") {
            if (findComponent<ModMenuToggle>(menu) { predicate(it.mod) }?.isVisible != true) return@step log("$name isn't offered")
            input.click { findComponent<ModMenuToggle>(menu) { predicate(it.mod) } }
        }

        step("Search \"hid\"") {
            input.click { findComponent<ModMenuSearchInput>(menu) }
            input.type("hid")
        }
        toggle("Hidden") { it is ModHidden }
        step("Clear the search") {
            input.click { findComponent<ModMenuSearchInput>(menu) }
            input.erase()
        }
        toggle("Hard Rock") { it is ModHardRock }
        toggle("Double Time") { it is ModDoubleTime }
        step("Customize") { clickButton("Customize") { menu } }
        step("Back to the mods") { clickButton("Mods") { menu } }
        step("Clear") { clickButton("Clear") { menu } }
        step("Back") { clickButton("Back") { menu } }
        step("Show again") { menu.show() }
    }

    // Steps searching the listing and opening a set, as the player would.
    private fun UITestStage.listingSteps() {
        fun listing() = currentScene as? BeatmapListingScene
        fun search(query: String) {
            input.click { listing()?.let { findComponent<TextInput>(it) } }
            input.erase()
            if (query.isNotEmpty()) input.type(query)
            input.confirm()
        }

        step("Search \"blue\"") { search("blue") }
        step("Clear the search") { search("") }
        fun card() = listing()?.let { findComponent<BeatmapSetCard>(it) { c -> c.isBound } }
        step("Open a set's details") {
            // Once the search shows its results.
            input.waitUntil { card() != null }
            input.click(Vec2(0.5f, 0.1f)) { card() }
        }
        step("Close them") { clickBackdrop { findOverlay<BeatmapSetDetails>() ?: listing()?.let { findComponent<BeatmapSetDetails>(it) } } }
        step("Scroll down") {
            val grid = listing()?.let { findComponent<RecyclerContainer<*, *>>(it) } ?: return@step log("Nothing to scroll")
            input.drag(grid, Vec2(0.5f, 0.8f), Vec2(0.5f, 0.2f))
        }
    }

    // Events the server would send to the room, sent straight to the room scene.
    private fun UITestStage.roomEvents() {
        var nextPlayerId = 100L

        fun event(name: String, action: () -> Unit) = step(name) {
            if (OsuGame.multiplayer?.roomScene == null) log("Not in a room") else action()
        }

        stepLabel("The server")

        event("A player joins") {
            OsuGame.multiplayer?.roomScene?.onPlayerJoin(TestData.roomPlayer(nextPlayerId++))
        }

        event("A player gets ready") {
            val room = OsuGame.multiplayer?.room ?: return@event
            val player = room.activePlayers.firstOrNull { it.id != OsuGame.multiplayer?.player?.id && it.status != PlayerStatus.Ready }
                ?: return@event
            OsuGame.multiplayer?.roomScene?.onPlayerStatusChange(player.id, PlayerStatus.Ready)
        }

        event("Another player hosts") {
            val room = OsuGame.multiplayer?.room ?: return@event
            val other = room.activePlayers.firstOrNull { it.id != room.host } ?: return@event
            OsuGame.multiplayer?.roomScene?.onRoomHostChange(other.id)
        }

        event("The beatmap changes") {
            val beatmap = LibraryManager.getLibrary().randomOrNull()?.beatmaps?.randomOrNull() ?: return@event
            OsuGame.multiplayer?.roomScene?.onRoomBeatmapChange(TestData.roomBeatmap(beatmap))
        }

        event("A player talks") {
            val room = OsuGame.multiplayer?.room ?: return@event
            val player = room.activePlayers.randomOrNull() ?: return@event
            OsuGame.multiplayer?.roomScene?.onRoomChatMessage(player.id, SAMPLE_MESSAGES.random())
        }
    }


    private val SAMPLE_MESSAGES = listOf(
        "hi",
        "can we play something easier",
        "gl hf",
        "host pls start",
        "that slider was cursed",
    )
}
