package com.osudroid.game.objects


import com.osudroid.game.GameplayContext
import com.reco1l.verktex.ui.Component

import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.Playfield
import com.osudroid.ui.v2.skinTexture
import com.reco1l.verktex.data.ScaleType
import com.osudroid.beatmaps.hitobjects.BankHitSampleInfo
import com.osudroid.beatmaps.hitobjects.Spinner
import com.osudroid.game.GameplaySequenceHitSampleInfo
import com.osudroid.math.Vector2
import com.osudroid.ui.v2.skin.SkinComponent
import com.osudroid.ui.v2.skin.SpinnerPiece
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Vec4
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.timedStates
import com.reco1l.verktex.ui.container.ClipContainer
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.fadeIn
import com.reco1l.verktex.ui.scaleTo
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import com.osudroid.audio.MusicService
import ru.nsu.ccfit.zuev.osu.Constants
import ru.nsu.ccfit.zuev.osu.Utils
import com.osudroid.ui.skinning.OsuSkin
import com.osudroid.game.GameplayHitSampleInfo
import com.osudroid.ui.v2.game.SpinnerRpmCounter
import com.reco1l.verktex.data.fill
import kotlin.random.Random

/**
 * A spinner: it judges the spins, and its skin's [piece] shows them. It's pooled: it's applied to the entry of each
 * spinner it shows, and borrows its pieces from the [PiecePool] while it does.
 */
class GameplaySpinner(
    context: GameplayContext,

    /**
     * How the spinner looks, the skin's piece from the pool when null.
     */
    private val style: SpinnerPiece? = null

) : GameObject(context) {

    override val hitObject: Spinner
        get() = spinner

    private lateinit var spinner: Spinner

    private lateinit var piece: SpinnerPiece
    private lateinit var rpmCounter: SpinnerRpmCounter

    // The layer of the playfield the spinner is in.
    private val scene = context.playfield.spinners

    private var duration = 0f
    private var needRotations = 0f

    private var oldMouse: Vector2? = null
    private var fullRotations = 0
    private var rotations = 0f
    private var clear = false
    private var bonusScoreCounter = 1
    private var passedTime = 0f

    // Whether the spinner was judged, and taken out of its layer's judgement.
    private var isRemoved = false

    private var isSpinnerFrequencyModulate = false
    private val hitSamples = ArrayList<GameplayHitSampleInfo>()
    private val spinnerSpinSample = GameplaySequenceHitSampleInfo()
    private val spinnerBonusSample = GameplaySequenceHitSampleInfo()

    private val currMouse = Vector2(0f)

    // The part of the playfield that was shown when the spinner was laid out, to lay it out again when the window is
    // resized, see layout.
    private var laidOutArea: Vec4? = null

    // Spinners always end combo.
    override val endsCombo get() = true

    // Whether the spinner spins by itself, as it does when the aim is automated.
    private val spinsByItself = context.aimAutomation != null

    override fun onApply(entry: HitObjectLifetimeEntry) {
        spinner = entry.hitObject as Spinner
        super.onApply(entry)

        val spinner = spinner
        piece = style ?: obtain(SkinComponent.Spinner)
        rpmCounter = context.pools.pieces.obtainRpmCounter()

        duration = max(spinner.duration.toFloat() / 1000f, 0f)
        needRotations = if (duration < 0.05f) 0.1f else context.spinnerRotationsPerSecond * duration

        oldMouse = null
        fullRotations = 0
        rotations = 0f
        clear = duration <= 0f
        bonusScoreCounter = 1
        passedTime = -spinner.timePreempt.toFloat() / 1000f
        isRemoved = false
        isSpinnerFrequencyModulate = OsuSkin.current.utils.spinnerFrequencyModulate
        addHitSamples(hitSamples, spinner.samples)
        laidOutArea = null

        // The center of the playfield, where the cursor goes in autoplay.
        position.set(Constants.MAP_WIDTH / 2f, Constants.MAP_HEIGHT / 2f)

        this += piece
        loadSequenceSamples()

        val timePreempt = spinner.timePreempt.toFloat() / 1000f
        piece.start(
            hitTime, duration, timePreempt,
            isBackgroundVisible = appearance.isCircleVisible,
            isApproachCircleVisible = appearance.isApproachCircleVisible
        )
        rpmCounter.attach(scene, hitTime, hitTime + duration)
        layout()
    }

    // Below what the layer already has, or above, as the pieces of the skin were.
    override fun addToPlayfield() {
        if (piece.isBelowLayer) scene.add(0, this) else scene += this
    }

    /**
     * Places the spinner at its position, the center of the playfield, as big as the part of the playfield that's
     * shown rather than the playfield, in the pixels the [piece] is laid out in.
     */
    private fun layout() {
        val area = context.playfield.visibleArea
        laidOutArea = area

        val pixel = Playfield.SCREEN_PIXEL
        piece.layout(position.x / pixel, position.y / pixel, area.width / pixel)
        rpmCounter.layout(area)
    }

    /**
     * Shows the judgement the game gave the spinner, with the texture [judgement], at the center of the playfield.
     */
    private fun showResult(judgement: String?) {
        judgement ?: return

        showJudgement(judgement, position.x, position.y, hitObject.gameplayScale, null, spinnerMiss = true)
    }

    /**
     * Shows [shown], a piece of the [piece], above everything the layer has, as the clear text and the bonus score
     * are. It's in the piece, which places it in its own pixels.
     */
    private fun showOnTop(shown: Component?) {
        if (shown == null || shown.parent != null) {
            return
        }

        piece += shown
        drawIn(scene, shown)
    }

    fun removeFromScene() {
        if (isRemoved) {
            return
        }

        isRemoved = true
        endLifetime(hitTime + duration)

        val replayObjectData = replayObjectData

        var score = 0
        if (replayObjectData != null) {
            //int bonusRot = (int) (replayData.accuracy / 4 - needRotations + 1);
            //while (bonusRot < 0) {
            //    bonusRot++;
            //    judgements.onSpinnerBonus();
            //}

            //if (rotations count < the rotations in replay), let rotations count = the rotations in replay
            while (fullRotations + this.bonusScoreCounter < replayObjectData.accuracy / 4 + 1) {
                fullRotations++
                judgements.onSpinnerBonus(0f)
            }
            if (fullRotations >= needRotations)
                clear = true
        }
        var percentfill = (abs(rotations) + fullRotations) / needRotations
        if (needRotations <= 0.1f) {
            clear = true
            percentfill = 1f
        }
        if (percentfill > 0.9f) {
            score = 50
        }
        if (percentfill > 0.95f) {
            score = 100
        }
        if (clear) {
            score = 300
        }
        if (replayObjectData != null) {
            score = when (replayObjectData.accuracy % 4) {
                0 -> 0
                1 -> 50
                2 -> 100
                3 -> 300
                else -> score
            }
        }
        stopLoopingSamples()
        applyState(if (score > 0) ArmedState.Hit else ArmedState.Miss)
        showResult(judgements.onSpinnerJudged(id, JudgementResult.fromScore(score), endsCombo, this.bonusScoreCounter + fullRotations - 1))
        playAndFreeHitSamples(score)
    }

    override fun updateJudgement(dt: Float) {
        // Judged, until its judgement ends.
        if (isRemoved) {
            return
        }


        if (context.playfield.visibleArea != laidOutArea) {
            layout()
        }

        passedTime = timing.time - hitTime

        // Allow the spinner to fully fade in first before receiving spins.
        if (passedTime < 0) {
            return
        }

        if (!startHit) {
            judgements.onSpinnerStart(id)
            startHit = true

            // Fast-forward rotation state when spawned mid-spinner after a seek in Autoplay.
            if (spinsByItself && passedTime > 0) {
                applySeekRotations()

                if (clear) {
                    showOnTop(piece.playCleared(animate = false))
                }

                if (bonusScoreCounter > 1) {
                    showOnTop(piece.playBonus((bonusScoreCounter - 1) * 1000, animate = false))
                }
            }
        }

        updateSamples(dt)
        var mouse: Vector2? = null

        var i = 0
        val count = context.cursors.size
        while (i < count) {
            val cursor = context.cursor(i)
            val latestEvent = cursor.latestEvent

            if (mouse == null) {
                if (spinsByItself) {
                    mouse = position
                } else {
                    if (latestEvent != null && !latestEvent.isActionUp) {
                        mouse = latestEvent.playfieldPosition
                    } else {
                        ++i
                        continue
                    }
                }
                currMouse.set(mouse.x - position.x, mouse.y - position.y)
            }

            if (oldMouse == null || (!spinsByItself && latestEvent != null && latestEvent.isActionDown)) {
                if (oldMouse == null) {
                    oldMouse = Vector2(0f)
                }
                oldMouse!!.set(currMouse)
                return
            }
            ++i
        }

        if (mouse != null) {
            val oldMouse = oldMouse!!

            var rotation = toDegrees(Utils.direction(currMouse))

            val len1 = Utils.length(currMouse)
            val len2 = Utils.length(oldMouse)
            var dfill = (currMouse.x / len1) * (oldMouse.y / len2) - (currMouse.y / len1) * (oldMouse.x / len2)

            if (abs(len1) < 0.0001f || abs(len2) < 0.0001f)
                dfill = 0f

            if (spinsByItself) {
                dfill = 5 * 4 * dt
                rotation = (rotations + dfill / 4f) * 360
            }

            rotations += dfill / 4f
            rpmCounter.update(hitTime + passedTime, rotation)
            var percentfill = (abs(rotations) + fullRotations) / needRotations

            if (dfill != 0f) {
                updateSpinSampleFrequency(percentfill)
                spinnerSpinSample.play()
            } else {
                spinnerSpinSample.stopAll()
            }

            if (percentfill > 1 || clear) {
                percentfill = 1f

                if (!clear) {
                    showOnTop(piece.playCleared(animate = true))

                    clear = true

                    // rotations is intentionally NOT reset here. Resetting would shift the first bonus threshold from
                    // ceil(needRotations) to needRotations + 1, matching osu!stable but reducing the highest possible
                    // obtainable score and altering leaderboard balance.
                }

                if (abs(rotations) > 1) {
                    rotations -= 1 * sign(rotations)
                    showOnTop(piece.playBonus(bonusScoreCounter * 1000, animate = true))
                    judgements.onSpinnerBonus(spinHealth(bonus = true))
                    bonusScoreCounter++
                    spinnerBonusSample.play()
                }
            } else if (abs(rotations) > 1) {
                rotations -= 1 * sign(rotations)
                val replayObjectData = replayObjectData
                if (replayObjectData == null || replayObjectData.accuracy / 4 > fullRotations) {
                    fullRotations++
                    judgements.onSpinnerSpin(spinHealth(bonus = false))
                }
            }

            piece.update(rotation, min(1f, abs(percentfill)))

            oldMouse.set(currMouse)
        }

        if (passedTime >= duration) {
            removeFromScene()
        }
    }

    override fun playState(state: ArmedState, time: Float) {
        STATES.play(this, state, time)
    }

    override fun onFree(entry: HitObjectLifetimeEntry) {
        // Not judged, when a seek expires it.
        if (!isRemoved) {
            piece.end()
            isRemoved = true
        }

        context.pools.pieces.releaseRpmCounter(rpmCounter)
        stopLoopingSamples()
        releaseHitSamples(hitSamples)
        spinnerSpinSample.reset()
        spinnerBonusSample.reset()

        // The style given isn't the pool's: it's only taken out.
        if (style != null) {
            piece.removeSelf()
        }

        super.onFree(entry)
    }

    // Detached once it's judged.
    override fun hasFinalJudgement() = isRemoved

    override fun isJudged(): Boolean {
        // In remove spinner lock mode, the spinner is assumed to be judged to allow other objects to be judged while
        // the spinner is still active.
        return judgements.isRemoveSliderLock() || passedTime >= duration
    }

    // The health a spin gives, a bonus one or one before the spinner is cleared.
    private fun spinHealth(bonus: Boolean): Float {
        var rate = 0.375f
        if (context.healthDrain > 0) {
            rate = 1 + context.healthDrain / (if (bonus) 4f else 2f)
        }
        return rate * 0.01f * duration / needRotations
    }

    private fun applySeekRotations() {
        val totalRotations = 5f * passedTime
        val wholeRotations = totalRotations.toInt()

        if (clear) {
            // Already cleared (e.g. zero-duration spinner); all whole rotations are bonus.
            for (i in 0 until wholeRotations) {
                bonusScoreCounter++
                judgements.onSpinnerBonus(spinHealth(bonus = true))

            }

            rotations = totalRotations - wholeRotations
        } else {
            // ceil(needRotations) - 1 rotations are pre-clear; bonus rotations begin at ceil(needRotations) total.
            val preClear = min(wholeRotations, ceil(needRotations.toDouble()).toInt() - 1)

            for (i in 0 until preClear) {
                fullRotations++
                judgements.onSpinnerSpin(spinHealth(bonus = false))
            }

            if (totalRotations > needRotations) {
                clear = true
                val bonus = max(0, wholeRotations - ceil(needRotations.toDouble()).toInt() + 1)

                for (i in 0 until bonus) {
                    bonusScoreCounter++
                    judgements.onSpinnerBonus(spinHealth(bonus = true))

                }
            }

            rotations = totalRotations - wholeRotations
        }
    }

    private fun loadSequenceSamples() {
        val beatmapSpinner = hitObject

        val startTime = beatmapSpinner.startTime.toFloat()

        for (i in 0 until beatmapSpinner.auxiliarySamples.size) {
            if (spinnerSpinSample.isInitialized && spinnerBonusSample.isInitialized) {
                break
            }

            val auxiliarySample = beatmapSpinner.auxiliarySamples[i]
            val firstSample = auxiliarySample[0].second

            if (firstSample !is BankHitSampleInfo) {
                continue
            }

            if (firstSample.name == "spinnerbonus") {
                spinnerBonusSample.init(startTime, auxiliarySample)
            } else if (firstSample.name == "spinnerspin") {
                spinnerSpinSample.init(startTime, auxiliarySample)
            }
        }

        spinnerSpinSample.isLooping = true

        val volume = context.hitSoundVolume

        spinnerSpinSample.volume = volume
        spinnerBonusSample.volume = volume
    }

    private fun playAndFreeHitSamples(obtainedScore: Int) {
        if (obtainedScore > 0) {
            context.playHitSamples(hitSamples)
        }

        releaseHitSamples(hitSamples)
    }

    override fun stopLoopingSamples() {
        spinnerSpinSample.stopAll()
    }

    private fun updateSamples(dt: Float) {
        spinnerSpinSample.update(dt)
        spinnerBonusSample.update(dt)
    }

    private fun updateSpinSampleFrequency(progress: Float) {
        val applyTrackRate = context.samplesMatchPlaybackRate

        if (isSpinnerFrequencyModulate) {
            // Note that osu!stable sets the frequency directly at BassSoundProvider level.
            // This implementation tries to closely follow that behavior with the default frequency in mind.
            var frequency = min(100000f, 20000 + 40000 * progress) / MusicService.DEFAULT_FREQUENCY

            if (applyTrackRate) {
                frequency *= context.timing.speedMultiplier
            }

            spinnerSpinSample.frequency = frequency
        } else if (applyTrackRate) {
            spinnerSpinSample.frequency = context.timing.speedMultiplier
        } else {
            spinnerSpinSample.frequency = 1f
        }
    }

    private companion object {

        // What the spinner shows as it's judged: hit or missed, its piece ends the same.
        val STATES = timedStates<ArmedState, GameplaySpinner> {
            otherwise {
                piece.end()
                rpmCounter.detach()
            }
        }

        /**
         * Converts [radians] to degrees as `Math.toDegrees` does.
         */
        fun toDegrees(radians: Float) = (radians.toDouble() * (180.0 / PI)).toFloat()
    }
}
