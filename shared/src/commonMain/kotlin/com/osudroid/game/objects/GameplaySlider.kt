package com.osudroid.game.objects

import com.osudroid.game.GameplayContext
import com.reco1l.verktex.ui.clearTransforms

import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.osudroid.beatmaps.HitWindow
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.hitobjects.BankHitSampleInfo
import com.osudroid.beatmaps.hitobjects.Slider
import com.osudroid.beatmaps.hitobjects.sliderobject.SliderTick
import com.osudroid.game.CursorEvent
import com.osudroid.game.GameplayHitSampleInfo
import com.osudroid.game.GameplaySequenceHitSampleInfo
import com.osudroid.game.Playfield
import com.osudroid.game.SliderPath
import com.osudroid.game.rules.HitJudging
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.reco1l.verktex.math.Path
import com.reco1l.verktex.ui.shape.PathShape
import com.osudroid.math.MathUtils
import com.osudroid.math.Precision
import com.osudroid.math.Vector2
import com.osudroid.ui.v2.skin.FollowCirclePiece
import com.osudroid.ui.v2.skin.MainCirclePiece
import com.osudroid.ui.v2.skin.SkinComponent
import com.osudroid.ui.v2.skin.SliderBodyStyle
import com.osudroid.ui.v2.skin.SliderBallPiece
import com.osudroid.ui.v2.game.SliderTickContainer
import com.osudroid.ui.v2.game.GameplaySliderTick
import com.osudroid.utils.BitSet
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.transformsAt
import com.reco1l.verktex.ui.transformsNow
import com.reco1l.verktex.ui.timedStates
import com.reco1l.verktex.ui.container.Container
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import ru.nsu.ccfit.zuev.osu.Utils
import ru.nsu.ccfit.zuev.osu.scoring.ResultType
import com.osudroid.ui.skinning.OsuSkin

/**
 * A slider, pooled: it's applied to the entry of each slider it shows, and borrows its pieces from the [PiecePool]
 * while it does.
 */
class GameplaySlider(context: GameplayContext) : GameObject(context) {

    override val hitObject: Slider
        get() = slider

    private lateinit var slider: Slider

    /**
     * The path of the slider, which the ball follows.
     */
    private lateinit var path: SliderPath

    private var objectScale = 1f
    private var hitWindow: HitWindow? = null
    private var timePreempt = 0f
    private var duration = 0.0
    private var spanDuration = 0.0
    private var isSliderBallFlip = false
    private var comboColor = Color4(1f, 1f, 1f, 1f)

    private var elapsedSpanTime = 0.0
    private var completedSpanCount = 0
    private var reverse = false
    private var shouldSnakeOut = false

    private val nestedHitSamples = ArrayList<ArrayList<GameplayHitSampleInfo>>()
    private val sliderSlideSample = GameplaySequenceHitSampleInfo()
    private val sliderWhistleSample = GameplaySequenceHitSampleInfo()

    private var headWasHit = false
    private var currentNestedObjectIndex = 0
    private var ticksGot = 0
    private var currentTickSpriteIndex = 0

    private var trackingCursorId = -1
    private var isTracking = false
    private var spanStarted = false

    // Temporarily used Vector2 to avoid allocations
    private val tmpPoint = Vector2(0f)
    private val tmpTargetPoint = Vector2(0f)
    private var ballAngle = 0f

    private var kiai = false
    private var circleColor = comboColor
    private var bodyColor = comboColor

    //for replay
    private var firstHitAccuracy = 0
    private val tickSet = BitSet()
    private var replayTickIndex = 0

    /**
     * The path the body of the slider is drawn along.
     */
    private lateinit var superPath: Path
    private var superPathMaxLength = 0f
    private var preStageFinish = false
    private var lastSnakeInLength = Float.NaN
    private var lastSnakeOutStartLength = Float.NaN
    private var lastSnakeOutEndLength = Float.NaN

    /**
     * The absolute slider's path end position.
     * This already takes into account the absolute object's position.
     */
    private val pathEndPosition = Vector2(0f)

    /**
     * Whether the slider has ended (and all its spans).
     */
    private var isOver = false

    /**
     * Whether the cursor is in the slider's radius.
     */
    private var isInRadius = false

    // Whether the slider was taken out of the playfield as it was judged.
    private var isRemoved = false

    /**
     * The start circle piece of the slider.
     */
    private lateinit var headCirclePiece: MainCirclePiece

    /**
     * The end circle piece of the slider.
     */
    private lateinit var tailCirclePiece: MainCirclePiece

    private lateinit var approachCircle: Component
    private lateinit var startArrow: Component
    private lateinit var endArrow: Component

    /**
     * The slider ball.
     */
    private lateinit var ball: SliderBallPiece
    private lateinit var followCircle: FollowCirclePiece
    private lateinit var sliderBodyStyle: SliderBodyStyle
    private lateinit var sliderBody: PathShape

    // The bursts of the head and the end, which stay shown for the repeats. A head bursts without its number. The
    // pieces are the heads', which can have been shown as ends.
    private lateinit var headBurst: MainCirclePiece
    private lateinit var tailBurst: MainCirclePiece

    /**
     * The slider tick container.
     */
    private val tickContainer = SliderTickContainer(context.pools.sliderTicks)

    override fun onApply(entry: HitObjectLifetimeEntry) {
        entry as SliderLifetimeEntry
        slider = entry.hitObject as Slider
        path = entry.path
        superPath = entry.renderPath
        super.onApply(entry)

        val slider = slider
        objectScale = slider.gameplayScale
        hitWindow = slider.head.hitWindow
        timePreempt = slider.timePreempt.toFloat() / 1000
        duration = slider.duration / 1000
        spanDuration = slider.spanDuration / 1000
        isSliderBallFlip = OsuSkin.current.slider.ballFlip
        comboColor = context.comboColorOf(slider)

        elapsedSpanTime = -timePreempt.toDouble()
        completedSpanCount = 0
        reverse = false
        shouldSnakeOut = false

        headWasHit = false
        currentNestedObjectIndex = 0
        ticksGot = 0
        currentTickSpriteIndex = 0

        trackingCursorId = -1
        isTracking = false
        spanStarted = false
        ballAngle = 0f

        kiai = context.timing.isKiai && !OsuSkin.current.utils.disableKiai
        circleColor = comboColor
        bodyColor = if (OsuSkin.current.slider.followComboColor) comboColor else OsuSkin.current.slider.bodyColor ?: comboColor

        firstHitAccuracy = 0
        tickSet.clear()
        replayTickIndex = 0

        superPathMaxLength = 0f
        preStageFinish = false
        lastSnakeInLength = Float.NaN
        lastSnakeOutStartLength = Float.NaN
        lastSnakeOutEndLength = Float.NaN
        pathEndPosition.set(0f, 0f)

        isOver = false
        isInRadius = false
        isRemoved = false

        headCirclePiece = obtain(SkinComponent.SliderHeadCircle)
        tailCirclePiece = obtain(SkinComponent.SliderTailCircle)
        approachCircle = obtainApproachCircle()
        startArrow = obtain(SkinComponent.ReverseArrow)
        endArrow = obtain(SkinComponent.ReverseArrow)
        ball = obtain(SkinComponent.SliderBall)
        followCircle = obtain(SkinComponent.FollowCircle)
        sliderBodyStyle = obtain(SkinComponent.SliderBody)
        sliderBody = context.pools.pieces.obtainSliderBody()
        headBurst = obtain(SkinComponent.SliderHeadCircle).apply {
            showAsSliderEnd(false)
            hideNumber()
        }
        tailBurst = obtain(SkinComponent.SliderTailCircle)

        loadHitSamples()

        setUpHead(appearance.isCircleVisible)
        setUpTail(appearance.isCircleVisible)
        setUpApproachCircle()
        setUpBody()
    }

    private fun setUpHead(isVisible: Boolean) {
        headCirclePiece.showAsSliderEnd(false)
        headCirclePiece.showNumber()
        headCirclePiece.scale = objectScale
        headCirclePiece.setCircleColor(comboColor)
        headCirclePiece.alpha = 0f
        headCirclePiece.setPosition(position.x, position.y)
        var comboNum = hitObject.indexInCurrentCombo + 1
        if (OsuSkin.current.utils.limitComboTextLength) {
            comboNum %= 10
        }
        headCirclePiece.setComboNumber(comboNum)
        headCirclePiece.isVisible = isVisible

        add(0, headCirclePiece)
    }

    // The end circle and the repeat arrows.
    private fun setUpTail(isVisible: Boolean) {
        val initialModifierTime = hitTime - timePreempt

        getPositionAt(1f, false, false)
        pathEndPosition.set(tmpPoint.x, tmpPoint.y)

        val initialTailColor = context.comboColorOverrideAt(hitObject.startTime + hitObject.spanDuration) ?: comboColor

        tailCirclePiece.scale = objectScale
        tailCirclePiece.setCircleColor(initialTailColor)
        tailCirclePiece.alpha = 0f
        tailCirclePiece.isVisible = isVisible

        // Repeat arrow at start
        val spanCount = hitObject.spanCount
        if (spanCount > 2) {
            startArrow.alpha = 0f
            startArrow.scale = objectScale
            startArrow.setPosition(position.x, position.y)

            getPositionAt(0f, true, false)
            startArrow.rotationZ = ballAngle

            add(0, startArrow)
        }

        // When snaking in is enabled, the first repeat or tail needs to be delayed until the snaking completes.
        val fadeInDelay = if (Settings[OsuSettings.SnakingInSliders]) timePreempt / 3 else 0f
        val headFadeIn = hitObject.head.timeFadeIn.toFloat() / 1000

        // Repeat arrow at end
        if (spanCount > 1) {
            endArrow.alpha = 0f
            endArrow.scale = objectScale

            if (Settings[OsuSettings.SnakingInSliders]) {
                getPositionAt(0f, false, true)

                tailCirclePiece.setPosition(position.x, position.y)
                endArrow.setPosition(position.x, position.y)
            } else {
                getPositionAt(1f, false, true)

                tailCirclePiece.setPosition(pathEndPosition.x, pathEndPosition.y)
                endArrow.setPosition(pathEndPosition.x, pathEndPosition.y)
            }

            add(0, endArrow)

            // We can use headFadeIn here since the tail's fade in time is the same as the head.
            endArrow.transformsAt(initialModifierTime) {
                delay(fadeInDelay)
                    .fadeIn(headFadeIn) }
        }

        add(0, tailCirclePiece)

        choreographHead(fadesOutWhenMissed = true)

        val fadeOutMultiplier = appearance.fadeOutDurationMultiplier

        if (fadeOutMultiplier != null) {
            val fadeOutDuration = timePreempt * fadeOutMultiplier
            val finalTailAlpha = (headFadeIn - fadeInDelay) / headFadeIn

            tailCirclePiece.transformsAt(initialModifierTime) {
                delay(fadeInDelay)
                    .fadeTo(finalTailAlpha, headFadeIn - fadeInDelay)
                    .then()
                    .fadeOut(fadeOutDuration) }
        } else {
            tailCirclePiece.transformsAt(initialModifierTime) {
                delay(fadeInDelay)
                    .fadeIn(headFadeIn) }
        }
    }

    private fun setUpApproachCircle() {
        approachCircle.color = comboColor.rgb
        approachCircle.scale = objectScale * approachCircleStartScale
        approachCircle.alpha = 0f
        approachCircle.setPosition(position.x, position.y)
        approachCircle.isVisible = appearance.isApproachCircleVisible

        this += approachCircle
        drawIn(context.playfield.approachCircles, approachCircle)

        if (!approachCircle.isVisible) {
            return
        }

        val easing = appearance.approachEasing
        val headFadeIn = hitObject.head.timeFadeIn.toFloat() / 1000

        approachCircle.transformsAt(hitTime - timePreempt) {
            fadeTo(0.9f, min(headFadeIn * 2, timePreempt))
                .scaleTo(objectScale, timePreempt, easing)
                .after { e -> e.alpha = 0f } }
    }

    // The track and its ticks.
    private fun setUpBody() {
        // The widths of the skin are in osu!pixels, scaled as the objects are.
        sliderBody.path = superPath
        sliderBody.setPosition(position.x, position.y)
        sliderBodyStyle.apply(sliderBody, bodyColor, context.sliderBorderColor, objectScale)
        sliderBody.startLength = 0f
        sliderBody.endLength = if (Settings[OsuSettings.SnakingInSliders]) 0f else Float.MAX_VALUE
        sliderBody.alpha = 0f

        superPathMaxLength = sliderBody.length

        // Without its circles, only the border of the body is drawn.
        if (!appearance.isCircleVisible) {
            sliderBody.bodyColor = Color4(0f, 0f, 0f, 0f)
            sliderBody.bodyCenterColor = null
        }

        add(0, tickContainer)
        add(0, sliderBody)

        // Ticks are scaled as the objects are, as osu!lazer's and osu!stable's.
        tickContainer.init(hitObject, objectScale, appearance.fadesOut)

        if (Settings[OsuSettings.DimHitObjects]) {
            applyDim(tailCirclePiece)
            applyDim(endArrow)
            applyDim(sliderBody)
        }

        sliderBody.transformsAt(hitTime - timePreempt) {
            val fadeInDuration = hitObject.timeFadeIn.toFloat() / 1000
            fadeInFrom(0f, fadeInDuration)

            if (appearance.fadesOut) {
                // New duration from completed fade in to end (before fading out)
                val fadeOutDuration = duration.toFloat() + timePreempt - fadeInDuration

                then().fadeOut(fadeOutDuration, Easing.OutQuad)
            }
        }
    }

    private fun getPositionAt(percentage: Float, updateBallAngle: Boolean, updateEndArrowRotation: Boolean): Vector2 {
        val index = path.positionAt(tmpPoint, percentage)
        tmpPoint.set(tmpPoint.x + position.x, tmpPoint.y + position.y)

        if (path.anchorCount < 2) {
            return tmpPoint
        }

        if (updateBallAngle || updateEndArrowRotation) {
            // Ball rotation depends on the movement direction (reverse or forward).
            // End arrows always point backward (towards the slider body) relative to the tip.
            var direction = if (updateBallAngle) (if (reverse) -1 else 1) else -1

            // Search forward from the current segment index, or backward from the previous one.
            var searchStart = if (direction > 0) index else index - 1

            var found = findRotationTarget(searchStart, direction, tmpPoint, tmpTargetPoint)

            if (!found) {
                // If we reached the end of the path in the intended direction without finding a valid point
                // (e.g., at 0% or 100% progress), search in the opposite direction.
                direction = -direction
                searchStart = if (direction > 0) index else index - 1
                found = findRotationTarget(searchStart, direction, tmpPoint, tmpTargetPoint)

                if (found) {
                    // Reflect the target point across the current position to maintain the original intended direction.
                    tmpTargetPoint.set(tmpPoint.x * 2 - tmpTargetPoint.x, tmpPoint.y * 2 - tmpTargetPoint.y)
                }
            }

            if (found) {
                val aimRotation = toDegrees(Utils.direction(tmpPoint.x, tmpPoint.y, tmpTargetPoint.x, tmpTargetPoint.y))

                if (updateBallAngle) {
                    ballAngle = wrapRotation(aimRotation, ballAngle)
                } else {
                    endArrow.rotationZ = wrapRotation(aimRotation, endArrow.rotationZ)
                }
            }
        }

        return tmpPoint
    }

    /**
     * Searches for the nearest point on the path that is spatially distinct from the current position.
     * This ensures a stable direction vector even when the path contains duplicate points.
     */
    private fun findRotationTarget(startIndex: Int, direction: Int, currentPos: Vector2, outTarget: Vector2): Boolean {
        var i = startIndex
        while (i >= 0 && i < path.anchorCount) {
            val xi = path.getX(i) + position.x
            val yi = path.getY(i) + position.y

            if (!Precision.almostEquals(currentPos.x, xi) || !Precision.almostEquals(currentPos.y, yi)) {
                outTarget.set(xi, yi)
                return true
            }
            i += direction
        }
        return false
    }

    /**
     * Wraps the target rotation so that it takes the shortest path (<= 180 degrees) from the current rotation.
     * Prevents visual glitches where sprites might spin 360 degrees when crossing the 180/-180 degree boundary.
     */
    private fun wrapRotation(rotation: Float, currentRotation: Float): Float {
        var rotation = rotation
        while (abs(rotation - currentRotation) > 180) {
            rotation += if (rotation < currentRotation) 360 else -360
        }

        return rotation
    }

    /**
     * Gives the judgement of the head, a repeat or a tick of the slider to the game, and shows it.
     */
    private fun judgePart(part: SliderPart, isHit: Boolean, at: Vector2) {
        val judgement = judgements.onSliderPartJudged(id, part, isHit, at)

        showSliderJudgement(judgement, at, if (isHit && part == SliderPart.Head) headBurst else null)
    }

    /**
     * Gives the judgement of the whole slider to the game as its end is reached, and shows it.
     */
    private fun judgeSlider(score: Int, at: Vector2, isTracked: Boolean) {
        val result = JudgementResult.fromScore(score)
        val judgement = judgements.onSliderJudged(id, result, at, endsCombo, isTracked)

        showSliderJudgement(judgement, at, if (isTracked && result != JudgementResult.Miss) tailBurst else null)
    }

    // Shows the judgement of a part of the slider at [at], with the piece bursting there when it's given. The head and
    // the end are in the combo colour, as they're shown, whatever colour the skin gives the body (a skin's
    // SliderTrackOverride, e.g. black).
    private fun showSliderJudgement(judgement: String?, at: Vector2, burstPiece: MainCirclePiece?) {

        if (burstPiece != null && areBurstsShown()) {
            burstPiece.setPosition(at.x, at.y)
            burstPiece.setCircleColor(circleColor)
            burst(burstPiece, objectScale)
        }

        if (judgement != null) {
            showJudgement(judgement, at.x, at.y, objectScale, circleColor)
        }
    }

    private fun burstReverseArrow(at: Vector2, rotation: Float) {
        val arrow = obtain(SkinComponent.ReverseArrow)

        arrow.setPosition(at.x, at.y)
        arrow.rotationZ = rotation
        burst(arrow, objectScale)
    }

    private fun removeFromScene(state: ArmedState) {
        if (isRemoved) {
            return
        }

        isRemoved = true

        val modifierStartTime = hitTime +
            max(duration, (if (headWasHit) firstHitAccuracy.toDouble() else hitWindow!!.mehWindow) / 1000.0).toFloat()

        endLifetime(modifierStartTime)
        applyState(state, modifierStartTime)

        stopSlidingSamples()

        for (i in 0 until nestedHitSamples.size) {
            releaseHitSamples(nestedHitSamples[i])
        }
    }

    override fun onFree(entry: HitObjectLifetimeEntry) {
        context.pools.pieces.releaseSliderBody(sliderBody)
        tickContainer.removeSelf()

        // removeFromScene() stops looping sounds and releases hit samples, but during a seek, the slider is freed
        // without removeFromScene(): looping sounds would keep playing after a seek.
        stopLoopingSamples()

        for (i in 0 until nestedHitSamples.size) {
            releaseHitSamples(nestedHitSamples[i])
        }
        nestedHitSamples.clear()
        sliderSlideSample.reset()
        sliderWhistleSample.reset()

        super.onFree(entry)
    }

    private fun onSpanFinish() {
        val hitWindow = hitWindow ?: return
        val beatmapSlider = hitObject

        ++completedSpanCount

        val totalSpanCount = beatmapSlider.spanCount
        val remainingSpans = totalSpanCount - completedSpanCount
        val stillHasSpan = remainingSpans > 0
        val isTracking = isTracking()

        // If slider was in reverse mode, we should swap start and end points
        val spanEndJudgementPosition = if (reverse) position else pathEndPosition

        // Do not judge slider repeats if the slider head has not been hit.
        if (startHit) {
            if (isTracking) {
                playCurrentNestedObjectHitSound()
                ticksGot++
                tickSet.set(replayTickIndex++, true)
            } else {
                tickSet.set(replayTickIndex++, false)
            }

            if (stillHasSpan) {
                judgePart(SliderPart.Repeat, isTracking, spanEndJudgementPosition)
            }

            updateSlidingSamplesVolume()
            currentNestedObjectIndex++
        }

        // If slider has more spans
        if (stillHasSpan) {
            reverse = !reverse
            elapsedSpanTime -= spanDuration

            if (isSliderBallFlip) {
                ball.setFlipped(reverse)
            }

            // Restore ticks
            tickContainer.onNewSpan(completedSpanCount)
            currentTickSpriteIndex = if (reverse) tickContainer.childCount - 1 else 0

            // Setting visibility of repeat arrows
            if (reverse) {
                if (remainingSpans <= 2) {
                    endArrow.transformsNow { fadeOut() }
                    tailCirclePiece.transformsNow { fadeOut() }
                } else {
                    context.comboColorOverrideAt(beatmapSlider.nestedHitObjects[currentNestedObjectIndex].startTime)
                        ?.let { tailCirclePiece.color = it.rgb }
                }
            } else if (remainingSpans <= 2 && startHit) {
                startArrow.transformsNow { fadeOut() }
                headCirclePiece.transformsNow { fadeOut() }
            } else {
                context.comboColorOverrideAt(beatmapSlider.nestedHitObjects[currentNestedObjectIndex].startTime)
                    ?.let { headCirclePiece.setCircleColor(it) }
            }

            if (areBurstsShown()) {
                burstReverseArrow(spanEndJudgementPosition, if (reverse) endArrow.rotationZ else startArrow.rotationZ)
            }

            if (elapsedSpanTime >= spanDuration) {
                // This condition can happen under low frame rate and/or short span duration, which will cause all
                // slider tick judgements in this span to be skipped. Ensure that all slider ticks in the current
                // span has been judged before proceeding to the next span.
                judgeSliderTicks()
                updateSlidingSamplesVolume()

                onSpanFinish()
            }

            return
        }
        isOver = true

        if (!startHit) {
            // Slider head was never hit - miss the entire slider before the end.
            onSliderHeadHit(getLateHitOffset())
        }

        // Calculating score
        var score = 0
        val replayObjectData = replayObjectData

        if (replayObjectData == null) {
            // The head, as the mods can count it: in milliseconds, as it's recorded.
            val headAccuracy = abs(firstHitAccuracy).toDouble()
            val headResult = when {
                headAccuracy <= hitWindow.greatWindow -> JudgementResult.Great
                headAccuracy <= hitWindow.okWindow -> JudgementResult.Ok
                headAccuracy <= hitWindow.mehWindow -> JudgementResult.Meh
                else -> JudgementResult.Miss
            }

            val result = HitJudging.judgeSlider(ticksGot, beatmapSlider.nestedHitObjects.size)
            score = context.applyToSliderResult(result, headResult).score
        } else if (replayObjectData.result == ResultType.HIT300.id) {
            score = 300
        } else if (replayObjectData.result == ResultType.HIT100.id) {
            score = 100
        } else if (replayObjectData.result == ResultType.HIT50.id) {
            score = 50
        }

        // In replays older than version 6, slider ends always give combo even when not being tracked.
        val awardCombo = isTracking || (replayObjectData != null && context.replayVersion < 6)

        judgeSlider(score, spanEndJudgementPosition, awardCombo)

        judgements.onSliderEnd(id, firstHitAccuracy, tickSet)

        removeFromScene(if (score > 0) ArmedState.Hit else ArmedState.Miss)
    }

    private fun updateTracking(position: Vector2) {

        if (!startHit) {
            // Do not allow tracking to happen when the slider head is not yet judged.
            isTracking = false
            trackingCursorId = -1
            return
        }

        if (replayObjectData != null) {
            trackingCursorId = 0
            isTracking = true
        } else {
            if (trackingCursorId != -1) {
                // If the slider is being tracked, we only want to check if the tracking cursor is still tracking it.
                val trackingCursor = context.cursor(trackingCursorId)
                val latestEvent = trackingCursor.latestEvent

                if (latestEvent != null && !latestEvent.isActionUp) {
                    isTracking = isCursorTracking(position, latestEvent)
                } else {
                    trackingCursorId = -1
                    isTracking = false
                }
            }

            if (trackingCursorId == -1) {
                // Check if any cursor is tracking the slider.
                for (i in 0 until context.cursors.size) {
                    val cursor = context.cursor(i)
                    val latestEvent = cursor.latestEvent

                    if (latestEvent != null && isCursorTracking(position, latestEvent)) {
                        trackingCursorId = i
                        isTracking = true
                        break
                    }
                }
            }
        }

        updateFollowCircleTrackingState()
    }

    private fun isCursorTracking(trackingPosition: Vector2, cursorEvent: CursorEvent): Boolean {
        if (cursorEvent.isActionUp) {
            return false
        }

        // The aim is automated: wherever the cursor is, it follows.
        if (context.aimAutomation != null) {
            return true
        }

        val trackingDistanceThresholdSquared = getTrackingDistanceThresholdSquared(isTracking())
        return Utils.squaredDistance(trackingPosition, cursorEvent.playfieldPosition) <= trackingDistanceThresholdSquared
    }

    private fun isTracking(): Boolean {
        val replayObjectData = replayObjectData
        return isTracking && replayObjectData == null ||
            replayObjectData != null && replayObjectData.tickSet!![replayTickIndex]
    }

    private fun updateFollowCircleTrackingState() {
        val scale = hitObject.gameplayScale
        val isTracking = isTracking()

        if (isTracking && !isInRadius) {
            playSlidingSamples()

            if (Settings[OsuSettings.AnimateFollowCircle]) {
                followCircle.playTrackingStart(scale, max(0.0, duration - elapsedSpanTime).toFloat())
            } else {
                followCircle.alpha = 1f
            }
        } else if (!isTracking && isInRadius) {
            stopSlidingSamples()

            if (Settings[OsuSettings.AnimateFollowCircle]) {
                followCircle.playTrackingEnd(scale)
            } else {
                followCircle.alpha = 0f
            }
        }

        isInRadius = isTracking
    }

    override fun updateJudgement(dt: Float) {
        if (isRemoved) {
            return
        }

        val beatmapSlider = hitObject

        elapsedSpanTime = timing.time - hitTime - completedSpanCount * spanDuration

        val elapsedTime = completedSpanCount * spanDuration + elapsedSpanTime

        pulseReverseArrows(timing.time, beatmapSlider.gameplayScale)

        // If the slider head is not judged yet
        if (!startHit) {
            val replayObjectData = replayObjectData
            if (replayObjectData == null) {
                if (elapsedTime <= getLateHitThreshold()) {
                    if (judgements.isObjectHittable(this)) {
                        val hittingCursor = getHittingCursor(beatmapSlider.head, elapsedTime)

                        if (hittingCursor != null) {
                            onSliderHeadHit((hittingCursor.hitTime - beatmapSlider.startTime) / 1000)
                        }
                    }
                } else {
                    // If it's too late, mark this hit missing.
                    onSliderHeadHit(getLateHitOffset())
                }
            } else {
                val accuracy = replayObjectData.accuracy / 1000.0

                if (elapsedTime + dt / 2 > accuracy) {
                    onSliderHeadHit(accuracy)
                }
            }
        }

        if (headCirclePiece.isVisible) {
            if ((context.timing.isKiai && !OsuSkin.current.utils.disableKiai)) {
                kiai = true
                headCirclePiece.setCircleColor(KiaiColors.at(context, circleColor))
            } else if (kiai) {
                headCirclePiece.setCircleColor(circleColor)
                kiai = false
            }
        }

        if (elapsedSpanTime < 0) // we at approach time
        {
            if (startHit) {
                // Hide the approach circle if the slider is already hit.
                approachCircle.clearTransforms()
                approachCircle.alpha = 0f
            }

            if (Settings[OsuSettings.SnakingInSliders]) {
                val percentage = MathUtils.clamp((timePreempt + elapsedSpanTime).toFloat() / (timePreempt / 3), 0f, 1f)

                if (percentage < 1) {
                    applySnakeBodyLength(false, superPathMaxLength * percentage, false)

                    val position = getPositionAt(percentage, false, true)

                    tailCirclePiece.setPosition(position.x, position.y)
                    endArrow.setPosition(position.x, position.y)
                } else {
                    if (!preStageFinish) {
                        applySnakeBodyLength(false, superPathMaxLength, true)
                        preStageFinish = true
                    }

                    getPositionAt(1f, false, true)

                    tailCirclePiece.setPosition(pathEndPosition.x, pathEndPosition.y)
                    endArrow.setPosition(pathEndPosition.x, pathEndPosition.y)
                }
            }
            return
        }

        // If we entered this phase without going through the approach phase (e.g., after a seek), the snake-in
        // animation may not have completed yet. Force the body to its full length here.
        if (!preStageFinish && Settings[OsuSettings.SnakingInSliders]) {
            applySnakeBodyLength(false, superPathMaxLength, true)
            preStageFinish = true
        }

        sliderSlideSample.update(dt)
        sliderWhistleSample.update(dt)

        val scale = beatmapSlider.gameplayScale

        if (!spanStarted) {
            spanStarted = true

            // The frames follow the distance in the pixels of osu!droid's 1280x720 screen, whatever the window's.
            val screenScale = scale / Playfield.SCREEN_PIXEL
            ball.setSpeed(beatmapSlider.velocity.toFloat() * Slider.BASE_SCORING_DISTANCE * screenScale)
            ball.scale = scale
            ball.setFlipped(false)
            ball.alpha = 1f

            followCircle.alpha = 0f
            if (!Settings[OsuSettings.AnimateFollowCircle]) {
                followCircle.scale = scale
            }

            // isInRadius may already be true if the slider head was hit during the approach phase,
            // before this block ran. Reset it so updateFollowCircleTrackingState correctly enters
            // the "tracking starts" branch and makes the follow circle visible.
            isInRadius = false

            ball.setComboColor(circleColor)
            followCircle.setComboColor(circleColor)

            // Above the bodies of every object, as the approach circles.
            for (piece in arrayOf(ball, followCircle)) {
                this += piece
                drawIn(context.playfield.approachCircles, piece)
            }

        }

        approachCircle.clearTransforms()

        if (startHit) {
            approachCircle.alpha = 0f
        } else {
            approachCircle.alpha = 1 - MathUtils.clamp(elapsedTime.toFloat() / 0.05f, 0f, 1f)
        }

        val percentage = MathUtils.clamp((elapsedSpanTime / spanDuration).toFloat(), 0f, 1f)
        val bodyProgress = if (reverse) 1 - percentage else percentage

        if (shouldSnakeOut && Settings[OsuSettings.SnakingOutSliders] && completedSpanCount == beatmapSlider.spanCount - 1) {
            val length = bodyProgress * superPathMaxLength

            // In reverse, the snaking out animation starts from the end node.
            applySnakeBodyLength(!reverse, length, false)
        }

        // Ball position
        val ballPos = getPositionAt(bodyProgress, true, false)
        updateTracking(ballPos)
        judgements.onTrackingSliders(isTracking())

        judgeSliderTicks()
        updateSlidingSamplesVolume()

        // Setting position of ball and follow circle
        followCircle.setPosition(ballPos.x, ballPos.y)
        ball.setPosition(ballPos.x, ballPos.y)
        ball.setBallRotation(ballAngle)


        // If we got 100% time, finishing slider
        if (percentage >= 1) {
            onSpanFinish()
        }
    }

    override fun playState(state: ArmedState, time: Float) {
        STATES.play(this, state, time)
    }

    override fun isJudged(): Boolean {
        return if (judgements.isRemoveSliderLock()) startHit else isOver
    }

    override fun hasFinalJudgement() = isOver

    private fun getTrackingDistanceThresholdSquared(isTracking: Boolean): Float {
        val radius = hitObject.gameplayRadius.toFloat()
        var distanceThresholdSquared = radius * radius

        if (isTracking) {
            // Multiply by 4 as the follow circle radius is 2 times larger than the object radius.
            distanceThresholdSquared *= 4f
        }

        return distanceThresholdSquared
    }

    private fun onSliderHeadHit(hitOffset: Double) {
        // Reference: https://github.com/ppy/osu/blob/bca42e9d24f1b8e433f63db8dbf5d36d8b811b36/osu.Game.Rulesets.Osu/Objects/Drawables/SliderInputManager.cs#L78
        // The reference does not fully represent the cases below as they are mixed with replay handling.
        val hitWindow = hitWindow
        if (startHit || hitWindow == null) {
            return
        }

        val beatmapSlider = hitObject
        val replayObjectData = replayObjectData

        startHit = true

        // Override hit offset with replay data when available.
        firstHitAccuracy = replayObjectData?.accuracy?.toInt() ?: (hitOffset * 1000).toInt()
        val mehWindow = hitWindow.mehWindow / 1000

        if (replayObjectData == null || context.replayVersion >= 6 || mehWindow <= duration) {
            judgements.registerAccuracy(HitObjectType.Slider, hitOffset)
            headWasHit = -mehWindow <= hitOffset && hitOffset <= getLateHitThreshold()

            if (headWasHit) {
                if (!judgements.isAfterSeek()) {
                    playCurrentNestedObjectHitSound()
                }
                ticksGot++
                shouldSnakeOut = true
                judgePart(SliderPart.Head, true, position)
            } else {
                judgePart(SliderPart.Head, false, position)
            }
        } else if (hitOffset <= duration) {
            // In replays older than version 6, when the 50 hit window is longer than the duration of the slider,
            // the slider head is considered to *not* exist if it was not hit until the slider is over.
            // It is a very weird behavior, but that's what it actually was...
            judgements.registerAccuracy(HitObjectType.Slider, hitOffset)
            headWasHit = true
            if (!judgements.isAfterSeek()) {
                playCurrentNestedObjectHitSound()
            }
            ticksGot++
            shouldSnakeOut = true
            judgePart(SliderPart.Head, true, position)
        }

        updateSlidingSamplesVolume()
        currentNestedObjectIndex++

        // When the head is hit late:
        // - If the cursor has at all times been within range of the expanded follow area, hit all nested objects that have been passed through.
        // - If the cursor has at some point left the expanded follow area, miss those nested objects instead.

        // Get current ball position.
        val progress = MathUtils.clamp(elapsedSpanTime / spanDuration, 0.0, 1.0).toFloat()
        val ballPos = getPositionAt(if (reverse) 1 - progress else progress, false, false)

        val distanceTrackingThresholdSquared = getTrackingDistanceThresholdSquared(true)

        // Check whether the cursor is within the follow area.
        updateTracking(ballPos)

        val currentTime = getGameplayPassedTimeMilliseconds()
        var allTicksInRange = false

        val nestedObjects = beatmapSlider.nestedHitObjects

        // Replays force their hit results per nested object, so we do not need to check for tracking here.
        if (isTracking() && replayObjectData == null) {
            allTicksInRange = true

            // Do not judge the slider end as it will be judged in onSpanFinish.
            for (i in 1 until nestedObjects.size - 1) {
                val nestedObject = nestedObjects[i]

                // Stop the process when a nested object that can't be hit before the current time is reached.
                if (nestedObject.startTime > currentTime) {
                    break
                }

                // When the first nested object that is further outside the follow area is reached,
                // forcefully miss all other nested objects that would otherwise be valid to be hit.
                // This covers a case of a slider overlapping itself that requires tracking to a tick on an outer edge.
                val nestedPosition = nestedObject.gameplayStackedPosition
                val distanceSquared = Utils.squaredDistance(nestedPosition.x, nestedPosition.y, ballPos.x, ballPos.y)

                if (distanceSquared > distanceTrackingThresholdSquared) {
                    allTicksInRange = false
                    break
                }
            }
        }

        // Reset span count completion counter to properly account for judged nested objects.
        completedSpanCount = 0

        // Do not judge the slider end as it will be judged in onSpanFinish.
        for (i in 1 until nestedObjects.size - 1) {
            val nestedObject = nestedObjects[i]

            // Stop the process when a nested object that can't be hit before the current time is reached.
            if (nestedObject.startTime > currentTime) {
                break
            }

            val nestedPosition = nestedObject.gameplayStackedPosition
            tmpPoint.set(nestedPosition.x, nestedPosition.y)

            val isSliderTick = nestedObject is SliderTick
            val isHit = allTicksInRange || (replayObjectData != null && replayObjectData.tickSet!![replayTickIndex])
            val part = if (isSliderTick) SliderPart.Tick else SliderPart.Repeat

            if (isHit) {
                if (!judgements.isAfterSeek()) {
                    playCurrentNestedObjectHitSound()
                }
                ticksGot++
                tickSet.set(replayTickIndex++, true)
                judgePart(part, true, tmpPoint)
            } else {
                tickSet.set(replayTickIndex++, false)
                judgePart(part, false, tmpPoint)
            }

            if (!isSliderTick) {
                // When a repeat is encountered, one span has passed.
                ++completedSpanCount
            }

            currentNestedObjectIndex++
        }

        // Recalculate elapsedSpanTime using the now-correct completedSpanCount so that
        // getGameplayPassedTimeMilliseconds() and percentage reflect the actual playback position
        // rather than an inflated value that would trigger premature span finishes or tick judgements.
        elapsedSpanTime = timing.time - hitTime - completedSpanCount * spanDuration

        if (beatmapSlider.spanCount - completedSpanCount > 1) {
            // The head stays visible as the end of the next span, so it must not fade out for being missed.
            headCirclePiece.clearTransforms()
            choreographHead(fadesOutWhenMissed = false)

            // Change the head circle to the end circle piece.
            headCirclePiece.hideNumber()
            headCirclePiece.showAsSliderEnd(true)

            startArrow.alpha = 1f
        } else if (headCirclePiece.isVisible) {
            headCirclePiece.clearTransforms()

            if (hitOffset >= -mehWindow || headCirclePiece.alpha == 0f) {
                headCirclePiece.removeSelf()
            } else {
                // Slider head is hit too early - slowly fade it.
                headCirclePiece.transformsNow { fadeOut(0.1f) }
            }
        }
    }

    private fun getLateHitThreshold(): Double {
        val mehWindow = hitWindow!!.mehWindow / 1000

        // In replays older than version 7, the slider head's hit window is capped to the slider's duration.
        if (replayObjectData != null && context.replayVersion <= 7) {
            return min(mehWindow, duration)
        }

        return mehWindow
    }

    private fun getLateHitOffset(): Double {
        // Add 0.013s to maintain pre-version 1.8 behavior where the slider head is judged 13ms after the 50 hit window.
        // This also ensures that hit accuracy truncation in replay does not affect the late hit judgement.
        return (hitWindow!!.mehWindow + 13) / 1000.0
    }

    private fun getGameplayPassedTimeMilliseconds(): Double {
        return hitObject.startTime + (completedSpanCount * spanDuration + elapsedSpanTime) * 1000
    }

    private fun judgeSliderTicks() {
        // Do not judge slider ticks until the slider head is hit.
        if (!startHit || tickContainer.childCount == 0) {
            return
        }

        val beatmapSlider = hitObject
        val scale = beatmapSlider.gameplayScale

        val nestedObjects = beatmapSlider.nestedHitObjects
        var nestedObjectToJudge = nestedObjects[currentNestedObjectIndex]
        val currentTime = getGameplayPassedTimeMilliseconds()

        while (nestedObjectToJudge is SliderTick && currentTime >= nestedObjectToJudge.startTime) {
            val isTracking = isTracking()

            if (isTracking) {
                if (Settings[OsuSettings.AnimateFollowCircle]) {
                    followCircle.playTick(scale)
                }

                playCurrentNestedObjectHitSound()
                ticksGot++
                tickSet.set(replayTickIndex++, true)
            } else {
                tickSet.set(replayTickIndex++, false)
            }

            val tickPosition = nestedObjectToJudge.gameplayStackedPosition
            tmpPoint.set(tickPosition.x, tickPosition.y)

            judgePart(SliderPart.Tick, isTracking, tmpPoint)
            currentNestedObjectIndex++

            val tickSprite = tickContainer[currentTickSpriteIndex] as GameplaySliderTick
            tickSprite.onHit(isTracking)

            if (reverse && currentTickSpriteIndex > 0) {
                currentTickSpriteIndex--
            } else if (!reverse && currentTickSpriteIndex < tickContainer.childCount - 1) {
                currentTickSpriteIndex++
            }

            nestedObjectToJudge = nestedObjects[currentNestedObjectIndex]
        }
    }

    private fun loadHitSamples() {
        val beatmapSlider = hitObject
        val nestedObjects = beatmapSlider.nestedHitObjects

        for (i in 0 until nestedObjects.size) {
            nestedHitSamples.add(ArrayList<GameplayHitSampleInfo>(nestedObjects[i].samples.size).also {
                addHitSamples(it, nestedObjects[i].samples)
            })
        }


        val startTime = beatmapSlider.startTime.toFloat()

        for (i in 0 until beatmapSlider.auxiliarySamples.size) {
            if (sliderSlideSample.isInitialized && sliderWhistleSample.isInitialized) {
                break
            }

            val auxiliarySample = beatmapSlider.auxiliarySamples[i]
            val firstSample = auxiliarySample[0].second

            if (firstSample !is BankHitSampleInfo) {
                continue
            }

            if (firstSample.name == "sliderslide") {
                sliderSlideSample.init(startTime, auxiliarySample)
            } else if (firstSample.name == "sliderwhistle") {
                sliderWhistleSample.init(startTime, auxiliarySample)
            }
        }

        if (context.samplesMatchPlaybackRate) {
            sliderSlideSample.frequency = context.timing.speedMultiplier
            sliderWhistleSample.frequency = context.timing.speedMultiplier
        }

        sliderSlideSample.isLooping = true
        sliderWhistleSample.isLooping = true

        updateSlidingSamplesVolume()
    }

    private fun playCurrentNestedObjectHitSound() {
        context.playHitSamples(nestedHitSamples[currentNestedObjectIndex])
    }

    /**
     * Pulses the reverse arrows with the beat, from 1.3 times their size back to it over a beat.
     *
     * Reference: https://github.com/ppy/osu/blob/master/osu.Game.Rulesets.Osu/Skinning/Legacy/LegacyReverseArrow.cs
     */
    private fun pulseReverseArrows(time: Float, scale: Float) {
        val timingPoint = context.controlPoints.timing.controlPointAt(time * 1000.0)
        val beatLength = timingPoint.msPerBeat

        if (beatLength <= 0) {
            return
        }

        val beatTime = (time * 1000.0 - timingPoint.time).mod(beatLength)
        val progress = (beatTime / beatLength).toFloat()

        startArrow.scale = scale * (1f + ARROW_PULSE * (1f - Easing.OutQuad.interpolate(progress)))
        endArrow.scale = startArrow.scaleX
    }

    /**
     * Fades the head in and, depending on the mods, out, dimming it until it can be hit. The fade of a head
     * that isn't hit is left out once it's hit and stays as the end of the next span.
     */
    private fun choreographHead(fadesOutWhenMissed: Boolean) {
        val initialModifierTime = hitTime - timePreempt
        val headFadeIn = hitObject.head.timeFadeIn.toFloat() / 1000

        val fadeOutMultiplier = appearance.fadeOutDurationMultiplier

        if (fadeOutMultiplier != null) {
            val fadeOutDuration = timePreempt * fadeOutMultiplier

            headCirclePiece.transformsAt(initialModifierTime) {
                fadeInFrom(0f, headFadeIn)
                    .then()
                    .fadeOut(fadeOutDuration) }
        } else {
            headCirclePiece.transformsAt(initialModifierTime) { fadeInFrom(0f, headFadeIn) }

            if (fadesOutWhenMissed) {
                val mehWindow = hitWindow!!.mehWindow.toFloat() / 1000
                val okWindow = hitWindow!!.okWindow.toFloat() / 1000

                headCirclePiece.transformsAt(hitTime + okWindow) { fadeOut(mehWindow - okWindow) }
            }
        }

        if (Settings[OsuSettings.DimHitObjects]) {
            applyDim(headCirclePiece)
        }
    }

    private fun applyDim(piece: Component) {
        if (piece.parent == null || !piece.isVisible) {
            return
        }

        // Source: https://github.com/peppy/osu/blob/60271fb0f7e091afb754455f93180094c63fc3fb/osu.Game.Rulesets.Osu/Objects/Drawables/DrawableOsuHitObject.cs#L101
        val colorDim = 195f / 255f

        piece.setColor(colorDim, colorDim, colorDim)
        piece.transformsAt(hitTime - HitWindow.MISS_WINDOW.toFloat() / 1000) { colorTo(1f, 1f, 1f, 0.1f) }
    }

    override fun playLoopingSamples() {
        if (isInRadius) {
            playSlidingSamples()
        }
    }

    override fun stopLoopingSamples() {
        sliderSlideSample.stopAll()
        sliderWhistleSample.stopAll()
    }

    private fun playSlidingSamples() {
        sliderSlideSample.play()
        sliderWhistleSample.play()
    }

    private fun stopSlidingSamples() {
        sliderSlideSample.stop()
        sliderWhistleSample.stop()
    }

    private fun updateSlidingSamplesVolume() {
        val volume = context.hitSoundVolume

        sliderSlideSample.volume = volume
        sliderWhistleSample.volume = volume
    }

    private fun applySnakeBodyLength(updateStartLength: Boolean, targetLength: Float, force: Boolean) {
        if (updateStartLength) {
            if (!force && !lastSnakeOutStartLength.isNaN() &&
                abs(targetLength - lastSnakeOutStartLength) < snakeLengthUpdateThreshold) {
                return
            }

            sliderBody.startLength = targetLength
            lastSnakeOutStartLength = targetLength
            return
        }

        val previous = if (lastSnakeInLength.isNaN()) lastSnakeOutEndLength else
            (if (lastSnakeOutEndLength.isNaN()) lastSnakeInLength else max(lastSnakeInLength, lastSnakeOutEndLength))

        if (!force && !previous.isNaN() && abs(targetLength - previous) < snakeLengthUpdateThreshold) {
            return
        }

        sliderBody.endLength = targetLength
        lastSnakeInLength = targetLength
        lastSnakeOutEndLength = targetLength
    }

    private companion object {

        // What the slider shows as its end is judged, from the time its body starts fading. Hit or missed, it fades
        // the same.
        val STATES = timedStates<ArmedState, GameplaySlider> {
            otherwise { time ->
                if (Settings[OsuSettings.AnimateFollowCircle]) {
                    if (isInRadius) {
                        followCircle.playSliderEnd(hitObject.gameplayScale, time)
                    }
                } else {
                    followCircle.removeSelf()
                }

                if (appearance.fadesOut) {
                    sliderBody.removeSelf()
                } else {
                    // Short fade for snaking out sliders to allow for any body color to smoothly disappear.
                    sliderBody.transformsAt(time) { fadeOut(if (headWasHit && shouldSnakeOut) 0.04f else 0.24f) }
                }

                // A head still fading, hit too early, stays until it's faded.
                if (!headCirclePiece.isAnimating) {
                    headCirclePiece.removeSelf()
                }

                // The ball stays where the slider ends and fades out, as osu!lazer's DrawableSliderBall.
                ball.transformsAt(time) { fadeOut(BALL_FADE_OUT, Easing.OutQuad) }

                tailCirclePiece.removeSelf()
                approachCircle.removeSelf()
                startArrow.removeSelf()
                endArrow.removeSelf()
                tickContainer.removeSelf()
            }
        }

        // How long the ball takes to fade out once the slider ends: osu!lazer's fade_out_time / 4.
        const val BALL_FADE_OUT = 0.45f / 4

        // The part of the whole width of the body that its shadow takes, as osu!lazer's LegacySliderBody.
        // How much larger reverse arrows are at the start of each beat.
        private const val ARROW_PULSE = 0.3f

        // Avoid rebuilding slider body mesh for tiny length deltas every frame.
        private const val snakeLengthUpdateThreshold = 0.75f

        /**
         * Converts [radians] to degrees as `Math.toDegrees` does.
         */
        private fun toDegrees(radians: Float) = (radians.toDouble() * (180.0 / PI)).toFloat()
    }
}
