# Beatmap editor

A light editor for the beatmaps of the library, opened from the menu of a difficulty in song select (a long press on its
panel, once its set is expanded). It edits hit objects, control points and metadata. It doesn't create beatmap sets.

## The layout

Phones come first, which in landscape have width to spare and little height: the bars above and below the playfield are a
single row each, and everything else is at its sides.

- The top bar has the menu, the tabs (the playfield, the control points, and the beatmap's metadata and difficulty
  settings, `BeatmapDetails`), undo and redo, and what can be done with the selection (`EditorSelectionBar`).
- The tools are at the left (`EditorToolPanel`), named and drawn as the hit objects they add (`ToolIcon`).
- At the right are the properties of the selection (`EditorPropertiesPanel`), always there so that the playfield doesn't
  move as an object is selected (only the beatmap's tab has their room), and at the edge the timeline, vertical with later times below. Writing a value or
  dragging a slider of the properties is a single change to undo.
- The bottom bar has the playback, the overview of the whole beatmap, and the timeline's speed, snapping, zoom and range
  selection (`EditorBottomBar`).

The bars and the panels slide in from their edges as it's entered, and out as it's left, also for a test play: what shows
another scene goes through `EditorScene.exit`, which shows it once the animation ends.

## The document

What's edited is a `BeatmapDocument` (`com/osudroid/editor/document/`), the text of the `.osu` file with its hit objects and
its timing points read, not the game's `Beatmap`: what the editor doesn't know of a file, and every line that wasn't
changed, is written back as it was. It's immutable. `BeatmapEditor` holds the current one with the selection, and undoing
is going back to an earlier one. `edit { }` is a change to undo; between `beginGesture()` and `endGesture()` (a drag, a
value being written, see `EditorForm`) every change is undone at once. Drags apply to `gestureDocument`, the document they
started from, so that they don't add up what they round.

The game reads the document again in the background as it changes (`EditorObjects`), so that the playfield shows what
gameplay would: `EditorObjectRenderer` draws it with the skin's pieces. Objects are
shown stacked as in gameplay (`EditorState.shownPositionOf`), and pressed where they're shown, but the stacking is never
part of their position in the document. What's dragged keeps the offset it had until it's let go.

## Placing

Positions are only given on the grid (`PlacementGrid`). Its size is a setting of the editor, not of the beatmap, so it
only matters for what's placed or moved from then on. A drag snaps the object pressed, the rest of the selection keeping
its place around it. Times snap to the parts of a beat (`BeatSnapping.kt`).

A slider's curve and length are the file's until its anchors change, when its length is that of the new curve, snapped
(`SliderEditing.kt`).

## Saving

A beatmap the editor didn't make is saved as another difficulty of its set, whose name is asked, and the editor goes on
with that copy, over which later saves are written. Copies are marked with `RimuEditor: 1` in their `[Editor]` section, and
have no beatmap id. The original is only overwritten from the menu, after a confirmation.

`BeatmapFiles` saves through `StoreImporter.saveBeatmap`, as the files of a set are in the file store. Importing or updating
a set again keeps the copies made with the editor, but replaces an original that was overwritten.

## Testing

"Test from here" plays the document as it is from the editor's time (`PlayRequest.editorTest`, `EditorPlayer`), without
saving it, a score or a replay, and comes back to the same time once it ends or is left.

## Controls

| | |
|---|---|
| Playfield | Drag an object to move it, an empty place to select a box, an anchor or the dot between two to change a slider. The right button deletes, or ends the slider being drawn. |
| Slider tool | Each tap adds a point; the last one again, Enter or Done ends it. |
| Timeline | Drag to go through the beatmap, also from an object, tap to go there or to select an object. Hold an object for a moment, then drag it, to move the selection in time, or the end of the one selected to repeat it or make it longer. The select toggle, Shift or the right button select a range. |
| Wheel | Steps through the beat's parts; with Ctrl on the timeline, zooms. |
| Space, arrows, Home, End | Play or pause, step, start, end. |
| 1 to 4 | Select, circle, slider, spinner. |
| Q, W, E, R | New combo, whistle, finish, clap. |
| Ctrl + Z, Y, C, X, V, A, S | Undo, redo, copy, cut, paste, select all, save. |
| Delete, F5 | Delete the selection, test. |
