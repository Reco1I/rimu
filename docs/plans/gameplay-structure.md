# Gameplay structure

Gameplay was one class, `GameScene` (`ru/nsu/ccfit/zuev/osu/game/`, about 4,000 lines), with its state shared
through the `GameHelper` singleton. It's now split by what each part does. Older plans in this folder name the
classes as they were; this is where their code went.

It's moving to osu!lazer's structure (`PlayerLoader`, a `Player` per mode, the player being the scene); see
[lazer-player-structure.md](lazer-player-structure.md) for the plan and its progress.

| Before | Now |
|---|---|
| `GameScene.startGame`, `restartGame`, `cancelLoading`, `quit`, `scoring`, the end of a play | `PlayerLoader` (`com/osudroid/game/play/`): `start(PlayRequest)`, `retry`, `watchReplay`, `cancelLoading`, `quit`, `scoring`, and the results once a player ends (`onPlayerFinished`) |
| `GameScene.loadGame` (the beatmap) | `PlayLoader` → `LoadedPlay` (`game/loading/`), reused while the same beatmap and mods are retried |
| `GameScene.loadGame` (the attempt), `start`, `update`, pause, fail, skip, seek, and the scene | `Player` (`game/play/`), the scene, one per attempt: `load`, `start`, `step` (from its `onUpdate`), then `leave`, or `release` when retried |
| The checks of the mode (`Multiplayer.isMultiplayer`, now `OsuGame.multiplayer`, replaying, the HUD editor) | A `Player` per mode, made by `PlayerLoader.createPlayer`: `SoloPlayer`, `ReplayPlayer`, `MultiplayerPlayer`, `EndlessPlayer` |
| `GameScene.prepareScene`, what's shown over the gameplay | `Player`'s overlays, each owning its behaviour: `HUDOverlay`, `PlayIntro`, `Countdown`, `BreakOverlay`, `SkipOverlay`, the pause and fail menus (`GameplayMenuOverlay`, `PauseOverlay`, `FailOverlay`) and the `FailAnimationContainer` |
| The scene's layers, the playfield size | `PlayerTree` |
| The background, its dimming, the video and the playfield border | `GameplayBackground` |
| The judgement callbacks | `Player`, the objects' `JudgementListener`, forwarding each result to `ScoreProcessor`, `HealthProcessor` and `ReplayRecorder` |
| The player's touches | `PlayerInput` |
| The pp counter | `LivePerformance` |
| Pausing | `Player.pause`, `resume` (phase 7 of lazer-player-structure.md) |
| Running out of health, mods' fail conditions, the game over | `Player.onFail`, `gameOver` |
| The fail animation | `FailAnimationContainer` |
| The spawning and follow points of `update`, the objects alive, their expiry and the one that can be hit | `HitObjectLifetimeController`, over the objects' `HitObjectLifetimeEntry`s in a Verktex `LifetimeEntryManager`; the follow points are a `FollowPointRenderer`'s |
| The replay playback of `update` | `ReplayInputSource` |
| Cursor sprites, autoplay's cursor, Flashlight | `CursorPresenter` |
| Timing and effect points | `ControlPointTracker` |
| Breaks | `BreakTracker` |
| Video | `VideoController` |
| Live score, skip request, leaving a match | `MultiplayerSync` |
| `reconstructStatAtTime`, `apply*Result` (seeking a replay) | Nothing: a replay is seeked by playing it forward (`Player.seekTo`, the `FrameStabilityContainer` fast-forwarding), as lazer's |
| `registerHit`, the hit windows, HP drain and Easy's lives | `ScoreProcessor`, `HitJudging`, `HealthProcessor` (`game/rules/`) |
| `GameHelper` (mods, OD/HP, rate, beat, kiai, replay version) | `GameplayContext` and its `GameplayTiming` (`game/`), one per play, given to the objects by their listener |
| `GameHelper.createRenderPath`, `convertSliderPath`, `SliderPath` | `createSliderRenderPath`, `convertSliderPath`, `SliderPath` (`game/SliderPaths.kt`) |
| `GameObject`, `GameplayHitCircle`, `GameplaySlider`, `GameplaySpinner`, `GameObjectPool`, `GameObjectListener` (`ru/nsu/ccfit/zuev/osu/game/`) | The same classes in `com/osudroid/game/objects/`, `GameObjectPool` being `PiecePool`, which pools the pieces, one of a play's `GameplayPools`, the objects themselves being pooled per kind in Verktex `ComponentPool`s and applied to lifetime entries; the listener is `JudgementListener`, with typed judgements (`JudgementResult`, `SliderPart`), and what else the objects were given (the cursors, the samples, the playfield) is in the `GameplayContext` they're made with; their clock is their own (`timing.time`) |
| `StatisticV2` (`ru/nsu/ccfit/zuev/osu/scoring/`) | `ScoreInfo` (`com/osudroid/scoring/`), a play's made by the `ScoreProcessor` (`game/rules/`) |
| The HUD reading `GameScene` | `GameplayState` (`ui/v2/hud/`), which the `Player` implements |

What's left:

- `Player` is the largest class (about 1,700 lines): it builds the attempt from its parts, drives them, wires its
  overlays and forwards the judgements to the processors and the recorder. What's only a mode's is in its
  subclass (`ReplayPlayer`, `MultiplayerPlayer`, `EndlessPlayer`).
- The package `game/play/` holds the loader, the player and its parts, as lazer's `Screens.Play`.
- The gameplay objects (`GameplaySlider` is about 1,500 lines) were moved, not restructured.
