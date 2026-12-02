package com.osudroid.ui.v2.mainmenu

import com.osudroid.OsuGame
import com.osudroid.multiplayer.MultiplayerClient

import com.osudroid.ui.v2.results.ReplayResultsScene

import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.texture.reference
import com.osudroid.game.play.PlayerLoader
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.CornerRadius
import com.osudroid.beatmaplisting.BeatmapListing
import com.osudroid.beatmaps.LibraryImport
import com.osudroid.BeatmapSelection
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.toast.Toasts
import com.reco1l.verktex.ui.text.spans
import com.acivev.ui.addSnowfallWithPeriod
import com.acivev.ui.addFireworksWithPeriod
import ru.nsu.ccfit.zuev.osu.scoring.Replay
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.osudroid.ui.v2.SkinSounds
import com.osudroid.*
import com.osudroid.multiplayer.*
import com.osudroid.resources.Res
import com.osudroid.ui.v2.BeatmapBackground
import com.osudroid.ui.v2.LoaderScene
import com.osudroid.ui.v2.skinTexture
import com.osudroid.ui.v2.multi.*
import com.osudroid.ui.v2.settings.SettingsMenu
import com.osudroid.ui.v2.songselect.SongSelect
import com.osudroid.utils.*
import com.reco1l.verktex.Verktex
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
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Badge
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.badge
import com.reco1l.verktex.ui.iconButton
import com.osudroid.notifications.Notifications
import com.osudroid.ui.v2.notifications.NotificationCenter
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
import ru.nsu.ccfit.zuev.osu.*
import ru.nsu.ccfit.zuev.osu.helper.*
import ru.nsu.ccfit.zuev.osu.online.*
import kotlin.math.*
import com.reco1l.verktex.ui.themed
import com.osudroid.utils.currentTimeMillis
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent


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

    // Seconds left emitting stars after a kiai section started, and the emission not done yet.
    private var kiaiParticleTime = 0f
    private var kiaiParticleBacklog = 0f
    private var wasKiai = false


    init {

        backgroundLayer = Container().apply {
            width = Dimension.FillAvailable
            height = Dimension.FillAvailable

            +GradientBox().apply {
                height = Dimension.FillAvailable
                gradientAngle = 0f
                colorStart = Color4.White
                colorEnd = Color4.Transparent
                width = 192f.dip

                alpha = 0f
                leftFlash = this
            }

            +GradientBox().apply {
                height = Dimension.FillAvailable
                anchor = Anchor.TopRight
                origin = Anchor.TopRight
                gradientAngle = 180f
                colorStart = Color4.White
                colorEnd = Color4.Transparent
                width = 192f.dip

                alpha = 0f
                rightFlash = this
            }

            +GradientBox().apply {
                width = Dimension.FillAvailable
                height = Dimension.FillAvailable
                gradientAngle = 270f
                colorStart = Verktex.theme.palette.inset.alpha(1f)
                colorEnd = Verktex.theme.palette.inset.alpha(0.5f)
            }

            // The music's spectrum along the top and bottom edges.
            +LinearVisualizer().apply {
                width = Dimension.FillAvailable
                height = SPECTRUM_HEIGHT
                anchor = Anchor.TopLeft
                origin = Anchor.TopLeft
                fromTop = true
                alpha = SPECTRUM_ALPHA
            }

            +LinearVisualizer().apply {
                width = Dimension.FillAvailable
                height = SPECTRUM_HEIGHT
                anchor = Anchor.BottomLeft
                origin = Anchor.BottomLeft
                alpha = SPECTRUM_ALPHA
            }

            kiaiParticles = particleSystem(maxParticles = 128) {
                width = Dimension.FillAvailable
                height = Dimension.FillAvailable
                textureReference = skinTexture("star")
            }

            // The intro's white flash, see playIntro.
            flash = box {
                width = Dimension.FillAvailable
                height = Dimension.FillAvailable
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
                        // Archives added since are imported in the background, song select shows
                        // them once they are.
                        LibraryImport.refresh()

                        async {
                            // With nothing to show yet, what's being imported is waited for.
                            if (LibraryManager.getLibrary().isEmpty() && LibraryImport.isRefreshing) {
                                LoaderScene().show()
                                LibraryImport.awaitIdle()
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

                    +menuButton(FAIcon.UserGroup, "Multi") action@{
                        if (!OnlineManager.getInstance().isStayOnline && !BuildSettings.MOCK_MULTIPLAYER) {
                            Toasts.showLong(Res.string.multiplayer_not_online.format())
                            return@action
                        }

                        MultiplayerClient.enter()

                        LibraryImport.refresh()

                        Verktex.pushScene(LobbyScene())
                        OsuGame.music.isGaming = true
                    }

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

        RythimManager.addOnBeatChangeListener(this) {
            if (!RythimManager.isKiai) {
                if (RythimManager.beatIndex == 0) {
                    flash(leftFlash, 0.35f)
                    flash(rightFlash, 0.35f)
                }
            } else {
                // +1 Because 0 is also even and we don't want double flashes on the first beat
                if ((RythimManager.beatIndex + 1) % 2 == 0) {
                    flash(leftFlash, 0.4f)
                } else {
                    flash(rightFlash, 0.4f)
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
        SkinSounds["seeya"].play()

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
            width = Dimension.FillAvailable
            height = Dimension.FillAvailable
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
                moveToY(0f, 0.55f, Easing.OutCubic)
            }
        }
        listOf(logo, menuContainer).forEachIndexed { index, part ->
            part.clearTransforms()
            part.alpha = 0f
            part.translationY = 32f.dip
            part.transformSequence(0.05f + index * 0.05f) {
                fadeIn(0.4f, Easing.OutCubic)
                moveToY(0f, 0.55f, Easing.OutCubic)
            }
        }
    }

    // The first entrance's effects and what waits for the intro, see onIntroFinished.
    private fun onFirstEntranceSettled() {
        addSnowfallWithPeriod(backgroundLayer)
        addFireworksWithPeriod(backgroundLayer)

        // Only logs in when staying online is enabled.
        OnlineScoring.getInstance().login()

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
            moveToY(0f, 0.55f, Easing.OutCubic)
        }
    }

    override fun onLeave() {
        super.onLeave()
        BeatmapSelection.removeListener(this)
        BeatmapBackground.crossfadeDuration = BeatmapBackground.CROSSFADE_DURATION
    }

    private fun updateMusicButton() {
        val beatmap = BeatmapSelection.beatmap
        musicButton.text =
            if (beatmap != null) "${beatmap.titleText} - ${beatmap.artistText}" else ""
    }

    /**
     * Bursts stars from the bottom corners for a while when a kiai section starts, as the old menu did.
     */
    private fun updateKiaiParticles(deltaTimeSec: Float) {
        val isKiai = OsuGame.music.isPlaying && RythimManager.isKiai
        if (isKiai && !wasKiai) {
            kiaiParticleTime = KIAI_PARTICLE_DURATION
        }
        wasKiai = isKiai

        if (kiaiParticleTime <= 0f) {
            return
        }
        kiaiParticleTime -= deltaTimeSec

        // The old menu was laid out for a 720 pixels tall screen.
        val scale = kiaiParticles.bounds.height / 720f
        val y = kiaiParticles.bounds.height * 0.75f

        kiaiParticleBacklog += deltaTimeSec * KIAI_PARTICLE_RATE

        while (kiaiParticleBacklog >= 1f) {
            kiaiParticleBacklog -= 1f

            for (side in 0..1) {
                val direction = if (side == 0) 1f else -1f

                kiaiParticles.emit(
                    x = if (side == 0) -40f * scale else kiaiParticles.bounds.width,
                    y = y,
                    lifetime = 1f,
                    velocityX = direction * Random.nextFloat(150f, 430f) * scale,
                    velocityY = -Random.nextFloat(480f, 520f) * scale,
                    accelerationX = direction * Random.nextFloat(10f, 30f) * scale,
                    accelerationY = 30f * scale,
                    startScale = 0.5f,
                    endScale = 2f,
                    startAlpha = 1f,
                    endAlpha = 0f,
                    rotation = Random.nextFloat(0f, 360f)
                )
            }
        }
    }

    // A menu button that clicks before running its action.
    private fun menuButton(icon: Int, title: String, action: () -> Unit) =
        MenuButton(icon, title).apply {
            onActionUp = {
                SkinSounds["menuhit"].play()
                action()
            }
        }


    override fun onUpdate(clock: FrameClock) {
        val deltaTimeSec = clock.elapsedFrameTime

        RythimManager.onUpdate(deltaTimeSec)

        if (introSettleFrames >= 0 && introSettleFrames-- == 0) {
            startIntro()
        }

        updateKiaiParticles(deltaTimeSec)
        updateNotificationsBadge()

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
        notificationsButton.icon = if (active > 0) FAIcon.Spinner else FAIcon.Bell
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

    // On a beat, a flash lights up and fades out over the length of the beat.
    private fun flash(flash: GradientBox, alpha: Float) {
        val beatLengthSeconds =
            RythimManager.beatLength.toFloat() / 1000f * (if (RythimManager.isKiai) 1f else RythimManager.beatSignature.toFloat())

        flash.alpha = alpha
        flash.fadeOut(beatLengthSeconds * 2f, Easing.OutQuad)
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
        private const val SPECTRUM_ALPHA = 0.4f

        private const val BACKGROUND_FADE_DURATION = 1f
        private const val KIAI_PARTICLE_DURATION = 2f

        // Stars per second from each corner.
        private const val KIAI_PARTICLE_RATE = 40f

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

            val stat = replay.stat!!
            stat.migrateLegacyMods(beatmap.getBeatmapDifficulty())
            stat.calculateModScoreMultiplier(beatmap.getBeatmapDifficulty())

            // The replay is played by this game when asked from the results.
            Verktex.pushScene(ReplayResultsScene(PlayerLoader(), stat, beatmap, OsuGame.music, replayFile))
        }
    }
}

private fun Random.nextFloat(from: Float, until: Float) = from + nextFloat() * (until - from)

class MenuButton(icon: Int, title: String) : TextButton() {

    init {
        width = 256f.dip
        height = wrap()
        radius = CornerRadius(10.4f.dip)
        background = Background.Color(themed { palette.buttonBackgroundSurface.alpha(0.6f) })
        density = Density.Large
        padding = Padding(24f.dip)

        textComponent.alignment = Anchor.CenterLeft
        spannedText = buildSpannedText {
            size(20f.dip) { icon(icon) }
            space(16f.dip)
            +title
        }
    }

}


/**
 * A column whose items lean away from the vertical center of [logo] the farther they are from it,
 * [shear] at [shearDistance] away.
 */
class CarrouselLinearContainer(private val logo: Component) : LinearContainer() {

    var shear: Dimension.Fixed = 32f.dip

    var shearDistance: Dimension.Fixed = 128f.dip

    override fun onUpdate(clock: FrameClock) {
        val logoHalfHeight = logo.bounds.height / 2f
        val shearDistance = shearDistance.toPixels()

        // Before the first layout the logo has no size yet.
        if (logoHalfHeight <= 0f || shearDistance <= 0f) {
            super.onUpdate(clock)
            return
        }

        val logoCenterY = logo.toSceneSpace(0f, logoHalfHeight).y
        val shear = shear.toPixels()

        forEach { component ->
            val componentMiddleY = component.toSceneSpace(0f, component.bounds.height / 2f).y

            val percentageDistance = (componentMiddleY - logoCenterY) / shearDistance

            component.translationX = (-shear * abs(percentageDistance)).px
        }

        super.onUpdate(clock)
    }

}