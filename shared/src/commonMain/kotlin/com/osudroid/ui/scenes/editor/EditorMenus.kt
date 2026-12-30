package com.osudroid.ui.scenes.editor

import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.px
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faRegularIcon
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed

// What the menus of the beatmap editor are made of.

private const val CHECK_ROOM = 32f

/**
 * Adds a button for each of [options], the [selected] one highlighted.
 */
fun <T> Dropdown.choices(options: List<T>, selected: () -> T?, name: (T) -> CharSequence, onSelect: (T) -> Unit) {
    val buttons = options.map { option ->
        option to addButton { text = name(option) }
    }

    fun updateSelected() = buttons.forEach { (option, button) -> button.isSelected = option == selected() }

    buttons.forEach { (option, button) ->
        button.onActionUp = {
            onSelect(option)
            updateSelected()
        }
    }
    updateSelected()
}

/**
 * Adds an option that's on or off, a row as the others with a check box at its right edge.
 */
fun Dropdown.addToggle(name: CharSequence, icon: Int?, value: Boolean, onChange: (Boolean) -> Unit) {
    var isOn = value
    val check = Text()

    fun updateCheck() {
        check.leadingIcon = if (isOn) faSolidIcon(FAIcon.SquareCheck) else faRegularIcon(FAIcon.Square)
    }

    addButton {
        text = name
        fixedWidthIcons = true
        leadingIcon = icon?.let(::faSolidIcon)
        // Room for the check box, as a submenu's row has for its arrow.
        padding = themed { buttonStyle[density].let { Padding(left = it.horizontalPadding, right = (it.horizontalPadding.toPixels() + CHECK_ROOM.dip.toPixels()).px) } }

        +check.apply {
            anchor = Anchor.CenterRight
            origin = Anchor.CenterRight
            x = CHECK_ROOM.dip
            fontSize = themed { buttonStyle[density].fontSize }
            iconSize = themed { buttonStyle[density].iconSize }
            color = Colors.White
        }
        onActionUp = {
            isOn = !isOn
            updateCheck()
            onChange(isOn)
        }
    }
    updateCheck()
}
