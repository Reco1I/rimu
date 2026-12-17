package com.osudroid.ui.scenes

import com.osudroid.OsuGame
import com.osudroid.audio.Status
import com.osudroid.beatmaps.hitwindows.DroidHitWindow
import com.osudroid.game.HitResult
import com.osudroid.resources.Res.string
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.SkinSounds
import com.osudroid.skinning.config.OsuSkin
import com.osudroid.ui.skin.JudgementPiece
import com.osudroid.ui.skin.MainCirclePiece
import com.osudroid.ui.skin.SkinComponent
import com.osudroid.ui.skin.SkinDimensions
import com.osudroid.ui.skin.SkinPieces
import com.osudroid.utils.median
import com.osudroid.utils.standardDeviation
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.extendIntoSafeArea
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.time.ManualClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Scene
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.clickableContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.control.IntegerTextInput
import com.reco1l.verktex.ui.dialog.PromptDialog
import com.reco1l.verktex.ui.resetAnimatedState
import com.reco1l.verktex.ui.scaleTo
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformsAt
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Measures the player's audio offset by tapping to a metronome, between [offsetMin] and [offsetMax]
 * milliseconds. Created when shown with [show].
 *
 * A hit circle of the skin in use approaches each beat, and is judged as in gameplay when tapped (anywhere left of
 * the panel, or with Z and X), the skin's judgement showing over it. Its pieces play on a clock of their own, the
 * metronome's, so they're in time with its clicks.
 */
class CalibrationScene(
    private val offsetMin: Int = -500,
    private val offsetMax: Int = 500
) : Scene() {

    // Back leaves the calibration, once no component consumed it.
    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event is KeyboardEvent && event.isBackPress) {
            back()
            return true
        }

        // A press no button took taps, anywhere but on the panel.
        if (event is PointerEvent && event.action == PointerEvent.Action.Down && !panel.containsScenePoint(event.x, event.y)) {
            onTap()
            return true
        }

        if (event is KeyboardEvent && event.action == KeyboardEvent.Action.Down
            && (event.key == KeyboardEvent.Key.Z || event.key == KeyboardEvent.Key.X)) {
            onTap()
            return true
        }
        return false
    }

    private var currentBpm = 60

    private val beatInterval
        get() = 60.0 / currentBpm

    // The time since the metronome started, in seconds: beat k (from 1) clicks at k beat intervals.
    private var metronomeTime = 0.0
    private var nextBeat = 1
    private var nextSpawn = 1
    private var pendingOffset = 0

    private val judgementHitWindow = DroidHitWindow(10f)
    private val tapOffsets = mutableListOf<Double>()
    private var wasMusicPlaying = false
    private var successfulTapStreak = 0
    private var lastTapError: Double? = null

    /**
     * The clock the hit circles play on: the metronome's time.
     */
    private val fieldClock = ManualClock().apply { isRunning = true }

    /**
     * The hit circle of a beat, with its approach circle.
     */
    private class BeatCircle(val piece: MainCirclePiece, val approach: Component) {
        var beat = 0
        var isJudged = false
        var endTime = 0f
    }

    private val circles = mutableListOf<BeatCircle>()
    private val freeCircles = ArrayDeque<BeatCircle>()
    private val judgements = mutableMapOf<HitResult, JudgementPiece>()

    private val circleScale = CIRCLE_SIZE.dip.toPixels() / SkinDimensions.HIT_CIRCLE.width
    private val fieldSize = CIRCLE_SIZE.dip.toPixels() * APPROACH_SCALE

    private lateinit var panel: Container
    private lateinit var field: Container
    private lateinit var circleLayer: Container
    private lateinit var approachLayer: Container
    private lateinit var judgementLayer: Container
    private lateinit var streakText: Text
    private lateinit var bpmValueText: Text
    private lateinit var offsetValueText: Text
    private lateinit var savedOffsetText: Text
    private lateinit var tapCountText: Text
    private lateinit var lastTapText: Text
    private lateinit var lastTapLabel: Text
    private lateinit var unstableRateText: Text

    init {
        background = Background.Color(themed { palette.inset })

        // Where the circles are, left of the panel: a press anywhere there taps.
        container {
            width = Dimension.FillAvailable
            height = Dimension.FillAvailable
            padding = Padding(right = PANEL_WIDTH.dip)

            container {
                anchor = Anchor.Center
                origin = Anchor.Center
                width = Dimension.Fixed.Pixels(fieldSize)
                height = Dimension.Fixed.Pixels(fieldSize)
                timing.source = fieldClock
                field = this

                container {
                    width = Dimension.FillAvailable
                    height = Dimension.FillAvailable
                    circleLayer = this
                }

                container {
                    width = Dimension.FillAvailable
                    height = Dimension.FillAvailable
                    approachLayer = this
                }

                container {
                    width = Dimension.FillAvailable
                    height = Dimension.FillAvailable
                    judgementLayer = this
                }
            }

            text {
                anchor = Anchor.Center
                origin = Anchor.TopCenter
                y = (CIRCLE_SIZE / 2f + 56f).dip
                alignment = Anchor.Center
                scaleOrigin = Anchor.Center
                fontSettings = themed { typography.h3 }
                color = themed { palette.accent }
                streakText = this
            }

            text {
                text = string.opt_offset_calibration_tap_hint
                anchor = Anchor.BottomCenter
                origin = Anchor.BottomCenter
                y = (-28f).dip
                fontSettings = themed { typography.caption }
                color = themed { palette.contentSubtle }
            }
        }

        textButton {
            anchor = Anchor.TopLeft
            origin = Anchor.TopLeft
            x = 24f.dip
            y = 16f.dip
            text = "Back"
            leadingIcon = faSolidIcon(FAIcon.ArrowLeft)
            onActionUp = {
                playShortClickConfirmSound()
                back()
            }
            onActionCancel = { playShortClickSound() }
        }

        // The panel, a sheet along the right edge: what's measured on top, the actions at the bottom. It reaches the
        // edges of the screen, its content kept out of the safe area.
        container {
            width = PANEL_WIDTH.dip
            height = Dimension.FillAvailable
            anchor = Anchor.TopRight
            origin = Anchor.TopRight
            padding = Padding(PANEL_PADDING.dip).extendIntoSafeArea()
            background = Background.Color(themed { palette.surface })
            panel = this

            // Scrolls where the screen is too short for it, above the actions.
            container {
                width = Dimension.FillAvailable
                height = Dimension.FillAvailable
                padding = Padding(bottom = ACTIONS_HEIGHT.dip)

                scrollableContainer {
                    scrollAxes = Axis.Y
                    width = Dimension.FillAvailable
                    height = Dimension.FillAvailable
                    clipping = ClipMode.Bounds
                    showVerticalIndicator = false

                    linearContainer {
                        width = Dimension.FillAvailable
                        orientation = LinearContainer.Orientation.Vertical
                        spacing = themed { gap.sm }

                        text {
                            width = Dimension.FillAvailable
                            text = string.opt_offset_calibration_title
                            fontSettings = themed { typography.h2 }
                            color = themed { palette.accent }
                        }

                        text {
                            width = Dimension.FillAvailable
                            wrapText = true
                            text = string.opt_offset_calibration_summary
                            fontSettings = themed { typography.smallBody }
                            color = themed { palette.contentMuted }
                        }

                        divider()

                        bpmValueText = stepper(
                            label = "BPM",
                            onEdit = { showBpmInputDialog() },
                            onStep = { changeBpm(it) },
                        )

                        divider()

                        offsetValueText = stepper(
                            label = string.opt_offset_calibration_offset,
                            onEdit = { showOffsetInputDialog() },
                            onStep = { changeOffset(it) },
                        )

                        text {
                            width = Dimension.FillAvailable
                            fontSettings = themed { typography.smallCaption }
                            color = themed { palette.contentSubtle }
                            savedOffsetText = this
                        }

                        divider()

                        linearContainer {
                            width = Dimension.FillAvailable
                            orientation = LinearContainer.Orientation.Horizontal

                            tapCountText = statistic(string.opt_offset_calibration_feedback_tap_count).first
                            statistic(LAST_TAP).let { (value, label) ->
                                lastTapText = value
                                lastTapLabel = label
                            }
                            unstableRateText = statistic("UR").first
                        }
                    }
                }
            }

            linearContainer {
                width = Dimension.FillAvailable
                anchor = Anchor.BottomLeft
                origin = Anchor.BottomLeft
                orientation = LinearContainer.Orientation.Horizontal
                spacing = ACTION_SPACING.dip

                textButton {
                    width = ((PANEL_CONTENT_WIDTH - ACTION_SPACING) / 2f).dip
                    alignment = Anchor.Center
                    text = string.opt_offset_calibration_reset
                    leadingIcon = faSolidIcon(FAIcon.ArrowRotateLeft)
                    variant = Button.Variant.Outline
                    onActionUp = {
                        playShortClickSound()
                        pendingOffset = 0
                        clearTaps()
                        updateOffsetDisplay()
                    }
                    onActionCancel = { playShortClickSound() }
                }

                textButton {
                    width = ((PANEL_CONTENT_WIDTH - ACTION_SPACING) / 2f).dip
                    alignment = Anchor.Center
                    text = string.opt_offset_calibration_set
                    leadingIcon = faSolidIcon(FAIcon.Check)
                    variant = Button.Variant.Solid
                    onActionUp = {
                        playShortClickConfirmSound()
                        applyOffset()
                        back()
                    }
                    onActionCancel = { playShortClickSound() }
                }
            }
        }

        updateBpmDisplay()
        updateOffsetDisplay()
        updateStatistics()
    }

    fun show() {
        pendingOffset = OsuSettings.offset.toInt()
        restartMetronome()
        clearTaps()
        updateOffsetDisplay()

        val music = OsuGame.music
        wasMusicPlaying = music.status == Status.PLAYING

        if (wasMusicPlaying) {
            music.pause()
        }

        Verktex.withTreeLock { Verktex.pushScene(this) }
    }

    fun back() {
        if (wasMusicPlaying) {
            OsuGame.music.play()
        }

        Verktex.withTreeLock { Verktex.popScene() }
    }

    override fun onUpdate(clock: FrameClock) {
        metronomeTime += clock.elapsedFrameTime.toDouble()
        val now = metronomeTime.toFloat()
        fieldClock.time = now

        while (metronomeTime >= nextBeat * beatInterval) {
            SkinSounds["drum-hitclap"]?.play()
            nextBeat++
        }

        while (metronomeTime >= nextSpawn * beatInterval - preempt) {
            spawn(nextSpawn)
            nextSpawn++
        }

        for (i in circles.indices.reversed()) {
            val circle = circles[i]
            if (!circle.isJudged && now > beatTime(circle.beat) + mehWindow) {
                // Let through: it faded out on its own.
                circle.isJudged = true
                circle.endTime = now
            }
            if (circle.isJudged && now >= circle.endTime) {
                circles.removeAt(i)
                release(circle)
            }
        }

        super.onUpdate(clock)
    }

    // -------------------------------------------------------------------------
    // Hit circles
    // -------------------------------------------------------------------------

    private val preempt
        get() = min(beatInterval, MAX_PREEMPT.toDouble()).toFloat()

    private val okWindow
        get() = (judgementHitWindow.okWindow / 1000).toFloat()

    private val mehWindow
        get() = (judgementHitWindow.mehWindow / 1000).toFloat()

    private fun beatTime(beat: Int) = (beat * beatInterval).toFloat()

    private fun spawn(beat: Int) {
        val circle = freeCircles.removeFirstOrNull() ?: BeatCircle(
            SkinPieces.current.create(SkinComponent.HitCircle),
            SkinPieces.current.create(SkinComponent.ApproachCircle),
        )
        circle.beat = beat
        circle.isJudged = false

        val hitTime = beatTime(beat)
        val appearTime = hitTime - preempt
        val fadeIn = min(FADE_IN, preempt * 2f / 3f)

        // A combo of a bar, four beats, in the skin's colours.
        val colors = OsuSkin.current.comboColors.resolved
        val comboColor = colors[((beat - 1) / BEATS_PER_BAR) % colors.size]

        circle.piece.apply {
            anchor = Anchor.Center
            origin = Anchor.Center
            setCircleColor(comboColor)
            setComboNumber((beat - 1) % BEATS_PER_BAR + 1)
            showNumber()
            scale = circleScale
            alpha = 0f

            transformsAt(appearTime) { fadeIn(fadeIn) }
            transformsAt(hitTime + okWindow) { fadeOut(mehWindow - okWindow) }
        }

        circle.approach.apply {
            anchor = Anchor.Center
            origin = Anchor.Center
            color = comboColor.rgb
            scale = circleScale * APPROACH_SCALE
            alpha = 0f

            transformsAt(appearTime) {
                fadeTo(0.9f, min(fadeIn * 2f, preempt))
                    .scaleTo(circleScale, preempt)
                    .after { it.alpha = 0f }
            }
        }

        // The earlier circles stay on top, as in gameplay.
        circleLayer.addToBack(circle.piece)
        approachLayer += circle.approach
        circles += circle
    }

    private fun release(circle: BeatCircle) {
        circle.piece.removeSelf()
        circle.piece.resetAnimatedState()
        circle.approach.removeSelf()
        circle.approach.resetAnimatedState()
        freeCircles += circle
    }

    /**
     * Starts the metronome over, from its first beat, without any circle.
     */
    private fun restartMetronome() {
        metronomeTime = 0.0
        fieldClock.time = 0f
        nextBeat = 1
        nextSpawn = 1

        for (circle in circles) {
            release(circle)
        }
        circles.clear()

        for (judgement in judgements.values) {
            judgement.clearTransforms()
            judgement.alpha = 0f
        }
    }

    // -------------------------------------------------------------------------
    // Tap calibration
    // -------------------------------------------------------------------------

    private fun onTap() {
        val now = metronomeTime.toFloat()
        val beat = max(1, (metronomeTime / beatInterval).roundToInt())
        val error = (metronomeTime - beat * beatInterval) * 1000
        val absErr = abs(error)

        tapOffsets.add(error)
        if (tapOffsets.size > MAX_TAP_SAMPLES) {
            tapOffsets.removeAt(0)
        }
        lastTapError = error
        pendingOffset = computePendingOffset()

        val result = when {
            absErr < judgementHitWindow.greatWindow -> HitResult.Great
            absErr < judgementHitWindow.okWindow -> HitResult.Ok
            absErr < judgementHitWindow.mehWindow -> HitResult.Meh
            else -> HitResult.Miss
        }

        val circle = circles.firstOrNull { it.beat == beat && !it.isJudged }
        if (circle != null) {
            circle.isJudged = true
            circle.approach.clearTransforms()
            circle.approach.alpha = 0f

            val piece = circle.piece
            piece.clearTransforms()
            piece.scale = circleScale

            circle.endTime = if (result != HitResult.Miss && Settings[OsuSettings.BurstEffects]) {
                piece.alpha = 1f
                piece.playHit(circleScale, now)
            } else {
                piece.transformsAt(now) { fadeOut(MISS_FADE_OUT) }
                now + MISS_FADE_OUT
            }
        }

        if (result != HitResult.Miss) {
            SkinSounds["normal-hitnormal"]?.play()
        }
        if (result == HitResult.Great || result == HitResult.Ok) {
            successfulTapStreak++
        } else {
            successfulTapStreak = 0
        }

        showJudgement(result, now)
        updateOffsetDisplay()
        updateStatistics()
        updateStreakDisplay(pulse = true)
    }

    private fun showJudgement(result: HitResult, time: Float) {
        for (judgement in judgements.values) {
            judgement.clearTransforms()
            judgement.alpha = 0f
        }

        val piece = judgements.getOrPut(result) {
            SkinPieces.current.create(SkinComponent.Judgement(result.textureName)).also {
                it.alpha = 0f
                judgementLayer += it
            }
        }
        // Above the circle rather than on it, where the next one already approaches.
        val y = fieldSize / 2f - CIRCLE_SIZE.dip.toPixels() * JUDGEMENT_OFFSET
        piece.play(fieldSize / 2f, y, result, circleScale, time)
    }

    private val HitResult.textureName
        get() = when (this) {
            HitResult.Great -> "hit300"
            HitResult.Ok -> "hit100"
            HitResult.Meh -> "hit50"
            else -> "hit0"
        }

    private fun clearTaps() {
        tapOffsets.clear()
        lastTapError = null
        successfulTapStreak = 0
        updateStatistics()
        updateStreakDisplay(pulse = false)
    }

    private fun updateStreakDisplay(pulse: Boolean) {
        streakText.apply {
            if (successfulTapStreak < 3) {
                text = ""
                return
            }
            text = string.opt_offset_calibration_streak_combo.format(successfulTapStreak)

            if (pulse && successfulTapStreak % 10 == 0) {
                clearTransforms()
                scale = 1f
                scaleTo(1.3f, 0.1f, Easing.OutQuad).after { scaleTo(1f, 0.1f, Easing.InQuad) }
            }
        }
    }

    private fun updateStatistics() {
        tapCountText.text = tapOffsets.size.toString()

        val error = lastTapError
        lastTapText.text = if (error == null) "-" else formatOffset(error.roundToInt())
        lastTapLabel.text = when {
            error == null -> LAST_TAP
            abs(error) < judgementHitWindow.greatWindow -> string.opt_offset_calibration_feedback_perfect
            error > 0 -> string.opt_offset_calibration_feedback_late
            else -> string.opt_offset_calibration_feedback_early
        }
        lastTapText.color = when {
            error == null -> PALETTE_NEUTRAL
            abs(error) < judgementHitWindow.greatWindow -> PALETTE_GOOD
            abs(error) < judgementHitWindow.okWindow -> PALETTE_FAIR
            else -> PALETTE_BAD
        }

        // As osu!'s: ten times the deviation of the hit errors, in milliseconds.
        unstableRateText.text =
            if (tapOffsets.size < 2) "-" else formatString("%.1f", tapOffsets.standardDeviation() * 10)
    }

    // -------------------------------------------------------------------------
    // Panel
    // -------------------------------------------------------------------------

    private fun Container.divider() = box {
        width = Dimension.FillAvailable
        height = 1f.dip
        color = themed { palette.divider }
    }

    /**
     * A value with its [label], edited by typing it ([onEdit]) or by steps ([onStep]).
     *
     * @return The text showing the value.
     */
    private fun Container.stepper(label: CharSequence, onEdit: () -> Unit, onStep: (Int) -> Unit): Text {
        lateinit var value: Text

        container {
            width = Dimension.FillAvailable

            text {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                text = label
                fontSettings = themed { typography.caption }
                color = themed { palette.contentMuted }
            }

            clickableContainer {
                anchor = Anchor.CenterRight
                origin = Anchor.CenterRight
                onActionUp = {
                    playShortClickSound()
                    onEdit()
                }

                text {
                    fontSettings = themed { typography.h2 }
                    color = themed { palette.accent }
                    value = this
                }
            }
        }

        linearContainer {
            width = Dimension.FillAvailable
            orientation = LinearContainer.Orientation.Horizontal
            spacing = STEP_SPACING.dip

            for (step in intArrayOf(-STEP_LONG, -STEP, STEP, STEP_LONG)) {
                textButton {
                    width = ((PANEL_CONTENT_WIDTH - STEP_SPACING * 3) / 4f).dip
                    alignment = Anchor.Center
                    text = if (step > 0) "+$step" else "\u2212${-step}"
                    density = Button.Density.Small
                    onActionUp = { onStep(step) }
                }
            }
        }

        return value
    }

    /**
     * A column of the statistics, its value above its [label].
     *
     * @return The texts showing the value and the label.
     */
    private fun Container.statistic(label: CharSequence): Pair<Text, Text> {
        lateinit var value: Text
        lateinit var labelText: Text

        linearContainer {
            width = (PANEL_CONTENT_WIDTH / 3f).dip
            orientation = LinearContainer.Orientation.Vertical
            spacing = 2f.dip

            text {
                fontSettings = themed { typography.body }
                color = themed { palette.accent }
                value = this
            }

            text {
                text = label
                fontSettings = themed { typography.smallCaption }
                color = themed { palette.contentSubtle }
                labelText = this
            }
        }

        return value to labelText
    }

    // -------------------------------------------------------------------------
    // Offset / BPM helpers
    // -------------------------------------------------------------------------

    private fun changeOffset(delta: Int) {
        tapOffsets.clear()
        lastTapError = null
        pendingOffset = (pendingOffset + delta).coerceIn(offsetMin, offsetMax)
        updateOffsetDisplay()
        updateStatistics()
        playShortClickSound()
    }

    private fun changeBpm(delta: Int) {
        currentBpm = (currentBpm + delta).coerceIn(MIN_BPM, MAX_BPM)
        restartMetronome()
        updateBpmDisplay()
        playShortClickSound()
    }

    private fun showOffsetInputDialog() {
        PromptDialog(IntegerTextInput(pendingOffset)).apply {
            title = string.opt_offset_title
            text = string.opt_offset_summary

            addButton {
                text = "OK"
                onActionUp = {
                    val newValue = value.toIntOrNull() ?: pendingOffset
                    pendingOffset = newValue.coerceIn(offsetMin, offsetMax)

                    tapOffsets.clear()
                    lastTapError = null
                    updateOffsetDisplay()
                    updateStatistics()

                    hide()
                }
            }

            addButton {
                text = "Cancel"
                onActionUp = { hide() }
            }

            show()
        }
    }

    private fun showBpmInputDialog() {
        PromptDialog(IntegerTextInput(currentBpm)).apply {
            title = "BPM"

            addButton {
                text = "OK"
                onActionUp = {
                    val newValue = value.toIntOrNull() ?: currentBpm
                    changeBpm(newValue - currentBpm)
                    hide()
                }
            }

            addButton {
                text = "Cancel"
                onActionUp = { hide() }
            }

            show()
        }
    }

    private fun updateOffsetDisplay() {
        offsetValueText.text = formatOffset(pendingOffset)
        savedOffsetText.text = "Saved: ${formatOffset(OsuSettings.offset.toInt())}"
    }

    private fun updateBpmDisplay() {
        bpmValueText.text = currentBpm.toString()
    }

    private fun formatOffset(ms: Int) = when {
        ms > 0 -> "+$ms ms"
        else -> "$ms ms"
    }

    private fun playShortClickSound() {
        SkinSounds["click-short"]?.play()
    }

    private fun playShortClickConfirmSound() {
        SkinSounds["click-short-confirm"]?.play()
    }

    private fun applyOffset() {
        Settings[OsuSettings.Offset] = pendingOffset
    }

    private fun computePendingOffset(): Int {
        if (tapOffsets.isEmpty()) {
            return 0
        }

        val unstableRate = tapOffsets.standardDeviation()
        var offset = tapOffsets.median()

        if (unstableRate >= 90) {
            // A demonstrative graph of this algorithm is embedded in https://github.com/ppy/osu/discussions/30521.
            // This prevents high unstable rate from suggesting potentially invalid offsets.
            offset *= exp(-0.0116 * (unstableRate - 90))
        }

        return offset.roundToInt().coerceIn(offsetMin, offsetMax)
    }

    private companion object {
        // The hit circle's size, without the approach circle, which starts at APPROACH_SCALE times it.
        const val CIRCLE_SIZE = 120f
        const val APPROACH_SCALE = 3f

        // The longest a circle approaches for, in seconds, and how long it fades in for.
        const val MAX_PREEMPT = 1f
        const val FADE_IN = 0.4f
        const val MISS_FADE_OUT = 0.1f
        const val BEATS_PER_BAR = 4
        // How far above the circle's centre judgements show, in circle sizes.
        const val JUDGEMENT_OFFSET = 0.9f

        const val LAST_TAP = "Last tap"

        const val PANEL_WIDTH = 320f
        const val PANEL_PADDING = 24f
        const val PANEL_CONTENT_WIDTH = PANEL_WIDTH - PANEL_PADDING * 2
        const val STEP_SPACING = 8f
        const val ACTION_SPACING = 12f
        // The room the actions take at the bottom of the panel, with the space above them.
        const val ACTIONS_HEIGHT = 56f

        const val STEP = 1
        const val STEP_LONG = 10
        const val MIN_BPM = 30
        const val MAX_BPM = 300
        const val MAX_TAP_SAMPLES = 20

        val PALETTE_NEUTRAL = Color4(0xFFAAAAAA).rgb
        val PALETTE_GOOD = Color4(0xFF88FF88).rgb
        val PALETTE_FAIR = Color4(0xFFFFFF88).rgb
        val PALETTE_BAD = Color4(0xFFFF8888).rgb
    }
}
