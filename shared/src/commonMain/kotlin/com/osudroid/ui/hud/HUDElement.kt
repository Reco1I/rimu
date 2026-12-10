package com.osudroid.ui.hud

import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings

import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.Mat2
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.LayoutConstraints
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.hitobjects.HitObject
import com.reco1l.verktex.data.px
import kotlin.reflect.KClass
import kotlinx.serialization.json.JsonObject
import com.osudroid.ui.hud.elements.HUDAccuracyCounter
import com.osudroid.ui.hud.elements.HUDAimErrorMeter
import com.osudroid.ui.hud.elements.HUDAverageOffsetCounter
import com.osudroid.ui.hud.elements.HUDBPMCounter
import com.osudroid.ui.hud.elements.HUDBackButton
import com.osudroid.ui.hud.elements.HUDBarHitErrorMeter
import com.osudroid.ui.hud.elements.HUDColorHitErrorMeter
import com.osudroid.ui.hud.elements.HUDComboCounter
import com.osudroid.ui.hud.elements.HUDGreatCounter
import com.osudroid.ui.hud.elements.HUDHealthBar
import com.osudroid.ui.hud.elements.HUDLeaderboard
import com.osudroid.ui.hud.elements.HUDLinearSongProgress
import com.osudroid.ui.hud.elements.HUDMehCounter
import com.osudroid.ui.hud.elements.HUDMissCounter
import com.osudroid.ui.hud.elements.HUDNotesPerSecondCounter
import com.osudroid.ui.hud.elements.HUDOkCounter
import com.osudroid.ui.hud.elements.HUDPPCounter
import com.osudroid.ui.hud.elements.HUDPieSongProgress
import com.osudroid.ui.hud.elements.HUDScoreCounter
import com.osudroid.ui.hud.elements.HUDTapsPerSecondCounter
import com.osudroid.ui.hud.elements.HUDUnstableRateCounter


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
 * An element of the [HUDOverlay], laid out from its [HUDElementSkinData]. The HUD editor ([com.osudroid.ui.hud.editor.HUDEditorOverlay])
 * moves and resizes it ([resize]).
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
     * Whether the element lays its content out in the size it's given ([layoutSize]), e.g. a bar that lengthens:
     * otherwise its content keeps its natural size and is stretched to the size it's given, through its scale.
     */
    open val isLaidOutInBox: Boolean
        get() = false

    /**
     * The width and height the player gave the element, in the HUD's pixels before its scale, or null for its
     * natural size: only for elements laid out in a box ([isLaidOutInBox]).
     */
    var layoutSize: Vec2? = null
        set(value) {
            field = value
            applyLayoutSize(value)
        }

    /**
     * Gives the element the width and height of [size], or its natural ones when it's null: implemented by the
     * elements laid out in a box ([isLaidOutInBox]).
     */
    protected open fun applyLayoutSize(size: Vec2?) {}

    /**
     * The size the element has when it's neither scaled nor given a size: an element laid out in a box gives the one
     * its [applyLayoutSize] gives it without a size.
     */
    open val naturalSize: Vec2
        get() = measuredSize

    /**
     * The smallest size the element can be drawn at, in the HUD's pixels.
     */
    open val minimumSize: Vec2
        get() = measuredSize * MIN_SCALE

    /**
     * The size of the element before its scale: its [layoutSize] as soon as it's given, before it's laid out again.
     */
    val size: Vec2
        get() = layoutSize ?: measuredSize

    /**
     * The size of this element accounting for its scale, in pixels.
     */
    val transformedSize
        get() = Vec2(size.x * scaleX, size.y * scaleY)

    /**
     * The transformation from this element's space to the HUD's, as it's drawn, from its current values rather than
     * those of its last frame: scaled, skewed and rotated around its [origin] (see [setTransformOrigin]), then placed.
     */
    fun localToHUDMatrix() = Mat2().apply {
        val pivot = size * origin
        translate(-pivot.x, -pivot.y)
        scale(scaleX, scaleY)
        skew(skewX, skewY)
        rotate3D(rotationX, rotationY)
        rotate(rotationZ)
        translate(pivot.x, pivot.y)

        val topLeft = anchoredPosition + position - pivot
        translate(topLeft.x, topLeft.y)
    }

    /**
     * The corners of the element as it's drawn, in the HUD's space: top left, top right, bottom right, bottom left.
     */
    fun transformedCorners(): List<Vec2> {
        val matrix = localToHUDMatrix()
        val size = size
        return listOf(
            matrix.transform(0f, 0f),
            matrix.transform(size.x, 0f),
            matrix.transform(size.x, size.y),
            matrix.transform(0f, size.y),
        )
    }

    /**
     * Gives the element the size [drawn] as it's drawn (scaled, before it's skewed and rotated), keeping the point
     * [fixed] of it (in fractions of its size) where it is: laid out in that size if it's [isLaidOutInBox], otherwise
     * stretched to it.
     */
    fun resize(drawn: Vec2, fixed: Vec2) {
        val natural = measuredSize
        if (!isLaidOutInBox && (natural.x <= 0f || natural.y <= 0f)) {
            return
        }

        val minimum = minimumSize
        var target = Vec2(maxOf(drawn.x, minimum.x), maxOf(drawn.y, minimum.y))
        if (!isLaidOutInBox) {
            target = Vec2(minOf(target.x, natural.x * MAX_SCALE), minOf(target.y, natural.y * MAX_SCALE))
        }

        val previous = transformedSize

        if (isLaidOutInBox) {
            layoutSize = Vec2(target.x / scaleX, target.y / scaleY)
        } else {
            scaleX = target.x / natural.x
            scaleY = target.y / natural.y
        }

        // The fixed point moved by its distance to the origin times the change of size, skewed and rotated as the
        // element is: it's moved back.
        val linear = Mat2().apply {
            skew(skewX, skewY)
            rotate3D(rotationX, rotationY)
            rotate(rotationZ)
        }
        val offset = (fixed - origin) * (previous - target)
        position += linear.transform(offset.x, offset.y) - linear.transform(0f, 0f)
    }


    // Elements sized by their content take their natural size, as in stable, even past the HUD's
    // edges, e.g. a scorebar background made to cover a 1366x768 screen. Without this the HUD's
    // size would squeeze them.
    override fun adjustParentConstraints(constraints: LayoutConstraints) = constraints.copy(
        maxWidth = if (width is Dimension.ContentSizeFraction) Float.POSITIVE_INFINITY else constraints.maxWidth,
        maxHeight = if (height is Dimension.ContentSizeFraction) Float.POSITIVE_INFINITY else constraints.maxHeight
    )


    //region Skinning

    /**
     * Whether the [anchor] was chosen by the player, see [HUDElementSkinData.isAnchorManual].
     */
    var isAnchorManual = false

    /**
     * Whether the [origin] was chosen by the player, see [HUDElementSkinData.isOriginManual].
     */
    var isOriginManual = false

    // What the skin data had that the element doesn't read, written back as it was.
    private var skinProperties = JsonObject(emptyMap())
    private var skinExtra = JsonObject(emptyMap())

    /**
     * The settings of its own this kind of element has, e.g. a counter's font: their values are kept in its skin
     * data's `properties`, read with [get] and changed with [set].
     */
    open val properties: List<HUDElementProperty<*>>
        get() = emptyList()

    private val propertyValues = mutableMapOf<String, Any>()

    /**
     * The value of [property], its default unless the skin or the player changed it.
     */
    @Suppress("UNCHECKED_CAST")
    operator fun <T : Any> get(property: HUDElementProperty<T>): T = propertyValues[property.key] as T? ?: property.default

    /**
     * Changes the value of [property], written to the skin data unless it's its default.
     */
    operator fun <T : Any> set(property: HUDElementProperty<T>, value: T) {
        propertyValues[property.key] = value
        skinProperties = JsonObject(
            if (value == property.default) skinProperties - property.key
            else skinProperties + (property.key to property.encode(value))
        )
        onPropertyChanged(property)
    }

    /**
     * Applies the value of [property], called as the skin data is set and as the property changes.
     */
    protected open fun onPropertyChanged(property: HUDElementProperty<*>) {}

    /**
     * Sets the skin data of the element.
     */
    open fun setSkinData(data: HUDElementSkinData?) {
        if (data == null) {
            return
        }

        position = data.position
        anchor = data.anchor
        setTransformOrigin(data.origin)
        scaleX = data.scaleX
        scaleY = data.scaleY
        if (isLaidOutInBox) layoutSize = data.size
        rotationX = data.rotationX
        rotationY = data.rotationY
        rotationZ = data.rotationZ
        skewX = data.skewX
        skewY = data.skewY
        alpha = data.alpha
        isAnchorManual = data.isAnchorManual
        isOriginManual = data.isOriginManual
        skinProperties = data.properties
        skinExtra = data.extra

        propertyValues.clear()
        for (property in properties) {
            // A value this version can't read stays in skinProperties as it was.
            data.properties[property.key]?.let { property.decode(it) }?.let { propertyValues[property.key] = it }
            onPropertyChanged(property)
        }
    }

    /**
     * Sets the [origin] of the element, which it's also scaled, rotated and skewed around.
     */
    fun setTransformOrigin(value: Vec2) {
        origin = value
        scaleOrigin = value
        rotationOrigin = value
        skewOrigin = value
    }

    /**
     * Creates a [HUDElementSkinData] object with the current element's skin data.
     */
    open fun getSkinData() = HUDElementSkinData(
        type = HUDElements[this::class].name,
        position = position,
        anchor = anchor,
        origin = origin,
        scaleX = scaleX,
        scaleY = scaleY,
        size = layoutSize,
        rotationX = rotationX,
        rotationY = rotationY,
        rotationZ = rotationZ,
        skewX = skewX,
        skewY = skewY,
        alpha = alpha,
        isAnchorManual = isAnchorManual,
        isOriginManual = isOriginManual,
        properties = skinProperties,
        extra = skinExtra,
    )

    //endregion

    //region Gameplay events

    /**
     * Binds the element to the score and health of [game], through [bindings]: called once it's added to the HUD.
     */
    open fun bindTo(game: GameplayState) {}

    override fun onGameplayUpdate(game: GameplayState, secondsElapsed: Float) {}

    override fun onGameplayTouchDown(time: Float) {}

    override fun onHitObjectLifetimeStart(obj: HitObject) {}

    override fun onBreakStateChange(isBreak: Boolean) {}

    override fun onSeek() {}

    //endregion


    companion object {

        /**
         * The factors an element stretched to its size ([isLaidOutInBox] false) can be scaled by on each axis.
         */
        const val MIN_SCALE = 0.1f
        const val MAX_SCALE = 10f
    }
}
