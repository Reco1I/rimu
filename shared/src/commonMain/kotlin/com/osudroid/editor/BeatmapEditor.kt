package com.osudroid.editor

import com.osudroid.editor.document.BeatmapDocument
import com.reco1l.verktex.bindables.Bindable

/**
 * A beatmap being edited: its [document], what's selected of it, and its history. Everything that shows the beatmap
 * follows its bindables. It's used from the update thread alone.
 *
 * @param isSaved Whether [document] is saved, false for a beatmap that's new.
 */
class BeatmapEditor(document: BeatmapDocument, isSaved: Boolean = true) {

    private class State(val document: BeatmapDocument, val selection: Set<Int>, val timingPoint: Int?)

    private val currentDocument = Bindable(document)
    private val currentSelection = Bindable(emptySet<Int>())

    private val undoStack = ArrayDeque<State>()
    private val redoStack = ArrayDeque<State>()

    // The state before the changes of the gesture under way, which are one in the history.
    private var gestureStart: State? = null

    /**
     * The beatmap as it was last saved, `null` if it never was.
     */
    var savedDocument: BeatmapDocument? = document.takeIf { isSaved }
        private set

    /**
     * The beatmap as it is now, to follow its changes. It's changed with [edit].
     */
    val documentBindable: Bindable<BeatmapDocument>
        get() = currentDocument

    /**
     * The ids of the hit objects selected, to follow them. They're changed with [select].
     */
    val selectionBindable: Bindable<Set<Int>>
        get() = currentSelection

    /**
     * The id of the timing point selected, `null` for none.
     */
    val timingPoint = Bindable<Int?>(null)

    val document: BeatmapDocument
        get() = currentDocument.value

    val selection: Set<Int>
        get() = currentSelection.value

    /**
     * Whether the beatmap has changes that weren't saved, see [markSaved].
     */
    val hasChanges: Boolean
        get() = document !== savedDocument && document.encode() != savedDocument?.encode()

    val canUndo: Boolean
        get() = undoStack.isNotEmpty() && gestureStart == null

    val canRedo: Boolean
        get() = redoStack.isNotEmpty() && gestureStart == null

    /**
     * What was copied last, `null` for nothing.
     */
    var clipboard: HitObjectClipboard? = null
        private set


    /**
     * Changes the beatmap with [change], which gives the document changed, or the same one for no change. It can be
     * undone, unless it's in a gesture, which is undone as a whole ([beginGesture]).
     */
    inline fun edit(change: BeatmapDocument.() -> BeatmapDocument) = replaceDocument(document.change())

    @PublishedApi
    internal fun replaceDocument(changed: BeatmapDocument) {
        if (changed === document) {
            return
        }

        if (gestureStart == null) {
            pushUndo(state())
        }
        show(changed)
    }

    /**
     * Starts changes that are made as the player drags something, which are a single one in the history once the
     * gesture ends.
     */
    fun beginGesture() {
        if (gestureStart == null) {
            gestureStart = state()
        }
    }

    /**
     * Whether something is being dragged or written, see [beginGesture].
     */
    val isInGesture: Boolean
        get() = gestureStart != null

    /**
     * The beatmap as it was before the gesture under way: a drag changes it from there each time, so that it doesn't
     * add up what it rounds.
     */
    val gestureDocument: BeatmapDocument
        get() = gestureStart?.document ?: document

    fun endGesture() {
        val start = gestureStart ?: return
        gestureStart = null

        if (document != start.document) {
            pushUndo(start)
        }
    }

    /**
     * Ends the gesture under way, taking back what it changed.
     */
    fun cancelGesture() {
        val start = gestureStart ?: return
        gestureStart = null
        restore(start)
    }

    fun undo() {
        // What a gesture goes on changing can't be taken back under it.
        if (canUndo && gestureStart == null) {
            redoStack.addLast(state())
            restore(undoStack.removeLast())
        }
    }

    fun redo() {
        if (canRedo && gestureStart == null) {
            undoStack.addLast(state())
            restore(redoStack.removeLast())
        }
    }

    /**
     * The document as it is now, or the one given, is what's saved.
     */
    fun markSaved(saved: BeatmapDocument = document) {
        savedDocument = saved
    }

    /**
     * Changes the beatmap with [change] and every state of its history too, so that undoing doesn't take it back: as
     * it becomes another difficulty, which it stays whatever is undone.
     */
    fun changeWithHistory(change: (BeatmapDocument) -> BeatmapDocument) {
        endGesture()

        fun ArrayDeque<State>.changeAll() {
            for (i in indices) {
                this[i] = this[i].let { State(change(it.document), it.selection, it.timingPoint) }
            }
        }
        undoStack.changeAll()
        redoStack.changeAll()
        show(change(document))
    }


    /**
     * Selects the hit objects of [ids] alone, those that exist.
     */
    fun select(ids: Set<Int>) {
        currentSelection.value = ids.filterTo(LinkedHashSet()) { document.hitObject(it) != null }
    }

    fun toggleSelected(id: Int) = select(if (id in selection) selection - id else selection + id)

    fun clearSelection() = select(emptySet())

    fun deleteSelected() {
        if (selection.isNotEmpty()) {
            edit { withoutHitObjects(selection) }
        }
    }

    fun copySelected() {
        HitObjectClipboard.copy(document, selection)?.let { clipboard = it }
    }

    /**
     * Adds what was copied at [time], and selects it.
     */
    fun paste(time: Double) {
        val (changed, ids) = clipboard?.paste(document, time) ?: return
        replaceDocument(changed)
        select(ids)
    }


    private fun state() = State(document, selection, timingPoint.value)

    private fun pushUndo(state: State) {
        undoStack.addLast(state)
        if (undoStack.size > MAX_UNDO) {
            undoStack.removeFirst()
        }
        redoStack.clear()
    }

    private fun restore(state: State) {
        show(state.document)
        select(state.selection)
        timingPoint.value = state.timingPoint?.takeIf { document.timingPoint(it) != null }
    }

    private fun show(document: BeatmapDocument) {
        currentDocument.value = document

        // What was deleted isn't selected anymore.
        if (selection.any { document.hitObject(it) == null }) {
            select(selection)
        }
        if (timingPoint.value?.let { document.timingPoint(it) } == null) {
            timingPoint.value = null
        }
    }

    companion object {
        private const val MAX_UNDO = 200
    }
}
