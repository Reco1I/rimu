package com.osudroid.ui.v2.hud

import com.osudroid.scoring.Statistic

import com.reco1l.verktex.Verktex
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.data.Vec2

import com.osudroid.math.Vector2
import com.osudroid.ui.v2.hud.elements.HUDAccuracyCounter
import com.osudroid.ui.v2.hud.elements.HUDPieSongProgress
import com.osudroid.ui.v2.hud.elements.HUDScoreCounter
import com.reco1l.verktex.ui.container.ScalingContainer
import com.osudroid.ui.v2.hud.editor.HUDEditorOverlay
import com.osudroid.utils.updateThread
import com.reco1l.framework.forEachTolerant
import com.osudroid.beatmaps.constants.HitObjectType
import com.osudroid.beatmaps.hitobjects.HitObject
import kotlin.reflect.*

/**
 * The HUD of a play. As upstream, it's laid out for a screen [REFERENCE_WIDTH] pixels wide and
 * scaled up to the real one, its height following the screen's aspect ratio. The HUD editor ([editor]) is added over
 * its elements while it's open.
 */
class HUDOverlay(
    /**
     * The play this HUD shows.
     */
    val game: GameplayState
) : ScalingContainer(), IGameplayEvents {

    /**
     * The HUD editor open over this HUD, null when it isn't edited.
     */
    var editor: HUDEditorOverlay? = null
        set(value) {
            field?.removeSelf()
            field = value
            value?.let { +it }
        }

    /**
     * Whether the HUD is edited.
     */
    val isEditing: Boolean
        get() = editor != null

    /**
     * The elements of the HUD, back to front.
     */
    val elements: List<HUDElement>
        get() = children.filterIsInstance<HUDElement>()

    private var pendingDefaultLayout = false

    /**
     * Whether the default layout waits for the elements to be measured, applied on a later update.
     */
    val isLayoutPending: Boolean
        get() = pendingDefaultLayout


    init {
        referenceSize = Vec2(REFERENCE_WIDTH, REFERENCE_HEIGHT)
        mode = Mode.Width
    }


    override fun onUpdate(clock: FrameClock) {
        if (Verktex.scene != game.scene) {
            // Detach on the next tick to ensure that parent's entity list stays stable throughout this tick.
            updateThread { removeSelf() }
            return
        }

        super.onUpdate(clock)

        if (pendingDefaultLayout) {
            applyDefaultLayout()
        }
    }


    /**
     * Draws [element] over the others, below the editor.
     */
    fun bringToFront(element: HUDElement) {
        if (children.remove(element)) {
            children.add(element)
        }
        keepEditorInFront()
    }

    private fun keepEditorInFront() {
        val editor = editor ?: return
        if (children.remove(editor)) {
            children.add(editor)
        }
    }

    /**
     * Checks if the HUD has an element of the specified type.
     */
    fun hasElement(type: KClass<out HUDElement>): Boolean {
        return children.any { type.isInstance(it) }
    }

    /**
     * Adds an element to the HUD, unless it's hidden ([HUDElement.shouldBeShown]) and [showsHidden] is false.
     */
    fun addElement(data: HUDElementSkinData, showsHidden: Boolean = false) {
        // Skins may name element types this version doesn't have.
        val element = HUDElements[data.type]?.create?.invoke(game) ?: return

        if (!showsHidden && !element.shouldBeShown) {
            return
        }

        +element
        element.setSkinData(data)
        keepEditorInFront()
    }

    //region Skinning

    /**
     * Obtains the skin data of the HUD.
     */
    fun getSkinData(): HUDSkinData {
        return HUDSkinData(
            elements = elements.map { it.getSkinData() }
        )
    }

    /**
     * Lays the HUD out from [layoutData], its hidden elements included when [showsHidden] is true.
     */
    fun setSkinData(layoutData: HUDSkinData, showsHidden: Boolean = false) {
        elements.forEach { it.removeSelf() }

        // First pass: We attach everything so that elements can reference between them when
        // applying default layout.
        layoutData.elements.forEach { data -> addElement(data, showsHidden) }

        // The elements need to be measured first as the layout depends on their size.
        pendingDefaultLayout = layoutData == HUDSkinData.Default
    }

    private inline fun <reified T : HUDElement>getFirstOf() : T? {
        return children.firstOrNull { it is T } as? T
    }

    private fun applyDefaultLayout() {
        // The default layout is hardcoded to keep the original layout before the HUD editor was
        // implemented, as it used cross-references between elements that are not possible to be
        // set in the editor.
        val scoreCounter = getFirstOf<HUDScoreCounter>()
        val accuracyCounter = getFirstOf<HUDAccuracyCounter>()
        val pieSongProgress = getFirstOf<HUDPieSongProgress>()

        if (scoreCounter != null && scoreCounter.measuredSize.y <= 0f) {
            return
        }

        pendingDefaultLayout = false

        if (accuracyCounter != null) {
            accuracyCounter.position += Vec2(0f, (scoreCounter?.position?.y ?: 0f) + (scoreCounter?.measuredSize?.y ?: 0f))
        }

        if (pieSongProgress != null) {
            val accuracyPosition = accuracyCounter?.position ?: Vec2.Zero
            val accuracySize = accuracyCounter?.transformedSize ?: Vec2.Zero

            pieSongProgress.position = Vec2(accuracyPosition.x - accuracySize.x - 18f, accuracyPosition.y + accuracySize.y / 2f)
        }
    }

    //endregion

    //region Gameplay Events

    /**
     * Iterates over all the elements in the HUD.
     *
     * Note: If you need to remove elements you have to copy the list temporarily
     * using another method such as `filterIsInstance<HUDElement>()`.
     */
    inline fun forEachElement(action: (HUDElement) -> Unit) {
        // `action` may reorder `children` (e.g. selecting an  element moves it to front), which
        // would cause a `ConcurrentModificationException` if we used a regular `forEach`.
        // Inlined so that the per-frame callers below don't allocate a capturing lambda.
        elementChildren.forEachTolerant { if (it is HUDElement) action(it) }
    }

    /**
     * Exposes [children] to [forEachElement], since a public inline function cannot access protected members.
     */
    @PublishedApi
    internal val elementChildren: List<Component>
        get() = children

    override fun onGameplayUpdate(game: GameplayState, secondsElapsed: Float) {
        forEachElement { it.onGameplayUpdate(game, secondsElapsed) }
        editor?.selector?.onGameplayUpdate(game, secondsElapsed)
    }

    override fun onGameplayTouchDown(time: Float) {
        forEachElement { it.onGameplayTouchDown(time) }
        editor?.selector?.onGameplayTouchDown(time)
    }

    override fun onHitObjectLifetimeStart(obj: HitObject) {
        forEachElement { it.onHitObjectLifetimeStart(obj) }
        editor?.selector?.onHitObjectLifetimeStart(obj)
    }

    override fun onNoteHit(statistics: Statistic) {
        forEachElement { it.onNoteHit(statistics) }
        editor?.selector?.onNoteHit(statistics)
    }

    override fun onBreakStateChange(isBreak: Boolean) {
        forEachElement { it.onBreakStateChange(isBreak) }
        editor?.selector?.onBreakStateChange(isBreak)
    }

    override fun onAccuracyRegister(type: HitObjectType, accuracy: Float) {
        forEachElement { it.onAccuracyRegister(type, accuracy) }
        editor?.selector?.onAccuracyRegister(type, accuracy)
    }

    override fun onAimJudgement(objectPosition: Vector2, cursorPosition: Vector2, objectRadius: Float) {
        forEachElement { it.onAimJudgement(objectPosition, cursorPosition, objectRadius) }
        editor?.selector?.onAimJudgement(objectPosition, cursorPosition, objectRadius)
    }

    override fun onSeek() {
        forEachElement { it.onSeek() }
        editor?.selector?.onSeek()
    }

    //endregion

    companion object {
        /**
         * The width the HUD is laid out for.
         */
        const val REFERENCE_WIDTH = 1280f

        /**
         * The height the HUD is laid out for, on a 16:9 screen.
         */
        const val REFERENCE_HEIGHT = 720f
    }
}
