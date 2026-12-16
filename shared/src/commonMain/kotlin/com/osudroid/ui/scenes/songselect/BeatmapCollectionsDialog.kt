package com.osudroid.ui.scenes.songselect

import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Colors
import com.osudroid.data.DatabaseManager
import com.osudroid.resources.Res.string
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.reco1l.verktex.ui.dialog.Dialog
import com.reco1l.verktex.ui.dialog.PromptDialog
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.themed
import kotlin.concurrent.Volatile
import kotlinx.coroutines.withContext
import com.osudroid.OsuGame
import kotlinx.coroutines.launch
import com.osudroid.UpdateDispatcher

/**
 * Lists the beatmap collections to add the beatmap set in [directory] to or remove it from, and to
 * create or delete collections; without a [directory], only to create or delete them.
 */
class BeatmapCollectionsDialog(private val directory: String? = null) : Dialog<ScrollableContainer>(
    ScrollableContainer().apply {
        scrollAxes = Axis.Y
        width = fill()
        maxHeight = 0.55f.pct
        clipping = ClipMode.Bounds
    }
) {

    /**
     * Called once the dialog is hidden, if a collection or the beatmap set's membership changed.
     */
    var onCollectionsChanged: (() -> Unit)? = null


    private val list = LinearContainer().apply {
        orientation = LinearContainer.Orientation.Vertical
        width = fill()
        padding = themed { Padding(gap.md) }
        spacing = themed { gap.xs }
    }

    // Also set by the coroutines that write the changes.
    @Volatile
    private var hasChanges = false


    init {
        title = "Collections"
        innerContent += list

        addButton {
            text = "New collection"
            leadingIcon = faSolidIcon(FAIcon.FolderPlus)
            variant = Button.Variant.Solid
            onActionUp = { showNewCollectionPrompt() }
        }

        addButton {
            text = "Close"
            onActionUp = { hide() }
        }

        loadCollections()
    }


    // What a row shows of a collection.
    private class CollectionState(val name: String, val count: Int, val containsSet: Boolean)

    private suspend fun readCollection(name: String): CollectionState {
        val table = DatabaseManager.beatmapCollectionsTable
        return CollectionState(name, table.getBeatmaps(name).size, directory != null && table.inCollection(name, directory))
    }

    /**
     * Reads the collections from the database and shows them.
     */
    private fun loadCollections() {
        OsuGame.scope.launch {
            val collections = DatabaseManager.beatmapCollectionsTable.getCollections().sorted().map { readCollection(it) }
            withContext(UpdateDispatcher) { showCollections(collections) }
        }
    }

    private fun showCollections(collections: List<CollectionState>) {
        list.clearChildren()

        if (collections.isEmpty()) {
            list += Text().apply {
                width = fill()
                alignment = Anchor.Center
                padding = themed { Padding(gap.md) }
                color = Colors.White
                alpha = 0.6f
                text = "There are no collections yet."
            }
            return
        }

        collections.forEach { list += CollectionRow(it) }
    }

    private fun showNewCollectionPrompt() {
        PromptDialog(TextInput()).apply {
            title = "New collection"
            input.placeholder = "Name"

            addButton {
                text = "Create"
                variant = Button.Variant.Solid
                onActionUp = {
                    val name = value.trim()

                    if (name.isNotEmpty() && name != string.favorite_default.toString()) {
                        OsuGame.scope.launch {
                            val table = DatabaseManager.beatmapCollectionsTable

                            if (!table.collectionExists(name)) {
                                table.insertCollection(name)
                                hasChanges = true
                                loadCollections()
                            }
                        }
                    }
                    hide()
                }
            }

            addButton {
                text = "Cancel"
                onActionUp = { hide() }
            }
        }.show()
    }

    override fun onHidden() {
        super.onHidden()

        if (hasChanges) {
            hasChanges = false
            onCollectionsChanged?.invoke()
        }
    }


    private inner class CollectionRow(state: CollectionState) : LinearContainer() {

        private val name = state.name

        private val countText = Text().apply {
            fontSettings = themed { typography.smallBody }
            color = Colors.White
            alpha = 0.6f
        }

        private val toggleButton = IconButton().apply {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            variant = Button.Variant.Ghost
            // Only a beatmap set can be added or removed.
            isVisible = directory != null
            onActionUp = onActionUp@{
                val directory = directory ?: return@onActionUp

                // Before the change is written, so that closing the dialog right away still reports it.
                hasChanges = true

                OsuGame.scope.launch {
                    val table = DatabaseManager.beatmapCollectionsTable

                    if (table.inCollection(name, directory)) {
                        table.removeBeatmap(name, directory)
                    } else {
                        table.addBeatmap(name, directory)
                    }

                    val state = readCollection(name)
                    withContext(UpdateDispatcher) { show(state) }
                }
            }
        }


        init {
            orientation = Orientation.Horizontal
            width = fill()
            spacing = themed { gap.sm }

            +toggleButton

            +LinearContainer().apply {
                orientation = Orientation.Vertical
                width = fill()
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft

                +Text().apply { color = themed { palette.accent }; text = name }
                +countText
            }

            +IconButton().apply {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                variant = Button.Variant.Ghost
                icon = FAIcon.Trash
                color = Color3("#FFBFBF")
                onActionUp = { confirmDeletion() }
            }

            show(state)
        }


        private fun show(state: CollectionState) {
            toggleButton.icon = if (state.containsSet) FAIcon.Check else FAIcon.Plus
            countText.text = if (state.count == 1) "1 beatmap set" else "${state.count} beatmap sets"
        }

        private fun confirmDeletion() {
            ConfirmDialog().apply {
                title = "Delete collection"
                text = "Delete the collection \"$name\"? ${string.favorite_ensure}"
                onConfirm = {
                    hasChanges = true

                    OsuGame.scope.launch {
                        DatabaseManager.beatmapCollectionsTable.clearCollection(name)
                        DatabaseManager.beatmapCollectionsTable.deleteCollection(name)
                        loadCollections()
                    }
                }
            }.show()
        }
    }
}
