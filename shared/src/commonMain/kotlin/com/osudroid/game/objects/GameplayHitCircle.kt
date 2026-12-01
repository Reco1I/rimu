package com.osudroid.game.objects

import com.osudroid.game.GameplayContext
import com.reco1l.verktex.ui.clearTransforms
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.osudroid.beatmaps.HitWindow
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.hitobjects.HitCircle
import com.osudroid.math.MathUtils
import com.osudroid.ui.v2.skin.MainCirclePiece
import com.osudroid.ui.v2.skin.SkinComponent
import com.reco1l.verktex.ui.transformsAt
import com.reco1l.verktex.ui.timedStates
import kotlin.math.abs
import kotlin.math.min
import ru.nsu.ccfit.zuev.osu.scoring.ResultType
import ru.nsu.ccfit.zuev.osu.scoring.Replay
import com.osudroid.ui.skinning.OsuSkin

/**
 * A hit circle. Each hit circle of a beatmap gets its own, which borrows its pieces from the [PiecePool].
 */
class GameplayHitCircle(
    context: GameplayContext,
    override val hitObject: HitCircle,
    id: Int,
    replayObjectData: Replay.ReplayObjectData?
) : GameObject(context, hitObject, id, replayObjectData) {

    private val comboColor = context.comboColorOf(hitObject)
    private val objectScale = hitObject.gameplayScale
    private val timePreempt = hitObject.timePreempt.toFloat() / 1000
    private val mehWindow = hitObject.hitWindow!!.mehWindow.toFloat() / 1000

    private var passedTime = -timePreempt
    private var hitOffset = mehWindow
    private var kiai = context.timing.isKiai && !OsuSkin.current.utils.disableKiai
    private var successfulHit = false
    private var isRemoved = false
    private val hitSamples = createHitSamples(hitObject.samples)

    // The texture of the judgement the game gave the circle, shown once it's removed. Null for none.
    private var judgement: String? = null

    /**
     * The circle piece that represents the circle body and overlay.
     */
    private val circlePiece = obtain(SkinComponent.HitCircle)

    private val approachCircle = obtainApproachCircle()

    init {
        setUpCircle()
        setUpApproachCircle()

        this += circlePiece
        this += approachCircle
        drawIn(context.playfield.approachCircles, approachCircle)
    }

    private fun setUpCircle() {
        val circle = hitObject

        circlePiece.setCircleColor(comboColor)
        circlePiece.scale = objectScale
        circlePiece.alpha = 0f
        circlePiece.setPosition(position.x, position.y)

        var comboNum = circle.indexInCurrentCombo + 1
        if (OsuSkin.current.utils.limitComboTextLength) {
            comboNum %= 10
        }

        circlePiece.setComboNumber(comboNum)
        circlePiece.showNumber()
        circlePiece.isVisible = appearance.isCircleVisible

        val fadeInDuration = circle.timeFadeIn.toFloat() / 1000f
        val fadeOutMultiplier = appearance.fadeOutDurationMultiplier

        circlePiece.transformsAt(hitTime - timePreempt) {
            fadeIn(fadeInDuration)

            if (fadeOutMultiplier != null) {
                then().fadeOut(timePreempt * fadeOutMultiplier)
            }
        }

        if (fadeOutMultiplier == null && circlePiece.isVisible) {
            val okWindow = circle.hitWindow!!.okWindow.toFloat() / 1000

            circlePiece.transformsAt(hitTime + okWindow) { fadeOut(mehWindow - okWindow) }
        }

        if (Settings[OsuSettings.DimHitObjects] && circlePiece.isVisible) {
            // Source: https://github.com/peppy/osu/blob/60271fb0f7e091afb754455f93180094c63fc3fb/osu.Game.Rulesets.Osu/Objects/Drawables/DrawableOsuHitObject.cs#L101
            val colorDim = 195f / 255f

            circlePiece.setColor(colorDim, colorDim, colorDim)
            circlePiece.transformsAt(hitTime - HitWindow.MISS_WINDOW.toFloat() / 1000) { colorTo(1f, 1f, 1f, 0.1f) }
        }
    }

    private fun setUpApproachCircle() {
        val circle = hitObject

        approachCircle.color = comboColor.rgb
        approachCircle.scale = objectScale * approachCircleStartScale
        approachCircle.alpha = 0f
        approachCircle.setPosition(position.x, position.y)
        approachCircle.isVisible = appearance.isApproachCircleVisible

        if (!approachCircle.isVisible) {
            return
        }

        val easing = appearance.approachEasing

        val fadeInDuration = circle.timeFadeIn.toFloat() / 1000f

        approachCircle.transformsAt(hitTime - timePreempt) {
            fadeTo(0.9f, min(fadeInDuration * 2, timePreempt))
                .scaleTo(objectScale, timePreempt, easing)
                .after { e -> e.alpha = 0f } }
    }

    private fun removeFromScene() {
        if (isRemoved) {
            return
        }
        isRemoved = true
        val judgement = judgement

        endLifetime(hitTime + hitOffset)

        releaseHitSamples(hitSamples)
        circlePiece.clearTransforms()
        approachCircle.clearTransforms()
        approachCircle.removeSelf()

        applyState(if (judgement != null && judgement != "hit0") ArmedState.Hit else ArmedState.Miss)

        if (judgement != null) {
            showJudgement(judgement, position.x, position.y, objectScale, comboColor)
        }
    }

    override fun playState(state: ArmedState, time: Float) {
        STATES.play(this, state, time)
    }

    private fun playHitSamples() {
        context.playHitSamples(hitSamples)
    }

    override fun updateJudgement(dt: Float) {
        if (isJudged()) {
            return
        }

        passedTime = timing.time - hitTime

        val mehWindow = hitObject.hitWindow!!.mehWindow / 1000

        // If we have clicked circle
        val replayObjectData = replayObjectData
        if (replayObjectData != null) {
            if (passedTime + dt / 2 > replayObjectData.accuracy / 1000f) {
                hitOffset = replayObjectData.accuracy / 1000f
                judgements.registerAccuracy(HitObjectType.Normal, hitOffset.toDouble())
                startHit = true
                successfulHit = abs(hitOffset).toDouble() <= mehWindow
                // Remove circle and register hit in update thread
                judgement = judgements.onCircleJudged(id, hitOffset, position, endsCombo, ResultType.fromId(replayObjectData.result))
                if (successfulHit && !judgements.isAfterSeek()) {
                    playHitSamples()
                }
                removeFromScene()
                return
            }
        } else if (judgements.isObjectHittable(this)) {
            val hittingCursor = getHittingCursor(hitObject, passedTime.toDouble())

            if (hittingCursor != null) {
                hitOffset = (hittingCursor.hitTime - hitObject.startTime).toFloat() / 1000
                judgements.registerAccuracy(HitObjectType.Normal, hitOffset.toDouble())
                startHit = true
                successfulHit = abs(hitOffset).toDouble() <= mehWindow
                // Remove circle and register hit in update thread
                judgement = judgements.onCircleJudged(id, hitOffset, position, endsCombo, null)
                if (successfulHit) {
                    playHitSamples()
                }
                removeFromScene()
                return
            }
        }

        if (circlePiece.isVisible) {
            if ((context.timing.isKiai && !OsuSkin.current.utils.disableKiai)) {
                kiai = true
                circlePiece.setCircleColor(KiaiColors.at(context, comboColor))
            } else if (kiai) {
                circlePiece.setCircleColor(comboColor)
                kiai = false
            }
        }

        // We are still at approach time. Let entity modifiers finish first.
        if (passedTime < 0) {
            return
        }

        approachCircle.clearTransforms()
        approachCircle.alpha = 1 - MathUtils.clamp(passedTime / 0.05f, 0f, 1f)

        // If passed too much time, counting it as miss
        if (passedTime > mehWindow) {
            startHit = true
            val forcedResult = replayObjectData?.let { ResultType.fromId(it.result) }

            judgements.registerAccuracy(HitObjectType.Normal, mehWindow + 1)
            judgement = judgements.onCircleJudged(id, 10f, position, false, forcedResult)
            removeFromScene()
        }
    }

    override fun onExpire() {
        releasePieces()
        removeSelf()

        releaseHitSamples(hitSamples)
    }

    override fun isJudged(): Boolean {
        return startHit
    }

    private companion object {

        // What the circle shows as it's judged, from the time it is.
        val STATES = timedStates<ArmedState, GameplayHitCircle> {
            this[ArmedState.Hit] = {
                if (areBurstsShown()) {
                    // The circle bursts itself.
                    circlePiece.setCircleColor(comboColor)
                    circlePiece.setColor(1f, 1f, 1f)
                    burst(circlePiece, objectScale)
                } else {
                    circlePiece.removeSelf()
                }
            }

            this[ArmedState.Miss] = { time ->
                if (!circlePiece.isVisible || circlePiece.alpha == 0f) {
                    circlePiece.removeSelf()
                } else {
                    circlePiece.transformsAt(time) { fadeOut(0.1f) }
                }
            }
        }
    }
}
