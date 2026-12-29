package com.osudroid.game.rules

import com.osudroid.mods.implementations.ModScoreV2
import com.osudroid.mods.ModHashMap
import com.osudroid.beatmaps.hitwindows.HitWindow
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.sections.BeatmapDifficulty
import com.osudroid.scoring.ScoreInfo
import com.osudroid.scoring.ScoreMultiplierCalculator
import com.osudroid.skinning.SkinSounds
import com.reco1l.verktex.bindables.Bindable
import com.reco1l.verktex.bindables.BindableDouble
import com.reco1l.verktex.bindables.BindableFloat
import com.reco1l.verktex.bindables.BindableInt
import com.reco1l.verktex.bindables.BindableList
import com.reco1l.verktex.bindables.BindableLong
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The score of a play as it's played, as osu!lazer's `ScoreProcessor`: it applies the judgements to its counts, combo
 * and score, which it exposes as [Bindable]s the HUD follows, and keeps the hits ([hitEvents]) and their offsets
 * ([hitOffsets]), as lazer's `HitEvents`. Once the play ends, [populateScore] gives its [ScoreInfo].
 *
 * It's the one place the scoring rules live, for the play as it's played and as a seek reconstructs it. The rules
 * themselves ([applyObject], [applySliderPart]...) have no effects of their own, a seek replaying them; the results of
 * the play as it's played go through [applyResult] and [applySliderPartResult], which also play the combo break and
 * keep the hit, and its hit offsets through [applyHitOffset]. The health each judgement gives or takes goes to the
 * [health] processor, which decides when the play fails.
 *
 * @param mods The mods of the play: ScoreV2 scores another way.
 * @param difficulty The original difficulty of the beatmap, which the score's difficulty multiplier and the mods'
 * score multiplier come from. Null for a play that isn't of a beatmap (tests).
 * @param beatmapNoteCount The objects of the beatmap, which ScoreV2 scores the accuracy over.
 * @param beatmapMaxCombo The highest combo of the beatmap, which ScoreV2 scores the combo over.
 * @param hitWindow The hit window of the play, which the hit offsets kept are within, null when none are kept.
 * @param health What the judgements' health goes to, null when nothing keeps it.
 */
class ScoreProcessor(
    val mods: ModHashMap = ModHashMap(),
    difficulty: BeatmapDifficulty? = null,
    private val beatmapNoteCount: Int = 0,
    private val beatmapMaxCombo: Int = 0,
    private val hitWindow: HitWindow? = null,
    private val health: HealthProcessor? = null
) {

    // The multiplier each hit's combo bonus is scaled by, from the beatmap's difficulty. The maximum CS of osu!droid
    // mapped to osu!standard is ~17.62.
    private val difficultyMultiplier = if (difficulty == null) 1f else
        1 + min(difficulty.od, 10f) / 10f + min(difficulty.hp, 10f) / 10f + (min(difficulty.gameplayCS, 17.62f) - 3) / 4f

    private val modScoreMultiplier = ScoreMultiplierCalculator(difficulty).calculateFor(mods.values)

    /**
     * The score with the mods' multiplier.
     */
    val totalScore = BindableLong()

    /**
     * The accuracy, from 0 to 1.
     */
    val accuracy = BindableFloat(1f, 0f, 1f)

    /**
     * The current combo.
     */
    val combo = BindableInt()

    /**
     * The highest combo so far, the current one included.
     */
    val highestCombo = BindableInt()

    /**
     * The rank the counts so far give.
     */
    val rank = Bindable("X")

    /**
     * The 300s, the gekis among them.
     */
    val hit300 = BindableInt()

    /**
     * The 100s, the katus among them.
     */
    val hit100 = BindableInt()

    /**
     * The 50s.
     */
    val hit50 = BindableInt()

    /**
     * The misses.
     */
    val misses = BindableInt()

    /**
     * The unstable rate of the hits kept.
     */
    val unstableRate = BindableDouble()

    /**
     * The average offset of the hits kept, in milliseconds.
     */
    val averageHitOffset = BindableDouble()

    /**
     * The judgements applied as the play is played, as osu!lazer's `HitEvents`: cleared as the play is reset.
     */
    val hitEvents = BindableList<HitEvent>()

    /**
     * The offsets of the hits as the play is played, a spinner's from its result: cleared as the play is reset.
     */
    val hitOffsets = BindableList<HitOffset>()

    /**
     * The gekis: 300s ending a combo of 300s alone.
     */
    var hit300k = 0
        private set

    /**
     * The katus: 100s ending a combo without a miss.
     */
    var hit100k = 0
        private set

    /**
     * The slider heads hit.
     */
    var sliderHeadHits = 0
        private set

    /**
     * The slider ticks hit.
     */
    var sliderTickHits = 0
        private set

    /**
     * The slider repeats hit.
     */
    var sliderRepeatHits = 0
        private set

    /**
     * The slider ends hit.
     */
    var sliderEndHits = 0
        private set

    /**
     * Whether an object of the current combo was missed, which gives the end of the combo no katu or geki.
     */
    var comboWasMissed = false
        private set

    /**
     * Whether an object of the current combo was judged worse than a 300, which gives its end no geki.
     */
    var comboWas100 = false
        private set

    /**
     * Whether the score wasn't changed from outside the processor, as a check against memory editing: an invalid
     * score stops counting.
     */
    val isScoreValid: Boolean
        get() = high16Bits(rawScore) == scoreHash

    // The score before the mods' multiplier, its hash, and ScoreV2's bonus.
    private var rawScore = 0L
    private var scoreHash = 0
    private var bonusScore = 0

    // The highest combo, as last updated: it doesn't include the current combo until it breaks.
    private var lastMaxCombo = 0

    private var positiveHitOffsetCount = 0
    private var positiveHitOffsetSum = 0.0
    private var negativeHitOffsetCount = 0
    private var negativeHitOffsetSum = 0.0
    private var unstableRateValue = 0.0

    private val notesHit: Int
        get() = hit300.value + hit100.value + hit50.value + misses.value

    /**
     * The score so far, as osu!lazer's `PopulateScore`: with the counts, the combo, the hit offsets and the mods of the
     * play, and the given details.
     */
    fun populateScore(
        playerName: String = "",
        time: Long = 0,
        beatmapMD5: String = "",
        replayFilename: String = "",
        isAlive: Boolean = true
    ) = ScoreInfo(
        playerName = playerName,
        mods = mods,
        rawScore = rawScore,
        totalScore = totalScore.value,
        maxCombo = highestCombo.value,
        hit300 = hit300.value,
        hit300k = hit300k,
        hit100 = hit100.value,
        hit100k = hit100k,
        hit50 = hit50.value,
        misses = misses.value,
        sliderHeadHits = sliderHeadHits,
        sliderTickHits = sliderTickHits,
        sliderRepeatHits = sliderRepeatHits,
        sliderEndHits = sliderEndHits,
        time = time,
        unstableRate = unstableRateValue,
        averageHitOffset = averageHitOffset.value,
        negativeHitError = if (negativeHitOffsetCount == 0) 0.0 else negativeHitOffsetSum / negativeHitOffsetCount,
        positiveHitError = if (positiveHitOffsetCount == 0) 0.0 else positiveHitOffsetSum / positiveHitOffsetCount,
        beatmapMD5 = beatmapMD5,
        replayFilename = replayFilename,
        isAlive = isAlive,
        isValid = isScoreValid
    )

    /**
     * Starts the play over: nothing judged, the hits and offsets kept cleared.
     */
    fun reset() {
        rawScore = 0
        scoreHash = high16Bits(0)
        bonusScore = 0
        lastMaxCombo = 0
        hit300k = 0
        hit100k = 0
        sliderHeadHits = 0
        sliderTickHits = 0
        sliderRepeatHits = 0
        sliderEndHits = 0
        positiveHitOffsetCount = 0
        positiveHitOffsetSum = 0.0
        negativeHitOffsetCount = 0
        negativeHitOffsetSum = 0.0
        unstableRateValue = 0.0

        hit300.value = 0
        hit100.value = 0
        hit50.value = 0
        misses.value = 0
        combo.value = 0
        highestCombo.value = 0
        totalScore.value = 0
        accuracy.value = 1f
        rank.value = ScoreInfo.rankOf(0, 0, 0, 0, mods)
        unstableRate.value = 0.0
        averageHitOffset.value = 0.0

        hitEvents.clear()
        hitOffsets.clear()
        resetCombo()
    }

    /**
     * Applies the result of an object judged as a whole as it's played: [applyObject], or [applySliderTail] for the
     * end of a slider, playing the combo break of a miss first, then tells the listeners.
     *
     * @return The judgement the object shows.
     */
    fun applyResult(event: HitEvent, endCombo: Boolean, incrementCombo: Boolean = true, sliderTail: Boolean = false): ShownJudgement {
        if (!event.isHit) {
            playComboBreak()
        }

        val judgement = if (sliderTail) {
            applySliderTail(event.result, endCombo, incrementCombo)
        } else {
            applyObject(event.result, endCombo, incrementCombo)
        }

        hitEvents.add(event)
        addSpinnerHitOffset(event)
        return judgement
    }

    /**
     * Applies a head, repeat or tick of a slider as it's played, hit or missed ([applySliderPart],
     * [applySliderPartMiss]), playing the combo break of a miss, then tells the listeners.
     *
     * @return The judgement the part shows, null for a miss.
     */
    fun applySliderPartResult(event: HitEvent): ShownJudgement? {
        val judgement = if (event.isHit) {
            applySliderPart(event.sliderPart!!)
        } else {
            playComboBreak()
            applySliderPartMiss()
            null
        }

        hitEvents.add(event)
        return judgement
    }

    /**
     * Keeps the offset of a hit, in seconds, within the meh window, as osu!lazer's `HitEvents`: a spinner's are
     * only told. Tells the listeners of every offset.
     */
    fun applyHitOffset(type: HitObjectType, offset: Double) {
        val hitWindow = hitWindow

        if (hitWindow != null && type != HitObjectType.Spinner && abs(offset) <= hitWindow.mehWindow / 1000) {
            addHitOffset(offset)
        }

        hitOffsets.add(HitOffset(type, offset.toFloat()))
        changeCount++
    }

    // A spinner hit isn't timed: it's shown at the offset of its result.
    private fun addSpinnerHitOffset(event: HitEvent) {
        val hitWindow = hitWindow

        if (event.type != HitObjectType.Spinner || !event.isHit || hitWindow == null) {
            return
        }

        val offset = when (event.result) {
            JudgementResult.Great -> 0.0
            JudgementResult.Ok -> hitWindow.greatWindow + 1
            else -> hitWindow.okWindow + 1
        }.toFloat() / 1000

        hitOffsets.add(HitOffset(HitObjectType.Spinner, offset))
    }

    /**
     * Keeps the offset of a hit, in seconds, for the unstable rate and the average offset, without telling anything:
     * as a seek reconstructs them.
     */
    fun addHitOffset(offset: Double) {
        val msOffset = offset * 1000

        if (offset >= 0) {
            positiveHitOffsetSum += msOffset
            positiveHitOffsetCount++
        } else {
            negativeHitOffsetSum += msOffset
            negativeHitOffsetCount++
        }

        // Reference: https://math.stackexchange.com/questions/775391/can-i-calculate-the-new-standard-deviation-when-adding-a-value-without-knowing-t
        val count = positiveHitOffsetCount + negativeHitOffsetCount
        val sum = positiveHitOffsetSum + negativeHitOffsetSum

        if (count > 1) {
            unstableRateValue = 10 * sqrt(
                ((count - 1) * (unstableRateValue / 10).pow(2) +
                    (msOffset - sum / count) * (msOffset - (sum - msOffset) / (count - 1))) / count
            )
        }

        unstableRate.value = unstableRateValue
        averageHitOffset.value = sum / count
        changeCount++
    }

    /**
     * Whether the combo break isn't heard, as while a seek fast-forwards the play.
     */
    var isMuted = false

    // A combo above 30 broken plays the beatmap's, or the skin's, combo break.
    private fun playComboBreak() {
        if (combo.value > 30 && !isMuted) {
            SkinSounds.getBeatmap("combobreak", 1)?.play()
        }
    }

    /**
     * Applies the [result] of an object judged as a whole: a circle, the end of a slider or a spinner.
     *
     * @param endCombo Whether the object is the last of its combo.
     * @param incrementCombo Whether the object adds to the combo: the end of a slider doesn't when it wasn't tracked.
     * @return The judgement the object shows, which tells how it ended its combo.
     */
    fun applyObject(result: JudgementResult, endCombo: Boolean, incrementCombo: Boolean = true): ShownJudgement {
        val judgement: ShownJudgement

        when (result) {
            JudgementResult.Miss -> {
                comboWasMissed = true
                registerHit(0, false, false, incrementCombo)

                // A miss keeps the flags of its combo even when it ends it, as it always has.
                return ShownJudgement.Miss
            }

            JudgementResult.Meh -> {
                registerHit(50, false, false, incrementCombo)
                comboWas100 = true
                judgement = ShownJudgement.Meh
            }

            JudgementResult.Ok -> {
                comboWas100 = true

                if (endCombo && !comboWasMissed) {
                    registerHit(100, true, false, incrementCombo)
                    judgement = ShownJudgement.OkKatu
                } else {
                    registerHit(100, false, false, incrementCombo)
                    judgement = ShownJudgement.Ok
                }
            }

            JudgementResult.Great -> {
                if (endCombo && !comboWasMissed) {
                    if (!comboWas100) {
                        registerHit(300, true, true, incrementCombo)
                        judgement = ShownJudgement.GreatGeki
                    } else {
                        registerHit(300, true, false, incrementCombo)
                        judgement = ShownJudgement.GreatKatu
                    }
                } else {
                    registerHit(300, false, false, incrementCombo)
                    judgement = ShownJudgement.Great
                }
            }
        }

        if (endCombo) {
            resetCombo()
        }

        return judgement
    }

    /**
     * Applies a hit head, repeat or tick of a slider. Its [SliderPart.Tail] judges the whole slider, through
     * [applySliderTail].
     *
     * @return The judgement the part shows.
     */
    fun applySliderPart(part: SliderPart): ShownJudgement {
        return when (part) {
            SliderPart.Head -> {
                registerHit(30, false, false)
                sliderHeadHits++
                ShownJudgement.SliderPoint
            }

            SliderPart.Repeat -> {
                registerHit(30, false, false)
                sliderRepeatHits++
                ShownJudgement.SliderPoint
            }

            SliderPart.Tick -> {
                registerHit(10, false, false)
                sliderTickHits++
                ShownJudgement.SliderTick
            }

            SliderPart.Tail -> throw IllegalArgumentException("The tail of a slider judges the whole slider, see applySliderTail")
        }
    }

    /**
     * Applies the end of a slider, which judges the whole slider with [result].
     *
     * @param tracked Whether the end was tracked: it adds to the combo and counts as hit only then.
     */
    fun applySliderTail(result: JudgementResult, endCombo: Boolean, tracked: Boolean): ShownJudgement {
        if (tracked) {
            sliderEndHits++
        }

        return applyObject(result, endCombo, tracked)
    }

    /**
     * Applies a missed head, repeat, tick or end of a slider, which only breaks the combo.
     */
    fun applySliderPartMiss() {
        registerHit(0, true, false)
    }

    /**
     * Applies a rotation of a spinner before it's cleared.
     */
    fun applySpinnerRotation() {
        addScore(100, false)
        updateScore()
    }

    /**
     * Applies a bonus rotation of a cleared spinner.
     */
    fun applySpinnerBonus() {
        registerHit(1000, false, false)
    }

    /**
     * Starts a new combo, as after a seek.
     */
    fun resetCombo() {
        comboWasMissed = false
        comboWas100 = false
        changeCount++
    }

    // What a judgement adds: the counts, the combo, the health and the score, as osu!droid has always scored them.
    private fun registerHit(score: Int, k: Boolean, g: Boolean, incrementCombo: Boolean = true) {
        if (score == 1000) {
            addScore(score, false)
            updateScore()
            return
        }

        if (score in 1..49) {
            health?.changeHealth(0.05f)
            addScore(score, false)
            combo.value++
            updateScore()
            return
        }

        if (score == 0 && k) {
            health?.applyMissPenalty()
            breakCombo()
            updateScore()
            return
        }

        when (score) {
            300 -> {
                health?.changeHealth(if (k) 0.10f else 0.05f)
                if (g) {
                    hit300k++
                }
                hit300.value++
                addScore(300, true)
                if (incrementCombo) {
                    combo.value++
                }
            }

            100 -> {
                health?.changeHealth(if (k) 0.15f else 0.05f)
                if (k) {
                    hit100k++
                }
                hit100.value++
                addScore(100, true)
                if (incrementCombo) {
                    combo.value++
                }
            }

            50 -> {
                health?.changeHealth(0.05f)
                hit50.value++
                addScore(50, true)
                if (incrementCombo) {
                    combo.value++
                }
            }

            else -> {
                health?.applyMissPenalty()
                misses.value++
                breakCombo()
                // Still add score to update the ScoreV2 value.
                addScore(0, false)
            }
        }

        updateScore()
    }

    private fun breakCombo() {
        if (combo.value > lastMaxCombo) {
            lastMaxCombo = combo.value
        }
        combo.value = 0
    }

    private fun addScore(amount: Int, isComboHit: Boolean) {
        if (!isScoreValid) {
            scoreHash = Random.nextInt(1313) or 3455
            return
        }

        if (ModScoreV2::class in mods) {
            if (amount == 1000) {
                bonusScore += amount
            }

            var currentMaxCombo = max(lastMaxCombo, combo.value)
            // The combo increment of the hit hasn't happened yet, but ScoreV2 counts it.
            if (isComboHit && combo.value == currentMaxCombo) {
                currentMaxCombo++
            }

            // In floats, as it always was.
            val comboPortion = (SCORE_V2_COMBO_PORTION * currentMaxCombo / beatmapMaxCombo).toDouble()
            val accuracy = ScoreInfo.accuracyOf(hit300.value, hit100.value, hit50.value, misses.value)
            val accuracyPortion = SCORE_V2_ACCURACY_PORTION * accuracy.toDouble().pow(10) * notesHit / beatmapNoteCount

            rawScore = (SCORE_V2_MAX_SCORE * (comboPortion + accuracyPortion)).toLong() + bonusScore
        } else if (amount + amount * combo.value * difficultyMultiplier / 25 > 0) {
            // The difficulty multiplier can make the addition negative, which is skipped to keep the score positive.
            if (rawScore + (amount * combo.value * difficultyMultiplier) / 25 + amount < 0 || rawScore == Long.MAX_VALUE) {
                rawScore = Long.MAX_VALUE
            } else {
                rawScore += amount
                if (isComboHit) {
                    rawScore += ((amount * combo.value * difficultyMultiplier) / 25).toLong()
                }
            }
        }

        scoreHash = high16Bits(rawScore)
    }

    /**
     * How many times what the processor keeps changed: a [State] saved since is still what it keeps when it's the
     * same.
     */
    var changeCount = 0
        private set

    // Updates what's derived from the counts and the score.
    private fun updateScore() {
        changeCount++
        totalScore.value = (rawScore * modScoreMultiplier).roundToLong()
        highestCombo.value = max(lastMaxCombo, combo.value)
        accuracy.value = ScoreInfo.accuracyOf(hit300.value, hit100.value, hit50.value, misses.value)
        rank.value = ScoreInfo.rankOf(hit300.value, hit100.value, hit50.value, misses.value, mods)
    }

    //region State

    /**
     * Everything the processor keeps of the play at a time, which [restoreState] gives back, as a rewind does.
     */
    class State internal constructor(
        internal val rawScore: Long,
        internal val scoreHash: Int,
        internal val bonusScore: Int,
        internal val lastMaxCombo: Int,
        internal val hit300k: Int,
        internal val hit100k: Int,
        internal val sliderHeadHits: Int,
        internal val sliderTickHits: Int,
        internal val sliderRepeatHits: Int,
        internal val sliderEndHits: Int,
        internal val comboWasMissed: Boolean,
        internal val comboWas100: Boolean,
        internal val positiveHitOffsetCount: Int,
        internal val positiveHitOffsetSum: Double,
        internal val negativeHitOffsetCount: Int,
        internal val negativeHitOffsetSum: Double,
        internal val unstableRateValue: Double,
        internal val hit300: Int,
        internal val hit100: Int,
        internal val hit50: Int,
        internal val misses: Int,
        internal val combo: Int,
        internal val hitEventCount: Int,
        internal val hitOffsetCount: Int
    )

    /**
     * What the processor keeps of the play now.
     */
    fun saveState() = State(
        rawScore = rawScore,
        scoreHash = scoreHash,
        bonusScore = bonusScore,
        lastMaxCombo = lastMaxCombo,
        hit300k = hit300k,
        hit100k = hit100k,
        sliderHeadHits = sliderHeadHits,
        sliderTickHits = sliderTickHits,
        sliderRepeatHits = sliderRepeatHits,
        sliderEndHits = sliderEndHits,
        comboWasMissed = comboWasMissed,
        comboWas100 = comboWas100,
        positiveHitOffsetCount = positiveHitOffsetCount,
        positiveHitOffsetSum = positiveHitOffsetSum,
        negativeHitOffsetCount = negativeHitOffsetCount,
        negativeHitOffsetSum = negativeHitOffsetSum,
        unstableRateValue = unstableRateValue,
        hit300 = hit300.value,
        hit100 = hit100.value,
        hit50 = hit50.value,
        misses = misses.value,
        combo = combo.value,
        hitEventCount = hitEvents.size,
        hitOffsetCount = hitOffsets.size
    )

    /**
     * Goes back to [state], saved earlier in the play ([saveState]): the hits and offsets kept since are dropped.
     */
    fun restoreState(state: State) {
        rawScore = state.rawScore
        scoreHash = state.scoreHash
        bonusScore = state.bonusScore
        lastMaxCombo = state.lastMaxCombo
        hit300k = state.hit300k
        hit100k = state.hit100k
        sliderHeadHits = state.sliderHeadHits
        sliderTickHits = state.sliderTickHits
        sliderRepeatHits = state.sliderRepeatHits
        sliderEndHits = state.sliderEndHits
        comboWasMissed = state.comboWasMissed
        comboWas100 = state.comboWas100
        positiveHitOffsetCount = state.positiveHitOffsetCount
        positiveHitOffsetSum = state.positiveHitOffsetSum
        negativeHitOffsetCount = state.negativeHitOffsetCount
        negativeHitOffsetSum = state.negativeHitOffsetSum
        unstableRateValue = state.unstableRateValue

        hit300.value = state.hit300
        hit100.value = state.hit100
        hit50.value = state.hit50
        misses.value = state.misses
        combo.value = state.combo

        while (hitEvents.size > state.hitEventCount) {
            hitEvents.removeAt(hitEvents.size - 1)
        }
        while (hitOffsets.size > state.hitOffsetCount) {
            hitOffsets.removeAt(hitOffsets.size - 1)
        }

        updateScore()

        val count = positiveHitOffsetCount + negativeHitOffsetCount
        unstableRate.value = unstableRateValue
        averageHitOffset.value = if (count == 0) 0.0 else (positiveHitOffsetSum + negativeHitOffsetSum) / count
    }

    //endregion

    private companion object {
        const val SCORE_V2_MAX_SCORE = 1000000
        const val SCORE_V2_ACCURACY_PORTION = 0.3f
        const val SCORE_V2_COMBO_PORTION = 0.7f

        fun high16Bits(x: Long): Int = ((x shr 12) % 3389).toInt()
    }
}

/**
 * The offset of a hit, as the hit error meters show it.
 *
 * @param type The kind of object hit.
 * @param offset How early (negative) or late it was hit, in seconds.
 */
class HitOffset(val type: HitObjectType, val offset: Float)
