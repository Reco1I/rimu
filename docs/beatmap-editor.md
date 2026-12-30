# Beatmap editor

A light editor for the beatmaps of the library, opened from the menu of a difficulty in song select (a long press on its
panel, once its set is expanded). It edits hit objects, control points and metadata. It doesn't create beatmap sets.

## The layout

Phones come first, which in landscape have width to spare and little height: only the top bar takes height from the
playfield. The tools are at its left, and the timeline, vertical with later times below, the overview of the whole beatmap
and the playback are at its right (`EditorTimelinePanel`).

## The document

What's edited is a `BeatmapDocument` (`com/osudroid/editor/document/`), the text of the `.osu` file with its hit objects and
its timing points read, not the game's `Beatmap`: what the editor doesn't know of a file, and every line that wasn't
changed, is written back as it was. It's immutable. `BeatmapEditor` holds the current one with the selection, and undoing
is going back to an earlier one. `edit { }` is a change to undo; between `beginGesture()` and `endGesture()` (a drag, a
menu open, the details' dialog) every change is undone at once. Drags apply to `gestureDocument`, the document they
started from, so that they don't add up what they round.

The game reads the document again in the background as it changes (`EditorObjects`), so that the playfield shows what
gameplay would: `EditorObjectRenderer` draws it with the skin's pieces. Stacking is ignored: objects are where the file
has them.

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
| Timeline | Drag to go through the beatmap, tap to go there, drag an object to move the selection in time, or the end of the one selected to repeat it or make it longer. The select toggle, Shift or the right button select a range. |
| Wheel | Steps through the beat's parts; with Ctrl on the timeline, zooms. |
| Space, arrows, Home, End | Play or pause, step, start, end. |
| 1 to 4 | Select, circle, slider, spinner. |
| Q, W, E, R | New combo, whistle, finish, clap. |
| Ctrl + Z, Y, C, X, V, A, S | Undo, redo, copy, cut, paste, select all, save. |
| Delete, F5 | Delete the selection, test. |
