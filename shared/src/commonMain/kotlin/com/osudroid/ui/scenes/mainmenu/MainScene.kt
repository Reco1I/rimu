package com.osudroid.ui.scenes.mainmenu

import kotlin.jvm.JvmStatic
import com.osudroid.OsuGame
import com.osudroid.multiplayer.MultiplayerClient

import com.osudroid.ui.scenes.results.ReplayResultsScene

import com.reco1l.verktex.data.Colors
import com.osudroid.game.play.PlayerLoader
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.osudroid.beatmaplisting.BeatmapListing
import com.osudroid.library.LibraryImport
import com.osudroid.BeatmapSelection
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.toast.Toasts
import com.reco1l.verktex.ui.text.spans
import com.osudroid.replay.Replay
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.osudroid.skinning.SkinSounds
import com.osudroid.*
import com.osudroid.multiplayer.*
import com.osudroid.resources.Res
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.CarrouselLinearContainer
import com.osudroid.ui.MenuButton
import com.osudroid.ui.scenes.LoaderScene
import com.osudroid.ui.scenes.editor.NewBeatmapScene
import com.osudroid.ui.scenes.settings.SettingsMenu
import com.osudroid.ui.scenes.songselect.SongSelect
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.BuiltIn
import kotlin.random.Random
import com.reco1l.verktex.Platform
import com.reco1l.verktex.ui.ParticleSystem
import com.reco1l.verktex.ui.particleSystem
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.coverParentPadding
import com.reco1l.verktex.ui.animate
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.math.ColorInterpolation
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Badge
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.badge
import com.reco1l.verktex.ui.iconButton
import com.osudroid.notifications.Notifications
import com.osudroid.ui.notifications.NotificationCenter
import com.osudroid.ui.notifications.NotificationPreviews
import com.reco1l.verktex.ui.GradientBox
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.clickableContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.dialog.Dialog
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.fadeIn
import com.reco1l.verktex.ui.fadeOut
import com.reco1l.verktex.ui.rotateTo
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.ui.spans
import com.reco1l.verktex.ui.text.buildSpannedText
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.transformSequence
import kotlin.math.*
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.texture.lookupTexture
import com.osudroid.library.LibraryManager
import com.osudroid.ui.scenes.multiplayer.LobbyScene
import kotlinx.coroutines.launch


/**
 * The main menu, created by the host once the game has started.
 */
/**
 * The menu. With [playIntro], its first entrance continues the splash's welcome animation: the logo,
 * left in the center at [SPLASH_LOGO_SCALE], lifts and stamps down to its own scale, the background
 * flashes white and fades to the beatmap's, and the menu expands from behind the logo.
 */
class MainScene(playIntro: Boolean = false) : Scene() {

    // Back asks to leave the game, once no component consumed it.
    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event is KeyboardEvent && event.isBackPress) {
            showExitDialog()
            return true
        }
        return false
    }

    private lateinit var playerButton: PlayerButton
    private lateinit var musicButton: TextButton

    private lateinit var musicPlayer: MusicPlayer
    private lateinit var notificationsButton: IconButton
    private lateinit var notificationsBadge: Badge
    private lateinit var notificationCenter: NotificationCenter
    private var notificationsRevision = -1

    // The most the music button can take, in pixels.
    private var musicButtonWidth = 0f
    // The scene's background: the kiai flashes and particles, and the seasonal effects.
    private val backgroundLayer: Container
    private var kiaiParticles: ParticleSystem
    private var leftFlash: GradientBox
    private var rightFlash: GradientBox
    private lateinit var logo: RimuLogo
    private lateinit var menuContainer: ScrollableContainer
    private lateinit var topBar: Container
    private val flash: Box

    private var isIntroPending = playIntro

    // Updates left before the intro's animations start, see playIntro. Negative when none is waiting.
    private var introSettleFrames = -1
    private var restingMenuWidth: Dimension? = null

    // Whether the song to play was loaded beforehand, see prepareIntro.
    private var isSongPrepared = false

    /**
     * Called once the intro ended, or on the first entrance without one: what the game starts in the
     * background waits for it, so that it doesn't compete with the intro for the device.
     */
    var onIntroFinished: (() -> Unit)? = null

    // The menu's width while it expands from behind the logo, see playIntro.
    private var menuWidth = 0f
    private val menuWidthProperty = animatableFloat({ menuWidth }, {
        menuWidth = it
        menuContainer.width = it.px
    })

    private var isExiting = false
    private var hasEntered = false

    // The beat whose next one the sides were flashed for, see updateFlashes.
    private var flashedBeat = -1

    // The star fountains: the time into the current shot (past FOUNTAIN_DURATION when none), the
    // emission not done yet, where each one points, and whether the last update was in kiai.
    private var fountainTime = FOUNTAIN_DURATION
    private var wasKiai = false
    private var fountainBacklog = 0f
    private var leftFountainDirection = 0f
    private var rightFountainDirection = 0f


    init {

        backgroundLayer = Container().apply {
            width = fill()
            height = fill()

            +GradientBox().apply {
                width = fill()
                height = fill()
                gradientAngle = 270f
                colorStart = Verktex.theme.palette.inset.alpha(1f)
                colorEnd = Verktex.theme.palette.inset.alpha(0.5f)
            }

            // The music's spectrum along the top and bottom edges.
            +LinearVisualizer().apply {
                width = fill()
                height = SPECTRUM_HEIGHT
                anchor = Anchor.TopLeft
                origin = Anchor.TopLeft
                fromTop = true
                reverse = true
                color = themed { ColorInterpolation.colorAt(MENU_TINT, Colors.White, palette.accent, 0f, 1f) }
                alpha = SPECTRUM_ALPHA
            }

            +LinearVisualizer().apply {
                width = fill()
                height = SPECTRUM_HEIGHT
                anchor = Anchor.BottomLeft
                origin = Anchor.BottomLeft
                color = themed { ColorInterpolation.colorAt(MENU_TINT, Colors.White, palette.accent, 0f, 1f) }
                alpha = SPECTRUM_ALPHA
            }

            // The side flashes light up what's under them, as a glow.
            +GradientBox().apply {
                height = fill()
                width = FLASH_WIDTH
                gradientAngle = 0f
                blendMode = BlendMode.Additive
                colorStart = Color4.White
                colorEnd = Color4.Transparent
                // Tinted with the theme's accent, as the logo.
                color = themed { ColorInterpolation.colorAt(MENU_TINT, Colors.White, palette.accent, 0f, 1f) }

                alpha = 0f
                leftFlash = this
            }

            +GradientBox().apply {
                height = fill()
                width = FLASH_WIDTH
                anchor = Anchor.TopRight
                origin = Anchor.TopRight
                gradientAngle = 180f
                blendMode = BlendMode.Additive
                colorStart = Color4.White
                colorEnd = Color4.Transparent
                // Tinted with the theme's accent, as the logo.
                color = themed { ColorInterpolation.colorAt(MENU_TINT, Colors.White, palette.accent, 0f, 1f) }

                alpha = 0f
                rightFlash = this
            }

            kiaiParticles = particleSystem(maxParticles = if (Platform.isLowEndDevice) 160 else 512) {
                blendMode = BlendMode.Additive
                color = themed { ColorInterpolation.colorAt(MENU_TINT, Colors.White, palette.accent, 0f, 1f) }
                width = fill()
                height = fill()
                // Font Awesome's solid star, as the fountains' stars.
                texture = glyphTexture(FAIcon.Star, FOUNTAIN_STAR_SIZE)
            }

            // The intro's white flash, see playIntro.
            flash = box {
                width = fill()
                height = fill()
                color = Colors.White
                alpha = 0f
            }
        }
        background = Background.Component(backgroundLayer)

        linearContainer {
            orientation = LinearContainer.Orientation.Horizontal
            anchor = Anchor.Center
            origin = Anchor.Center

            +RimuLogo().apply {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                scaleOrigin = Anchor.Center
                rotationOrigin = Anchor.Center
                logo = this
            }

            menuContainer = scrollableContainer {
                scrollAxes = Axis.Y
                showVerticalIndicator = false
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                padding = Padding(left = 32f.dip)

                +CarrouselLinearContainer(logo).apply {
                    orientation = LinearContainer.Orientation.Vertical
                    spacing = 4.6f.dip
                    padding = Padding(0f.dip, 128f.dip)

                    +menuButton(FAIcon.User, "Solo") {
                        // What's imported in the background is shown by song select as it is.
                        LibraryImport.refresh()

                        OsuGame.scope.launch {
                            // With nothing to show yet, the first set being imported is waited for.
                            if (LibraryManager.getLibrary().isEmpty() && LibraryImport.isRefreshing) {
                                LoaderScene().show()
                                LibraryImport.awaitBeatmaps()
                                Verktex.withTreeLock { Verktex.popScene() }
                            }

                            // Song select opens on the beatmap playing in the menu, the selection.
                            val songSelect = SongSelect()
                            songSelect.loadBeatmaps()

                            if (LibraryManager.getLibrary().isEmpty()) {
                                BeatmapListing.show()
                            } else {
                                Verktex.withTreeLock { Verktex.pushScene(songSelect) }

                                // After the menu was entered again if the loader was shown, which resets it.
                                OsuGame.music.isGaming = true
                            }
                        }
                    }

                    +menuButton(FAIcon.UserGroup, "Multi") {
                        MultiplayerClient.enter()

                        LibraryImport.refresh()

                        Verktex.pushScene(LobbyScene())
                        OsuGame.music.isGaming = true
                    }.apply {
                        // Hidden until the game's server has it.
                        isVisible = MultiplayerClient.isAvailable
                    }

                    +menuButton(FAIcon.PenRuler, "Create") { Verktex.pushScene(NewBeatmapScene()) }

                    +menuButton(FAIcon.TableList, "Browse") {
                        BeatmapListing.show()
                    }

                    +menuButton(FAIcon.Gear, "Settings") {
                        Verktex.pushScene(SettingsMenu())
                    }

                    +menuButton(FAIcon.ArrowRightFromBracket, "Exit") { showExitDialog() }

                }

            }

        }

        // Top bar
        topBar = container {
            width = fill()
            padding = Padding(16f.dip)

            +PlayerButton().apply {
                anchor = Anchor.TopLeft
                origin = Anchor.TopLeft
                scaleOrigin = Anchor.Center
                playerButton = this
            }

            container {
                anchor = Anchor.TopRight
                origin = Anchor.TopRight
                // Left of the notifications button.
                padding = Padding(right = 52f.dip)

                musicButton = textButton {
                    scaleOrigin = Anchor.Center
                    leadingIcon = faSolidIcon(FAIcon.Music)
                    // A title too long for the space it has ends with an ellipsis, see updateMusicButtonWidth.
                    maxLines = 1

                    onActionUp = { musicPlayer.show() }
                }
                musicPlayer = MusicPlayer(musicButton)
            }

            container {
                anchor = Anchor.TopRight
                origin = Anchor.TopRight

                notificationsButton = iconButton {
                    icon = FAIcon.Bell
                    scaleOrigin = Anchor.Center
                    onActionUp = { notificationCenter.show() }
                }
                notificationCenter = NotificationCenter(notificationsButton)

                notificationsBadge = badge {
                    anchor = Anchor.TopRight
                    origin = Anchor.Center
                    variant = Badge.Variant.Solid
                    density = Badge.Density.Small
                    isVisible = false
                }
            }
        }
    }


    /**
     * Loads the song the menu plays when it first shows, off the update thread: [onEnter] runs under
     * the tree lock, where opening a song would freeze the intro.
     */
    fun prepareIntro() {
        val music = OsuGame.music
        if (music.isPlaying) {
            return
        }
        val beatmap = BeatmapSelection.beatmap ?: LibraryManager.getLibrary().randomOrNull()?.beatmaps?.randomOrNull()
        isSongPrepared = beatmap != null && music.load(beatmap)
    }

    /**
     * Asks for confirmation before leaving the game.
     */
    fun showExitDialog() {
        if (isExiting) {
            return
        }

        ConfirmDialog().apply {
            title = "Exit"
            text = Res.string.dialog_exit_message
            onConfirm = { exit() }
        }.show()
    }

    /**
     * Plays the exit animation and closes the game.
     */
    fun exit() {
        if (isExiting) {
            return
        }

        // Headless (e.g. in the UI test browser) there's no game to leave, the menu stays usable.
        if (OsuGame.isHeadless) {
            Toasts.show("Would exit the game")
            return
        }

        isExiting = true

        // The menu folds back behind the logo, which is centered again as it was in the splash: as
        // the intro's expansion, clipped and measured without its width while it narrows.
        menuContainer.clearTransforms()
        menuWidth = menuContainer.bounds.width
        menuContainer.width = menuWidth.px
        menuContainer.clipping = ClipMode.Bounds
        menuContainer.scrollAxes = Axis.Both
        menuContainer.animate(menuWidthProperty, 0f, MENU_EXPAND_DURATION, Easing.OutQuint)
        menuContainer.fadeOut(0.3f, Easing.OutQuint)

        topBar.clearTransforms()
        topBar.fadeOut(0.3f, Easing.OutQuint)

        OsuGame.music.stop()
        SkinSounds["seeya"]?.play()

        // The scene's own background (the gradient, the spectrum and the particles) fades with the
        // beatmap's, leaving black behind the logo.
        BeatmapBackground.fadeBrightness(0f, 0.4f)
        backgroundLayer.clearTransforms()
        backgroundLayer.fadeOut(0.4f)

        logo.playEffects = false
        logo.clearTransforms()
        logo.scaleTo(0.5f, 3f)
        logo.rotateTo(-15f, 3f)

        leftFlash.removeSelf()
        rightFlash.removeSelf()

        box {
            width = fill()
            height = fill()
            // Over the whole window, the safe area included.
            padding = coverParentPadding()
            color = Colors.Black
            alpha = 0f

            fadeIn(3f).after {
                Platform.exit()
            }
        }
    }


    override fun onEnter() {
        super.onEnter()


        // Songs end on their own in the menu instead of stopping as in gameplay.
        OsuGame.music.isGaming = false

        BeatmapSelection.addListener(this) { updateMusicButton() }
        NotificationPreviews.center = notificationCenter

        // The background follows the selection on its own, slower in the menu.
        BeatmapBackground.crossfadeDuration = BACKGROUND_FADE_DURATION
        BeatmapBackground.fadeBrightness(1f)

        val isFirstEntrance = !hasEntered
        hasEntered = true

        val music = OsuGame.music

        // A song left playing (e.g. by song select) goes on, it's the selection's.
        if (isSongPrepared) {
            isSongPrepared = false
            if (!music.isPlaying) {
                music.play()
            }
        } else if (!music.isPlaying) {
            // Null with an empty library, the menu stays silent.
            val beatmap = BeatmapSelection.beatmap ?: LibraryManager.getLibrary()
                .randomOrNull()?.beatmaps?.randomOrNull()
            beatmap?.let { music.play(it) }
        }

        updateMusicButton()

        if (isIntroPending) {
            isIntroPending = false
            playIntro()
            return
        }

        if (isFirstEntrance) {
            onFirstEntranceSettled()
        }

        // Entrance: the top bar slides down, the logo and then the menu rise.
        topBar.apply {
            clearTransforms()
            alpha = 0f
            translationY = (-20f).dip
            transformSequence {
                fadeIn(0.4f, Easing.OutCubic)
                translateToY(0f, 0.55f, Easing.OutCubic)
            }
        }
        listOf(logo, menuContainer).forEachIndexed { index, part ->
            part.clearTransforms()
            part.alpha = 0f
            part.translationY = 32f.dip
            part.transformSequence(0.05f + index * 0.05f) {
                fadeIn(0.4f, Easing.OutCubic)
                translateToY(0f, 0.55f, Easing.OutCubic)
            }
        }
    }

    // The first entrance's effects and what waits for the intro, see onIntroFinished.
    private fun onFirstEntranceSettled() {
        addSnowfallWithPeriod(backgroundLayer)
        addFireworksWithPeriod(backgroundLayer)

        // Only logs in with an account and offline mode off.
        OsuGame.online.loginFromSettings()

        onIntroFinished?.invoke()
        onIntroFinished = null
    }

    // Shows the menu as the splash left it, and starts the stamp a few updates later (startIntro):
    // the first frames of the menu lay it out and load what it shows, which would cut the stamp short.
    private fun playIntro() {
        // As the splash left it: black, the logo alone in the center over the folded menu.
        BeatmapBackground.setBrightness(0f)
        backgroundLayer.alpha = 0f

        restingMenuWidth = menuContainer.width
        menuWidth = 0f
        menuContainer.width = 0f.px
        menuContainer.alpha = 0f
        // Revealed as it widens rather than overflowing it, until it's done. Scrolling on both
        // axes, its content is measured without its width: the buttons keep theirs instead of
        // being squeezed into it, their text wrapping into taller buttons.
        menuContainer.clipping = ClipMode.Bounds
        menuContainer.scrollAxes = Axis.Both
        topBar.alpha = 0f

        logo.clearTransforms()
        logo.scale = SPLASH_LOGO_SCALE

        introSettleFrames = INTRO_SETTLE_FRAMES
    }

    // The splash's logo stamped down, the flash and the menu's expansion, see the class.
    private fun startIntro() {
        // A stamp: lifted, slammed down past its scale and settling on it.
        logo.transformSequence {
            scaleTo(SPLASH_LOGO_SCALE * 1.12f, STAMP_LIFT_DURATION, Easing.OutCubic)
            then()
            scaleTo(0.94f, STAMP_DROP_DURATION, Easing.InCubic)
            then()
            scaleTo(1f, 0.25f, Easing.OutCubic)
        }

        val impact = STAMP_LIFT_DURATION + STAMP_DROP_DURATION

        // On the impact the background flashes white and fades to the beatmap's.
        backgroundLayer.transformSequence(impact) { fadeIn() }.after {
            BeatmapBackground.setBrightness(1f)
        }
        flash.alpha = 0f
        flash.transformSequence(impact) {
            fadeIn()
            then()
            fadeOut(FLASH_DURATION, Easing.OutCubic)
        }

        // The menu expands from behind the logo, which moves aside as it's centered with it.
        // Its content is measured by itself, inside the container it would be limited to the
        // width being animated.
        val unbounded = LayoutConstraints(0f, Float.POSITIVE_INFINITY, 0f, Float.POSITIVE_INFINITY)
        val menuContentWidth = menuContainer[0].measure(unbounded).x + menuContainer.measurePadding.x

        menuContainer.transformSequence(impact + 0.1f) {
            animate(menuWidthProperty, menuContentWidth, MENU_EXPAND_DURATION, Easing.OutQuint)
            fadeIn(MENU_EXPAND_DURATION, Easing.OutQuint)
        }.after {
            restingMenuWidth?.let { menuContainer.width = it }
            menuContainer.clipping = ClipMode.Disabled
            menuContainer.scrollAxes = Axis.Y

            onFirstEntranceSettled()
        }

        topBar.translationY = (-20f).dip
        topBar.transformSequence(impact + 0.2f) {
            fadeIn(0.4f, Easing.OutCubic)
            translateToY(0f, 0.55f, Easing.OutCubic)
        }
    }

    override fun onLeave() {
        super.onLeave()
        BeatmapSelection.removeListener(this)
        if (NotificationPreviews.center === notificationCenter) {
            NotificationPreviews.center = null
        }
        BeatmapBackground.crossfadeDuration = BeatmapBackground.CROSSFADE_DURATION
    }

    private fun updateMusicButton() {
        val beatmap = BeatmapSelection.beatmap
        musicButton.text =
            if (beatmap != null) "${beatmap.titleText} - ${beatmap.artistText}" else ""
    }

    // The music button grows to the left with the song's title, up to the player's button.
    private fun updateMusicButtonWidth() {
        val end = musicButton.toSceneSpace(musicButton.bounds.width, 0f).x
        val start = playerButton.toSceneSpace(playerButton.bounds.width, 0f).x
        val available = end - start - 16f.dip.toPixels()

        // Neither was laid out yet.
        if (playerButton.bounds.width <= 0f || available <= 0f || abs(available - musicButtonWidth) < 1f) {
            return
        }
        musicButtonWidth = available
        musicButton.maxWidth = available.px
    }

    /**
     * Flashes the sides as osu!lazer's MenuSideFlashes, [FLASH_IN_DURATION] ahead of each beat so
     * they're brightest on it: both on the first beat of a bar, and through kiai sections the left
     * one on even beats and the right one on odd ones.
     */
    private fun updateFlashes() {
        val beatLength = RhythmManager.beatLength
        if (isExiting || !OsuGame.music.isPlaying || beatLength <= 0.0) {
            return
        }

        val beat = RhythmManager.barIndex * 64 + RhythmManager.beatIndex
        if (beat == flashedBeat || beatLength - RhythmManager.beatElapsed > FLASH_IN_DURATION * 1000f) {
            return
        }
        flashedBeat = beat

        val nextBeat = (RhythmManager.beatIndex + 1) % RhythmManager.beatSignature

        if (RhythmManager.isKiai) {
            flash(if (nextBeat % 2 == 0) leftFlash else rightFlash)
        } else if (nextBeat == 0) {
            flash(leftFlash)
            flash(rightFlash)
        }
    }

    /**
     * Shoots the star fountains as a kiai section starts, as osu!lazer's KiaiMenuFountains: both at
     * once, converging, diverging or straight up. Not when the menu shows in the middle of one.
     */
    private fun updateFountains(deltaTimeSec: Float) {
        val music = OsuGame.music
        val isKiai = music.isPlaying && RhythmManager.isKiai

        if (isKiai && !wasKiai && abs(music.position - RhythmManager.currentEffectControlPoint.time) < FOUNTAIN_TRIGGER_WINDOW) {
            fountainTime = 0f
            fountainBacklog = 0f

            when (Random.nextInt(3)) {
                0 -> { leftFountainDirection = 1f; rightFountainDirection = -1f }
                1 -> { leftFountainDirection = 0f; rightFountainDirection = 0f }
                else -> { leftFountainDirection = -1f; rightFountainDirection = 1f }
            }
        }
        wasKiai = isKiai

        if (fountainTime >= FOUNTAIN_DURATION) {
            return
        }

        // osu!lazer's StarFountain, in its 768 units tall space.
        val height = kiaiParticles.bounds.height
        val scale = height / 768f
        val rate = if (Platform.isLowEndDevice) FOUNTAIN_RATE_LOW_END else FOUNTAIN_RATE

        fountainBacklog += deltaTimeSec * rate

        while (fountainBacklog >= 1f) {
            fountainBacklog -= 1f

            // Where the shot is at, from 1 to -1: each star leaves with a sideways speed sweeping
            // from one side to the other over the shot, which draws the fountain's wave.
            val sweep = 1f - 2f * (fountainTime / FOUNTAIN_DURATION).coerceIn(0f, 1f)

            for (side in 0..1) {
                val direction = if (side == 0) leftFountainDirection else rightFountainDirection
                val lifetime = Random.nextFloat(0.3f, 1f)

                // Turning from up to 4 radians to up to 2, as lazer's.
                val startAngle = Random.nextFloat(-4f, 4f) * RADIANS_TO_DEGREES
                val endAngle = Random.nextFloat(-2f, 2f) * RADIANS_TO_DEGREES

                kiaiParticles.emit(
                    x = if (side == 0) FOUNTAIN_INSET * scale else kiaiParticles.bounds.width - FOUNTAIN_INSET * scale,
                    y = height + 50f * scale,
                    lifetime = lifetime,
                    velocityX = (direction * FOUNTAIN_SWEEP_SPEED * sweep + Random.nextFloat(-60f, 60f)) * scale,
                    velocityY = -(FOUNTAIN_SPEED + Random.nextFloat(-100f, 100f)) * scale,
                    accelerationY = FOUNTAIN_GRAVITY * scale,
                    startScale = FOUNTAIN_STAR_SCALE,
                    endScale = FOUNTAIN_STAR_SCALE * (2.2f + Random.nextFloat(-0.4f, 0.4f)),
                    startAlpha = 1f,
                    endAlpha = 0f,
                    rotation = startAngle,
                    angularVelocity = (endAngle - startAngle) / lifetime
                )
            }
        }

        fountainTime += deltaTimeSec
    }

    // A menu button that clicks before running its action.
    private fun menuButton(icon: Int, title: String, action: () -> Unit) =
        MenuButton(icon, title).apply {
            onActionUp = {
                SkinSounds["menuhit"]?.play()
                action()
            }
        }


    override fun onUpdate(clock: FrameClock) {
        val deltaTimeSec = clock.elapsedFrameTime

        RhythmManager.onUpdate(deltaTimeSec)

        if (introSettleFrames >= 0 && introSettleFrames-- == 0) {
            startIntro()
        }

        updateFlashes()
        updateFountains(deltaTimeSec)
        updateNotificationsBadge()
        updateMusicButtonWidth()

        super.onUpdate(clock)
    }

    // The tasks running, or else the notifications not seen yet.
    private fun updateNotificationsBadge() {
        val revision = Notifications.revision
        if (revision == notificationsRevision) {
            return
        }
        notificationsRevision = revision

        val active = Notifications.activeCount
        val count = if (active > 0) active else Notifications.unreadCount

        notificationsBadge.isVisible = count > 0
        notificationsBadge.text = if (count > 9) "9+" else count.toString()
    }

    /**
     * Called when the library was refreshed: the menu plays a song if it was silent, e.g. as the
     * game starts for the first time with a full beatmaps folder.
     */
    fun onLibraryChanged() {
        if (isExiting || OsuGame.music.isPlaying) {
            return
        }

        val beatmap = BeatmapSelection.beatmap ?: LibraryManager.getLibrary().randomOrNull()?.beatmaps?.randomOrNull()
        beatmap?.let { OsuGame.music.play(it) }
        updateMusicButton()
    }

    // A flash lights up as loud as the music is, as osu!lazer's, and fades out over a beat.
    private fun flash(flash: GradientBox) {
        val isKiai = RhythmManager.isKiai
        val beatLengthSeconds = RhythmManager.beatLength.toFloat() / 1000f

        val multiplier = if (isKiai) FLASH_KIAI_MULTIPLIER else FLASH_MULTIPLIER
        val intensity = (0.1f + (RhythmManager.amplitude - FLASH_DEAD_ZONE) / multiplier).coerceIn(0.1f, 1f)

        flash.clearTransforms()
        flash.transformSequence {
            fadeTo(intensity * FLASH_MAX_ALPHA, FLASH_IN_DURATION)
            then()
            fadeOut(beatLengthSeconds, Easing.InQuad)
        }
    }


    companion object {

        /**
         * The scale of the logo on the splash, bigger than the menu's, which stamps it down to its own.
         */
        const val SPLASH_LOGO_SCALE = 1.3f

        private const val STAMP_LIFT_DURATION = 0.25f
        private const val STAMP_DROP_DURATION = 0.18f
        private const val FLASH_DURATION = 1.2f
        private const val MENU_EXPAND_DURATION = 0.45f

        // The updates the menu is shown as the splash left it before stamping, see playIntro.
        private const val INTRO_SETTLE_FRAMES = 2

        private val SPECTRUM_HEIGHT = 96f.dip
        // Of each of the spectrum's copies, which add up where they overlap (osu!lazer's 0.2).
        private const val SPECTRUM_ALPHA = 0.2f

        private const val BACKGROUND_FADE_DURATION = 1f

        // The side flashes, as osu!lazer's MenuSideFlashes: below the dead zone the music only
        // gives the dimmest flash, and kiai sections reach the brightest sooner. Lazer's boxes are
        // twice as wide with half of them off screen, from 0.6 opaque: 0.3 at the screen's edges.
        private val FLASH_WIDTH = 200f.dip
        private const val FLASH_MAX_ALPHA = 0.3f
        private const val FLASH_IN_DURATION = 0.065f
        private const val FLASH_DEAD_ZONE = 0.25f
        private const val FLASH_MULTIPLIER = (1f - FLASH_DEAD_ZONE) / 0.55f
        private const val FLASH_KIAI_MULTIPLIER = (1f - FLASH_DEAD_ZONE * 0.95f) / 0.8f

        // The star fountains, as osu!lazer's StarFountain, in its 768 units tall space.
        private const val FOUNTAIN_DURATION = 0.8f
        private const val FOUNTAIN_TRIGGER_WINDOW = 500
        private const val FOUNTAIN_INSET = 250f
        private const val FOUNTAIN_SPEED = 1400f
        private const val FOUNTAIN_SWEEP_SPEED = 500f
        private const val FOUNTAIN_GRAVITY = 1600f

        // The star's size as it leaves, growing to about 2.2 times it.
        private val FOUNTAIN_STAR_SIZE = 16f.dip
        private const val FOUNTAIN_STAR_SCALE = 1f

        // Stars per second from each fountain while it shoots.
        private const val FOUNTAIN_RATE = 240f
        private const val FOUNTAIN_RATE_LOW_END = 80f

        private const val RADIANS_TO_DEGREES = 180f / PI.toFloat()

        /**
         * Shows the results screen of a replay file.
         */
        @JvmStatic
        fun watchReplay(replayFile: String) {
            val replay = Replay()

            if (!replay.load(replayFile, false) || replay.replayVersion < 3) {
                return
            }

            val beatmap = LibraryManager.findBeatmapByMD5(replay.md5) ?: return

            // Which selects it too.
            OsuGame.music.play(beatmap)

            val difficulty = beatmap.getBeatmapDifficulty()
            val stat = replay.score!!.migrateLegacyMods(difficulty).withScoreMultiplier(difficulty)

            // The replay is played by this game when asked from the results.
            Verktex.pushScene(ReplayResultsScene(PlayerLoader(), stat, beatmap, OsuGame.music, replayFile))
        }
    }
}

private fun Random.nextFloat(from: Float, until: Float) = from + nextFloat() * (until - from)

/**
 * A glyph of Font Awesome's solid font at [size], as a texture: its image in the font's atlas.
 */
private fun glyphTexture(codePoint: Int, size: Dimension.Fixed) =
    lookupTexture { BuiltIn.Fonts.FontAwesomeIconSolid[size][codePoint].reference }
