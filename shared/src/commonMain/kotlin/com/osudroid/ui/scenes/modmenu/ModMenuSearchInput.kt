package com.osudroid.ui.scenes.modmenu

import com.reco1l.verktex.data.dip
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.text.faSolidIcon
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * A search input field for filtering mods and mod presets in the mod menu.
 */
class ModMenuSearchInput : TextInput("") {
    /**
     * The function to call when the search term changes.
     */
    var onSearchTermUpdate: (searchTerm: String) -> Unit = {}

    private var lastValueChange: TimeMark? = null

    init {
        minWidth = 160f.dip
        maxWidth = 320f.dip
        trailingIcon = faSolidIcon(FAIcon.MagnifyingGlass)
        placeholder = "Search..."
    }

    override fun onValueChanged() {
        lastValueChange = TimeSource.Monotonic.markNow()
        super.onValueChanged()
    }

    override fun onUpdate(clock: FrameClock) {
        if (lastValueChange.let { it != null && it.elapsedNow() >= DEBOUNCE }) {
            onSearchTermUpdate(value)
            lastValueChange = null
        }

        super.onUpdate(clock)
    }

    companion object {
        private val DEBOUNCE = 200.milliseconds
    }
}