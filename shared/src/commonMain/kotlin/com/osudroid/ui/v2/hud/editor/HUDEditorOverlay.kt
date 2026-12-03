package com.osudroid.ui.v2.hud.editor

import com.osudroid.resources.Res.string
import com.osudroid.skinning.config.OsuSkin
import com.osudroid.skinning.config.SkinConfigurationLoader
import com.osudroid.skinning.config.SkinJson
import com.osudroid.skinning.SkinFolders
import com.osudroid.ui.v2.hud.HUDElement
import com.osudroid.ui.v2.hud.HUDElementSkinData
import com.osudroid.ui.v2.hud.HUDOverlay
import com.osudroid.ui.v2.hud.HUDSkinData
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.dialog.MessageDialog
import com.reco1l.verktex.ui.toast.Toasts
import kotlinx.serialization.json.JsonObject
import okio.Path.Companion.toPath
import kotlin.math.abs

/**
 * The HUD editor, as osu!lazer's `SkinEditorOverlay`: an overlay over the HUD of the current player, which edits its
 * layout in place. Opened from a play's pause menu, over the paused play, or from the settings, over the HUD editor's
 * preview ([com.osudroid.game.play.EndlessPlayer]).
 *
 * It's added over the HUD's elements, sharing its space: each element gets a handle ([HUDElementOverlay]), and the
 * element pressed is selected, dragged, and snapped to the closest anchor. It takes every press while it's open but
 * those on the [selector], which adds elements. Back opens its menu ([onBackPress]): save, discard, reset to the
 * default layout or cancel. Once it's closed, the HUD is laid out again from the skin's layout.
 *
 * @param hud The HUD edited.
 * @param onClosed Called once the editor is closed.
 */
class HUDEditorOverlay(val hud: HUDOverlay, private val onClosed: () -> Unit) : Container() {

    /**
     * The elements' list, which adds them to the HUD.
     */
    val selector = HUDElementSelector(this)

    /**
     * The element selected, null when none is.
     */
    var selected: HUDElement? = null
        set(value) {
            if (field == value) {
                return
            }
            field = value

            for ((element, handle) in handles) {
                handle.isSelected = element == value
            }

            if (value != null) {
                // The element's layout as it was before it was first changed, which it can be restored to.
                restoreData.getOrPut(value) { value.getSkinData() }

                hud.bringToFront(value)
                handles[value]?.let {
                    // Above the other handles.
                    if (children.remove(it)) {
                        children.add(it)
                    }
                }
                selector.collapse()
            }
        }

    /**
     * Whether the editor is shown.
     */
    var isOpen = false
        private set

    private val handles = mutableMapOf<HUDElement, HUDElementOverlay>()

    private val restoreData = mutableMapOf<HUDElement, HUDElementSkinData>()

    // The element pressed, dragged while it's selected.
    private var pressed: HUDElement? = null
    private var wasSelected = false
    private var wasMoved = false
    private var lastX = 0f
    private var lastY = 0f


    init {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable

        // The HUD lives on the gameplay clock, which stands still while the play is paused: the editor animates on the
        // engine's.
        timing.source = Verktex.clock
    }


    /**
     * Shows the editor over its HUD, with every element of the layout, the hidden ones included.
     */
    fun open() {
        if (isOpen) {
            return
        }
        isOpen = true

        hud.editor = this
        hud.setSkinData(OsuSkin.current.hud, showsHidden = true)
        if (selector.parent == null) {
            Verktex.addOverlay(selector)
        }
        Toasts.show(string.hudEditor_back_for_menu)
    }

    /**
     * Closes the editor, the HUD laid out again from the skin's layout.
     */
    fun close() {
        if (!isOpen) {
            return
        }
        isOpen = false

        selected = null
        Verktex.removeOverlay(selector)
        hud.editor = null
        hud.setSkinData(OsuSkin.current.hud)
        onClosed()
    }

    /**
     * Collapses the selector when it's expanded, otherwise shows the editor's menu.
     */
    fun onBackPress() {
        if (selector.isExpanded) {
            selector.collapse()
            return
        }

        MessageDialog().apply {
            title = string.hudEditor_modal_title

            addButton {
                text = string.hudEditor_modal_save
                onActionUp = {
                    hide()
                    Toasts.showLong(string.hudEditor_saving)
                    save()
                    Toasts.showLong(string.hudEditor_saved)
                    close()
                }
            }
            addButton {
                text = string.hudEditor_modal_discard
                onActionUp = {
                    hide()
                    Toasts.showLong(string.hudEditor_discarded)
                    close()
                }
            }
            addButton {
                text = string.hudEditor_modal_reset
                onActionUp = {
                    hide()
                    load(HUDSkinData.Default)
                    Toasts.showLong(string.hudEditor_reset)
                }
            }
            addButton {
                text = string.hudEditor_modal_cancel
                onActionUp = { hide() }
            }
        }.show()
    }

    /**
     * Adds an element to the HUD, laid out from [data].
     */
    fun addElement(data: HUDElementSkinData) {
        hud.addElement(data, showsHidden = true)
        selector.collapse()
    }

    /**
     * Gives [element] the layout it had before it was first changed.
     */
    fun restore(element: HUDElement) {
        element.setSkinData(restoreData[element] ?: return)
    }

    /**
     * Removes [element] from the HUD.
     */
    fun remove(element: HUDElement) {
        if (selected == element) {
            selected = null
        }
        element.removeSelf()
    }

    // Lays the HUD out from layout, every change forgotten.
    private fun load(layout: HUDSkinData) {
        selected = null
        restoreData.clear()
        hud.setSkinData(layout, showsHidden = true)
    }

    /**
     * Saves the layout to the skin's skin.json, created when it has none. The rest of the file is kept as it is, what
     * rimu! doesn't read included.
     */
    private fun save() {
        val data = hud.getSkinData()

        val jsonFile = SkinFolders.path.toPath() / SkinConfigurationLoader.JSON_FILE
        val json = SkinConfigurationLoader.readJson(jsonFile) ?: JsonObject(emptyMap())
        val saved = JsonObject(json + ("HUD" to SkinJson.encodeToJsonElement(HUDSkinData.serializer(), data)))

        Platform.fileSystem.write(jsonFile) { writeUtf8(SkinJson.encodeToString(JsonObject.serializer(), saved)) }

        OsuSkin.current = OsuSkin.current.copy(hud = data)
    }


    //region Elements

    // Gives each element of the HUD a handle, dropping those of the elements removed.
    private fun updateHandles() {
        val elements = hud.elements

        val iterator = handles.entries.iterator()
        while (iterator.hasNext()) {
            val (element, handle) = iterator.next()

            if (element !in elements) {
                iterator.remove()
                restoreData.remove(element)
                handle.removeSelf()

                if (selected == element) {
                    selected = null
                }
            }
        }

        for (element in elements) {
            if (element !in handles) {
                val handle = HUDElementOverlay(element, this)
                handles[element] = handle
                this += handle
            }
        }
    }

    // The topmost element at the given point of the window.
    private fun elementAt(x: Float, y: Float, except: HUDElement? = null): HUDElement? {
        val elements = hud.elements
        for (i in elements.indices.reversed()) {
            val element = elements[i]
            if (element != except && element.containsScenePoint(x, y)) {
                return element
            }
        }
        return null
    }

    /**
     * Moves [element] by the given amount of the HUD's pixels, anchored to the closest point of the HUD.
     */
    fun move(element: HUDElement, deltaX: Float, deltaY: Float) {
        element.position += Vec2(deltaX, deltaY)
        applyClosestAnchorOrigin(element)
    }

    private fun applyClosestAnchorOrigin(element: HUDElement) {
        val drawSize = element.transformedSize
        val drawPosition = element.anchoredPosition + element.position - drawSize * element.origin
        val parentDrawSize = hud.measuredSize

        val relativeTopLeft = drawPosition / parentDrawSize
        val relativeTopRight = (drawPosition + Vec2(drawSize.x, 0f)) / parentDrawSize
        val relativeBottomRight = (drawPosition + drawSize) / parentDrawSize
        val relativeBottomLeft = (drawPosition + Vec2(0f, drawSize.y)) / parentDrawSize

        val closest = Anchor.all.minBy {
            minOf(
                abs(relativeTopLeft.distance(it)),
                abs(relativeTopRight.distance(it)),
                abs(relativeBottomRight.distance(it)),
                abs(relativeBottomLeft.distance(it))
            )
        }

        if (element.anchor != closest) {
            val previousAnchorOffset = element.anchoredPosition
            element.anchor = closest
            element.position -= element.anchoredPosition - previousAnchorOffset
        }

        if (element.origin != closest) {
            val previousOriginOffset = -(drawSize * element.origin)
            val originOffset = -(drawSize * closest)
            element.origin = closest
            element.scaleOrigin = closest
            element.position -= originOffset - previousOriginOffset
        }
    }

    //endregion


    override fun onDetached() {
        super.onDetached()

        // Its HUD left the scene with it.
        Verktex.removeOverlay(selector)
    }

    override fun onUpdate(clock: FrameClock) {
        updateHandles()
        super.onUpdate(clock)
    }

    override fun onInputEvent(event: InputEvent): Boolean {
        if (event !is PointerEvent) {
            return super.onInputEvent(event)
        }

        // The selector takes the presses over it.
        if (selector.isExpanded && event.x <= HUDElementSelector.SELECTOR_WIDTH) {
            return false
        }

        // The selected element's handle: its toolbar and resize tips.
        if (super.onInputEvent(event)) {
            return true
        }

        when (event.action) {
            PointerEvent.Action.Down -> {
                val element = elementAt(event.x, event.y)
                pressed = element

                if (element == null) {
                    selected = null
                    return true
                }

                wasSelected = selected == element
                wasMoved = false
                lastX = event.x
                lastY = event.y
                selected = element
            }

            PointerEvent.Action.Move -> {
                val element = pressed
                if (element != null && selected == element) {
                    // Pointers move in window pixels, the element in the HUD's.
                    val delta = hud.toLocalDelta(event.x - lastX, event.y - lastY)
                    move(element, delta.x, delta.y)
                    wasMoved = true

                    lastX = event.x
                    lastY = event.y
                }
            }

            PointerEvent.Action.Up -> {
                val element = pressed ?: return true
                pressed = null

                // Pressing the selected element again selects the one below it.
                if (wasSelected && !wasMoved) {
                    elementAt(event.x, event.y, except = element)?.let { selected = it }
                }
            }

            else -> pressed = null
        }

        // Nothing below the editor takes the presses while it's open.
        return true
    }
}
