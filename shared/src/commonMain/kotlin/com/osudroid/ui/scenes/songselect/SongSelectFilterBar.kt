package com.osudroid.ui.scenes.songselect

import com.osudroid.OsuGame
import com.osudroid.UpdateDispatcher
import com.osudroid.data.DatabaseManager
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.extendIntoSafeArea
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Icon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.control.TabSelector
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.iconButton
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faRegularIcon
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.themed
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * The search wedge of song select, at its top right: the search, the sort, collection and favorites
 * menus, and a line telling what's shown. It mirrors the [BeatmapInfoWedge], slanted the other way.
 */
class SongSelectFilterBar : Container() {

    /**
     * The filter set by the bar.
     */
    var filter = BeatmapFilter(
        sortOrder = BeatmapSortOrder.entries.getOrElse(Settings[OsuSettings.SongSelectSortOrder]) { BeatmapSortOrder.Title },
        isDescending = Settings[OsuSettings.SongSelectSortDescending],
        grouping = BeatmapGrouping.entries.getOrElse(Settings[OsuSettings.SongSelectGrouping]) { BeatmapGrouping.BeatmapSet }
    )
        private set(value) {
            if (field != value) {
                field = value
                updateIndicators()
                onFilterChanged?.invoke(value)
            }
        }

    /**
     * Called when the user changes the filter.
     */
    var onFilterChanged: ((BeatmapFilter) -> Unit)? = null


    private lateinit var sortButton: IconButton
    private lateinit var collectionButton: IconButton
    private lateinit var favoritesButton: IconButton
    private lateinit var summaryText: Text

    // How many difficulties the song select shows, for the summary.
    private var shownBeatmapCount = 0


    init {
        width = fill()
        anchor = Anchor.TopRight
        origin = Anchor.TopRight
        padding = extendIntoSafeArea()

        // Reaches the edges of the window, the outline of those sides is left outside of it. Slanted as
        // the beatmap's wedge, but skewed around its bottom: the top slides to the right, past the edge
        // of the window, so the right side still reaches it.
        background = Background.Component(Box().apply {
            translationX = 2f.px
            translationY = (-2f).px
            skewOrigin = Anchor.BottomRight
            skewX = -12f

            color = themed { palette.inset }

            // Lighter than the beatmap's wedge, the panels show through it.
            alpha = 0.45f
            radius = CornerRadius(bottomLeft = 12f.dip)
            border = themed { Border(2f.px, palette.border) }
        })

        linearContainer {
            width = fill()
            orientation = Orientation.Vertical
            padding = Padding(32f.dip, 12f.dip, 16f.dip, 12f.dip)
            spacing = 6f.dip

            linearContainer {
                width = fill()
                spacing = 8f.dip

                sortButton = iconButton { onActionUp = { showSortMenu() } }
                collectionButton = iconButton { onActionUp = { showCollectionMenu() } }
                favoritesButton = iconButton {
                    onActionUp = { filter = filter.copy(favoritesOnly = !filter.favoritesOnly) }
                }

                container {
                    width = fill()
                    height = fill()

                    +object : TextInput("") {

                        private var lastValueChange: TimeMark? = null

                        init {
                            key = "query"
                            width = fill()
                            height = fill()
                            placeholder = "Search"
                            onConfirm = { submit() }
                        }

                        override fun onValueChanged() {
                            super.onValueChanged()
                            lastValueChange = TimeSource.Monotonic.markNow()
                        }

                        override fun onUpdate(clock: FrameClock) {
                            super.onUpdate(clock)

                            if ((lastValueChange ?: return).elapsedNow() > 300.milliseconds) {
                                submit()
                            }
                        }

                        private fun submit() {
                            lastValueChange = null
                            filter = filter.copy(query = value.trim())
                        }
                    }

                    +Icon(FAIcon.MagnifyingGlass).apply {
                        anchor = Anchor.CenterRight
                        origin = Anchor.CenterRight
                        x = (-12f).px
                        color = themed { palette.accent }
                    }
                }
            }

            summaryText = text {
                width = fill()
                fontSettings = themed { typography.caption }
                fontSize = themed { typography.smallCaption.size }
                color = themed { palette.contentSecondary }
            }
        }

        updateIndicators()
    }


    /**
     * Tells how many difficulties pass the filter, for the summary under the search.
     */
    fun setShownBeatmapCount(count: Int) {
        shownBeatmapCount = count
        summaryText.text = filter.describe(count)
    }

    // The buttons show the filter: the sort's direction, a collection chosen and favorites only, solid when on.
    private fun updateIndicators() {
        sortButton.icon = if (filter.isDescending) FAIcon.ArrowDownWideShort else FAIcon.ArrowDownShortWide

        collectionButton.icon = if (filter.collection != null) FAIcon.FolderOpen else FAIcon.Folder
        collectionButton.family = iconFamily(filter.collection != null)

        favoritesButton.icon = FAIcon.Heart
        favoritesButton.family = iconFamily(filter.favoritesOnly)

        summaryText.text = filter.describe(shownBeatmapCount)
    }

    private fun iconFamily(isSolid: Boolean) =
        if (isSolid) BuiltIn.Fonts.FontAwesomeIconSolid else BuiltIn.Fonts.FontAwesomeIconRegular


    //region Menus

    private fun showSortMenu() {
        lateinit var directionTabs: TabSelector

        Dropdown(sortButton).apply {

            addItem(TabSelector().apply {
                width = fill()
                addButton(BeatmapGrouping.BeatmapSet.label) { setGrouping(BeatmapGrouping.BeatmapSet) }
                addButton(BeatmapGrouping.Difficulty.label) { setGrouping(BeatmapGrouping.Difficulty) }
                selectedTab = filter.grouping.ordinal
            })

            addSeparator()

            directionTabs = addItem(TabSelector().apply {
                width = fill()
                addButton("Ascending") { setDescending(false) }
                addButton("Descending") { setDescending(true) }
                selectedTab = if (filter.isDescending) 1 else 0
            })

            BeatmapSortOrder.entries.forEach { order ->
                addButton {
                    text = order.label
                    isSelected = order == filter.sortOrder
                    onActionUp = {
                        setSortOrder(order)

                        // Stays open: the direction can be changed next, and picking an order sets its own.
                        forEachButton { it.isSelected = it === this }
                        directionTabs.selectedTab = if (filter.isDescending) 1 else 0
                    }
                }
            }
        }.show()
    }

    private fun setGrouping(grouping: BeatmapGrouping) {
        Settings[OsuSettings.SongSelectGrouping] = grouping.ordinal
        filter = filter.copy(grouping = grouping)
    }

    private fun setDescending(isDescending: Boolean) {
        Settings[OsuSettings.SongSelectSortDescending] = isDescending
        filter = filter.copy(isDescending = isDescending)
    }

    private fun setSortOrder(order: BeatmapSortOrder) {
        Settings[OsuSettings.SongSelectSortOrder] = order.ordinal
        Settings[OsuSettings.SongSelectSortDescending] = order.isDescendingByDefault
        filter = filter.copy(sortOrder = order, isDescending = order.isDescendingByDefault)
    }

    // The collections are read first, they change from the beatmap sets' options.
    private fun showCollectionMenu() {
        OsuGame.scope.launch {
            val collections = DatabaseManager.beatmapCollectionsTable.getCollections().sorted()
            withContext(UpdateDispatcher) { showCollectionMenu(collections) }
        }
    }

    private fun showCollectionMenu(collections: List<String>) {
        Dropdown(collectionButton).apply dropdown@{

            addButton {
                text = "Manage collections"
                leadingIcon = faSolidIcon(FAIcon.Gear)
                onActionUp = {
                    this@dropdown.hide()
                    BeatmapCollectionsDialog().apply {
                        onCollectionsChanged = { updateCollections() }
                    }.show()
                }
            }

            addSeparator()

            if (collections.isEmpty()) {
                addItem(Text().apply {
                    width = fill()
                    padding = themed { Padding(gap.sm) }
                    color = themed { palette.contentSecondary }
                    text = "There are no collections yet."
                })
            }

            collections.forEach { name ->
                addButton {
                    text = name
                    leadingIcon = faSolidIcon(FAIcon.Folder)
                    isSelected = name == filter.collection

                    // The chosen collection again shows every beatmap.
                    onActionUp = {
                        filter = filter.copy(collection = name.takeIf { it != filter.collection })
                        this@dropdown.hide()
                    }
                }
            }
        }.show()
    }

    //endregion


    /**
     * Stops filtering by a collection that was deleted. The collections are read in the background
     * and the filter changed on the update thread.
     */
    fun updateCollections() {
        OsuGame.scope.launch {
            val collections = DatabaseManager.beatmapCollectionsTable.getCollections()

            withContext(UpdateDispatcher) {
                val collection = filter.collection

                if (collection != null && collection !in collections) {
                    filter = filter.copy(collection = null)
                }
            }
        }
    }
}
