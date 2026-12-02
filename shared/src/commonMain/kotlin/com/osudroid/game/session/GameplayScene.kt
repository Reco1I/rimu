package com.osudroid.game.session

import com.osudroid.OsuGame
import com.osudroid.game.GameplaySession
import com.osudroid.game.Playfield
import com.osudroid.game.replay.ReplayControls
import com.osudroid.multiplayer.Multiplayer
import com.osudroid.resources.Res
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.skinning.OsuSkin
import com.osudroid.ui.v2.game.BreakAnimator
import com.osudroid.ui.v2.game.ComboBurst
import com.osudroid.ui.v2.game.Countdown
import com.osudroid.ui.v2.game.GameplayPlayfield
import com.osudroid.ui.v2.game.PauseMenu
import com.osudroid.ui.v2.game.PlayIntro
import com.osudroid.ui.v2.game.SkipButton
import com.osudroid.ui.v2.hud.GameplayHUD
import com.osudroid.ui.v2.hud.elements.HUDLeaderboard
import com.osudroid.utils.updateThread
import com.reco1l.verktex.Platform
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.px
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.Stopwatch
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.toast.Toasts
import kotlinx.coroutines.Job

/**
 * The scene a [GameplayAttempt] is shown in: what's shown of it and the input it takes.
 *
 * It holds the [GameplaySceneTree] with the playfield the attempt plays in, the [GameplayBackground] and the video
 * behind it, and what's shown over the gameplay: the HUD, the intro, the countdown, the combo bursts, the break screen,
 * the skip button, the pause menu, the fail animation and the replay's controls. The cursors' layer, [PlayerInput],
 * takes the presses none of them took. As it updates it steps the attempt on its frame-stable clock.
 */
class GameplayScene(
    /**
     * The attempt shown.
     */
    val attempt: GameplayAttempt
) : Scene(), GameplayView {

    private val tree = GameplaySceneTree(attempt.clock)
    private val backdrop = GameplayBackground(attempt.loaded, tree)

    override val scene: Scene
        get() = this

    override val playfield: GameplayPlayfield
        get() = tree.objectPlayfield

    override val video: VideoController
        get() = backdrop.video

    /**
     * The gameplay HUD, made as the attempt is loaded.
     */
    override lateinit var hud: GameplayHUD
        private set

    /**
     * The layer the [hud] is in, which the HUD's entrance animates: the HUD scales itself to the window, as a
     * [com.reco1l.verktex.ui.container.ScalingContainer], so its own scale can't be animated.
     */
    val hudLayer = Container().apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
    }

    override lateinit var breakAnimator: BreakAnimator
        private set

    override var replayControls: ReplayControls? = null
        private set

    private lateinit var input: PlayerInput
    private lateinit var intro: PlayIntro
    private var countdown: Countdown? = null
    private var comboBurst: ComboBurst? = null
    private var skipButton: SkipButton? = null
    private var pauseMenu: PauseMenu? = null
    private var failAnimation: FailAnimation? = null

    private val stopwatch = Stopwatch()
    private var lastRootWidth = 0f
    private var lastRootHeight = 0f

    // Logs what a slow update of the scene spent its time on, in debug builds.
    private val profile = UpdateProfile(TAG, "scene update")

    init {
        // The root covers the whole scene instead of keeping its safe area.
        padding = Padding.Zero
        timing.source = attempt.clock
        this += tree.root
    }


    //region Loading

    override fun loadBackground() = backdrop.load()

    /**
     * Takes the job loading the video, to stop it with the loading of the play.
     */
    fun takeVideoLoadingJob(): Job? = backdrop.takeVideoLoadingJob()

    /**
     * Loads the video of the beatmap again, or releases it, as the settings changed.
     */
    fun reloadVideo() = backdrop.loadVideo()

    override fun build() {
        val mods = attempt.loaded.mods

        attempt.countdownSpeed?.let { speed ->
            val timeToFirstObject = attempt.firstObjectStartTime - attempt.elapsedTime
            countdown = Countdown(tree.behindObjects, speed, 0f, timeToFirstObject).also {
                it.onFinish = { countdown = null }
            }
        }

        if (Settings[OsuSettings.ComboBurst]) {
            comboBurst = ComboBurst(Playfield.SPACE_WIDTH).also { it.attachAll(tree.behindObjects) }
        }

        intro = PlayIntro(
            tree.overObjects, mods,
            isUnranked = mods.values.any { !it.isRanked } || Multiplayer.isRemoveSliderLock()
        )

        // Made last: its elements read the attempt as they're made.
        val hud = GameplayHUD(attempt)
        this.hud = hud

        // Below the HUD and the replay's controls, added over it as the attempt starts: it takes what they don't.
        val input = PlayerInput(
            attempt.cursors, attempt.cursorPresenter, tree.objectPlayfield, attempt.clock,
            context = { attempt.context },
            isEnabled = { !attempt.isReplaying && !attempt.isGameOver },
            recording = attempt.recording,
            onTouchDown = hud::onGameplayTouchDown
        )
        tree.root += input
        this.input = input

        hud.setEditMode(attempt.isHUDEditorMode)
        hud.setSkinData(OsuSkin.current.hud)

        if (attempt.canSkip) {
            createSkipButton()
        }

        val breakAnimator = BreakAnimator(tree.overObjects, attempt.stat, hud)
        breakAnimator.onEnding = {
            if (Multiplayer.isMultiplayer) {
                Multiplayer.roomScene?.chat?.hide()
            }
        }
        this.breakAnimator = breakAnimator
        backdrop.breakAnimator = breakAnimator

        replayControls = if (!attempt.startedFromHUDEditor && attempt.isReplaying) createReplayControls() else null
    }

    private fun createSkipButton() {
        // The chat's height is in window pixels, the HUD's are scaled.
        val paddingBottom = if (Multiplayer.isConnected) Multiplayer.roomScene!!.chat.buttonHeight else 0f

        val button = SkipButton { updateThread { attempt.requestSkip() } }
        button.x = (-SKIP_BUTTON_MARGIN).px
        button.y = (-paddingBottom / hud.factor - SKIP_BUTTON_MARGIN).px

        hud += button
        skipButton = button
    }

    // The controls of a replay watched: designed in dp, so they're not in the scaled HUD, added with it in show().
    private fun createReplayControls(): ReplayControls {
        val controls = ReplayControls()

        controls.onPauseToggle = { isPlaybackPaused -> updateThread { attempt.setPlaybackPaused(isPlaybackPaused) } }
        controls.onBackgroundBrightnessChanged = backdrop::setBrightness
        controls.updateSeekPosition(attempt.elapsedTime, attempt.firstObjectStartTime, attempt.lastObjectEndTime)
        controls.onSeek = { targetTime -> updateThread { attempt.seekTo(targetTime) } }
        return controls
    }

    //endregion

    //region Showing

    override fun show() {
        tree.applyPlayfieldSize()
        backdrop.apply()

        replayControls?.defaultBackgroundBrightness = OsuSettings.backgroundBrightness

        if (!attempt.isHUDEditorMode && !Settings[OsuSettings.ShowScoreboard]) {
            for (i in hud.childCount - 1 downTo 0) {
                if (hud[i] is HUDLeaderboard) {
                    hud[i].removeSelf()
                }
            }
        }

        // Topmost first: the replay's bar and popups, the HUD, then the replay's gestures, which take every other press,
        // over the cursors' layer.
        val root = tree.root
        hudLayer += hud
        replayControls?.let { root += it.gestureLayer }
        root += hudLayer
        replayControls?.let { root += it }
        GameplaySession.replaceCurrentScene(this)

        if (attempt.isHUDEditorMode) {
            Toasts.show(Res.string.hudEditor_back_for_menu)
        }
    }

    override fun onRestart() = backdrop.apply()

    override fun onEnter() {
        super.onEnter()
        backdrop.applyFallbackColor()
    }

    // The scenes after gameplay show the game's background as everywhere else.
    override fun onLeave() {
        super.onLeave()
        backdrop.resetFallbackColor()
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        // The replay controls, the HUD, then the cursors' layer (PlayerInput), through Verktex's routing.
        if (super.onInputEvent(event)) {
            return true
        }

        // Back and the menu key pause the play, or resume it, from the update thread, which owns the gameplay state.
        if (event is KeyboardEvent && (event.isBackPress ||
                event.action == KeyboardEvent.Action.Down && event.key == KeyboardEvent.Key.Menu)) {
            updateThread { if (attempt.isPaused) attempt.resume() else attempt.pause() }
            return true
        }
        return false
    }

    override fun onUpdate(clock: FrameClock) {
        val deltaTime = clock.elapsedFrameTime
        val root = tree.root
        val gameplayClock = attempt.clock

        // The playfield follows the size of the window, which is only known after the first layout.
        if (root.bounds.width != lastRootWidth || root.bounds.height != lastRootHeight) {
            lastRootWidth = root.bounds.width
            lastRootHeight = root.bounds.height
            tree.applyPlayfieldSize()
            backdrop.apply()
        }

        intro.onSceneUpdate()
        failAnimation?.update(deltaTime)

        stopwatch.restart()
        profile.start()

        do {
            // The scene's clock only paces the animations, it must be advanced here. Each step moves it at most a
            // frame-stable amount, more steps are taken while it is catching up.
            gameplayClock.processFrame()

            if (attempt.isRunning) {
                input.lastStepTime = Platform.uptimeMillis
            }
            attempt.step(gameplayClock.elapsedFrameTime)
            profile.mark("gameplay steps")

            val cursors = attempt.cursors
            for (i in cursors.indices) {
                cursors[i]!!.reset(input.lastStepTime, gameplayClock.time * 1000)
            }

            super.onUpdate(clock)
            profile.mark("components")
            // 10ms of allowance when catching up.
        } while (gameplayClock.requiresCatchUp && stopwatch.elapsedSeconds < 0.01f)

        profile.end("end")
    }

    //endregion

    //region Following the attempt

    override fun onStep(deltaTime: Float) {
        replayControls?.updateSeekPosition(attempt.elapsedTime, attempt.firstObjectStartTime, attempt.lastObjectEndTime)

        comboBurst?.let {
            val combo = attempt.stat.combo
            if (combo == 0) it.breakCombo() else it.checkAndShow(combo)
        }

        updateHudAndAnimations(deltaTime)
    }

    private fun updateHudAndAnimations(deltaTime: Float) {
        hud.onGameplayUpdate(attempt, deltaTime)
        breakAnimator.update(deltaTime)
        countdown?.update(deltaTime)
    }

    override fun onObjectLifetimeStart() = intro.onFirstObject()

    override fun setSkipRemaining(remaining: Float?) {
        if (remaining == null) {
            removeSkipButton()
        } else {
            skipButton?.remaining = remaining
        }
    }

    override fun onSkipped(difference: Float) {
        updateHudAndAnimations(difference)
        video.seekTo(attempt.elapsedTime)
        removeSkipButton()
    }

    private fun removeSkipButton() {
        skipButton?.removeSelf()
        skipButton = null
    }

    override fun releaseInput() {
        if (::input.isInitialized) {
            input.releaseAll()
        }
    }

    override fun freeze() {
        ignoreUpdate = true
        hud.ignoreUpdate = true
    }

    override fun showPauseMenu(isFail: Boolean) {
        pauseMenu = PauseMenu(attempt, isFail).also { it.show() }
    }

    override fun unfreeze() {
        ignoreUpdate = false
        hud.ignoreUpdate = false

        pauseMenu?.hide()
        pauseMenu = null
    }

    override fun playFailAnimation(onFinished: () -> Unit) {
        failAnimation = FailAnimation(
            OsuGame.music, tree.objectPlayfield, tree.behindObjects, attempt.context.timing.speedMultiplier,
            onSpeedChanged = video::setPlaybackSpeed,
            onFinished = {
                failAnimation = null
                onFinished()
            }
        )
    }

    override fun onFinished() = tree.resetPlayfieldSize()

    //endregion

    //region Leaving

    /**
     * Takes what was added over the gameplay out of the scene, as the play is left. Its video is released by
     * [dispose], once the scene isn't shown anymore.
     */
    internal fun leave() {
        backdrop.removeBorder()

        if (::hud.isInitialized) {
            hud.removeSelf()
        }
        hudLayer.removeSelf()
        replayControls?.gestureLayer?.removeSelf()
        replayControls?.removeSelf()

        tree.resetPlayfieldSize()
    }

    /**
     * Releases what this scene holds once it isn't shown anymore: its video.
     */
    internal fun dispose() {
        video.release()
    }

    //endregion

    private companion object {
        const val TAG = "GameplayScene"

        // The skip button's distance from the bottom right corner of the HUD.
        const val SKIP_BUTTON_MARGIN = 20f
    }
}
