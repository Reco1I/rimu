package com.osudroid.ui.test

import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.ShownJudgement
import com.osudroid.mods.implementations.ModDoubleTime
import com.osudroid.mods.implementations.ModEasy
import com.osudroid.mods.implementations.ModFlashlight
import com.osudroid.mods.implementations.ModHardRock
import com.osudroid.mods.implementations.ModHidden
import com.osudroid.mods.implementations.ModNoFail
import com.osudroid.mods.implementations.ModRelax
import com.osudroid.ui.game.overlays.SkipOverlay
import com.osudroid.ui.skin.default.DefaultSkin
import com.osudroid.ui.skin.legacy.SpriteFont
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.FAIcon
import com.osudroid.notifications.Notification
import com.osudroid.notifications.Notifications
import com.osudroid.ui.notifications.NotificationCenter
import com.osudroid.ui.notifications.NotificationPreviews
import com.osudroid.ui.notifications.NotificationRow
import kotlin.math.sin
import kotlin.math.cos
import com.reco1l.verktex.ui.Video
import com.reco1l.verktex.Platform
import com.osudroid.OsuGameHost
import com.osudroid.settings.GameFolders
import com.osudroid.skinning.SkinTextures
import com.osudroid.ui.StarRatingBadge
import com.reco1l.verktex.ui.Badge
import com.osudroid.ui.game.CursorEntity
import com.osudroid.ui.skin.FollowCirclePiece
import com.osudroid.ui.skin.SliderBallPiece
import com.osudroid.ui.skin.GameplaySkin
import com.osudroid.ui.skin.HitLightingPiece
import com.osudroid.ui.skin.JudgementPiece
import com.osudroid.ui.skin.MainCirclePiece
import com.osudroid.ui.skin.legacy.LegacySkin
import com.reco1l.verktex.data.px
import com.osudroid.ui.skin.SkinComponent
import com.osudroid.ui.skin.SkinPieces
import com.reco1l.verktex.ui.Component
import com.osudroid.ui.scenes.mainmenu.RimuLogo
import com.osudroid.ui.scenes.mainmenu.TrianglesDispenser
import com.osudroid.ui.ModIcon
import com.osudroid.ui.ModsIndicator
import com.osudroid.ui.scenes.songselect.BeatmapCarrousel
import com.osudroid.ui.scenes.songselect.BeatmapSetModel
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.Color4
import com.osudroid.beatmaplisting.BeatmapDownloader
import com.osudroid.ui.scenes.ScaffoldScene
import com.osudroid.beatmaplisting.BeatmapSetModel as ListingSet
import com.osudroid.ui.scenes.beatmaplisting.BeatmapListingState
import com.osudroid.ui.scenes.beatmaplisting.BeatmapSetCard
import com.osudroid.ui.scenes.beatmaplisting.BeatmapSetDetails
import com.osudroid.ui.scenes.beatmaplisting.archiveName
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.ui.container.RecyclerContainer
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.testing.UITestSuite
import com.reco1l.verktex.testing.column
import com.reco1l.verktex.testing.section
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.text.text
import com.osudroid.skinning.config.SkinFont
import okio.Path.Companion.toPath
import com.osudroid.resources.Res
import com.osudroid.ui.scenes.songselect.BeatmapPanel
import com.osudroid.ui.scenes.songselect.BeatmapSetPanel
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.testing.UITestSliderStep
import com.reco1l.verktex.testing.findComponent
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.textButton
import com.osudroid.skinning.Skins
import com.osudroid.ui.scenes.settings.SkinSelectModal
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.TextButton
import kotlin.time.Clock

/**
 * Tests for the osu!droid components.
 */
object OsuUITests : UITestSuite("osu!") {

    private val VIDEO_EXTENSIONS = setOf("mp4", "avi", "flv", "m4v", "mkv", "webm", "mov")

    private val COMBO_COLORS = listOf(
        Color4(1f, 0.75f, 0f),
        Color4(0f, 0.8f, 0f),
        Color4(0.07f, 0.49f, 1f),
        Color4(0.95f, 0.1f, 0.22f),
    )


    init {

        test("Hit circles") {
            val pieces = mutableListOf<MainCirclePiece>()
            val approachCircles = mutableListOf<Component>()

            linearContainer {
                anchor = Anchor.Center
                origin = Anchor.Center
                spacing = 24f.dip

                COMBO_COLORS.forEachIndexed { index, color ->
                    container {
                        width = 140f.dip
                        height = 140f.dip

                        pieces += SkinPieces.current.create(SkinComponent.HitCircle).also {
                            it.anchor = Anchor.Center
                            it.setCircleColor(color)
                            it.setComboNumber(index + 1)
                            +it
                        }

                        approachCircles += SkinPieces.current.create(SkinComponent.ApproachCircle).also {
                            it.anchor = Anchor.Center
                            it.color = color.rgb
                            +it
                        }
                    }
                }
            }

            // Loops an approach, hit and fade on every circle, one after another.
            var time = 0f
            onEachFrame { clock ->
                time += clock.elapsedFrameTime

                pieces.forEachIndexed { index, piece ->
                    val t = ((time - index * 0.25f) % 2f + 2f) % 2f
                    val approach = approachCircles[index]

                    when {
                        t < 1f -> {
                            approach.scale = 3f - 2f * t
                            approach.alpha = t.coerceAtMost(0.5f) * 2f
                            piece.alpha = (t * 3f).coerceAtMost(1f)
                            piece.scale = 1f
                        }
                        t < 1.25f -> {
                            val p = (t - 1f) / 0.25f
                            approach.alpha = 0f
                            piece.alpha = 1f - p
                            piece.scale = 1f + 0.4f * p
                        }
                        else -> {
                            approach.alpha = 0f
                            piece.alpha = 0f
                        }
                    }
                }
            }
        }

        test("Default skin") {
            // The pieces of the default skin under those of the default textures, which they stand for: they have
            // the same sizes. Loops an approach, a hit and every judgement, with the hit lighting and the circle's
            // burst unless they're turned off, as the settings do in gameplay.
            class Row(
                val circle: MainCirclePiece,
                val approach: Component,
                val judgements: List<JudgementPiece>,
                val lightings: List<HitLightingPiece?>,
            )

            val shown = JudgementResult.entries.map { ShownJudgement.of(it) }
            val rows = mutableListOf<Row>()
            var isHitLightingShown = true
            var areBurstsShown = true

            toggleStep("Hit lighting", isHitLightingShown) { isHitLightingShown = it }
            toggleStep("Burst effects", areBurstsShown) { areBurstsShown = it }

            column {
                for ((name, skin) in listOf<Pair<String, GameplaySkin>>("Skin's textures" to LegacySkin, "Default skin" to DefaultSkin)) {
                    section(name) {
                        linearContainer {
                            spacing = 24f.dip

                            val circle = skin.create(SkinComponent.HitCircle)!!
                            val approach = skin.create(SkinComponent.ApproachCircle)!!
                            val judgements = mutableListOf<JudgementPiece>()
                            val lightings = mutableListOf<HitLightingPiece?>()

                            container {
                                width = 160f.px
                                height = 160f.px

                                circle.anchor = Anchor.Center
                                circle.setCircleColor(COMBO_COLORS[2])
                                circle.setComboNumber(1)
                                +circle

                                approach.anchor = Anchor.Center
                                approach.color = COMBO_COLORS[2].rgb
                                +approach
                            }

                            for (judgement in shown) {
                                container {
                                    width = 160f.px
                                    height = 160f.px

                                    // Under the judgement, and only for hits, as in gameplay. A texture skin without
                                    // its lighting has none.
                                    lightings += if (judgement == ShownJudgement.Miss) null else {
                                        skin.create(SkinComponent.HitLighting)?.also {
                                            it.alpha = 0f
                                            +it
                                        }
                                    }
                                    judgements += skin.create(SkinComponent.Judgement(judgement))!!.also { +it }
                                }
                            }

                            rows += Row(circle, approach, judgements, lightings)
                        }

                        linearContainer {
                            spacing = 24f.dip

                            // The pieces of sliders, the follow circle at half its size to fit.
                            for (component in listOf(
                                SkinComponent.SliderBall, SkinComponent.FollowCircle, SkinComponent.ReverseArrow,
                                SkinComponent.SliderTick,
                            )) {
                                container {
                                    width = 160f.px
                                    height = 160f.px

                                    +skin.create(component)!!.also {
                                        it.anchor = Anchor.Center
                                        if (it is SliderBallPiece) it.setComboColor(COMBO_COLORS[2])
                                        if (it is FollowCirclePiece) {
                                            it.setComboColor(COMBO_COLORS[2])
                                            it.scale = 0.5f
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            var time = 0f
            var wasHit = false
            onEachFrame { clock ->
                time = (time + clock.elapsedFrameTime) % 2f

                for (row in rows) {
                    if (time < 1f) {
                        if (wasHit) {
                            row.circle.clearTransforms()
                            row.circle.setComboNumber(1)
                            row.circle.showNumber()
                        }
                        row.circle.alpha = 1f
                        row.circle.scale = 1f
                        row.approach.alpha = 1f
                        row.approach.scale = 4f - 3f * time
                    } else if (!wasHit) {
                        val now = row.circle.timing.time
                        row.approach.alpha = 0f
                        // Without bursts, a hit circle disappears as soon as it's hit.
                        if (areBurstsShown) row.circle.playHit(1f, now) else row.circle.alpha = 0f
                        row.judgements.forEach { it.play(80f, 80f, 1f, now) }
                        if (isHitLightingShown) {
                            row.lightings.forEach { it?.play(80f, 80f, COMBO_COLORS[2], 1f, now) }
                        }
                    }
                }
                wasHit = time >= 1f
            }
        }

        test("Skin sprites") {
            column {
                for (group in listOf(
                    listOf("hitcircle", "hitcircleoverlay", "approachcircle", "sliderb0", "sliderfollowcircle", "reversearrow"),
                    listOf("hit300", "hit100", "hit50", "hit0"),
                    listOf("cursor", "cursortrail", "spinner-circle", "spinner-approachcircle"),
                )) {
                    section(group.joinToString(", ")) {
                        for (name in group) {
                            val texture = SkinTextures[name]

                            if (texture == null) {
                                text { text = "$name missing"; color = Colors.Red400 }
                            } else {
                                +Sprite(texture).apply {
                                    width = 96f.dip
                                    height = 96f.dip
                                }
                            }
                        }
                    }
                }
            }
        }

        test("Texture backgrounds") {
            val texture = SkinTextures["menu-background"]

            column {
                if (texture == null) {
                    text { text = "menu-background missing"; color = Colors.Red400 }
                    return@column
                }

                // Wider and taller than the texture, so cropping and letterboxing show on both axes.
                for ((title, width, height) in listOf(Triple("Wide", 220f, 90f), Triple("Tall", 90f, 160f))) {
                    section(title) {
                        for (scaleType in ScaleType.entries) {
                            container {
                                this.width = width.dip
                                this.height = height.dip
                                background = Background.Texture(texture, scaleType)
                                radius = CornerRadius(24f.dip, 4f.dip, 24f.dip, 4f.dip)
                                border = Border(3f.dip, top = Colors.Red400.alpha(1f), right = Colors.Green400.alpha(1f), bottom = Colors.Blue400.alpha(1f), left = Colors.Yellow400.alpha(1f))

                                text {
                                    color = themed { palette.accent }
                                    text = scaleType.name
                                    anchor = Anchor.Center
                                    origin = Anchor.Center
                                }
                            }
                        }
                    }
                }

                section("Tinted, aligned to the left") {
                    container {
                        width = 220f.dip
                        height = 90f.dip
                        background = Background.Texture(texture, ScaleType.Fit, Anchor.CenterLeft, Colors.Blue400.alpha(1f))
                        radius = CornerRadius(16f.dip)
                    }
                }
            }
        }

        test("Sprite fonts") {
            column {
                section("Score") {
                    +SpriteFont(SkinFont.Score).apply { text = "0123456789" }
                }
                section("Combo") {
                    +SpriteFont(SkinFont.Combo).apply { text = "727" }
                }
                section("Hit circle numbers") {
                    +SpriteFont(SkinFont.HitCircle).apply { text = "0123456789" }
                }
            }
        }

        test("Star rating badge") {
            column {
                val badge = StarRatingBadge()

                section("Badge") { +badge }
                sliderStep("Rating", 0f, 12f, step = 0.1f) { badge.rating = it.toDouble() }

                for (density in Badge.Density.entries) {
                    section("Presets ($density)") {
                        for (rating in listOf(1.5, 3.2, 5.4, 6.8, 8.2, 10.0)) {
                            +StarRatingBadge().apply {
                                this.density = density
                                this.rating = rating
                                applyColorsInstantly()
                            }
                        }
                    }
                }
            }
        }

        test("Skip button") {
            val overlays = SkipOverlay.Layout.entries.associateWith { layout -> SkipOverlay(layout) { log("Skipped ($layout)") } }

            column {
                for ((layout, overlay) in overlays) {
                    section(if (layout == SkipOverlay.Layout.Center) "Play" else "Replay") {
                        +Container().apply {
                            setSize(800f, 160f)
                            +overlay
                        }
                    }
                }
            }

            sliderStep("Time left", 0f, 1f, initialValue = 1f, format = UITestSliderStep.PercentFormat) {
                overlays.values.forEach { overlay -> overlay.remaining = it }
            }
            for ((layout, overlay) in overlays) {
                step("Hold ($layout)") { input.longPress(overlay, seconds = 1f) }
                step("Skip ($layout)") { input.click(overlay) }
            }
        }

        test("Mods") {
            val mods = listOf(ModEasy(), ModNoFail(), ModHidden(), ModHardRock(), ModDoubleTime(), ModFlashlight(), ModRelax())

            column {
                section("Icons") {
                    for (mod in mods) {
                        +ModIcon(mod).apply {
                            width = 48f.dip
                            height = 48f.dip
                        }
                    }
                }

                section("Indicator") {
                    +ModsIndicator().apply {
                        iconSize = 32f.dip
                        this.mods = mods
                    }
                }
            }
        }

        test("Logo") {
            // Without music its glow stays at rest.
            +RimuLogo().apply {
                anchor = Anchor.Center
                origin = Anchor.Center
            }
        }

        test("Video") {
            // The first beatmap video found, there's none bundled.
            val fileSystem = Platform.fileSystem
            val file = fileSystem.listOrNull(GameFolders.osuDroidBeatmapPath.toPath()).orEmpty()
                .filter { fileSystem.metadataOrNull(it)?.isDirectory == true }
                .flatMap { fileSystem.listOrNull(it).orEmpty() }
                .filter { it.name.substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS }
                // MP4 first, it's what the decoders support best, then by name so it's always the same.
                .sortedWith(compareBy({ it.name.substringAfterLast('.', "").lowercase() != "mp4" }, { it.toString() }))
                .firstOrNull()

            if (file == null) {
                text {
                    color = themed { palette.accent }
                    anchor = Anchor.Center
                    origin = Anchor.Center
                    text = "No beatmap video found in ${GameFolders.osuDroidBeatmapPath}"
                }
                return@test
            }

            log("Loading ${file.parent?.name}/${file.name}")

            if (!Platform.canPlayVideos) {
                text {
                    color = themed { palette.accent }
                    anchor = Anchor.Center
                    origin = Anchor.Center
                    text = "This platform can't play videos"
                }
                return@test
            }

            val video = Video(file.toString()).apply {
                anchor = Anchor.Center
                origin = Anchor.Center
            }
            +video
            video.play()

            video.setOnReady {
                // Its size is the video's until then, it's fit in the stage keeping the aspect ratio.
                val width = 480f
                video.width = width.dip
                video.height = (width * video.videoHeight / video.videoWidth).dip
                log("Playing ${file.name}, ${video.videoWidth}x${video.videoHeight}")
            }

            step("Restart") { video.seekTo(0) }

            onDispose { video.release() }
        }

        test("Skin select") {
            var modal: SkinSelectModal? = null
            onDispose { modal?.hide() }

            // The settings' button, picking a skin only logs it: loading it would leave the browser.
            // A skin the library doesn't have previews as the default skin, with its name.
            val button = textButton {
                anchor = Anchor.Center
                origin = Anchor.Center
                text = "Skin: ${Skins.current.ifEmpty { "Default" }}"
                onActionUp = {
                    modal = SkinSelectModal(Skins.all.map { it.name } + "Missing textures") { log("Selected \"$it\"") }
                        .also { it.show() }
                }
            }
            button.onActionUp?.invoke()

            step("Close") { modal?.let { if (it.isShown) clickBackdrop { it } } }
            step("Open") { if (modal?.isShown != true) input.click(button) }
            step("Pick the last skin") {
                input.click { modal?.let { findComponents<Button>(it).lastOrNull() } }
            }
        }

        test("Notification center") {
            Notifications.reset()
            onDispose { Notifications.reset() }

            Notifications.post("Library", "Skin Refreshed Skin imported.")
            Notifications.post("Import failed", "broken.osz isn't a valid archive.", isError = true)
            Notifications.startTask("Calculating beatmap difficulties", "42% of the beatmaps calculated.", isIndeterminate = false).progress = 0.42f
            Notifications.startTask("123 Artist - Title", "Connecting...").setAction("Cancel") { log("Canceled") }

            lateinit var center: NotificationCenter

            // The bell the center opens from, as the main menu's.
            val bell = iconButton {
                anchor = Anchor.TopRight
                origin = Anchor.TopRight
                x = (-16f).dip
                y = 16f.dip
                icon = FAIcon.Bell
                onActionUp = { center.show() }
            }
            center = NotificationCenter(bell)
            center.show()

            // Tasks running, each completed once its progress reaches the end.
            val tasks = mutableListOf<Pair<Notification, FloatArray>>()
            onEachFrame { clock ->
                for ((task, progress) in tasks) {
                    if (task.state != Notification.State.Active) continue
                    progress[0] += clock.elapsedFrameTime / 3f
                    if (progress[0] >= 1f) task.complete("Done") else task.progress = progress[0]
                }
            }

            stepLabel("The game")
            step("Post a message") { Notifications.post("Message", "Posted at ${Clock.System.now().toEpochMilliseconds() % 100000}") }
            step("Start a task") { tasks += Notifications.startTask("Task", "Running", isIndeterminate = false) to floatArrayOf(0f) }

            stepLabel("The player")
            step("Close") { if (center.isShown) clickBackdrop { center } }
            step("Open from the bell") { if (!center.isShown) input.click(bell) }
            // A notification's button closes the center.
            step("Cancel the download") { clickButton("Cancel") { center } }
            step("Open it again") { if (!center.isShown) input.click(bell) }
            step("Clear the finished") { clickButton(Res.string.notifications_clear) { center } }
        }

        test("Notification previews") {
            Notifications.reset()

            // The bell of the main menu, which the previews show below.
            lateinit var center: NotificationCenter
            val bell = iconButton {
                anchor = Anchor.TopRight
                origin = Anchor.TopRight
                x = (-16f).dip
                y = 16f.dip
                icon = FAIcon.Bell
                onActionUp = { center.show() }
            }
            center = NotificationCenter(bell)
            NotificationPreviews.center = center

            onDispose {
                NotificationPreviews.center = null
                NotificationPreviews.clear()
                Notifications.reset()
            }

            fun preview() = findOverlay<NotificationRow> { row -> generateSequence(row.parent) { it.parent }.none { it is NotificationCenter } }
            var task: Notification? = null

            // One shows as the test opens, its button left to the center.
            Notifications.startTask("Calculating beatmap difficulties", "42% of the beatmaps calculated.", isIndeterminate = false).apply {
                progress = 0.42f
                setAction("Cancel") { log("Canceled") }
            }

            stepLabel("The game")
            step("Start a download") {
                task = Notifications.startTask("123 Artist - Title", "Downloading...", isIndeterminate = false).apply {
                    progress = 0.4f
                    setAction("Cancel") { log("Canceled") }
                }
            }
            step("End it") { task?.complete("Added to the library.", onTap = { log("Opened the beatmap set") }) }

            stepLabel("The player")
            step("Tap the preview") { input.click { preview() } }
            step("Tap the notification") { input.click { findComponent<NotificationRow>(center) } }
            step("Remove the bell") {
                NotificationPreviews.center = null
                bell.isVisible = false
            }
            step("Post without a bell") { Notifications.post("Import failed", "broken.osz isn't a valid archive.", isError = true) }
            step("Tap it") { input.click { preview() } }
        }

        test("Triangles") {
            +TrianglesDispenser().apply {
                width = fill()
                height = fill()
            }
        }

        test("Beatmap carrousel") {
            val sets = TestData.beatmapSets()
            val carrousel = BeatmapCarrousel().apply {
                data = sets.map { BeatmapSetModel(it) }
                onBeatmapSelected = { log("Selected ${it?.version}") }
                onBeatmapConfirmed = { log("Confirmed ${it.version}") }
                onBeatmapSetLongPress = { log("Long pressed ${it.boundData?.beatmapSetInfo?.directory}") }
            }

            container {
                width = fill(0.5f)
                height = fill()
                anchor = Anchor.TopRight
                origin = Anchor.TopRight

                +carrousel
            }

            // The panel of the set at [index], once it's shown, and the panel of its beatmap at [beatmap] (from the end when negative).
            fun setPanel(index: Int) =
                findComponent<BeatmapSetPanel>(carrousel) { it.boundData?.beatmapSetInfo?.directory == sets[index].directory }
            fun beatmapPanel(index: Int, beatmap: Int) =
                setPanel(index)?.let { panel -> findComponents<BeatmapPanel>(panel).let { it.getOrNull(if (beatmap < 0) it.size + beatmap else beatmap) } }

            step("Select the second set") {
                // Once the carrousel laid its panels out.
                input.waitUntil { (setPanel(1)?.button?.bounds?.height ?: 0f) > 0f }
                input.click { setPanel(1)?.button }
            }
            step("Select its hardest beatmap") {
                // Once the set expanded.
                input.wait(0.5f)
                input.click { beatmapPanel(1, -1) }
            }
            step("Confirm it") { input.click { beatmapPanel(1, -1) } }
            step("Scroll down") { input.scroll(carrousel, -6f) }
            step("Scroll up") { input.scroll(carrousel, 6f) }
            step("Select the first set") { input.click { setPanel(0)?.button } }
            step("Long press it") { input.longPress(setPanel(0)?.button ?: return@step log("The first set isn't shown")) }
        }

        test("Cursor") {
            // Moving in a circle, so the trail shows.
            val cursor = CursorEntity()
            cursor.attachToScene(this)
            cursor.setShowing(true)

            var angle = 0f
            toggleStep("Pressed") { cursor.setPressed(it) }

            onEachFrame {
                angle += it.elapsedFrameTime * 3f
                cursor.setPosition(bounds.width / 2f + cos(angle) * 150f, bounds.height / 2f + sin(angle) * 150f)
                cursor.update(it.elapsedFrameTime)
            }
        }

        test("Beatmap listing cards") {
            val sets = TestData.listingSets(count = 8)

            // Previewing the first, downloading the second, the third downloaded, the others idle.
            val state = object : BeatmapListingState() {
                override fun togglePreview(set: ListingSet) {
                    playingSetId = if (playingSetId == set.id) null else set.id
                    log("Preview of ${set.title}: ${playingSetId == set.id}")
                }

                override fun download(set: ListingSet, withVideo: Boolean) = log("Download ${set.archiveName(withVideo)}")

                override fun showDetails(set: ListingSet) = log("Details of ${set.title}")
            }
            state.playingSetId = sets[0].id
            state.download = BeatmapDownloader.Download(sets[1].id, BeatmapDownloader.Phase.Downloading, 0.4f)
            state.downloadedSetIds = setOf(sets[2].id)

            // As wide as a small phone in landscape, which fits two columns.
            val grid = RecyclerContainer<ListingSet, BeatmapSetCard>().apply {
                width = 600f.dip
                height = fill()
                padding = Padding(12f.dip)
                minColumnWidth = BeatmapSetCard.MIN_WIDTH
                columnSpacing = 8f.dip
                spacing = 8f.dip

                onCreateComponent = { BeatmapSetCard(state) }
                data = sets

                state.onChange = { boundComponents.values.forEach { it.refresh() } }
            }
            +grid

            fun card(index: Int) = findComponent<BeatmapSetCard>(grid) { it.boundData?.id == sets[index].id }
            fun cardButton(index: Int, text: CharSequence) =
                card(index)?.let { card -> findComponent<TextButton>(card) { it.text.toString() == text.toString() } }

            step("Stop the preview") { input.click { card(0)?.let { findComponent<IconButton>(it) } } }
            step("Preview the fourth") { input.click { card(3)?.let { findComponent<IconButton>(it) } } }
            step("Download the fifth") { input.click { cardButton(4, Res.string.beatmap_listing_download) } }
            step("Download the next with video without it") {
                val index = sets.indices.firstOrNull { it > 4 && sets[it].hasVideo } ?: return@step log("No set has a video")
                input.click { cardButton(index, Res.string.beatmap_listing_no_video) }
            }
            step("Open the details of the seventh") { input.click(card(6) ?: return@step log("The seventh card isn't shown"), Vec2(0.5f, 0.1f)) }
            step("Scroll down") { input.drag(grid, Vec2(0.5f, 0.8f), Vec2(0.5f, 0.2f)) }
        }

        test("Beatmap set details") {
            val sets = TestData.listingSets(count = 8)
            lateinit var details: BeatmapSetDetails

            val state = object : BeatmapListingState() {
                override fun togglePreview(set: ListingSet) {
                    playingSetId = if (playingSetId == set.id) null else set.id
                }

                override fun download(set: ListingSet, withVideo: Boolean) {
                    download = BeatmapDownloader.Download(set.id, BeatmapDownloader.Phase.Downloading, 0.6f)
                    log("Download ${set.archiveName(withVideo)}")
                }
            }
            details = BeatmapSetDetails(state)
            state.onChange = { details.refresh() }

            // The set with 20 difficulties first.
            optionStep("Set", sets, label = { "${it.title} (${it.beatmaps.size}${if (it.hasVideo) ", video" else ""})" }) {
                details.show(it)
            }
            onDispose { details.hide() }

            // The buttons choosing a difficulty, the only plain buttons of the details.
            fun difficulty(index: Int) = findComponents<Button>(details) { it::class == Button::class }.getOrNull(index)

            step("Select the third difficulty") { input.click { difficulty(2) } }
            step("Select the first difficulty") { input.click { difficulty(0) } }
            step("Preview") { input.click { findComponent<IconButton>(details) } }
            step("Download") { clickButton(Res.string.beatmap_listing_download) { details } }
            step("Close") { clickBackdrop { details } }
            step("Show again") { details.show(sets[0]) }
        }
    }
}
