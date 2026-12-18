package com.osudroid.ui.hud.editor

import com.osudroid.resources.Res.string
import com.osudroid.ui.hud.HUDElement
import com.osudroid.ui.hud.HUDElementProperty
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Vec2
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.container.GridContainer
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.ui.form.FormControl
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.form.FormCheckbox
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.text.faSolidIcon
import kotlin.math.PI
import kotlin.math.atan2

/**
 * The menu of an element's properties in the HUD editor, opened from its handle: its anchor and origin (Auto, or one
 * of the nine points of a grid), its size (its aspect ratio or natural size restored, and whether the corner tips keep its proportions), its
 * place in the drawing order, rotation, skew and opacity, then the properties of its own kind
 * ([HUDElement.properties]), each in a submenu. Changes apply as they're made, through the [HUDEditorOverlay].
 */
object HUDElementMenu {

    /**
     * Sliders of the menu, by what they change, e.g. for the UI tests.
     */
    val sliders = mutableMapOf<String, FormSeekBar>()

    /**
     * The submenus of the last menu made, by their key: anchor, origin, size, order, rotation, skew, opacity, or a property's.
     */
    val submenus = mutableMapOf<String, Dropdown>()

    /**
     * The buttons of the anchor and origin submenus of the last menu made, by submenu and by the point they choose,
     * null for Auto.
     */
    val anchorButtons = mutableMapOf<String, Map<Vec2?, Button>>()

    /**
     * The menu of [element]'s properties, opened from [trigger].
     */
    fun create(trigger: Component, element: HUDElement, editor: HUDEditorOverlay): Dropdown {
        sliders.clear()
        submenus.clear()
        anchorButtons.clear()

        return Dropdown(trigger).apply {
            submenus["anchor"] = anchorSubmenu("anchor", string.hudEditor_anchor, { element.anchor.takeIf { element.isAnchorManual } }) {
                editor.setAnchor(element, it)
            }
            submenus["origin"] = anchorSubmenu("origin", string.hudEditor_origin, { element.origin.takeIf { element.isOriginManual } }) {
                editor.setOrigin(element, it)
            }

            submenus["size"] = addSubmenu({ text = string.hudEditor_size }) {
                addButton {
                    text = string.hudEditor_size_restoreAspectRatio
                    leadingIcon = faSolidIcon(FAIcon.RulerCombined)
                    onActionUp = { editor.restoreAspectRatio(element) }
                }
                addButton {
                    text = string.hudEditor_size_restoreNatural
                    leadingIcon = faSolidIcon(FAIcon.Compress)
                    onActionUp = { editor.restoreNaturalSize(element) }
                }
                addForm(FormCheckbox(editor.keepsAspectRatio).apply {
                    width = MENU_WIDTH.dip
                    label = string.hudEditor_size_keepAspectRatio
                    defaultValue = false
                    onValueChanged = { editor.keepsAspectRatio = it }
                })
            }

            submenus["order"] = addSubmenu({ text = string.hudEditor_order }) {
                addButton {
                    text = string.hudEditor_order_front
                    leadingIcon = faSolidIcon(FAIcon.AnglesUp)
                    onActionUp = { editor.bringToFront(element) }
                }
                addButton {
                    text = string.hudEditor_order_forward
                    leadingIcon = faSolidIcon(FAIcon.AngleUp)
                    onActionUp = { editor.bringForward(element) }
                }
                addButton {
                    text = string.hudEditor_order_backward
                    leadingIcon = faSolidIcon(FAIcon.AngleDown)
                    onActionUp = { editor.sendBackward(element) }
                }
                addButton {
                    text = string.hudEditor_order_back
                    leadingIcon = faSolidIcon(FAIcon.AnglesDown)
                    onActionUp = { editor.sendToBack(element) }
                }
            }

            submenus["rotation"] = addSubmenu({ text = string.hudEditor_rotation }) {
                slider("rotationX", "X", element.rotationX, 0f, -180f, 180f, 1f, ::degrees) { value ->
                    editor.transform(element) { rotationX = value }
                }
                slider("rotationY", "Y", element.rotationY, 0f, -180f, 180f, 1f, ::degrees) { value ->
                    editor.transform(element) { rotationY = value }
                }
                slider("rotationZ", "Z", element.rotationZ, 0f, -180f, 180f, 1f, ::degrees) { value ->
                    editor.transform(element) { rotationZ = value }
                }
            }

            submenus["skew"] = addSubmenu({ text = string.hudEditor_skew }) {
                slider("skewX", "X", element.skewX, 0f, -60f, 60f, 1f, ::degrees) { value ->
                    editor.transform(element) { skewX = value }
                }
                slider("skewY", "Y", element.skewY, 0f, -60f, 60f, 1f, ::degrees) { value ->
                    editor.transform(element) { skewY = value }
                }
            }

            submenus["opacity"] = addSubmenu({ text = string.hudEditor_opacity }) {
                slider("alpha", string.hudEditor_opacity, element.alpha, 1f, 0f, 1f, 0.01f, { formatString("%d%%", (it * 100).toInt()) }) { value ->
                    editor.transform(element) { alpha = value }
                }
            }

            for (property in element.properties) {
                when (property) {
                    is HUDElementProperty.Choice<*> -> {
                        @Suppress("UNCHECKED_CAST")
                        submenus[property.key] = choiceSubmenu(element, editor, property as HUDElementProperty.Choice<Any>)
                    }

                    is HUDElementProperty.Number -> submenus[property.key] = addSubmenu({ text = property.label }) {
                        slider(property.key, property.label, element[property], property.default, property.min, property.max, property.step, { formatString("%.2f", it) }) { value ->
                            editor.transform(element) { this[property] = value }
                        }
                    }

                    is HUDElementProperty.Toggle -> addForm(FormCheckbox(element[property]).apply {
                        width = MENU_WIDTH.dip
                        label = property.label
                        defaultValue = property.default
                        onValueChanged = { value -> editor.transform(element) { this[property] = value } }
                    })
                }
            }
        }
    }


    // A form in a row of the menu, inset as the menu's buttons are: forms have no padding of their own.
    private fun <T : FormControl<*, *>> Dropdown.addForm(form: T): T {
        // As wide as the menu's rows, the form filling what the inset leaves.
        form.width = fill()
        addItem(Container().apply {
            width = MENU_WIDTH.dip
            padding = themed { Padding(gap.sm) }
            +form
        })
        return form
    }

    private fun degrees(value: Float) = formatString("%d°", value.toInt())

    private fun Dropdown.slider(
        key: String,
        label: CharSequence,
        value: Float,
        default: Float,
        min: Float,
        max: Float,
        step: Float,
        format: (Float) -> String,
        onChange: (Float) -> Unit,
    ) {
        sliders[key] = addForm(FormSeekBar(default).apply {
            width = MENU_WIDTH.dip
            this.label = label
            control.min = min
            control.max = max
            control.step = step
            defaultValue = default
            valueFormatter = format
            this.value = value.coerceIn(min, max)
            onValueChanged = onChange
        })
    }

    // Auto, then the nine points of the element and the HUD in a grid, each where it is; selected is null for Auto.
    private fun Dropdown.anchorSubmenu(key: String, label: CharSequence, selected: () -> Vec2?, onSelect: (Vec2?) -> Unit) =
        addSubmenu({ text = label }) {
            val buttons = mutableMapOf<Vec2?, Button>()

            fun update() = buttons.forEach { (anchor, button) -> button.isSelected = anchor == selected() }

            fun Button.selects(anchor: Vec2?) = also {
                buttons[anchor] = it
                onActionUp = {
                    onSelect(anchor)
                    update()
                }
            }

            addButton {
                text = string.hudEditor_auto
                leadingIcon = faSolidIcon(FAIcon.Expand)
            }.selects(null)

            addItem(GridContainer().apply {
                anchor = Anchor.TopCenter
                origin = Anchor.TopCenter
                columns = 3
                columnSpacing = GRID_SPACING.dip
                rowSpacing = GRID_SPACING.dip
                padding = Padding(0f.dip, GRID_SPACING.dip)

                for (anchor in Anchor.all) {
                    +AnchorButton(anchor).selects(anchor)
                }
            })

            anchorButtons[key] = buttons
            update()
        }

    /**
     * A button of the grid of anchors, an arrow pointing towards its point, or a dot for the center.
     */
    private class AnchorButton(anchor: Vec2) : IconButton() {
        init {
            variant = Variant.Surface
            density = Density.Small
            width = GRID_BUTTON_SIZE.dip
            height = GRID_BUTTON_SIZE.dip

            val dx = anchor.x - 0.5f
            val dy = anchor.y - 0.5f
            if (dx == 0f && dy == 0f) {
                icon = FAIcon.CircleDot
            } else {
                icon = FAIcon.ArrowUp
                // Up is towards negative y: the angle from it, clockwise.
                iconComponent.rotationZ = atan2(dx, -dy) * 180f / PI.toFloat()
            }
        }
    }

    private fun <T : Any> Dropdown.choiceSubmenu(element: HUDElement, editor: HUDEditorOverlay, property: HUDElementProperty.Choice<T>) =
        addSubmenu({ text = property.label }) {
            val buttons = property.options.associateWith { option ->
                addButton { text = option.label }
            }

            fun update() = buttons.forEach { (option, button) -> button.isSelected = option.value == element[property] }

            buttons.forEach { (option, button) ->
                button.onActionUp = {
                    editor.transform(element) { this[property] = option.value }
                    update()
                }
            }
            update()
        }

    private const val MENU_WIDTH = 260f

    // The side of the anchor grid's buttons, and the space between them.
    private const val GRID_BUTTON_SIZE = 40f
    private const val GRID_SPACING = 4f
}
