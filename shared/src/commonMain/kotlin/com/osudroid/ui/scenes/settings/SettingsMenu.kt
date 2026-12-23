package com.osudroid.ui.scenes.settings

import com.osudroid.resources.Res
import com.reco1l.verktex.ui.control.textInput
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.extendIntoSafeArea
import com.osudroid.OsuGame
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.settings.SettingKey
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.scenes.ScaffoldScene
import com.osudroid.ui.scenes.settings.SettingsOption.Type
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.ui.fadeIn
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.transformSequence
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.container.scrollableContainer
import com.reco1l.verktex.ui.control.Select
import com.reco1l.verktex.ui.form.FormControl
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.form.FormSelect
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.form.FormCheckbox
import com.reco1l.verktex.ui.form.FormColorPicker
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import kotlin.math.ceil
import kotlin.math.log10
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent


/**
 * @param initialSection The section shown first, otherwise the room's or the player's in
 * multiplayer and the general one in singleplayer.
 */
class SettingsMenu(private val initialSection: SettingsSection? = null) : ScaffoldScene() {

    // Back goes back a section or leaves the settings, once no component consumed it.
    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event is KeyboardEvent && event.isBackPress) {
            back()
            return true
        }
        return false
    }

    private var selectedSection = SettingsSection.General

    private lateinit var sectionScroll: ScrollableContainer
    private lateinit var sectionContainer: LinearContainer
    private lateinit var sidebar: Container

    private val playfieldAreaDisplay = PlayfieldAreaDisplay()

    // The sections of the sidebar, in its order, which a search looks through.
    private val shownSections = ArrayList<SettingsSection>()

    private lateinit var searchInput: TextInput

    // The query whose results are shown, empty while a section is.
    private var searchQuery = ""

    // How long the query typed has stayed the same, in seconds on the scene's clock, NaN when it was searched: it's
    // searched once it stays the same for a moment.
    private var queryAge = Float.NaN


    init {
        background = Background.Color(themed { palette.surface })

        topBar {
            textButton {
                text = "Back"
                leadingIcon = faSolidIcon(FAIcon.ArrowLeft)
                alignment = Anchor.CenterLeft
                onActionUp = { back() }
            }

            searchInput = textInput {
                width = 280f.dip
                anchor = Anchor.CenterRight
                origin = Anchor.CenterRight
                key = "search"
                placeholder = Res.string.settings_search_hint
                trailingIcon = faSolidIcon(FAIcon.MagnifyingGlass)
                onValueChange = { value ->
                    // A query typed is searched once it stays the same, one cleared shows the section at once.
                    if (value.isBlank()) {
                        search("")
                    } else {
                        queryAge = 0f
                    }
                }
                onConfirm = { search(searchInput.value) }
            }
        }

        body {
            linearContainer {
                width = fill()
                height = fill()
                orientation = Orientation.Horizontal

                // Sections
                sidebar = scrollableContainer {
                    minWidth = 240f.dip
                    height = fill()
                    scrollAxes = Axis.Y
                    padding = Padding(16f.px)

                    linearContainer {
                        width = fill()
                        orientation = Orientation.Vertical
                        spacing = themed { gap.xs }

                        // In a room its settings come first, and the ones only meant for the menu are hidden.
                        if (OsuGame.multiplayer != null) {
                            sidebarCaption("Multiplayer")
                            +SectionButton(SettingsSection.Player, FAIcon.User)
                            if (OsuGame.multiplayer?.isRoomHost == true) {
                                +SectionButton(SettingsSection.Room, FAIcon.UserGroup)
                            }
                            sidebarCaption("Game")
                        } else {
                            +SectionButton(SettingsSection.General, FAIcon.Gears)
                        }

                        +SectionButton(SettingsSection.Skin, FAIcon.Paintbrush)
                        +SectionButton(SettingsSection.Gameplay, FAIcon.Gamepad)
                        if (graphicsSection.isNotEmpty()) {
                            +SectionButton(SettingsSection.Graphics, FAIcon.Display)
                        }
                        +SectionButton(SettingsSection.Audio, FAIcon.Headphones)
                        if (OsuGame.multiplayer == null) {
                            +SectionButton(SettingsSection.Library, FAIcon.Book)
                        }
                        +SectionButton(SettingsSection.Input, FAIcon.ComputerMouse)
                        +SectionButton(SettingsSection.Advanced, FAIcon.ScrewdriverWrench)
                    }
                }

                sectionScroll = scrollableContainer {
                    scrollAxes = Axis.Y
                    width = fill()
                    height = fill()

                    container {
                        padding = extendIntoSafeArea()
                        width = fill()

                        sectionContainer = linearContainer {
                            orientation = Orientation.Vertical
                            width = fill()
                            spacing = themed { gap.lg }
                            padding = themed { Padding(gap.xl, gap.lg) }
                        }
                    }
                }
            }
        }

        +playfieldAreaDisplay

        onPlayfieldChanged = { playfieldAreaDisplay.update() }

        selectedSection = when {
            initialSection != null -> initialSection
            OsuGame.multiplayer?.isRoomHost == true -> SettingsSection.Room
            OsuGame.multiplayer != null -> SettingsSection.Player
            else -> SettingsSection.General
        }
        // The section is generated in onEnter.
    }


    override fun onUpdate(clock: FrameClock) {
        if (!queryAge.isNaN()) {
            queryAge += clock.elapsedFrameTime

            if (queryAge > QUERY_DEBOUNCE) {
                search(searchInput.value)
            }
        }
        super.onUpdate(clock)
    }

    // Values may have changed elsewhere meanwhile, e.g. the offset in its calibration.
    override fun onEnter() {
        super.onEnter()
        if (searchQuery.isEmpty()) {
            generateSection(contentOf(selectedSection))
        } else {
            showSearchResults()
        }

        // Entrance: the sidebar and then the section rise.
        listOf(sidebar, sectionScroll).forEachIndexed { index, part ->
            part.clearTransforms()
            part.alpha = 0f
            part.translationY = 32f.dip
            part.transformSequence(0.05f + index * 0.05f) {
                fadeIn(0.4f, Easing.OutCubic)
                translateToY(0f, 0.55f, Easing.OutCubic)
            }
        }
    }

    private fun contentOf(section: SettingsSection) = when (section) {
        SettingsSection.Player -> playerSection
        SettingsSection.Room -> roomSection
        SettingsSection.General -> generalSection
        SettingsSection.Skin -> skinSection
        SettingsSection.Gameplay -> gameplaySection
        SettingsSection.Graphics -> graphicsSection
        SettingsSection.Audio -> audioSection
        SettingsSection.Library -> librarySection
        SettingsSection.Input -> inputSection
        SettingsSection.Advanced -> advancedSection
    }

    private fun LinearContainer.sidebarCaption(caption: String) = text {
        color = themed { palette.accent }
        text = caption
        alpha = 0.6f
        fontSettings = themed { typography.caption }
        padding = themed { Padding(gap.sm, gap.xs) }
    }


    /**
     * Leaves the menu, applying the changed preferences the same way the legacy settings screen does.
     */
    fun back() {
        onPlayfieldChanged = null

        if (OsuGame.multiplayer != null) {
            if (OsuGame.multiplayer?.isConnected == true) {
                OsuGame.multiplayer?.roomScene?.chat?.show()
                OsuGame.multiplayer?.roomScene?.updatePlayerList()
            }
        } else {
            OsuGame.music.isGaming = false
        }

        Verktex.withTreeLock { Verktex.popScene() }
    }


    fun generateSection(content: List<SettingsCategory>) = showContent { addCategories(content.filter { it.isVisible }) }

    /**
     * Shows the options of every section of the sidebar matching [query], grouped by section, or the selected section
     * when it's empty.
     */
    private fun search(query: String) {
        queryAge = Float.NaN
        val trimmed = query.trim()

        if (trimmed == searchQuery) {
            return
        }
        searchQuery = trimmed

        if (trimmed.isEmpty()) {
            generateSection(contentOf(selectedSection))
        } else {
            showSearchResults()
        }
    }

    private fun showSearchResults() {
        val results = filterSettings(shownSections.map { it to contentOf(it) }, searchQuery)

        showContent {
            if (results.isEmpty()) {
                text {
                    color = themed { palette.accent }
                    width = fill()
                    text = Res.string.settings_search_no_results
                    alpha = 0.6f
                    padding = themed { Padding(gap.sm) }
                }
            }

            results.forEachIndexed { index, (section, categories) ->
                text {
                    color = themed { palette.accent }
                    width = fill()
                    text = section.name
                    fontSettings = themed { typography.h2 }
                    padding = themed { Padding(gap.sm) }
                }
                addCategories(categories)

                if (index != results.lastIndex) {
                    divider()
                }
            }
        }
    }

    private fun showContent(block: LinearContainer.() -> Unit) {
        sectionContainer.alpha = 0f
        sectionContainer.fadeIn(0.2f, Easing.OutQuint)
        sectionContainer.clearChildren()
        sectionScroll.scrollY = 0f
        sectionContainer.apply(block)
    }

    private fun LinearContainer.divider() = box {
        width = fill()
        height = 2f.dip
        color = themed { palette.divider }
    }

    private fun LinearContainer.addCategories(content: List<SettingsCategory>) {
        content.forEachIndexed { index, category ->

            linearContainer {
                orientation = Orientation.Vertical
                width = fill()

                text {
                    color = themed { palette.accent }
                    width = fill()
                    text = category.title
                    fontSettings = themed { typography.h3 }
                    padding = themed { Padding(gap.sm) }
                }

                category.options.forEach { option ->
                    val title = option.title

                    if (option.type == Type.Button) {
                        val button = TextButton().apply {
                            width = fill()
                            text = title
                            onActionUp = { option.onClick?.invoke() }
                        }

                        container {
                            width = fill()
                            padding = themed { Padding(gap.sm) }
                            +button
                        }

                        option.onAttach(button)
                        addSummary(option)
                    } else {
                        val control = createControl(option)
                        control.key = option.key
                        control.label = title

                        @Suppress("UNCHECKED_CAST")
                        (control as FormControl<Any, *>).onValueChanged = option.onChange

                        container {
                            width = fill()
                            padding = themed { Padding(gap.sm) }
                            +control
                        }
                        option.onAttach(control)
                        addSummary(option)
                    }
                }
            }

            if (index != content.lastIndex) {
                divider()
            }
        }
    }

    private fun LinearContainer.addSummary(option: SettingsOption) {
        val summary = option.summary ?: return

        text {
            color = themed { palette.accent }
            width = fill()
            wrapText = true
            text = summary
            alpha = 0.6f
            fontSettings = themed { typography.smallCaption }
            padding = themed { Padding(left = gap.sm, right = gap.sm, bottom = gap.sm) }
        }
    }

    private fun createControl(option: SettingsOption): FormControl<*, *> {
        val initialValue = option.initialValue?.invoke()

        // Options that aren't preferences show the current value and aren't stored.
        val control = if (initialValue != null) {
            when (option.type) {
                Type.Checkbox -> FormCheckbox(initialValue as Boolean)
                Type.Input -> FormInput(initialValue as String)
                Type.Select -> FormSelect(listOf(initialValue as String))
                Type.Slider -> FormSeekBar((initialValue as Number).toFloat())
                Type.Color -> FormColorPicker(initialValue as Color4)
                Type.Button -> error("Buttons are not form controls")
            }.apply { showResetButton = false }
        } else {
            val setting =
                option.setting ?: error("The option \"${option.key}\" has neither a setting nor an initial value")

            @Suppress("UNCHECKED_CAST")
            when (option.type) {
                Type.Checkbox -> PreferenceCheckbox(setting as SettingKey<Boolean>)
                Type.Input -> PreferenceInput(setting as SettingKey<String>)
                Type.Select -> PreferenceSelect(setting as SettingKey<String>)
                Type.Slider ->
                    if (setting.default is Float) FloatPreferenceSlider(setting as SettingKey<Float>)
                    else IntPreferenceSlider(setting as SettingKey<Int>)

                Type.Color -> error("Colors are not settings, they need an initial value")
                Type.Button -> error("Buttons are not form controls")
            }
        }

        if (control is FormSelect<*> && option.entries != null && option.entryValues != null) {
            val entries = option.entries
            val values = option.entryValues

            if (entries.size == values.size) {
                @Suppress("UNCHECKED_CAST")
                (control as FormSelect<String>).options =
                    entries.values.mapIndexed { i, entry -> Select.Option(values[i], entry) }
            }
        }

        if (control is FormSeekBar) {
            val step = option.step ?: 1f

            // The maximum first, the range starts at 0..1 and a minimum above it is rejected.
            control.control.max = option.max ?: 100f
            control.control.min = option.min ?: 0f
            control.control.step = step

            if (step > 0f && step < 1f) {
                control.control.precision = ceil(-log10(step.toDouble())).toInt()
            }

            control.valueFormatter = option.valueFormatter ?: { it.toInt().toString() }
        }

        return control
    }


    /**
     * Shows the area the playfield will take while its size or position are being changed.
     */
    private class PlayfieldAreaDisplay : Box() {

        private var previousPlayfieldSize = OsuSettings.playfieldSize

        init {
            color = Colors.White
            alpha = 0f
        }

        fun update() {
            val parentBounds = parent?.bounds ?: return
            val playfieldSize = OsuSettings.playfieldSize

            // Nothing to show if the playfield size is 100%, since it will fill the entire screen anyway,
            // making position settings irrelevant.
            if (previousPlayfieldSize == 1f && playfieldSize == 1f) {
                return
            }

            previousPlayfieldSize = playfieldSize

            val areaWidth = playfieldSize * parentBounds.width
            val areaHeight = playfieldSize * parentBounds.height

            width = areaWidth.px
            height = areaHeight.px
            x = ((parentBounds.width - areaWidth) * OsuSettings.playfieldHorizontalPosition).px
            y = ((parentBounds.height - areaHeight) * OsuSettings.playfieldVerticalPosition).px

            clearTransforms()
            transformSequence {
                fadeTo(0.3f, 0.4f, Easing.OutQuint)
                then()
                fadeOut(0.5f)
            }
        }
    }


    private companion object {
        // How long the query must stay the same to be searched, in seconds, as osu!droid's.
        const val QUERY_DEBOUNCE = 0.25f
    }


    inner class SectionButton(private val section: SettingsSection, icon: Int) : TextButton() {

        init {
            shownSections += section
            width = fill()
            leadingIcon = faSolidIcon(icon)
            // The icons are of different widths, the sections' names line up after them.
            fixedWidthIcons = true
            variant = Variant.Ghost
            alignment = Anchor.CenterLeft
            text = section.name

            onActionUp = {
                if (selectedSection != section || searchQuery.isNotEmpty()) {
                    selectedSection = section
                    // Picking a section leaves the search.
                    searchQuery = ""
                    queryAge = Float.NaN
                    searchInput.value = ""
                    generateSection(contentOf(section))
                }
            }
        }

        override fun onUpdate(clock: FrameClock) {
            isSelected = searchQuery.isEmpty() && selectedSection == section
            super.onUpdate(clock)
        }
    }
}
