package com.osudroid.ui.hud.editor

import com.osudroid.resources.Res.string
import com.osudroid.skinning.config.OsuSkin
import com.osudroid.skinning.config.SkinJson
import com.osudroid.skinning.Skin
import com.osudroid.ui.hud.HUDElement
import com.osudroid.ui.hud.HUDElementSkinData
import com.osudroid.ui.hud.HUDOverlay
import com.osudroid.ui.hud.HUDSkinData
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.input.PointerEvent
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.reco1l.verktex.ui.toast.Toasts
import kotlinx.serialization.json.JsonObject
import com.osudroid.OsuGame
import kotlinx.coroutines.launch

/**
 * The HUD editor, as osu!lazer's `SkinEditorOverlay`: an overlay over the HUD of the current player, which edits its
 * layout in place. Opened from a play's pause menu, over the paused play, or from the settings, over the HUD editor's
 * preview ([com.osudroid.game.play.EndlessPlayer]).
 *
 * It's added over the HUD's elements, sharing its space: each element gets a handle ([HUDElementOverlay]), and the
 * element pressed is selected, dragged, and snapped to the closest anchor unless its anchor and origin were chosen by
 * hand. It takes every press while it's open. Its actions are on a floating [toolbar], over the window: adding an
 * element from the [picker], and resetting to the default layout, discarding or saving the changes, each confirmed.
 * The [layers] panel lists them, frontmost first. Back closes what's open, then leaves, asking first when there are changes ([onBackPress]). Once it's closed, the
 * HUD is laid out again from the skin's layout.
 *
 * @param hud The HUD edited.
 * @param onClosed Called once the editor is closed.
 */
class HUDEditorOverlay(val hud: HUDOverlay, private val onClosed: () -> Unit) : Container() {

    /**
     * The fullscreen grid elements are added from.
     */
    val picker = HUDElementPicker(this)

    /**
     * The editor's actions, floating over the window.
     */
    val toolbar = HUDEditorToolbar(this)

    /**
     * The panel listing the elements, frontmost first, opened from the [toolbar].
     */
    val layers = HUDLayerPanel(this)

    /**
     * Whether the layout differs from the one the editor was opened with: a change undone, by hand or restoring the
     * element, isn't one.
     */
    val hasChanges
        get() = isOpen && openedData.let { it != null && hud.getSkinData() != it }

    // The layout as the editor laid it out when it was opened, once the default layout placed its elements.
    private var openedData: HUDSkinData? = null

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

                // The drawing order isn't changed by selecting: its handle alone is brought above the others.
                handles[value]?.let {
                    // Above the other handles.
                    if (children.remove(it)) {
                        children.add(it)
                    }
                    if (it.backdrop.parent == underlay) {
                        it.backdrop.removeSelf()
                        underlay += it.backdrop
                    }
                }
            }
        }

    /**
     * Whether the editor is shown.
     */
    var isOpen = false
        private set

    private val handles = mutableMapOf<HUDElement, HUDElementOverlay>()

    // Behind the HUD's elements, where the handles draw their tints and outlines.
    private val underlay = Container().apply {
        width = Dimension.FillAvailable
        height = Dimension.FillAvailable
        timing.source = Verktex.clock
    }

    /**
     * The handle of [element], null until the editor's next update after it's added.
     */
    fun handleOf(element: HUDElement) = handles[element]

    private val restoreData = mutableMapOf<HUDElement, HUDElementSkinData>()

    // The fingers that pressed the editor: only their moves and releases are its, those of presses that started on
    // something else (e.g. a button next to the HUD) are left to it.
    private val pressedPointers = mutableSetOf<Int>()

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
        openedData = null
        hud.addBehindElements(underlay)
        if (toolbar.parent == null) {
            Verktex.addOverlay(toolbar)
        }
        toolbar.wake()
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
        picker.hide()
        layers.dismiss()
        Verktex.removeOverlay(toolbar)
        underlay.removeSelf()
        hud.editor = null
        hud.setSkinData(OsuSkin.current.hud)
        onClosed()
    }

    /**
     * Closes the picker or the selected element's menu when one is open, otherwise deselects the element, otherwise
     * leaves the editor, asking first when there are changes.
     */
    fun onBackPress() {
        when {
            picker.isShown -> picker.hide()
            layers.isShown -> layers.hide()
            selected?.let { handles[it]?.closeMenu() } == true -> Unit
            selected != null -> selected = null
            else -> leave()
        }
    }

    /**
     * Leaves the editor, asking first whether to discard the changes when there are.
     */
    fun leave() {
        if (hasChanges) confirmDiscard() else close()
    }

    /**
     * Shows the [picker].
     */
    fun showPicker() {
        selected = null
        picker.show()
    }

    /**
     * Shows or hides the [layers] panel.
     */
    fun toggleLayers() {
        if (layers.isShown) layers.hide() else layers.show()
    }

    /**
     * Resets the layout to the default once confirmed, the editor staying open.
     */
    fun confirmReset() = confirm(string.hudEditor_confirm_reset_title, string.hudEditor_confirm_reset_text) {
        load(HUDSkinData.Default)
        Toasts.show(string.hudEditor_reset)
    }

    /**
     * Leaves the editor without saving once confirmed.
     */
    fun confirmDiscard() = confirm(string.hudEditor_confirm_discard_title, string.hudEditor_confirm_discard_text) {
        Toasts.show(string.hudEditor_discarded)
        close()
    }

    /**
     * Saves the layout to the skin and leaves the editor once confirmed.
     */
    fun confirmSave() = confirm(string.hudEditor_confirm_save_title, string.hudEditor_confirm_save_text) {
        save()
        Toasts.show(string.hudEditor_saved)
        close()
    }

    /**
     * The confirmation shown last, e.g. for the UI tests to answer it.
     */
    var confirmation: ConfirmDialog? = null
        private set

    private fun confirm(title: CharSequence, text: CharSequence, onConfirm: () -> Unit) {
        confirmation = ConfirmDialog().apply {
            this.title = title
            this.text = text
            this.onConfirm = onConfirm
            show()
        }
    }

    /**
     * Adds an element of the type named [type] to the HUD, in its center, and selects it.
     */
    fun addElement(type: String) {
        val element = hud.addElement(HUDElementSkinData(type), showsHidden = true) ?: return
        updateHandles()
        selected = element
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
     * rimu! doesn't read included. The skin's files are in the file store, so it's a new file there.
     */
    private fun save() {
        val data = hud.getSkinData()
        val json = Skin.readJson() ?: JsonObject(emptyMap())
        val saved = JsonObject(json + ("HUD" to SkinJson.encodeToJsonElement(HUDSkinData.serializer(), data)))

        OsuSkin.current = OsuSkin.current.copy(hud = data)
        OsuGame.scope.launch { Skin.writeJson(saved) }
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
                handle.backdrop.removeSelf()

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
                underlay += handle.backdrop
            }
        }
    }

    // The element at the given point of the window: the selected one when it's there, so it can be dragged when others
    // cover it, otherwise the topmost one.
    private fun elementAt(x: Float, y: Float, except: HUDElement? = null): HUDElement? {
        selected?.let {
            if (except == null && it.containsScenePoint(x, y)) {
                return it
            }
        }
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

    /**
     * Moves [element] to [index] in the drawing order (0 is drawn first, at the back).
     */
    fun reorder(element: HUDElement, index: Int) {
        val from = hud.elements.indexOf(element)
        if (from == -1 || from == index.coerceIn(0, hud.elements.size - 1)) {
            return
        }
        hud.moveElement(element, index)
    }

    /**
     * Draws [element] over every other element.
     */
    fun bringToFront(element: HUDElement) = reorder(element, hud.elements.size - 1)

    /**
     * Draws [element] over the element right above it.
     */
    fun bringForward(element: HUDElement) = reorder(element, hud.elements.indexOf(element) + 1)

    /**
     * Draws [element] under the element right below it.
     */
    fun sendBackward(element: HUDElement) = reorder(element, (hud.elements.indexOf(element) - 1).coerceAtLeast(0))

    /**
     * Draws [element] under every other element.
     */
    fun sendToBack(element: HUDElement) = reorder(element, 0)

    private fun applyClosestAnchorOrigin(element: HUDElement) {
        if (element.isAnchorManual && element.isOriginManual) {
            return
        }

        val hudSize = hud.measuredSize
        val corners = element.transformedCorners().map { Vec2(it.x / hudSize.x, it.y / hudSize.y) }
        val closest = Anchor.all.minBy { anchor -> corners.minOf { it.distance(anchor) } }

        if (!element.isAnchorManual) {
            moveAnchor(element, closest)
        }
        if (!element.isOriginManual) {
            moveOrigin(element, closest)
        }
    }

    /**
     * Gives [element] the anchor [anchor], chosen by the player, or picks the closest one again when it's null (Auto).
     * The element stays where it is.
     */
    fun setAnchor(element: HUDElement, anchor: Vec2?) {
        element.isAnchorManual = anchor != null
        if (anchor != null) moveAnchor(element, anchor) else applyClosestAnchorOrigin(element)
    }

    /**
     * Gives [element] the origin [origin], chosen by the player, or picks the closest one again when it's null (Auto).
     * The element stays where it is.
     */
    fun setOrigin(element: HUDElement, origin: Vec2?) {
        element.isOriginManual = origin != null
        if (origin != null) moveOrigin(element, origin) else applyClosestAnchorOrigin(element)
    }

    /**
     * Changes the transforms of [element] through [change], e.g. its rotation, its anchor and origin picked again
     * unless chosen by the player.
     */
    fun transform(element: HUDElement, change: HUDElement.() -> Unit) {
        element.change()
        applyClosestAnchorOrigin(element)
    }

    /**
     * Gives [element] the size [drawn] as it's drawn, keeping its point [fixed] in place (see [HUDElement.resize]), its
     * anchor and origin picked again unless chosen by the player.
     */
    fun resize(element: HUDElement, drawn: Vec2, fixed: Vec2) {
        element.resize(drawn, fixed)
        applyClosestAnchorOrigin(element)
    }

    /**
     * Whether the corner tips keep the proportions of the element they size.
     */
    var keepsAspectRatio = false

    /**
     * Gives [element] the proportions of its [natural size][HUDElement.naturalSize], keeping its drawn width and its
     * origin in place.
     */
    fun restoreAspectRatio(element: HUDElement) {
        val natural = element.naturalSize
        if (natural.x <= 0f || natural.y <= 0f) return
        val width = element.transformedSize.x
        resize(element, Vec2(width, width * natural.y / natural.x), element.origin)
    }

    /**
     * Gives [element] its [natural size][HUDElement.naturalSize], unscaled, keeping its origin in place.
     */
    fun restoreNaturalSize(element: HUDElement) {
        val natural = element.naturalSize
        if (element.isLaidOutInBox) {
            resize(element, natural * Vec2(element.scaleX, element.scaleY), element.origin)
            element.layoutSize = null
        } else {
            resize(element, natural, element.origin)
        }
    }

    private fun moveAnchor(element: HUDElement, anchor: Vec2) {
        if (element.anchor == anchor) return
        val previous = element.anchoredPosition
        element.anchor = anchor
        element.position -= element.anchoredPosition - previous
    }

    // The element is transformed around its origin, so it's moved by the transformed offset between both.
    private fun moveOrigin(element: HUDElement, origin: Vec2) {
        if (element.origin == origin) return
        val matrix = element.localToHUDMatrix()
        val offset = element.size * (origin - element.origin)
        element.position += matrix.transform(offset.x, offset.y) - matrix.transform(0f, 0f)
        element.setTransformOrigin(origin)
    }

    //endregion


    override fun onDetached() {
        super.onDetached()

        // Its HUD left the scene with it.
        picker.hide()
        layers.dismiss()
        Verktex.removeOverlay(toolbar)
    }

    override fun onUpdate(clock: FrameClock) {
        if (openedData == null && isOpen && !hud.isLayoutPending) {
            openedData = hud.getSkinData()
        }
        updateHandles()
        super.onUpdate(clock)
    }

    // The arrow keys move the selected element a pixel at a time, ten with Shift.
    private fun onKeyboardEvent(event: KeyboardEvent): Boolean {
        val element = selected ?: return false
        val direction = when (event.key) {
            KeyboardEvent.Key.Left -> Vec2(-1f, 0f)
            KeyboardEvent.Key.Right -> Vec2(1f, 0f)
            KeyboardEvent.Key.Up -> Vec2(0f, -1f)
            KeyboardEvent.Key.Down -> Vec2(0f, 1f)
            else -> return false
        }
        if (event.action == KeyboardEvent.Action.Down) {
            nudge(element, direction * if (event.shiftPressed) 10f else 1f)
        }
        return true
    }

    /**
     * Moves [element] by [delta], in the HUD's pixels, as the arrow pad and keys do.
     */
    fun nudge(element: HUDElement, delta: Vec2) = move(element, delta.x, delta.y)

    override fun onInputEvent(event: InputEvent): Boolean {
        if (event is KeyboardEvent) {
            return onKeyboardEvent(event) || super.onInputEvent(event)
        }
        if (event !is PointerEvent) {
            return super.onInputEvent(event)
        }

        if (event.action == PointerEvent.Action.Down) {
            if (!containsScenePoint(event.x, event.y)) {
                return false
            }
            pressedPointers += event.pointerId
        } else if (event.pointerId !in pressedPointers) {
            return false
        } else if (event.action != PointerEvent.Action.Move) {
            pressedPointers -= event.pointerId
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
