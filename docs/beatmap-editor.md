# Beatmap editor

A light editor for the beatmaps of the library, opened from the menu of a difficulty in song select (a long press on its
panel, once its set is expanded), and for new ones. It edits hit objects, control points, metadata, and the song and the
background.

## Creating

- Create, in the main menu, makes a new beatmap (`NewBeatmapScene`), from a song, a title and a name for the difficulty.
  It's a set of its own, with a timing of 120 BPM until it's set in the control points (`BeatmapDocument.create`).
- "New difficulty", in the menu of a beatmap set in song select (a long press on its panel) and in the editor's, adds one to
  the set. It has the files, the metadata, the settings and the timing changes of the set's selected difficulty, or its first
  one, and no hit objects, breaks nor slider velocities (`BeatmapDocument.asNewDifficulty`).

Neither is in the library until it's first saved (`EditorScene`'s `isSaved`, `BeatmapFiles.saveNew`): leaving without saving
leaves nothing behind.

## The layout

Phones come first, which in landscape have width to spare and little height: the bars above and below the playfield are a
single row each, and everything else is at its sides.

- The top bar has the menu, the tabs (Playfield, Timing for the control points, and Attributes for what's set of the whole
  beatmap, `BeatmapAttributes`, in sections as the game's settings: metadata, files, difficulty, gameplay and colors), undo and redo, and what can be done with the selection (`EditorSelectionBar`).
- The tools are at the left (`EditorToolPanel`), named and drawn as the hit objects they add (`ToolIcon`).
  What they place things on, the grid and the distance snap, is at the right end of the top bar (`EditorPlacementBar`), with
  how many circles a polygon has while that's the tool.
- At the right are the properties of the selection (`EditorPropertiesPanel`), always there so that the playfield doesn't
  move as an object is selected (only the Attributes tab has their room), and at the edge the timeline, vertical with later times below. Writing a value or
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

With a distance snap (the button beside the grid's, `EditorState.distanceSpacing`), circles, the start of sliders and what's
dragged go instead on the circle around the object before whose radius is what the slider velocity gives for the time between
them, times the spacing (`DistanceSnap.kt`). The playfield shows it while placing. What's too far for the playfield, as after
a break, goes on the grid.

A slider's curve and length are the file's until its anchors change, when its length is that of the new curve, snapped
(`SliderEditing.kt`).

The playfield shows objects as large as the game's gameplay has them, or as osu!standard does when the beatmap's circle size
is osu!'s: it's chosen as a beatmap is created and in its difficulty attributes (`EditorState.usesStandardCircleSize`), and
tests follow it. A beatmap made with the editor keeps the choice in its file (`RimuCircleSize`, in `[Editor]`), the others
have the one made last (`OsuSettings.EditorUsesStandardCircleSize`). It's only for the editor: the file's circle size doesn't
change, nor how large the game plays it.

An anchor selected can be a corner, where the curve is split, or be made an arc with the ones at its sides. Curves are mixed
as osu!stable reads them: the slider stays a bezier one, the arc being anchors that draw it, rather than osu!lazer's own
format, which osu!stable can't open. An edge of the slider can have hit sounds and banks of its own (the "Edge" property).

## Patterns

The wand in the top bar (`Patterns.kt`) flips, rotates and reverses the selection, and turns a slider into a stream. The
polygon tool places its circles around the point pressed, a part of a beat apart. Any angle and scale are in the properties, under Transform: they apply to the selection as it was before
the control was dragged, and go back to the middle once it's let go.

## Timing

The tempo and the offset are set below the control points (`TimingPanel`), for the timing change selected or else the one at
the editor's time: tapping along to the song (`TapTempo`, from four taps, each of them making it more precise), dragging the
beats over the song's waveform, and a step at a time, with the metronome on (`EditorMetronome`). While tapping, every tap is
the same change to undo. What's on the beats of a timing change moves with it (`BeatmapDocument.withTiming`), unless "Move the
objects with it" is off in its properties.

The waveform, also behind the timeline (an option of the menu), is read in the background by Verktex's
`AudioDriver.readWaveform`. The web can't read it, so it isn't shown there.

Breaks are added and removed from the top bar with nothing selected, where there's room for one, and their times are in the
properties while the editor's time is in one (`Breaks.kt`).

## Checking

"Check the beatmap", in the menu, lists what's likely to be a mistake (`BeatmapCheck.kt`): objects off the beat, overlapping
or cut by the screen, a missing background, song, preview time or metadata, and romanized titles that aren't. Pressing one
goes to it, and what's off the beat can be snapped at once.

## The song and the background

They're picked in the files of the Attributes tab with the platform's file picker (Verktex's `FormFilePicker`), and replace the ones of
the difficulty edited, which can be undone. The set's other difficulties keep theirs.

A file picked is a draft until the beatmap is saved (`BeatmapFiles.addDraft`): a copy in the cache that `LibraryFiles` finds
by a name no other file of the set has, so that it's shown, played and tested as the set's are. Saving stores the drafts
the beatmap names in its set. Leaving the editor deletes the drafts, and takes the files that were replaced out of the set
once none of its difficulties uses them (`StoreImporter.removeUnusedFiles`).

## Saving

A beatmap the editor didn't make is saved as another difficulty of its set, whose name is asked, and the editor goes on
with that copy, over which later saves are written. Copies are marked with `RimuEditor: 1` in their `[Editor]` section, and
have no beatmap id. The original is only overwritten from the menu, after a confirmation.

`BeatmapFiles` saves through `StoreImporter.saveBeatmap`, as the files of a set are in the file store. Importing or updating
a set again keeps the copies made with the editor, with the files they name, but replaces an original that was overwritten.

## Recovering

What wasn't saved is kept as it's edited (`EditorRecovery`), a few seconds after a change and at once as the game goes to the
background, where Android may close it: the document and the files picked, in a folder of `editor-recovery/` in the data
directory for each time the editor is opened. It's deleted once the beatmap is saved or left without saving. What's found as
the game starts is offered once the menu's intro ends (`EditorScene.offerRecovery`), to go on with it, delete it or be asked
the next time. The history isn't kept. The UI test browsers keep nothing (`EditorRecovery.folder` is `null`).

## Places

Pressing the time in the bottom bar opens what's about places of the beatmap. A timestamp (`Timestamps.kt`, as
`00:12:345 (1,2) -`) is copied for the selection, or for the editor's time, and "Go to…" follows one, selecting its objects.
Bookmarks (`Bookmarks.kt`) are osu!'s own, in `[Editor]`, and show in the timeline and the overview.

## Exporting

"Export as .osz" writes the whole set, every difficulty and the files they use, to the downloads folder, after saving what
wasn't (`BeatmapFiles.export`, over Verktex's `writeZipArchive`). A file already there isn't written over. It isn't offered
on the web, which has no downloads folder.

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
| 1 to 5 | Select, circle, slider, spinner, polygon. |
| Q, W, E, R | New combo, whistle, finish, clap. |
| Ctrl + B, left, right | Add or remove a bookmark, go to the previous, the next. |
| Ctrl + Z, Y, C, X, V, A, S | Undo, redo, copy, cut, paste, select all, save. |
| Delete, F5 | Delete the selection, test. |
