package com.osudroid.game

import com.osudroid.settings.MetronomeMode
import com.osudroid.beatmaps.hitobjects.HitObject
import com.osudroid.beatmaps.sections.BeatmapControlPoints
import com.osudroid.game.objects.GameplayPools
import com.osudroid.game.objects.IHitPolicy
import com.osudroid.game.objects.JudgementListener
import com.osudroid.game.objects.ObjectAppearance
import com.osudroid.game.rules.JudgementResult
import com.osudroid.game.rules.SliderPart
import com.osudroid.game.samples.GameplayHitSampleInfo
import com.osudroid.mods.hooks.IModApplicableToComboColor
import com.osudroid.mods.hooks.IModApplicableToHealth
import com.osudroid.mods.hooks.IModApplicableToObjectAppearance
import com.osudroid.mods.hooks.IModApplicableToSliderResult
import com.osudroid.mods.hooks.IModApplicableToVolume
import com.osudroid.mods.hooks.IModAutomatesAim
import com.osudroid.mods.hooks.IModAutomatesPresses
import com.osudroid.mods.hooks.IModCreatesGameplayOverlay
import com.osudroid.mods.hooks.IModCreatesReplay
import com.osudroid.mods.hooks.IModEnablesMetronome
import com.osudroid.mods.hooks.IModHasFailCondition
import com.osudroid.mods.hooks.IModPreventsFail
import com.osudroid.mods.hooks.IModReflectsInput
import com.osudroid.mods.hooks.IModShiftsPitch
import com.osudroid.ui.game.GameplayPlayfield
import com.osudroid.utils.ModHashMap
import com.reco1l.verktex.data.Color4

/**
 * What the gameplay of one attempt depends on: its mods and the parts of its beatmap the objects read, fixed once
 * it's loaded, its [timing], which follows the music, and what its hit objects share: the [playfield] they're shown
 * in, the [pools] they borrow their pieces from, the [cursors] that hit them, the [judgements] that judge them and the
 * [hitPolicy] telling which can be hit.
 * Each object is made with it, with its hit object; the objects' time is their own ([com.reco1l.verktex.ui.Timing]),
 * the gameplay clock.
 *
 * The mods are only asked for what they do, through the hooks they implement (see `com.osudroid.mods`): gameplay
 * never names a mod.
 */
class GameplayContext(
    /**
     * The mods of the play.
     */
    val mods: ModHashMap = ModHashMap(),

    /**
     * The HP of the beatmap, its health drain.
     */
    val healthDrain: Float = 0f,

    /**
     * The time the objects are shown before their start with the beatmap's AR alone, in milliseconds, which sizes the
     * approach circles of the mods changing it.
     */
    val originalTimePreempt: Float = HitObject.PREEMPT_MID.toFloat(),

    /**
     * Whether the hit samples play at the rate of the music.
     */
    val samplesMatchPlaybackRate: Boolean = false,

    /**
     * The control points of the beatmap, which sliders take their samples from.
     */
    val controlPoints: BeatmapControlPoints = BeatmapControlPoints(),

    /**
     * The color of the combo of a hit object, from the beatmap or the skin, see [comboColorsByIndex].
     */
    private val comboColor: (HitObject) -> Color4 = { Color4(1f, 1f, 1f) },

    /**
     * The color of the border of the sliders.
     */
    val sliderBorderColor: Color4 = Color4(1f, 1f, 1f),

    /**
     * How many spins a second a spinner needs to be cleared.
     */
    val spinnerRotationsPerSecond: Float = spinnerRotationsPerSecond(5f),

    /**
     * Whether the first object stays visible under the mods hiding the objects, as the player's setting asks.
     */
    private val increaseFirstObjectVisibility: Boolean = false,

    /**
     * The playfield the objects are shown in, null for contexts without objects (the HUD's tests).
     */
    private val playfieldOrNull: GameplayPlayfield? = null,

    /**
     * The pools the objects borrow their pieces from.
     */
    val pools: GameplayPools = GameplayPools(-1),

    /**
     * Judges the objects.
     */
    val judgements: JudgementListener = JudgementListener.None,

    /**
     * Which objects can be hit, asked by each object as it judges itself.
     */
    val hitPolicy: IHitPolicy = IHitPolicy.Always,

    /**
     * The cursors that hit the objects.
     */
    val cursors: Array<Cursor?> = emptyArray(),

    /**
     * Whether the hit samples of the objects play, which the UI tests don't.
     */
    private val playsHitSamples: Boolean = true
) {

    /**
     * The playfield the objects are shown in.
     */
    val playfield: GameplayPlayfield
        get() = playfieldOrNull ?: error("This context has no playfield")

    fun cursor(index: Int): Cursor = cursors[index]!!

    private val appearanceMods = mods.values.filterIsInstance<IModApplicableToObjectAppearance>()
    private val comboColorMods = mods.values.filterIsInstance<IModApplicableToComboColor>()
    private val sliderResultMods = mods.values.filterIsInstance<IModApplicableToSliderResult>()
    private val failConditions = mods.values.filterIsInstance<IModHasFailCondition>()
    private val volumeMods = mods.values.filterIsInstance<IModApplicableToVolume>()

    /**
     * The mod playing the beatmap, whose replay the play is, null for none. See [IModCreatesReplay].
     */
    val replayCreator = mods.values.firstNotNullOfOrNull { it as? IModCreatesReplay }

    /**
     * The mod aiming for the player, null for none. See [IModAutomatesAim].
     */
    val aimAutomation = mods.values.firstNotNullOfOrNull { it as? IModAutomatesAim }

    /**
     * The mod pressing for the player, null for none. See [IModAutomatesPresses].
     */
    val pressAutomation = mods.values.firstNotNullOfOrNull { it as? IModAutomatesPresses }

    /**
     * Whether the player can fail, which a mod can prevent.
     */
    val canFail = mods.values.none { it is IModPreventsFail }

    /**
     * The lives the mods give the player, see [IModApplicableToHealth].
     */
    val lives = mods.values.filterIsInstance<IModApplicableToHealth>().sumOf { it.lives }

    /**
     * Whether the input is flipped vertically, as the playfield is, see [IModReflectsInput].
     */
    val reflectsInput = mods.values.any { it is IModReflectsInput }

    /**
     * Whether a change of rate changes the pitch of the music.
     */
    val shiftsPitch = mods.values.any { it is IModShiftsPitch }

    /**
     * Where the play is in its beatmap, updated every frame.
     */
    val timing = GameplayTiming()

    /**
     * Makes what the mods show over the playfield, see [GameplayOverlay].
     */
    fun createOverlays(): List<GameplayOverlay> =
        mods.values.filterIsInstance<IModCreatesGameplayOverlay>().map { it.createOverlay() }

    /**
     * How [hitObject] looks under the mods of the play.
     */
    fun appearanceOf(hitObject: HitObject): ObjectAppearance {
        val appearance = ObjectAppearance()
        for (i in appearanceMods.indices) {
            appearanceMods[i].applyToAppearance(hitObject, appearance, increaseFirstObjectVisibility)
        }
        return appearance
    }

    /**
     * The color of [hitObject]: its combo's, unless a mod colors it otherwise.
     */
    fun comboColorOf(hitObject: HitObject): Color4 =
        comboColorOverrideAt(hitObject.startTime) ?: comboColor(hitObject)

    /**
     * The color a mod gives what's hit at [time], in milliseconds, instead of its combo's (a part of a slider, for
     * example). Null when none does.
     */
    fun comboColorOverrideAt(time: Double): Color4? {
        for (i in comboColorMods.indices) {
            comboColorMods[i].comboColorAt(time, controlPoints)?.let { return it }
        }
        return null
    }

    /**
     * The result of a slider judged [result] from its parts, whose head was judged [headResult], under the mods.
     */
    fun applyToSliderResult(result: JudgementResult, headResult: JudgementResult): JudgementResult {
        var applied = result
        for (i in sliderResultMods.indices) {
            applied = sliderResultMods[i].applyToSliderResult(applied, headResult)
        }
        return applied
    }

    /**
     * What a judgement makes the play do under the mods failing it on some judgements, null when it goes on.
     *
     * @param sliderPart The part of a slider judged, null for a whole object.
     */
    fun failBehaviorOn(result: JudgementResult, sliderPart: SliderPart?): IModHasFailCondition.FailBehavior? {
        for (i in failConditions.indices) {
            val condition = failConditions[i]
            if (condition.failsOn(result, sliderPart)) {
                return condition.failBehavior
            }
        }
        return null
    }

    /**
     * The volume of the music at [combo], null to leave it.
     */
    fun musicVolumeAt(combo: Int): Float? = volumeMods.firstNotNullOfOrNull { it.musicVolumeAt(combo) }

    /**
     * The volume of the hit sounds at [combo]: 1 unless a mod changes it.
     */
    fun hitSoundVolumeAt(combo: Int): Float = volumeMods.firstNotNullOfOrNull { it.hitSoundVolumeAt(combo) } ?: 1f

    /**
     * The volume of the hit sounds now, at the combo of the play.
     */
    val hitSoundVolume: Float
        get() = hitSoundVolumeAt(judgements.combo)

    /**
     * Plays the hit [samples] of an object, at the volume the mods give the combo.
     */
    fun playHitSamples(samples: List<GameplayHitSampleInfo>) {
        // Told even when they aren't heard, so a fast-forward plays the storyboard's triggers as the play did.
        judgements.onHitSamplesPlayed(samples)

        if (!playsHitSamples || judgements.isFastForwarding) {
            return
        }

        val volume = hitSoundVolume

        for (i in samples.indices) {
            val sample = samples[i]
            sample.volume = volume
            sample.play()
        }
    }

    /**
     * Whether the metronome plays, given the player's metronome setting ([mode]).
     */
    fun enablesMetronome(mode: MetronomeMode) =
        mode == MetronomeMode.Always || mods.values.any { it is IModEnablesMetronome && it.enablesMetronome(mode) }

    companion object {

        /**
         * The combo color of a hit object among [colors], by its [HitObject.comboIndexWithOffsets].
         */
        fun comboColorsByIndex(colors: List<Color4>): (HitObject) -> Color4 =
            { colors[it.comboIndexWithOffsets % colors.size] }

        /**
         * How many spins a second a spinner needs with the [overallDifficulty] of a beatmap.
         */
        fun spinnerRotationsPerSecond(overallDifficulty: Float) = 2 + 2 * overallDifficulty / 10f
    }
}

/**
 * Where a play is in its beatmap: its rate and its beat.
 */
class GameplayTiming {

    /**
     * The rate gameplay progresses at, from the mods and the playback rate of a replay.
     */
    var speedMultiplier = 1f

    /**
     * The length of a beat of the current timing point, in seconds.
     */
    var beatLength = 0.0

    /**
     * The time since the last beat, in seconds.
     */
    var currentBeatTime = 0.0

    /**
     * Whether the current effect point is a kiai.
     */
    var isKiai = false
}
