package com.osudroid.ui.test

import kotlin.math.abs
import com.osudroid.ui.hud.HUDFont
import com.osudroid.ui.hud.editor.HUDElementMenu
import com.reco1l.verktex.testing.findComponentWhere
import com.osudroid.ui.hud.HUDSkinData
import com.osudroid.ui.hud.elements.HUDPPCounter
import com.osudroid.ui.hud.elements.HUDAccuracyCounter
import com.osudroid.ui.hud.elements.HUDBarHitErrorMeter
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.osudroid.skinning.SkinTextures
import com.osudroid.game.convertSliderPath
import com.osudroid.game.createSliderRenderPath
import com.reco1l.verktex.settings.Settings
import com.osudroid.beatmaps.hitobjects.HitCircle
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.ui.game.FollowPointConnection
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.SliderPath
import com.osudroid.beatmaps.hitobjects.SliderPathType
import com.osudroid.beatmaps.hitobjects.Spinner
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.Verktex
import com.osudroid.ui.hud.HUDElement
import com.reco1l.verktex.input.KeyboardEvent
import com.osudroid.ui.hud.HUDOverlay
import com.osudroid.ui.hud.editor.HUDEditorOverlay
import com.osudroid.ui.hud.HUDElementSkinData
import com.osudroid.ui.hud.HUDElements
import com.osudroid.ui.hud.elements.HUDLeaderboard
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.testing.UITestSuite
import com.reco1l.verktex.testing.column
import com.reco1l.verktex.testing.section
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.text.text
import com.osudroid.ui.game.ReplayControls
import kotlin.math.max
import kotlin.math.min
import com.reco1l.verktex.ui.control.SeekBarMark
import com.reco1l.verktex.math.toFixed
import com.osudroid.ui.test.GameplayObjectHarness.Play
import com.osudroid.game.objects.GameplayHitCircle
import com.osudroid.game.objects.GameplaySlider
import com.osudroid.game.objects.SliderLifetimeEntry
import com.osudroid.ui.game.FollowPointLifetimeEntry
import com.osudroid.ui.game.FollowPointRenderer
import com.osudroid.game.objects.GameplaySpinner
import com.osudroid.ui.skin.DefaultSpinnerPiece
import com.osudroid.ui.skin.SkinComponent
import com.osudroid.ui.skin.SkinPieces
import com.osudroid.ui.skin.SpinnerPiece
import com.osudroid.ui.skin.legacy.LegacyClassicSpinnerPiece
import com.osudroid.ui.skin.legacy.LegacyModernSpinnerPiece
import com.osudroid.online.ScoreBoardItem
import com.reco1l.verktex.testing.findComponent
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.control.SeekBar
import com.osudroid.storyboard.Storyboard
import com.osudroid.storyboard.StoryboardParser
import com.osudroid.storyboard.StoryboardTextureLookup
import com.osudroid.ui.storyboard.DrawableStoryboard
import com.reco1l.verktex.texture.Textures
import com.reco1l.verktex.texture.storedTexture
import com.reco1l.verktex.time.ManualClock

/**
 * Tests for the gameplay objects and the HUD, played by autoplay and a made up play instead of a
 * beatmap.
 */
object OsuGameplayUITests : UITestSuite("Gameplay") {

    init {
        test("Storyboard") {
            val time = ManualClock()
            val store = Textures.store("storyboard-test")
            onDispose { Textures.remove("storyboard-test") }

            // The storyboard's files are the game's own images, an animation's frames its fireworks.
            val lookup = StoryboardTextureLookup { path ->
                val name = Storyboard.normalizePath(path).removeSuffix(".png")
                val asset = if (name.startsWith("fx")) "firework_explosion${name.removePrefix("fx").toInt() + 1}" else "gfx/$name"
                store[asset] ?: store.load(asset, "$asset.png", isInternal = true)
                storedTexture(asset, store)
            }

            val storyboard = DrawableStoryboard(StoryboardParser.parse(null, STORYBOARD), lookup)
            storyboard.timing.source = time

            +container {
                width = fill()
                height = fill()
                background = Background.Color(Colors.Black.alpha(1f))
                clipping = ClipMode.Bounds
                +storyboard
            }

            var isPlaying = true
            onEachFrame { clock ->
                if (isPlaying) {
                    time.time = (time.time + clock.elapsedFrameTime) % STORYBOARD_LENGTH
                }
            }

            toggleStep("Play", initialValue = true) { isPlaying = it }
            sliderStep("Time", 0f, STORYBOARD_LENGTH, format = { it.toFixed(2) + "s" }) {
                time.time = it
                log("${storyboard.layers.sumOf { layer -> layer.shownSprites.size }} sprites shown at ${it.toFixed(2)}s")
            }
            toggleStep("Failing") { storyboard.isPassing = !it }
            stepLabel("Seeking")
            step("Pause at 3.5s") {
                isPlaying = false
                time.time = 3.5f
            }
            waitStep("Wait", 0.5f)
            step("Back to 1.2s") { time.time = 1.2f }
            waitStep("Wait", 0.5f)
            step("Play") { isPlaying = true }
        }

        test("Gameplay circles") {
            val harness = GameplayObjectHarness(this)
            harness.playStep(Play.Autoplay, Play.Miss, Play.EarlyTap)
            var index = 0

            harness.loop { startTime ->
                val position = CIRCLE_POSITIONS[index % CIRCLE_POSITIONS.size]
                val circle = harness.prepare(HitCircle(startTime, position, true, 0), colorIndex = index++)

                GameplayObjectHarness.Spawn(circle) { context -> GameplayHitCircle(context) }
            }
        }

        test("Follow points") {
            val harness = GameplayObjectHarness(this)
            harness.playStep(Play.Autoplay, Play.Miss)

            // The connections still to add, each when the time to add it comes.
            val pending = mutableListOf<Pair<HitObject, HitObject>>()

            // As the game shows them: each connection while its lifetime lasts.
            val renderer = FollowPointRenderer(harness.pools.followPoints)
            harness.playfield.underlay.add(0, renderer)

            harness.onRestart = {
                pending.clear()
                renderer.clearEntries()
            }
            onDispose { renderer.clearEntries() }

            harness.loopAll { startTime ->
                var previous: HitObject? = null
                val circles = FOLLOW_POINT_POSITIONS.mapIndexed { i, position ->
                    // At an even interval, so the further apart, the faster the follow points between them move.
                    val circle = HitCircle(startTime + i * FOLLOW_POINT_INTERVAL, position, i == 0, 0)
                    circle.updateComboInformation(previous)
                    previous = circle
                    harness.prepare(circle)
                }
                circles.last().isLastInCombo = true

                pending += circles.zipWithNext()
                circles.map { circle ->
                    GameplayObjectHarness.Spawn(circle) { context -> GameplayHitCircle(context) }
                }
            }

            onEachFrame {
                val iterator = pending.iterator()
                while (iterator.hasNext()) {
                    val (start, end) = iterator.next()
                    // As the game adds them: once they start to fade in, which can be before the circle they start from.
                    if (harness.elapsedTime < FollowPointConnection.fadeInStartTime(start)) continue

                    log("Follow points from ${start.indexInCurrentCombo + 1} to ${end.indexInCurrentCombo + 1}")
                    renderer.addEntry(FollowPointLifetimeEntry(start, end))
                    iterator.remove()
                }
                renderer.updateLifetimes(harness.elapsedTime.toDouble())
            }
        }

        test("Sliders") {
            val harness = GameplayObjectHarness(this)
            harness.playStep(Play.Autoplay, Play.Miss, Play.EarlyTap)
            var index = 0

            harness.loop { startTime ->
                val shape = SLIDER_SHAPES[index % SLIDER_SHAPES.size]
                log("Shape: ${shape.name}")

                val slider = harness.prepare(Slider(
                    startTime,
                    shape.position,
                    shape.repeats,
                    SliderPath(shape.type, shape.controlPoints, shape.length),
                    true,
                    0,
                    MutableList(shape.repeats + 2) { mutableListOf() }
                ), colorIndex = index++)

                GameplayObjectHarness.Spawn(slider, createEntry = { id ->
                    SliderLifetimeEntry(slider, id, convertSliderPath(slider, null), createSliderRenderPath(slider, null))
                }) { context -> GameplaySlider(context) }
            }
        }

        test("Spinners") {
            val harness = GameplayObjectHarness(this)
            // The skin's spinner, then each style of spinner in turn.
            var style = 0

            fun play() = harness.loop { startTime ->
                val spinner = harness.prepare(Spinner(startTime, startTime + 3000, true))
                val piece = spinnerStyles[style].second()
                GameplayObjectHarness.Spawn(spinner) { context -> GameplaySpinner(context, piece) }
            }

            harness.playStep(Play.Autoplay, Play.Spin, Play.Miss)

            // Shows the spinner of the style chosen, starting with the skin's.
            optionStep("Style", spinnerStyles.indices.toList(), label = { spinnerStyles[it].first }) {
                style = it
                play()
            }
        }

        test("HUD elements") {
            useGameContext()

            val elements = mutableListOf<HUDElement>()
            val gameScene = FakeGameplayState()

            column {
                for (entry in HUDElements.entries) {
                    section(entry.name.replace('_', ' ')) {
                        container {
                            width = 280f.dip
                            height = 110f.dip
                            padding = Padding(8f.dip)
                            radius = CornerRadius(8f.dip)
                            background = Background.Color(Color4(0.16f, 0.16f, 0.22f))
                            // Some elements are bigger than the cell, e.g. the leaderboard.
                            clipping = ClipMode.Bounds

                            val element = try {
                                entry.create(gameScene)
                            } catch (e: Exception) {
                                text {
                                    width = fill()
                                    color = Colors.Red400
                                    text = "Failed to create: ${e.cause ?: e}"
                                }
                                return@container
                            }

                            element.setSkinData(HUDElementSkinData(type = entry.name))
                            +element
                            element.bindTo(gameScene)
                            elements += element

                            if (element is HUDLeaderboard) {
                                element.nextItems = SAMPLE_LEADERBOARD
                            }
                        }
                    }
                }
            }

            FakeGameplayDriver(this, gameScene, elements)
        }

        test("HUD editor") {
            useGameContext()

            // A HUD over nothing, laid out from the skin and edited.
            val gameScene = FakeGameplayState()
            gameScene.scene = Verktex.scene

            val hud = HUDOverlay(gameScene)
            +hud

            // Made first: it gives the play its hit window, which elements read as they're made.
            FakeGameplayDriver(this, gameScene, listOf(hud))

            lateinit var editor: HUDEditorOverlay
            var closes = 0
            editor = HUDEditorOverlay(hud, onClosed = {
                closes++
                log("Closed")
                // Opened again, so the steps can be run again from the start.
                Verktex.scheduleOnUpdate { editor.open() }
            })
            editor.open()

            // Pressed as the player would, through the handles over the elements.
            fun element(index: Int) = hud.elements.getOrNull(index)

            // Checked once the gestures queued before it played.
            fun expect(message: String, condition: () -> Boolean) = input.waitUntil {
                if (!condition()) log("Input failed: $message")
                true
            }

            fun answer(yes: Boolean) {
                input.wait(0.3f)
                input.click {
                    editor.confirmation?.let { dialog ->
                        findComponentWhere(dialog) { it is TextButton && it.text.toString() == if (yes) "Yes" else "No" }
                    }
                }
                input.wait(0.3f)
            }

            step("Drag the toolbar") {
                var start = Vec2.Zero
                input.waitUntil { start = editor.toolbar.toSceneSpace(0f, 0f); true }
                input.drag(editor.toolbar.grip, Anchor.Center, Vec2(-4f, 6f))
                expect("the toolbar didn't move") { editor.toolbar.toSceneSpace(0f, 0f) != start }
            }
            step("Add a PP counter") {
                input.click(editor.toolbar.addButton)
                input.wait(0.4f)
                input.click { editor.picker.previews.find { it.element is HUDPPCounter } }
                input.wait(0.4f)
                expect("the PP counter isn't selected") { editor.selected is HUDPPCounter && !editor.picker.isShown }
            }
            step("Select the first element") { input.click { element(0) } }
            step("Drag it") {
                val element = element(0) ?: return@step log("The HUD has no elements")
                input.drag(element, Anchor.Center, Vec2(1.5f, 1.5f))
            }
            step("Select the second element") { input.click { element(1) } }
            step("Drag it back") {
                val element = element(1) ?: return@step log("The HUD has a single element")
                input.drag(element, Anchor.Center, Vec2(-0.5f, -0.5f))
            }
            // Found by its kind: the order changes as elements are added and reordered.
            fun first() = hud.elements.first { it is HUDAccuracyCounter }

            fun menuButton(submenu: String, text: String) = HUDElementMenu.submenus[submenu]?.let { menu ->
                findComponentWhere(menu) { it is TextButton && it.text.toString() == text }
            }

            // The tip of a handle at a point of its element, e.g. its right edge.
            fun tip(element: HUDElement, point: Vec2) = editor.handleOf(element)?.tips?.get(point)

            // Selects an element from the layers, which reach the ones other elements cover, then closes them.
            fun selectFromLayers(predicate: (HUDElement) -> Boolean) {
                input.click(editor.toolbar.elementsButton)
                input.wait(0.3f)
                input.click { editor.layers.rows.find { predicate(it.element) } }
                input.click(editor.layers.closeButton)
                input.wait(0.3f)
            }

            // Where a point of an element is, in the HUD.
            fun pointOf(element: HUDElement, point: Vec2): Vec2 {
                val size = element.size
                return element.localToHUDMatrix().transform(size.x * point.x, size.y * point.y)
            }

            step("Stretch the accuracy counter from its left edge") {
                val tip = tip(first(), Anchor.CenterLeft) ?: return@step log("Input failed: the counter has no handle")
                var right = Vec2.Zero
                selectFromLayers { it is HUDAccuracyCounter }
                input.waitUntil { right = pointOf(first(), Anchor.CenterRight); true }
                input.drag(tip, Anchor.Center, Vec2(-2f, 0.5f))
                expect("it isn't stretched") { first().scaleX > first().scaleY }
                expect("its right edge moved") { pointOf(first(), Anchor.CenterRight).distance(right) < 1f }
            }
            step("Size the hit error meter from its top left corner") {
                val meter = hud.elements.firstOrNull { it is HUDBarHitErrorMeter } ?: return@step log("The HUD has no hit error meter")
                val tip = tip(meter, Anchor.TopLeft) ?: return@step log("Input failed: the meter has no handle")
                var corner = Vec2.Zero
                selectFromLayers { it == meter }
                input.waitUntil { corner = pointOf(meter, Anchor.BottomRight); true }
                input.drag(tip, Anchor.Center, Vec2(-1.5f, -1f))
                expect("it isn't laid out in its size") { meter.layoutSize != null && meter.scaleX == 1f && meter.scaleY == 1f }
                expect("its bottom right corner moved") { pointOf(meter, Anchor.BottomRight).distance(corner) < 1f }
            }
            step("Open the accuracy counter's properties") {
                selectFromLayers { it is HUDAccuracyCounter }
                input.click { editor.handleOf(first())?.propertiesButton }
                input.wait(0.3f)
            }
            step("Restore its aspect ratio") {
                input.click { HUDElementMenu.submenus["size"]?.trigger }
                input.wait(0.3f)
                input.click { menuButton("size", "Restore aspect ratio") }
                expect("it's still stretched") { abs(first().scaleX - first().scaleY) < 0.001f }
            }
            step("Anchor it to the top left by hand") {
                input.click { HUDElementMenu.submenus["anchor"]?.trigger }
                input.wait(0.3f)
                input.click { HUDElementMenu.anchorButtons["anchor"]?.get(Anchor.TopLeft) }
                expect("the anchor isn't the top left") { first().anchor == Anchor.TopLeft && first().isAnchorManual }
            }
            step("Show it in Fredoka") {
                input.click { HUDElementMenu.submenus["font"]?.trigger }
                input.wait(0.3f)
                input.click { menuButton("font", "Fredoka") }
                expect("the font isn't Fredoka") { first()[HUDFont.ScoreProperty] == HUDFont.Fredoka }
            }
            step("Rotate it, the menu holding still") {
                input.click { HUDElementMenu.submenus["rotation"]?.trigger }
                input.wait(0.3f)
                var menuPosition = Vec2.Zero
                input.waitUntil { menuPosition = HUDElementMenu.submenus["rotation"]?.toSceneSpace(0f, 0f) ?: Vec2.Zero; true }
                val slider = HUDElementMenu.sliders["rotationZ"] ?: return@step log("Input failed: the menu has no rotation")
                input.drag(slider.control, Anchor.Center, Vec2(0.8f, 0.5f))
                expect("it isn't rotated") { first().rotationZ > 0f }
                expect("the menu moved") { HUDElementMenu.submenus["rotation"]?.toSceneSpace(0f, 0f)?.distance(menuPosition)?.let { it < 1f } == true }
            }
            step("Drag it, keeping its anchor") {
                // Out of the menus, which closes them.
                input.click(editor.toolbar.grip)
                input.wait(0.3f)
                input.drag(first(), Anchor.Center, Vec2(0.5f, 3f))
                expect("the anchor changed") { first().anchor == Anchor.TopLeft }
            }
            step("Nudge it with the arrow pad") {
                var start = Vec2.Zero
                input.waitUntil { start = first().position; true }
                input.click { editor.toolbar.nudgeButtons[Vec2(1f, 0f)] }
                expect("it didn't move a pixel right") { first().position - start == Vec2(1f, 0f) }
                input.longPress(editor.toolbar.nudgeButtons.getValue(Vec2(0f, 1f)), seconds = 1f)
                expect("holding the arrow didn't repeat") { first().position.y - start.y > 2f }
            }
            step("Nudge it with the keys") {
                var start = Vec2.Zero
                input.waitUntil { start = first().position; true }
                input.press(KeyboardEvent.Key.Left)
                expect("it didn't move a pixel left") { first().position - start == Vec2(-1f, 0f) }
            }
            step("Open the layers") {
                input.click(editor.toolbar.elementsButton)
                input.wait(0.3f)
                expect("the layers don't list every element") {
                    editor.layers.isShown && editor.layers.rows.map { it.element } == hud.elements.asReversed()
                }
            }
            step("Select the backmost element from the layers") {
                input.click { editor.layers.rows.lastOrNull() }
                expect("it isn't selected") { editor.selected == hud.elements.first() }
            }
            step("Drag it to the front") {
                var element: HUDElement? = null
                input.waitUntil { element = editor.selected; true }
                val grip = editor.layers.rows.lastOrNull()?.grip ?: return@step log("Input failed: the layers have no rows")
                input.drag(grip, Anchor.Center, Vec2(0.5f, -editor.layers.rows.size * 2f))
                expect("it isn't at the front") { hud.elements.last() == element && editor.layers.rows.first().element == element }
            }
            step("Send the accuracy counter to the back") {
                input.click { editor.layers.rows.find { it.element is HUDAccuracyCounter } }
                input.click { editor.handleOf(first())?.propertiesButton }
                input.wait(0.3f)
                input.click { HUDElementMenu.submenus["order"]?.trigger }
                input.wait(0.3f)
                input.click { menuButton("order", "Send to back") }
                expect("it isn't at the back") { hud.elements.first() == first() }
            }
            step("Select another element, keeping the order") {
                var order = emptyList<HUDElement>()
                // Out of the menus, which closes them.
                input.click(editor.toolbar.grip)
                input.wait(0.3f)
                input.waitUntil { order = hud.elements; true }
                input.click { editor.layers.rows.firstOrNull() }
                expect("the order changed") { hud.elements == order }
            }
            step("Close the layers") {
                input.click(editor.layers.closeButton)
                expect("the layers are shown") { !editor.layers.isShown }
            }
            step("Reset to the default layout from the elements") {
                input.click(editor.toolbar.elementsButton)
                input.wait(0.3f)
                input.click(editor.layers.resetButton)
                answer(yes = true)
                input.click(editor.layers.closeButton)
                expect("the layout isn't the default") {
                    hud.elements.none { it is HUDPPCounter } && hud.elements.size == HUDSkinData.Default.elements.size
                }
            }
            step("Keep editing after discarding is cancelled") {
                var before = 0
                input.waitUntil { before = closes; true }
                // The reset left the layout the editor opened with, which Back leaves without asking.
                selectFromLayers { it is HUDAccuracyCounter }
                input.click(editor.toolbar.nudgeButtons.getValue(Vec2(1f, 0f)))
                expect("moving it isn't a change") { editor.hasChanges }
                input.click(editor.toolbar.backButton)
                answer(yes = false)
                expect("the editor closed") { closes == before }
            }
            step("Discard the changes") {
                var before = 0
                input.waitUntil { before = closes; true }
                input.click(editor.toolbar.backButton)
                answer(yes = true)
                expect("the editor didn't close") { closes == before + 1 }
            }
            step("Leave at once after undoing a change") {
                var before = 0
                input.waitUntil { before = closes; true }
                input.click(editor.toolbar.grip)
                selectFromLayers { it is HUDAccuracyCounter }
                input.click(editor.toolbar.nudgeButtons.getValue(Vec2(1f, 0f)))
                expect("moving it isn't a change") { editor.hasChanges }
                input.click(editor.toolbar.nudgeButtons.getValue(Vec2(-1f, 0f)))
                expect("moving it back is still a change") { !editor.hasChanges }
                input.click(editor.toolbar.backButton)
                input.wait(0.3f)
                expect("the editor didn't close without asking") { closes == before + 1 }
            }
        }

        test("Replay controls") {
            container {
                width = fill()
                height = fill()
                background = Background.Color(Color4(0.1f, 0.1f, 0.14f))
            }

            // A made up 3 minutes long play, which the controls drive, with two breaks. A seek catches up with its
            // target at 40 seconds a second, either way, as the play does.
            val duration = 180f
            var position = 0f
            var seekTarget = Float.NaN
            var isPaused = false
            var lastRate = 1f

            val controls = ReplayControls()
            // Its breaks, then its misses (red) and combo breaks (amber), as a replay's seek bar marks them.
            controls.marks = listOf(SeekBarMark(50f, 62f, alpha = 0.35f), SeekBarMark(120f, 128f, alpha = 0.35f)) +
                listOf(14f, 33f, 97f, 151f).map { SeekBarMark(it, color = Colors.Red500, alpha = 0.9f) } +
                listOf(41f, 76f, 140f).map { SeekBarMark(it, color = Colors.Amber400, alpha = 0.9f) }
            controls.onPauseToggle = { isPaused = it; log(if (it) "Paused" else "Resumed") }
            controls.onSeek = { seekTarget = it; log("Seek to ${it.toFixed(1)}s") }
            controls.onBackgroundBrightnessChanged = { log("Background brightness ${(it * 100).toInt()}%") }
            +controls

            onEachFrame { clock ->
                val rate = controls.rate
                if (rate != lastRate) {
                    lastRate = rate
                    log("Rate ${rate.toFixed(2)}x")
                }
                if (!seekTarget.isNaN()) {
                    val step = clock.elapsedFrameTime * 40f
                    position = if (seekTarget > position) min(seekTarget, position + step) else max(seekTarget, position - step)
                    if (position == seekTarget) seekTarget = Float.NaN
                } else if (!isPaused) {
                    position = (position + clock.elapsedFrameTime * rate).coerceAtMost(duration)
                }
                controls.updateSeekPosition(position, 0f, duration, seekTarget)
            }

            fun iconButton(vararg icons: Int) = input.click { findComponent<IconButton>(controls) { it.icon in icons } }

            step("Pause") { iconButton(FAIcon.Pause) }
            step("Resume") { iconButton(FAIcon.Play) }
            step("Seek to the middle") { input.click { findComponent<SeekBar>(controls) } }
            step("Seek back to a quarter") { input.drag(findComponent<SeekBar>(controls)!!, Anchor.Center, Vec2(0.25f, 0.5f)) }
            step("Open the speed") { input.click { findComponent<TextButton>(controls) } }
            step("Close it") { input.click { findComponent<TextButton>(controls) } }
            step("Open the options") { iconButton(FAIcon.Sliders) }
            step("Close them") { iconButton(FAIcon.Sliders) }
        }
    }


    // As the game scene picks it for a beatmap without colors of its own.
    // The spinners the Spinners test shows, by name.
    private val spinnerStyles = listOf<Pair<String, () -> SpinnerPiece>>(
        "Skin's style" to { SkinPieces.current.create(SkinComponent.Spinner) },
        "Default skin" to { DefaultSpinnerPiece() },
        "Classic style" to { LegacyClassicSpinnerPiece() },
        "Modern style" to { LegacyModernSpinnerPiece() },
    )


    private class SliderShape(
        val name: String,
        val type: SliderPathType,
        val position: Vec2,
        val controlPoints: List<Vec2>,
        val length: Double,
        val repeats: Int = 0
    )

    private val SLIDER_SHAPES = listOf(
        SliderShape("Linear", SliderPathType.Linear, Vec2(96f, 192f), listOf(Vec2(0f), Vec2(320f, 0f)), 320.0),
        SliderShape("Perfect curve", SliderPathType.PerfectCurve, Vec2(128f, 256f),
            listOf(Vec2(0f), Vec2(128f, -160f), Vec2(256f, 0f)), 380.0),
        SliderShape("Bezier with a repeat", SliderPathType.Bezier, Vec2(96f, 96f),
            listOf(Vec2(0f), Vec2(160f, 240f), Vec2(320f, -40f), Vec2(320f, 200f)), 420.0, repeats = 1),
        SliderShape("Catmull", SliderPathType.Catmull, Vec2(64f, 300f),
            listOf(Vec2(0f), Vec2(120f, -180f), Vec2(240f, 0f), Vec2(380f, -200f)), 480.0),
    )

    private val CIRCLE_POSITIONS = listOf(
        Vec2(128f, 96f),
        Vec2(384f, 96f),
        Vec2(384f, 288f),
        Vec2(128f, 288f),
        Vec2(256f, 192f),
    )

    // A combo zigzagging across the playfield, further apart each time.
    private val FOLLOW_POINT_POSITIONS = listOf(
        Vec2(64f, 288f),
        Vec2(160f, 160f),
        Vec2(288f, 300f),
        Vec2(448f, 64f),
    )

    private const val FOLLOW_POINT_INTERVAL = 500.0

    private val SAMPLE_LEADERBOARD = listOf(
        ScoreBoardItem("Rei", 9_870_000, 900, 0.995f, true),
        ScoreBoardItem("Asuka", 9_210_000, 850, 0.981f, true),
        ScoreBoardItem("Shinji", 7_540_000, 610, 0.947f, true),
    )

    private const val STORYBOARD_LENGTH = 8f

    // A storyboard of the game's images: a dimmed background, a star looping out and back, additive and recoloured,
    // an arrow flipped for a while, an animation, pass and fail layers and an overlay.
    private val STORYBOARD = """
        [General]
        WidescreenStoryboard: 1

        [Events]
        Sprite,Background,Centre,"menu-background.png",320,240
         F,0,0,1000,0,0.5
         S,0,0,8000,0.5,0.6
        Sprite,Foreground,Centre,"star.png",320,240
         P,0,0,0,A
         C,0,0,8000,255,128,64,64,128,255
         L,0,4
          MX,2,0,1000,320,520
          MX,1,1000,2000,520,320
          R,0,0,2000,0,6.2831853
        Sprite,Foreground,CentreLeft,"play-warningarrow.png",80,360
         F,0,0,8000,1
         P,0,2000,6000,H
         V,0,6000,7000,1,1,-1,1
        Animation,Foreground,Centre,"fx.png",640,360,3,150,LoopForever
         F,0,0,8000,1
        Sprite,Pass,TopCentre,"section-pass.png",320,20
         F,0,0,8000,1
        Sprite,Fail,TopCentre,"section-fail.png",320,20
         F,0,0,8000,1
        Sprite,Overlay,BottomCentre,"star.png",320,470
         F,0,0,500,0,1
         M,18,500,4000,100,470,540,470
         F,0,7500,8000,1,0
    """.trimIndent()
}
