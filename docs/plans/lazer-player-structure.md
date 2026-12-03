# Gameplay structure as osu!lazer's

Tracks the move of gameplay to osu!lazer's structure: one `Player` per mode (`SoloPlayer`, `ReplayPlayer`,
`MultiplayerPlayer`, `EndlessPlayer`), the player being the scene and owning its overlays, `PlayerLoader` keeping the
play across retries, judgements applied by `ScoreProcessor` and `HealthProcessor`, and a `ReplayRecorder`. Each phase
has a status, updated as it's done, and its checklist.

## Context
The gameplay code is split into three objects:
- `GameplaySession`: the play and its retries;
- `GameplayAttempt`: the simulation;
- `GameplayScene`: the view, behind the `GameplayView` interface.

The four modes (solo, watched or generated replay, multiplayer, HUD editor) are flag checks spread over all of them:
- `Multiplayer.isMultiplayer`
- `isReplaying` / `isWatchingRecording` / `isGenerated`
- `isHUDEditorMode` / `startedFromHUDEditor`

The user wants the structure and the names to follow osu!lazer. In lazer:
- One `Player` subclass per mode (`SoloPlayer`, `ReplayPlayer`, `MultiplayerPlayer`, `EndlessPlayer`). The base
  `Player` is the screen itself and owns its overlays.
- `PlayerLoader` loads, and makes a new `Player` for each restart.
- Judgements go to `ScoreProcessor` and `HealthProcessor`. `HealthProcessor` decides failing, including the mods' fail
  conditions.
- A `ReplayRecorder` records the replay, set up by `Player.PrepareReplay`.

Decisions so far:
- subclasses;
- lazer's names;
- the HUD leaderboard and the pause/fail menus included;
- `Player` is the Scene, so `GameplayView` goes away.

Out of scope:
- `Results` / `ResultsScene`, which are also used outside gameplay.
- `PauseController` / `FailController` stay separate classes. lazer keeps that logic in `Player`, but merging it back
  would undo the size work for no behaviour gain.

## Phase 0 — this doc

Status: done

- [x] Write this doc
- [x] Link it from `gameplay-structure.md`

Each phase is committed and pushed to `main` once its checks pass, and its status here names the commit.

## Target structure (package `game/session/` → `game/play/`, as lazer's `Screens.Play`)
| Now | After | lazer |
|---|---|---|
| `GameplaySession` (loads, retries, quits) | `PlayerLoader` | `PlayerLoader` |
| `GameLoaderScene` | `PlayerLoaderScene` | the `PlayerLoader` screen |
| `GameplayAttempt` + `GameplayScene` + `GameplayView` | `abstract class Player : Scene(), GameplayState` | `Player` |
| (solo) | `SoloPlayer` | `SoloPlayer` |
| watched or generated replay (Autoplay) | `ReplayPlayer(replayPath: String?)` | `ReplayPlayer` |
| multiplayer | `MultiplayerPlayer` (owns `MultiplayerSync`) | `MultiplayerPlayer` |
| HUD editor | `EndlessPlayer : ReplayPlayer` | `EndlessPlayer` |
| `SessionJudgements` | split into `ScoreProcessor` / `HealthProcessor`, with `Player` forwarding results | `NewResult` → `ScoreProcessor.ApplyResult` / `HealthProcessor.ApplyResult` |
| `SessionReplay` (recording) | `ReplayRecorder` | `ReplayRecorder` |
| `SessionReplay` (load, generate) | `ReplayPlayer.prepareReplay()` | `Player.PrepareReplay` / `ReplayPlayer` |
| `SessionReplay` (save, save failed) | `Player.saveReplay()` / `saveFailedReplay()` | `Player` import / `FailOverlay` save |
| `GameplayHUD` | `HUDOverlay` | `HUDOverlay` |
| `SkipButton` | `SkipOverlay` | `SkipOverlay` |
| `PauseMenu(isFail)` (`GameplayMenus.kt`) | `GameplayMenuOverlay`, with `PauseOverlay` and `FailOverlay` | the same three |
| `BreakAnimator` | `BreakOverlay` | `BreakOverlay` |
| `BreakController` | `BreakTracker` | `BreakTracker` |
| `FailAnimation` | `FailAnimationContainer` | `FailAnimationContainer` |
| `GameplayState`, `ScoreProcessor`, `HealthProcessor` | unchanged | the same names |

Kept without a lazer equivalent: `Countdown`, `ComboBurst`, `PlayIntro`, `GameplayBackground` and `GameplaySceneTree`
(renamed `PlayerTree`). Each rename is a `git mv` plus a word-bounded `grep -rlw … | xargs sed -i`.

## Phase 1 — renames and package move (no behaviour change)

Status: done (see the commit "Phase 1 of the lazer structure")

- [x] Package `game/session/` → `game/play/`, `GameplaySession` → `PlayerLoader`
- [x] `GameLoaderScene` → `PlayerLoaderScene`
- [x] `GameplayHUD` → `HUDOverlay`
- [x] `SkipButton` → `SkipOverlay`
- [x] `BreakAnimator` → `BreakOverlay`, `BreakController` → `BreakTracker`
- [x] `FailAnimation` → `FailAnimationContainer`, `GameplaySceneTree` → `PlayerTree`
- [x] Local names (`loader`, `lastStarted`)
- [x] Builds, tests, QuickPlay reaches the results
1. Move `game/session/*` → `game/play/` and `game/GameplaySession.kt` → `game/play/PlayerLoader.kt`.
2. Rename the classes in the table that are only renames:
   - `GameplaySession` → `PlayerLoader`; `GameLoaderScene` → `PlayerLoaderScene`
   - `GameplayHUD` → `HUDOverlay` (9 files)
   - `SkipButton` → `SkipOverlay`
   - `BreakAnimator` → `BreakOverlay`; `BreakController` → `BreakTracker`
   - `FailAnimation` → `FailAnimationContainer`
   - `GameplaySceneTree` → `PlayerTree`
3. Local names follow:
   - `gameplay: GameplaySession` → `loader`
   - `RoomScene.game` → `loader`
   - `lastStartedGame` → `lastStarted`
4. Compile both targets and run `desktopTest`.

## Phase 2 — Player is the scene

Status: done (see the commit "Phase 2 of the lazer structure")

- [x] `GameplayScene` merged into `Player : Scene()`, `GameplayView` deleted
- [x] `PauseController` / `FailController` take the `Player`
- [x] `SkipOverlay` owns its remaining time and hiding
- [x] `GameplayMenuOverlay`, `PauseOverlay`, `FailOverlay`
- [x] `FailAnimationContainer` calls back
- [x] Builds, tests, skip UI test
- [x] QuickPlay to the results: SS, 437×300, 663× combo, checked once a play without audio output could run on a
  silent track (see Playing without audio).

How it was done:
- `Player` is an `open class` until phase 4: it can't be abstract before `SoloPlayer` and the others exist.
- The loader starts it with `startPlayer` and is told it ended with `onPlayerFinished`.
- `SkipOverlay.follow(startTime, endTime)` empties the bar with the clock pacing it (its `timing`, the gameplay
  clock) and hides itself past the end; `hide()` takes it away as the intro is skipped.
- `GameplayMenuOverlay` is sealed: it adds Retry and Back after the items of `PauseOverlay` (Continue) and
  `FailOverlay` (Save replay, unless a replay is watched). The player makes each the first time it's shown, then
  keeps it.
- Merge `GameplayScene` into `GameplayAttempt` and rename it `abstract class Player : Scene(), GameplayState`.
  - The scene's fields and `init` move in, as do `onEnter`, `onLeave`, `onInputEvent` and `onUpdate` (the
    frame-stable loop calls `step`).
  - Every `view.x()` becomes a direct call. Delete `GameplayView`.
  - `PauseController` / `FailController` take the `Player` instead of `view` lambdas.
  - The loader holds only `player: Player?`.
- Each piece of UI owns its behaviour, as lazer's overlays do:
  - **`SkipOverlay`:** already takes its own press. It also takes over the remaining time (`setSkipRemaining`) and
    hides itself once skipped.
  - **`GameplayMenuOverlay`:** the menu items and the input from `PauseMenu`.
    - `PauseOverlay` adds Continue.
    - `FailOverlay` adds Save replay (`player.saveFailedReplay()`).
    - The player creates them in `showPauseMenu(isFail)` and keeps them.
  - **`FailAnimationContainer`:** plays the animation, then calls back.
- Keep `Player.kt` reviewable by leaving what isn't simulation or overlay wiring in its existing parts:
  - `GameplayBackground`, `PlayerInput`, `PlayIntro`, `CursorPresenter`, `HitObjectLifetimeController`;
  - and, after phase 3, the processors and `ReplayRecorder`.

## Phase 3 — judgements as lazer's processors, recording as `ReplayRecorder`

Status: done (see the commit "Phase 3 of the lazer structure")

- [x] `HitEvent`
- [x] `ScoreProcessor` applies results, keeps hit offsets, plays combo breaks, tells listeners
- [x] `HealthProcessor` applies mods' fail conditions and spinner health
- [x] `ReplayRecorder`, fed by `PlayerInput` and the judgements
- [x] `Player.saveReplay` / `saveFailedReplay`, `Replay.newFilename`
- [x] `Player` is the `JudgementListener`; `SessionJudgements` and `SessionReplay` deleted
- [x] Builds, tests (`ScoreProcessorResultsTest`, `HealthProcessorResultsTest`)
- [x] QuickPlay results unchanged: SS, 437×300, 663× combo

How it was done:
- `HitEvent` also has the object's `type` and its `sliderPart`: the HUD's hit error of a spinner, and the parts of a
  slider, come from them.
- The rules (`applyObject`, `applySliderPart`...) keep no effects, as `ScoreReconstruction` replays them on a seek;
  `applyResult`, `applySliderPartResult` and `applyHitOffset` are the live path over them.
- The player forwards each result in the order the session did: a missed slider part reaches the health processor
  (its fail conditions) before the score, an object judged as a whole after it.
- The HUD is told nothing once the game is over, as nothing is applied then: the session told it of hits still.
- `FailOverlay` asks `Player.canSaveFailedReplay` (a recorder exists) already, which phase 4 planned.
- The recorder is given each object's result by the player's forwarding rather than subscribing: what it records
  (a circle's offset, a slider's ticks, a spinner's spins) isn't in a `HitEvent`.
- The watched stat's offsets are a `ScoreProcessor.onHitOffset` listener the player adds while a recording is
  watched; phase 4 moves it to `ReplayPlayer`.
- `isRemoveSliderLock()` stays the `JudgementListener` member the objects call, now on the player; phase 4 makes it
  the hook `MultiplayerPlayer` overrides.

- `HitEvent(objectId, result, timeOffset, position, cursorPosition?, objectRadius)`, in `game/rules/`, as lazer's
  `HitEvent`.
- **`ScoreProcessor`** applies the results; this moves from `SessionJudgements`:
  - `applyResult(event, endCombo, …)` with the existing `applyObject` / `applySliderTail`, plus the
    slider-part and spinner methods;
  - the hit offsets (`registerAccuracy` → `stat.addHitOffset`, as lazer's `HitEvents`);
  - the combo-break sound;
  - `onNewJudgement` listeners. The HUD subscribes to them for `onNoteHit`, `onAccuracyRegister` and
    `onAimJudgement`, which reads the `HitEvent`'s position, as lazer's aim meters do.
  - `ReplayPlayer` subscribes for the watched stat's offsets (`watchedStat`).
- **`HealthProcessor`** takes over the mods' fail conditions:
  - `applyResult(result, sliderPart)` runs `context.failBehaviorOn`;
  - the spinner health changes move in;
  - an `onFailed(behavior)` callback reaches `FailController`, next to `checkFailed`.
- **`ReplayRecorder`** (`game/play/ReplayRecorder.kt`):
  - the recording `Replay`;
  - `addPress` / `addMove` / `addUp`, from `PlayerInput`;
  - `addObjectResult` / `addObjectScore`, subscribed to the judgements.
  - `Player.prepareReplay()` creates it. `ReplayPlayer` overrides that to load (`hasModsOf`) or generate instead and
    has no recorder.
- **Saving:** `Player.saveReplay()` (finish) and `saveFailedReplay()` (`FailOverlay`).
  - The file name helper becomes `Replay.newFilename(beatmapInfo)`.
  - Saving only happens when a recorder exists. That replaces `!game.isReplaying` in the menu.
- **`Player` implements `JudgementListener`** as thin forwarding, as lazer's `NewResult` subscription:
  - each result goes to the health processor, the score processor and the recorder;
  - Flashlight following the nearest cursor stays here (`CursorPresenter`);
  - `isObjectHittable` → `hitObjects`;
  - `isAfterSeek` is the player's seek state;
  - `isRemoveSliderLock` → `open val removesSliderLock`.
- `SessionJudgements.kt` and `SessionReplay.kt` are deleted.

## Phase 4 — mode subclasses

Status: done (see the commit "Phase 4 of the lazer structure")

- [x] `PlayerLoader.createPlayer`
- [x] `SoloPlayer`, `ReplayPlayer`, `MultiplayerPlayer`, `EndlessPlayer` and the hooks
- [x] `GameplayState.hasLiveLeaderboard` in `HUDLeaderboard`
- [x] `FailOverlay` asks `canSaveFailedReplay` (since phase 3)
- [x] No mode checks left in `game/play/` but `createPlayer`, and the loader's exit when no player was made
- [x] Autoplay (a generated `ReplayPlayer`): SS, 437×300, 663× combo, as before. Solo without input
  (`--no-autoplay`): fails, the fail animation then the fail menu with Save replay. Both without audio output.
- [ ] Watching a saved replay and the HUD editor, tried by hand
- [x] `MultiplayerPlayer` reviewed against the removed branches (multiplayer can't be tried here)

How it was done:
- `Player` is abstract: its open members are the hooks, `internal` where the loader or the controllers call them.
- `hasPlayerInput` is only whether the cursors follow the player (not a replay's): it enables `PlayerInput` and
  releases the input as the game is over. Pausing releases it, and the historical moves are dispatched
  (`dispatchesHistoricalMoves`), only without a mod aiming too: Autopilot aims, but the player still presses, so the
  plan's "no aim automation" default would have disabled its input.
- `ReplayPlayer` prepares its replay (`prepareReplay`: loads it, `hasModsOf`, or generates it), shows the cursors,
  makes the controls, names the score, gives a recording watched its hit offsets and its results, and forgets the
  replay as it's left (`PlayerLoader.forgetReplay`). The data of the replay played (the cursors' count, the objects'
  replay data, the `ReplayInputSource`, the `ReplaySeeker`) is still read by `Player` from its `replay`, null for the
  others.
- `MultiplayerPlayer` owns its `MultiplayerSync` (whose `update` lost its guard), the chat in breaks and while
  skippable, the skip request, the double back press, going on after failing (`keepsPlayingOnFail`), not retrying on a
  fail condition, the game over (`onGameOver`), the results' submission and leaving for the room or the lobby. Its
  `isRemoveSliderLock()` is the room's setting; the others read the player's own, as `Multiplayer.isRemoveSliderLock()`
  did outside a room.
- `EndlessPlayer` starts in edit mode; while editing, back opens the HUD's menu and the end plays it again
  (`onCompleted`), and its results go back to where it was started from.
- The loader's `quit()` keeps its shared teardown and leaves through the player (`performExit`); a play whose loading
  failed before its player was made leaves as before (`exitWithoutPlayer`), the one other `isMultiplayer` read.
`PlayerLoader.createPlayer(loaded, request)`, where the attempt is now built:
1. `request.isHUDEditor` → `EndlessPlayer`
2. `request.replay` → `ReplayPlayer(path)`
3. `Multiplayer.isMultiplayer` → `MultiplayerPlayer`. Autoplay can't be used in rooms:
   `ModAutoplay.isValidForMultiplayer = false`.
4. an `IModCreatesReplay` in `loaded.mods` → `ReplayPlayer(null)`
5. otherwise → `SoloPlayer`

Hooks on `Player`; the defaults are the solo behaviour:

Loader-level, called by `PlayerLoader`:
- `onLoaded(loader)`
  - default: ready to start
  - Multiplayer: `RoomAPI.notifyBeatmapLoaded()`
- `dispatchesHistoricalMoves`
  - default: no aim automation
  - Replay: `false`
- `showResults(replayPath)`, from `onPlayerFinished`, which keeps the shared cleanup
  - default: `results.load(stat…)`
  - Replay, watched: `replayStat`
  - Multiplayer: submit the final score, then the chat, the toast and the results
  - Endless: back to the previous scene
- `performExit(loader)`: where `quit()` goes after its shared teardown
  - default: resume the preview, go back, calculate the difficulties again
  - Multiplayer: the room or the lobby
  - Replay: also clears `request.replay`

Player-level:
- `hasPlayerInput`
  - default: no aim automation; Replay: `false`
  - Used for releasing input in pause and fail, and for `PlayerInput.isEnabled`.
- `onBackPressed()`
  - default: pause
  - Multiplayer: the double tap to leave
  - Endless: in edit mode `hud.onBackPress()`
- `onHealthDepleted()`: Multiplayer continues with a toast and `hasFailed`
- `onGameOver()`: Multiplayer submits and quits
- `retriesOnFailCondition`: Multiplayer `false`
- `onStep(dt)`: Multiplayer sends the live score. `MultiplayerSync.update` loses its `isMultiplayer` guard.
- `requestSkip()`: Multiplayer asks the room
- `onBreakStart` / `onBreakEnd` / `onBreakEnding` / `onStarted`: Multiplayer shows and hides the chat
- `skipOverlayBottomPadding`: Multiplayer gives the chat button's height
- `playerName()`
  - default: the username
  - Multiplayer: the team in team versus
  - Replay: the replay's name, or the watched stat's
- `onCompleted(): Boolean`: Endless calls `restartInPlace()` while in edit mode
- `showsReplayControls`
  - Replay: `true`; Endless: `false`
  - This decides whether the player makes the `ReplayControls` and the `ReplaySeeker`.
- `ReplayPlayer` also owns:
  - the cursor count;
  - `objectData`;
  - `ReplayInputSource`;
  - `showsCursors`;
  - `watchedStat`;
  - the generated player name in `finish`.

Removed:
- From `Player`: `isReplaying`, `isWatchingRecording` and `startedFromHUDEditor`.
- `isHUDEditorMode` stays a `GameplayState` `var`, which only `EndlessPlayer` starts as `true`.

HUD and menus:
- `GameplayState.hasLiveLeaderboard` (`MultiplayerPlayer`: `true`) replaces `HUDLeaderboard`'s five
  `Multiplayer.isMultiplayer` reads.
- `FailOverlay` shows Save replay only when `player.canSaveFailedReplay`, that is when a recorder exists.

Callers that switch from `attempt` to `player`:
- `RoomScene` (`loader?.player?.skip()`)
- `Multiplayer.kt`
- `FrameRateMonitor`
- `AndroidOsuGameHost`: `(Verktex.scene as? Player)?.loader?.quit()`
- `PlayerLoaderScene`
- `Results`, `MainScene`, `SongSelect`, `SongSelectLeaderboard`, `SettingsSections`, `QuickPlay` and
  `OsuSceneUITests` (`PlayerLoader()`)

## Playing without audio

Not a phase of the plan, done between phases 3 and 4 so that plays can be checked without audio output: as lazer plays
a beatmap whose track can't be played on a virtual track (made by
`WorkingBeatmap.GetVirtualTrack`), a `Player` whose music can't be loaded (no file, or no audio output) plays on
Verktex's `VirtualAudioStream` (`MusicService.loadVirtual`), a silent stream advancing with the time, as long as the
last object's end and 3 seconds (lazer's 1, and the 2 the attempt's lead out lasts). The menus and the previews still
play nothing then.

## Phases 5 to 15: the remaining differences

After phase 4, the "Remaining differences" below are taken on, the easiest first: items 1, 3, 5, 6, 7, 9, 10, 11, 12
and 13, and the features of item 14 but the HUD editor, which item 12 turns into an overlay. Items 2, 4 and 8 aren't.

Decisions:
- item 1: Verktex gets a lifetime system and a pool of components, and hit objects are pooled whole, as lazer's;
- item 9: the multiplayer client reaches what needs it through Kotlin's context parameters;
- item 10: Verktex gets bindables, and the mutable `Statistic` gives way to an immutable `ScoreInfo`;
- item 11: replays are frames alone, every replay, osu!droid's included, played back by judging their frames, even
  when an old one doesn't reproduce its score.

Checked on desktop with `--quickplay 'Kenji Normal'` (DISCOPRINCE [Normal], from the tests' beatmaps, with an empty
song file so that it plays on a silent track): SS, 194×300, 45 geki, 314× combo, 948,867.

## Phase 5 — drop the osu!stable extras (item 14)

Status: done

- [x] `Countdown`, its setting (`Corovans`), assets and its delay of the skip
- [x] `ComboBurst`, its setting and its sounds' preload (`comboBurstRandom` stays in the skin configuration)
- [x] `PlayIntro` (the mod icons and the unranked sign) and `play-unranked`
- [x] The break screen's rank and the `ranking-*-small` textures
- [x] Builds, tests, Autoplay unchanged

## Phase 6 — the loader is one screen (item 13)

Status: done

- [x] `PlayerLoader` is the `Scene` shown while an attempt loads: `PlayerLoaderScene`'s screen (the beatmap, the
  mods, the offset and settings, the preview's tunnel effect, the start's timing and the multiplayer timeout) moved
  in, and the file is deleted
- [x] Its content is made again for each attempt (`prepareAttempt`), from the request's beatmap and mods, and the
  options read for an earlier attempt are ignored
- [x] `FrameRateMonitor` and `RoomScene` check for `PlayerLoader`; the UI tests show it without loading
  (`showingOnly`)
- [x] Builds, tests, the "Game loader" UI tests, Autoplay unchanged

How it was done:
- The scenes go as before: the loader is pushed as an attempt loads (again on a retry), and the player replaces it
  as it starts. lazer keeps the loader below its player, but the results replace the player, and backing out of
  them would then land on the loader: that stays for when the results are pushed by the player (phase 9).
- Back on the loader still cancels the loading (`cancel`), not `quit`: no player was started by it.

## Phase 7 — pausing and failing in `Player` (item 6)

Status: done

- [x] `pause`, `resume`, `onFail` (the `HealthProcessor`'s `onFailed`), the health running out, the restart on a mod's
  fail condition and the game over are `Player`'s, as lazer's `Pause()`, `Resume()` and `onFail()`
- [x] `PauseController` and `FailController` deleted, with the lambdas tying them together
- [x] Freezing, the input's release, the menus and the fail animation are private to `Player`
- [x] Builds, tests; without Autoplay, the play fails and shows the fail menu with Save replay

This overrides the earlier decision to keep `PauseController` and `FailController` separate.

## Phase 8 — the gameplay clock as a container (item 5)

Status: done

- [x] Verktex's `FrameStabilityContainer` (`ui/container/`, with `FrameStabilityContainerTest`): the timing source
  of its children, it processes a frame of its `FrameStableClock` and calls `onFrame` before updating them with that
  clock, again while it catches up, up to `maxCatchUpTime` (10 ms)
- [x] `PlayerTree.gameplay` holds the background and the gameplay space; the player steps the gameplay in its
  `onFrame`, and its own `onUpdate` lost the catch-up loop
- [x] Builds, tests, Autoplay unchanged

How it was done:
- One container rather than lazer's two (`GameplayClockContainer` and `FrameStabilityContainer`): the
  `FrameStableClock` already follows the music (`SongClock`) and limits the steps.
- The cursors' layer, the HUD and the replay's controls stay outside it, updated once a frame with the engine's clock
  after the gameplay: their running animations follow the screen, not the gameplay's rate. They still read the
  gameplay clock's time (`PlayerTree.root`'s timing) for their kept transforms.
- What's inside now gets the gameplay clock's frame time in its `onUpdate`, and its running transforms advance with
  it: Flashlight follows the cursor at the gameplay's pace, and a catch-up no longer runs them several times a frame.

## Phase 9 — per-mode results screens (item 7)

Status: done

- [x] `Results` and `PlayerLoader.results` deleted; the player shows its mode's results (`createResults`, as lazer's
  `CreateResults`), kept as `PlayerLoader.resultsScene` for a match's scores to reach them
- [x] `ResultsScene` is the abstract base: `actionButton`, `back`, `heroWidth` and `bottomInset` are its hooks, with
  `retryButton`, `watchReplayButton`, `saveAndSubmit` and the music shared; no `Action` and no `Multiplayer` left
- [x] `SoloResultsScene` (applause, saving and submitting, Retry), `ReplayResultsScene` (Watch replay when there's a
  replay; the end of a recording watched, song select's leaderboard and a replay opened) and
  `MultiplayerResultsScene` (the match's scores, its saving rules, back to the room or the lobby)
- [x] The score of a replay watched goes with its `PlayRequest` (`replayStat`), as does the leaderboard score's id
  (`replayId`, which nothing set before either)
- [x] Builds, tests, the results UI tests, Autoplay unchanged (a generated replay shows the solo results, as before)
- [ ] Watching a replay from the results and a match's results, by hand

## Phase 10 — the HUD editor as an overlay (item 12)

Status: done

- [x] `HUDEditorOverlay` (`ui/v2/hud/editor/`), as lazer's `SkinEditorOverlay`: added over the HUD's elements while
  it's open (`HUDOverlay.editor`), on the engine's clock. It owns what the elements and the HUD held of the editor:
  the selection, dragging and snapping to the closest anchor, each element's handle (`HUDElementOverlay`: the tint,
  and while selected the outline, the line to the anchor, the toolbar and the resize tips), the restore data
  (captured as an element is first selected), the selector (`HUDElementSelector`, an engine overlay while it's open),
  its menu (save and close, discard and close, reset, cancel) and saving to the skin.json
- [x] `HUDElement` only lays itself out (`setSkinData`/`getSkinData`); `HUDOverlay` adds elements (hidden ones only
  for the editor, `showsHidden`; the leaderboard is hidden as the scoreboard is, `HUDLeaderboard.shouldBeShown`) and
  forwards the gameplay events to the selector's previews
- [x] `Player.openHUDEditor`: from the pause menu's new item (a text item, `addTextItem`, skins having no texture for
  it), over the paused play, whose gameplay (`PlayerTree.gameplay`) stays frozen while the HUD and the editor update;
  closing it shows the pause menu again, frozen once the HUD is laid out. Back and pausing are the editor's while it's
  open
- [x] `EndlessPlayer` is only the preview the settings start (`PlayRequest.hudEditor`): it opens the editor as it
  starts, plays Autoplay's replay again and again, and leaves once the editor is closed
- [x] `GameplayState.isHUDEditorMode` and the player's editor branches are gone; `LivePerformance` makes its
  calculator the first time the pp counter is shown
- [x] Builds, tests, the new "HUD editor" UI test, Autoplay unchanged; by hand (with a temporary hook): the editor
  over a paused play, closed back to the pause menu, and over the preview, closed back to the menu
- [ ] Dragging and saving by hand, on a device

## Phase 11 — Multiplayer through context parameters (item 9)

Status: done

- [x] The `Multiplayer` singleton is a class, `MultiplayerClient` (`multiplayer/MultiplayerClient.kt`), as lazer's
  `MultiplayerClient`: the room, the local player, the room scene, the reconnection and the final leaderboard. There's
  one while the game is in multiplayer, from the lobby on: `OsuGame.multiplayer`, made by `MultiplayerClient.enter`
  (the main menu's Multi, an invite link through `MultiplayerClient.connectFromLink`) and dropped by `leave` (back from
  the lobby, kicked during a match); `isMultiplayer` is `OsuGame.multiplayer != null`
- [x] What lives in a room keeps the client it's made with: `RoomScene` (made by `RoomAPI` with the client), its
  `RoomChat` and `RoomPlayerCard`s, `MultiplayerPlayer` (made by `createPlayer` when there's a client),
  `MultiplayerSync` and `MultiplayerResultsScene`
- [x] Room-only functions take it as a context parameter, `context(multiplayer: MultiplayerClient)`: `setRoomMods`,
  `clearPlayerMods` (with an overload for callers outside a room, the mod menu's), `toBoardItem` and
  `isTeamStatistic`, called within the standard library's `context(client) { … }`, which, unlike `with`, adds no
  receiver that could shadow the caller's members (`room`)
- [x] Logging is `logMultiplayer`; the rest of the game (song select, the mod menu, the settings, downloads, the
  library refresh) asks `OsuGame.multiplayer`
- [x] Builds, tests, the Room, multiplayer mod menu and multiplayer results UI tests (the room through the mock socket),
  Autoplay unchanged; no `Multiplayer.` left
- [ ] A real room, by hand: it can't be joined from here
- Constructors can't take context parameters, so classes keep the client as a property; and `RoomAPI` stays an object
  holding the socket, which the client doesn't own as lazer's does

## Phase 12 — bindables and an immutable `ScoreInfo` (item 10)

Status: done

- [x] Verktex has bindables (`com/reco1l/verktex/bindables/`): `Bindable<T>`
  (`bindValueChanged`, `bindTo`, `disabled`, a default), `BindableNumber` (`BindableInt`, `BindableLong`,
  `BindableFloat`, `BindableDouble`, clamped to a range) and `BindableList`. A component binds through its `bindings`,
  released as it's detached. Tested in `BindableTest`
- [x] `Statistic` is gone. A score is an immutable `ScoreInfo` (`com/osudroid/scoring/`), as lazer's: what a play ends
  with, what a replay, the database, the global leaderboard and a match's results give, and what the results show.
  What changes it makes a copy (`migrateLegacyMods`, `withScoreMultiplier`); a score whose total already has the mods'
  multiplier (online scores, osu!droid's replays before version 8) says so (`hasFinalScore`)
- [x] `ScoreProcessor` holds the score of a play as it's played, as lazer's: the scoring rules `Statistic` had (the
  counts, the combo, ScoreV2, the difficulty multiplier, the anti-tampering hash, the hit offsets and unstable rate) as
  bindables (`totalScore`, `accuracy`, `combo`, `highestCombo`, `rank`, the counts, `unstableRate`,
  `averageHitOffset`), the judgements as `hitEvents` and the offsets as `hitOffsets` (`BindableList`s, as lazer's
  `HitEvents`, a spinner's at the offset of its result), and `populateScore()` makes its `ScoreInfo`
- [x] `HealthProcessor` holds the health (`health`, a `BindableFloat`), whether the player is alive (multiplayer),
  and the lives; the `ScoreProcessor` gives it the health of each judgement
- [x] `GameplayState` gives the HUD the processors, the pp (`performancePoints`) and the player's name. Elements
  bind to them as they're added (`HUDElement.bindTo`): the counters, the health bar (flashing on a hit), the hit error
  and aim meters. `IGameplayEvents` keeps what isn't the score: the update tick, presses, lifetime starts, breaks and
  seeks; `onNoteHit`, `onAccuracyRegister` and `onAimJudgement` are gone
- [x] `Player.score` is the attempt's `ScoreInfo`, as it finished or so far (`populateScore`). A watched replay's
  results take the hit timing of the play as it's watched
- [x] The database's entity is `StoredScore` (still the `ScoreInfo` table), read as a `ScoreInfo` (`toScoreInfo`) and
  written from one (`toStoredScore`)
- [x] Builds, tests, the HUD elements, HUD editor and results UI tests, Autoplay unchanged (SS, 948,867); no
  `Statistic` left
- A seek still rebuilds the score from the start (`ScoreReconstruction`), through the processors, which are reset

## Phase 13 — lifetime entries and pooled objects (item 1)

Status: done

- [x] Verktex has lifetimes (`com/reco1l/verktex/ui/lifetime/`): `LifetimeEntry` (alive from
  its start, included, to its end, excluded, which can change while it's alive), `LifetimeEntryManager` (the entries
  waiting sorted by start and those ended by end, telling which become alive or dead and which bounds the time
  crosses, either way, so seeking back brings entries back; entries starting together live in the order they were
  added), `ComponentPool`/`PoolableContainer` (`get`, `prepare`, `free`, as `DrawablePool`),
  `PoolableContainerWithLifetime` (`apply`, `onApply`, `onFree`) and `PooledContainerWithLifetime` (the components
  of its entries while they live, as `PooledDrawableWithLifetimeContainer`). Tested in `LifetimeEntryManagerTest`
- [x] Each hit object of the beatmap has a `HitObjectLifetimeEntry` (a slider's a `SliderLifetimeEntry`, with its
  paths), from its preempt to the end the object sets once judged and done playing, which keeps the object's
  `armedState`
- [x] `HitObjectLifetimeController` holds them in a `LifetimeEntryManager`, as lazer's `HitObjectContainer`, instead
  of spawning by index and keeping alive and expired lists; the objects alive are still judged in the order of the
  beatmap by the player (phase 14)
- [x] `GameObject` is a `PoolableContainerWithLifetime`: made once with the attempt's `GameplayContext`, set up from
  an entry in `onApply` (what was the constructor), and giving its pieces and samples back in `onFree` (what was
  `onExpire`). Circles, sliders and spinners are pooled per kind, sized from `PoolSizes`, with the attempt (as lazer's
  playfield pools are), as the context is the attempt's
- [x] Follow points are `FollowPointLifetimeEntry`s shown by a `FollowPointRenderer`, as lazer's; their points still
  come from the play's `FollowPointPool`
- [x] A seek takes every object out and adds the entries again from the first object not judged
  (`HitObjectLifetimeController.seekTo`); the follow points follow the time by themselves
- [x] Builds, tests, the gameplay UI tests, Autoplay unchanged (SS, 948,867), nothing made while playing

## Phase 14 — objects judge themselves (item 3)

Status: done

- [x] Which objects can be hit is an `IHitPolicy` (`game/objects/HitPolicy.kt`, as lazer's), on the
  `GameplayContext` (`hitPolicy`, `IHitPolicy.Always` by default, as the UI tests' harness plays): the
  `StartTimeOrderedHitPolicy` of the `HitObjectLifetimeController` is osu!stable's notelock, an object hittable once
  every object alive before it is judged, computed on demand, with the slider lock rule (a slider unlocks the next
  object once its head is hit, a spinner at once, when the player or the room removes the lock). It replaces
  `JudgementListener.isObjectHittable`, `isRemoveSliderLock` (now `Player.isRemoveSliderLock`, given to the controller)
  and the controller's `judgeable`; sliders and spinners are judged by their end alone (`isJudged`)
- [x] Each `GameObject` judges itself in its `onUpdate` (`updateJudgement`, now protected), on the gameplay clock's
  frames, while `JudgementListener.isJudging` (the player's `isRunning`), then sets the end of its entry's lifetime;
  an object whose lifetime starts in a step judges itself in the same frame, over the time since its start
  (`judgeFirstOver`)
- [x] The `objects` layer of `GameplayPlayfield` updates the objects in the order they start (from its last child, as
  newer ones are added below), so an object judged in a frame unlocks the next in that frame, as before
- [x] Verktex's `FrameStabilityContainer` has `onFrameUpdated`, after the children's update: the player's step is
  `step` (input, health, overlays, spawning) before the objects' update and `endStep` (restart, metronome, the end of
  the play, the skip, the steps after a seek) after it, where the cursors' presses of the frame are dropped. A seek
  still keeps the samples of the objects passed out of the first two steps
- [x] Builds, tests, the gameplay UI tests, Autoplay unchanged (SS, 948,867), a play without input failing on health

## Phase 15 — replays are frames only (item 11)

Status: done

- [x] `.rmr` version 11 has no `objects`: `ReplayRecorder` records the frames alone, `AutoplayGenerator` generates
  frames alone (which score SS as they're judged: each object is held until a moment after its end, as circles
  were), and older replays' objects (`.rmr` 10 and the legacy `.odr`) are read past and ignored, their frames and
  score kept. Old replays may not reproduce their recorded score exactly
- [x] The objects' replay branches are gone (forced results, `replayVersion` special cases, the version 7 late hit
  cap): a watched replay is judged from its frames, as a play is
- [x] `ScoreReconstruction` and `ReplaySeeker` are gone: `Player.seekTo` fast-forwards the frame-stable clock to the
  time (Verktex's `FrameStabilityContainer.fastForward`, steps of a 60th of a second times the rate through
  `FrameStableClock.processFrameAt`, a bounded time per update), after starting the play over when the time is
  behind (`resetToStart`); hit samples, spinner sounds, combo breaks, vibrations and the metronome are silent
  meanwhile (`JudgementListener.isFastForwarding`, `ScoreProcessor.isMuted`)
- [x] The results the pp's checks (`SliderCheeseChecker`, `ThreeFingerChecker`) and the nested slider parameters need
  of a replay loaded from a file are judged from its frames by a headless `ReplaySimulator` (`game/replay/`, into
  `HitObjectResult`s), for `ResultsPerformance`
- [x] Tests: `ReplayTest`, `LegacyReplayTest`, `AutoplayGeneratorTest` and `HitJudgingTest` rewritten,
  `ScoreReconstructionTest` dropped, `ReplaySimulatorTest` (Autoplay's frames judged all 300s)
- [x] Builds, tests, the gameplay UI tests (all 300s under Autoplay), Autoplay SS from its frames alone (194×300,
  45 geki, 314×; 945,867, 3,000 less than before: the spinner's bonus is counted from the frames' spins)

## Remaining differences from lazer (after this plan)
These are recorded in the doc as possible follow-ups, ordered roughly by how much they'd take.

1. **Hit object lifetime** (done in phase 13).
   - Here, `HitObjectLifetimeController` spawns objects by index and makes a new `GameObject` for each, which borrows
     pooled pieces.
   - lazer's framework manages the lifetime: `HitObjectLifetimeEntry`s in a `LifetimeEntryManager`, with the
     `DrawableHitObject`s themselves pooled (`DrawablePool`).
   - Matching it needs that lifetime system in Verktex.
2. **Seeking** (partly done in phase 15).
   - Here, a seek forward fast-forwards the frame-stable clock to the time; a seek back starts the play over and
     fast-forwards from its beginning, as nothing is reverted.
   - lazer rewinds the clock and reverts the results (`ScoreProcessor.RevertResult`), the entries coming back as their
     lifetime does.
3. **Who judges** (done in phase 14).
   - Here, `Player` steps each object's judgement (`updateJudgement`), and `HitObjectLifetimeController` decides which
     object can be hit.
   - In lazer, each `DrawableHitObject` judges itself in its own `Update` (`UpdateResult`), asking the ruleset's
     `IHitPolicy`.
4. **No ruleset layer.**
   - There's one ruleset, so there's no `DrawableRuleset` / `Playfield` / `RulesetInputManager`: `PlayerTree` and
     `GameplayPlayfield` hold the layers.
   - Input:
     - `PlayerInput` feeds the cursors directly. lazer goes through key bindings.
     - `ReplayInputSource` moves the cursors, where lazer's `ReplayInputHandler` feeds frames into the input manager.
5. **Clock** (done in phase 8).
   - Here, `FrameStableClock` is stepped by the player's `onUpdate`.
   - In lazer, `GameplayClockContainer` and `FrameStabilityContainer` are drawables wrapping the ruleset.
6. **Pause and fail** (done in phase 7).
   - Here, `PauseController` and `FailController` are their own classes.
   - In lazer they're `Player`'s `Pause()`, `Resume()` and `onFail()`.
7. **Results** (done in phase 9).
   - Here, a `Results` kept on the loader is loaded and shown. It still reads `Multiplayer.isMultiplayer`.
   - In lazer, `Player` pushes a new `ResultsScreen` per mode (`SoloResultsScreen`, the multiplayer ones).
8. **Submitting.**
   - Here, the results submit the score (`ScoreSubmissionCard`).
   - In lazer, `SubmittingPlayer` requests a token as the play starts and submits as it ends.
9. **Multiplayer** (done in phase 11).
   - Here, it's the global `Multiplayer` singleton: `createPlayer` and the room scene read it.
   - In lazer, `MultiplayerClient` is injected.
10. **How the HUD is told** (done in phase 12).
    - Here, through pushed events (`IGameplayEvents`, the `ScoreProcessor` listeners) and the mutable `Statistic`.
    - In lazer, through bindables on `ScoreProcessor` and `HealthProcessor` and through dependency injection
      (`GameplayState`), over an immutable `ScoreInfo`.
11. **Replays record judgements** (done in phase 15).
    - osu!droid's format records each object's result, so `ReplayRecorder` records them as well as the frames.
    - lazer's replays are frames alone.
12. **HUD editor** (done in phase 10).
    - Here, `EndlessPlayer` is a mode of its own, toggled by `isHUDEditorMode`.
    - lazer's skin editor is an overlay over any player. It uses `EndlessPlayer` only for its gameplay preview.
13. **The loader is split** (done in phase 6).
    - Here, `PlayerLoader` holds the play and `PlayerLoaderScene` is its screen.
    - In lazer, `PlayerLoader` is one screen.
14. **osu!stable features lazer doesn't have** (dropped in phase 5, but the HUD editor): `Countdown`, `ComboBurst`, `PlayIntro` (the mod icons and the unranked
    sign), the break screen's rank and the HUD editor.

## Docs

Status: done with phase 4

- In `CLAUDE.md`, rewrite the Game Loop paragraph:
  - `PlayerLoader` → `Player` subclasses (the scene) → the overlays;
  - the processors and `ReplayRecorder`;
  - a pointer to lazer for each.
  - Update the scene-flow diagrams (`PlayerLoaderScene → Player`) and the Rendering mentions (`GameplayAttempt`,
    `SessionJudgements`).
- Update the rows of `docs/plans/gameplay-structure.md`.

## Verification (after each phase, before its commit)
- `./gradlew :shared:compileKotlinDesktop :shared:compileAndroidMain -q`, then `./gradlew :shared:desktopTest`.
- `./gradlew :desktopApp:runUITests --args="--test 'osu!/Skip button' --screenshot build/skip.png"`
  for `SkipOverlay`, plus any HUD test that builds the HUD.
- Autoplay (the generated `ReplayPlayer`): run
  `./gradlew :desktopApp:run --args="--quickplay 'Pit (TV Size)' --screenshot build/quickplay-results.png --delay 200"`.
  The results should match: SS, 437×300, 663× combo.
- After phase 4, `grep -rn "isMultiplayer\|isReplaying\|startedFromHUDEditor"` over `game/play/` should only show
  `createPlayer`.
- By hand:
  - `--no-autoplay`: pause and continue; fail and save the replay; retry; quit with the preview resuming.
  - Watching a saved replay: the controls and seeking work, the results show the replay's stat, and a retry after
    quitting plays the beatmap.
  - The HUD editor: it loops while editing, back opens the HUD's menu, and leaving edit mode returns at the end.
- Multiplayer can't be tested locally. Review `MultiplayerPlayer` line by line against the removed branches.
