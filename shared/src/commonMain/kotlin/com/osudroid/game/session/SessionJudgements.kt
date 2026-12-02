package com.osudroid.game.session

import com.osudroid.beatmaps.Beatmap
import com.osudroid.beatmaps.HitWindow
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.game.GameplayContext
import com.osudroid.game.GameplayVibrations
import com.osudroid.game.objects.GameObject
import com.osudroid.game.objects.JudgementListener
import com.osudroid.game.rules.HitJudging
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.ScoreProcessor
import com.osudroid.game.rules.SliderPart
import com.osudroid.math.Vector2
import com.osudroid.mods.IModHasFailCondition
import com.osudroid.multiplayer.Multiplayer
import com.osudroid.scoring.Statistic
import com.osudroid.ui.v2.SkinSounds
import com.osudroid.ui.v2.hud.GameplayHUD
import com.osudroid.utils.BitSet
import kotlin.math.abs
import ru.nsu.ccfit.zuev.osu.scoring.Replay
import ru.nsu.ccfit.zuev.osu.scoring.ResultType

/**
 * Judges the hit objects of an attempt: applies their judgements to its statistics, records them into its replay,
 * tells the HUD and fails the attempt on the judgements a mod fails it on.
 *
 * Made with the attempt, as its context is: what it judges into is given once its view is built, with [attach].
 *
 * @param isGameOver Whether the attempt is over, which judges nothing anymore.
 * @param onFail Called as a judgement meets a mod's fail condition, see [IModHasFailCondition].
 * @param onObjectJudged Called with the id of each object judged, after its judgement is applied.
 */
class SessionJudgements(
    private val beatmap: Beatmap,
    private val hitWindow: HitWindow,
    private val hitObjects: HitObjectLifetimeController,
    private val isGameOver: () -> Boolean,
    private val onFail: (IModHasFailCondition.FailBehavior) -> Unit,
    private val onObjectJudged: (id: Int) -> Unit
) : JudgementListener {

    /**
     * The context of the attempt, made again as the HUD editor plays it again.
     */
    lateinit var context: GameplayContext

    private lateinit var stat: Statistic
    private lateinit var scoreProcessor: ScoreProcessor
    private lateinit var hud: GameplayHUD
    private lateinit var cursorPresenter: CursorPresenter

    // The replay recorded, null when one is watched.
    private var recording: Replay? = null

    // The statistics of the replay watched, which the hit offsets are added to, null unless a recording is watched.
    private var watchedStat: Statistic? = null

    // The gameplay steps left after a seek, see isAfterSeek.
    private var postSeekSteps = 0

    /**
     * Gives what the judgements are applied to, once the scene of the attempt is built.
     */
    fun attach(
        stat: Statistic,
        scoreProcessor: ScoreProcessor,
        hud: GameplayHUD,
        cursorPresenter: CursorPresenter,
        recording: Replay?,
        watchedStat: Statistic?
    ) {
        this.stat = stat
        this.scoreProcessor = scoreProcessor
        this.hud = hud
        this.cursorPresenter = cursorPresenter
        this.recording = recording
        this.watchedStat = watchedStat
    }

    /**
     * Called as the attempt seeks: the objects spawned there are past some of their samples.
     */
    fun onSeek() {
        // Objects are spawned in the same step as the seek, but updated in the next one, so it lasts two steps.
        postSeekSteps = 2
    }

    /**
     * Called after each gameplay step.
     */
    fun onStep() {
        if (postSeekSteps > 0) {
            postSeekSteps--
        }
    }

    override val combo: Int
        get() = stat.combo

    override fun isObjectHittable(`object`: GameObject?) = hitObjects.isHittable(`object`)

    override fun isAfterSeek() = postSeekSteps > 0

    override fun isRemoveSliderLock() = Multiplayer.isRemoveSliderLock()

    override fun onCircleJudged(id: Int, hitOffset: Float, position: Vector2, endCombo: Boolean, forcedResult: ResultType?): String? {
        recording?.addObjectResult(id, (hitOffset * 1000).toInt().toShort(), null)

        val cursorId = if (isCursorTracked) cursorPresenter.nearestCursor(position.x, position.y) else -1

        if (cursorId >= 0 && cursorPresenter.overlays.isNotEmpty()) {
            cursorPresenter.followCursor(cursorId)
        }
        GameplayVibrations.circle()

        val result = HitJudging.judge(hitOffset, hitWindow, forcedResult)
        val scoreName = registerHit(id, result, endCombo)

        if (result != JudgementResult.Miss) {
            registerAimJudgement(id, position, cursorId)
            hud.onNoteHit(stat)
        }
        return scoreName
    }

    override fun onSliderPartJudged(id: Int, part: SliderPart, isHit: Boolean, position: Vector2): String? {
        val cursorId = followSliderCursor(position, isHeadHit = isHit && part == SliderPart.Head)

        GameplayVibrations.slider()

        // A missed part only breaks the combo.
        if (!isHit) {
            playComboBreak()

            failOn(JudgementResult.Miss, part)
            scoreProcessor.applySliderPartMiss()
            return null
        }

        val scoreName = scoreProcessor.applySliderPart(part)

        if (part == SliderPart.Head) {
            registerAimJudgement(id, position, cursorId)
        }

        hud.onNoteHit(stat)
        return scoreName
    }

    override fun onSliderJudged(id: Int, result: JudgementResult, position: Vector2, endCombo: Boolean, isTracked: Boolean): String? {
        followSliderCursor(position, isHeadHit = false)

        GameplayVibrations.slider()

        // The whole slider was missed.
        if (result == JudgementResult.Miss) {
            return registerHit(id, result, endCombo)
        }

        // The slider end is registered before the pp is, which reads the count of slider ends hit.
        val scoreName = registerHit(id, result, endCombo, isTracked, sliderTail = true)

        hud.onNoteHit(stat)
        return scoreName
    }

    override fun onSliderEnd(id: Int, accuracy: Int, tickSet: BitSet?) {
        onTrackingSliders(false)
        recording?.addObjectResult(id, accuracy.toShort(), tickSet!!.copy())
    }

    override fun onTrackingSliders(isTrackingSliders: Boolean) {
        cursorPresenter.onTrackingSliders(isTrackingSliders)
    }

    override fun onSpinnerStart(id: Int) = Unit

    override fun onSpinnerSpin(health: Float) {
        scoreProcessor.applySpinnerRotation()
        stat.changeHp(health)
    }

    override fun onSpinnerBonus(health: Float) {
        scoreProcessor.applySpinnerBonus()
        stat.changeHp(health)
    }

    override fun onSpinnerJudged(id: Int, result: JudgementResult, endCombo: Boolean, spins: Int): String? {
        // The spins, and the result in the last two bits.
        recording?.addObjectResult(id, (spins * 4 + spinnerResultCode(result)).toShort(), null)

        GameplayVibrations.spinner()

        val scoreName = registerHit(id, result, endCombo)

        if (result == JudgementResult.Miss) {
            return scoreName
        }

        // A hit at the offset of the result, for the hit error meter.
        val offset = when (result) {
            JudgementResult.Great -> 0.0
            JudgementResult.Ok -> hitWindow.greatWindow + 1
            else -> hitWindow.okWindow + 1
        }.toFloat() / 1000

        hud.onAccuracyRegister(HitObjectType.Spinner, offset)
        hud.onNoteHit(stat)
        return scoreName
    }

    override fun registerAccuracy(type: HitObjectType?, acc: Double) {
        if (abs(acc) <= hitWindow.mehWindow / 1000) {
            if (type != HitObjectType.Spinner) {
                stat.addHitOffset(acc)
            }

            watchedStat?.addHitOffset(acc)
        }

        hud.onAccuracyRegister(type!!, acc.toFloat())
    }

    private fun registerHit(
        objectId: Int,
        result: JudgementResult,
        endCombo: Boolean,
        incrementCombo: Boolean = true,
        sliderTail: Boolean = false
    ): String {
        if (isGameOver()) {
            return "hit0"
        }

        if (result == JudgementResult.Miss) {
            playComboBreak()
        }

        val scoreName = if (sliderTail)
            scoreProcessor.applySliderTail(result, endCombo, incrementCombo)
        else
            scoreProcessor.applyObject(result, endCombo, incrementCombo)

        if (objectId != -1) {
            recording?.addObjectScore(objectId, result.resultType)
        }

        failOn(result, sliderPart = null)

        if (objectId != -1) {
            onObjectJudged(objectId)
        }

        return scoreName
    }

    // Fails the attempt when a mod's fail condition is met by a judgement.
    private fun failOn(result: JudgementResult, sliderPart: SliderPart?) {
        context.failBehaviorOn(result, sliderPart)?.let(onFail)
    }

    private fun playComboBreak() {
        if (stat.combo > 30) {
            SkinSounds.getBeatmap("combobreak", 1)?.play()
        }
    }

    // A mod aiming for the player moves its own cursor rather than using real touch input, so real touch events
    // (e.g. a resting finger) must not be taken as the position of the cursor.
    private val isCursorTracked: Boolean
        get() = context.aimAutomation == null

    // Makes the overlays (Flashlight's area) follow the cursor nearest to a part of a slider judged, returning it when
    // it's needed for the aim of a slider head hit, -1 otherwise or for none.
    private fun followSliderCursor(position: Vector2, isHeadHit: Boolean): Int {
        val isCursorTracked = isCursorTracked
        val isFollowingCursor = cursorPresenter.overlays.isNotEmpty() && isCursorTracked

        if (!isFollowingCursor && !(isHeadHit && isCursorTracked)) {
            return -1
        }

        val cursorId = cursorPresenter.nearestCursor(position.x, position.y)

        if (isFollowingCursor && cursorId >= 0) {
            cursorPresenter.followCursor(cursorId)
        }

        return cursorId
    }

    // Tells the HUD how far from the center of the object [id] the cursor that hit it was.
    private fun registerAimJudgement(id: Int, position: Vector2, cursorId: Int) {
        if (cursorId < 0) {
            return
        }

        val cursorEvent = context.cursor(cursorId).getLatestNonUpEvent() ?: return
        val objectRadius = beatmap.hitObjects.objects[id].gameplayRadius.toFloat()

        hud.onAimJudgement(position, cursorEvent.playfieldPosition, objectRadius)
    }

    private fun spinnerResultCode(result: JudgementResult) = when (result) {
        JudgementResult.Great -> 3
        JudgementResult.Ok -> 2
        JudgementResult.Meh -> 1
        JudgementResult.Miss -> 0
    }
}
