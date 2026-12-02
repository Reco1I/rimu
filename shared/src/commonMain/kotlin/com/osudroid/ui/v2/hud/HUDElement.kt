package com.osudroid.ui.v2.hud

import com.osudroid.scoring.Statistic
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings

import com.osudroid.math.Vector2
import com.osudroid.ui.v2.hud.elements.*
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Vec2
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.hitobjects.HitObject
import com.reco1l.verktex.data.px
import kotlin.reflect.KClass


/**
 * List all the elements that can be added to the HUD.
 */
@Suppress("EnumEntryName")
enum class HUDElements(val type: KClass<out HUDElement>, val create: (GameplayState) -> HUDElement) {

    accuracy_counter(HUDAccuracyCounter::class, { HUDAccuracyCounter() }),
    combo_counter(HUDComboCounter::class, { HUDComboCounter() }),
    health_bar(HUDHealthBar::class, { HUDHealthBar() }),
    pie_song_progress(HUDPieSongProgress::class, { HUDPieSongProgress() }),
    pp_counter(HUDPPCounter::class, { HUDPPCounter() }),
    score_counter(HUDScoreCounter::class, { HUDScoreCounter() }),
    ur_counter(HUDUnstableRateCounter::class, { HUDUnstableRateCounter() }),
    avg_offset_counter(HUDAverageOffsetCounter::class, { HUDAverageOffsetCounter() }),
    hit_error_meter(HUDBarHitErrorMeter::class, ::HUDBarHitErrorMeter),
    color_hit_error_meter(HUDColorHitErrorMeter::class, ::HUDColorHitErrorMeter),
    aim_error_meter(HUDAimErrorMeter::class, { HUDAimErrorMeter() }),
    linear_song_progress(HUDLinearSongProgress::class, { HUDLinearSongProgress() }),
    great_counter(HUDGreatCounter::class, { HUDGreatCounter() }),
    ok_counter(HUDOkCounter::class, { HUDOkCounter() }),
    meh_counter(HUDMehCounter::class, { HUDMehCounter() }),
    miss_counter(HUDMissCounter::class, { HUDMissCounter() }),
    bpm_counter(HUDBPMCounter::class, { HUDBPMCounter() }),
    notes_per_second_counter(HUDNotesPerSecondCounter::class, { HUDNotesPerSecondCounter() }),
    taps_per_second_counter(HUDTapsPerSecondCounter::class, { HUDTapsPerSecondCounter() }),
    back_button(HUDBackButton::class, ::HUDBackButton),
    leaderboard(HUDLeaderboard::class, ::HUDLeaderboard);

    companion object {
        operator fun get(type: KClass<out HUDElement>) = entries.first { it.type == type }
        operator fun get(name: String) = entries.find { it.name == name }
    }
}


/**
 * An element of the [HUDOverlay], laid out from its [HUDElementSkinData]. The HUD editor ([com.osudroid.ui.v2.hud.editor.HUDEditorOverlay])
 * moves and scales it.
 */
abstract class HUDElement : Container(), IGameplayEvents {

    /**
     * Returns the name of this element.
     */
    open val name
        get() = HUDElements[this::class].name.replace('_', ' ').replaceFirstChar { it.titlecase() }

    /**
     * Whether this [HUDElement] should be shown. The HUD editor shows every element.
     */
    open val shouldBeShown = !Settings[OsuSettings.HideInGameUI]


    /**
     * The position of this element relative to its anchor, in pixels.
     */
    var position = Vec2.Zero
        set(value) {
            field = value
            x = value.x.px
            y = value.y.px
        }

    /**
     * The point of the parent this element is anchored to, in pixels.
     */
    val anchoredPosition: Vec2
        get() {
            val parentBounds = parent?.bounds ?: return Vec2.Zero
            return Vec2(parentBounds.width * anchor.x, parentBounds.height * anchor.y)
        }

    /**
     * The size of this element accounting for its scale, in pixels.
     */
    val transformedSize
        get() = measuredSize * scale


    // Elements sized by their content take their natural size, as in stable, even past the HUD's
    // edges, e.g. a scorebar background made to cover a 1366x768 screen. Without this the HUD's
    // size would squeeze them.
    override fun adjustParentConstraints(constraints: LayoutConstraints) = constraints.copy(
        maxWidth = if (width is Dimension.ContentSizeFraction) Float.POSITIVE_INFINITY else constraints.maxWidth,
        maxHeight = if (height is Dimension.ContentSizeFraction) Float.POSITIVE_INFINITY else constraints.maxHeight
    )


    //region Skinning

    /**
     * Sets the skin data of the element.
     */
    open fun setSkinData(data: HUDElementSkinData?) {
        if (data == null) {
            return
        }

        position = data.position
        anchor = data.anchor
        origin = data.origin
        scale = data.scale
        scaleOrigin = data.origin
    }

    /**
     * Creates a [HUDElementSkinData] object with the current element's skin data.
     */
    open fun getSkinData() = HUDElementSkinData(
        type = HUDElements[this::class].name,
        anchor = anchor,
        origin = origin,
        scale = scale,
        position = position
    )

    //endregion

    //region Gameplay events

    override fun onGameplayUpdate(game: GameplayState, secondsElapsed: Float) {}

    override fun onGameplayTouchDown(time: Float) {}

    override fun onHitObjectLifetimeStart(obj: HitObject) {}

    override fun onNoteHit(statistics: Statistic) {}

    override fun onBreakStateChange(isBreak: Boolean) {}

    override fun onAccuracyRegister(type: HitObjectType, accuracy: Float) {}

    override fun onAimJudgement(objectPosition: Vector2, cursorPosition: Vector2, objectRadius: Float) {}

    override fun onSeek() {}

    //endregion
}
