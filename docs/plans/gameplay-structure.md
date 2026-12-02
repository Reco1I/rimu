# Gameplay structure

Gameplay was one class, `GameScene` (`ru/nsu/ccfit/zuev/osu/game/`, about 4,000 lines), with its state shared
through the `GameHelper` singleton. It's now split by what each part does. Older plans in this folder name the
classes as they were; this is where their code went.

It's moving to osu!lazer's structure (`PlayerLoader`, a `Player` per mode, the player being the scene); see
[lazer-player-structure.md](lazer-player-structure.md) for the plan and its progress.

| Before | Now |
|---|---|
| `GameScene.startGame`, `restartGame`, `cancelLoading`, `quit`, `scoring`, the end of a play | `GameplaySession` (`com/osudroid/game/`): `start(PlayRequest)`, `retry`, `watchReplay`, `cancelLoading`, `quit`, `scoring`, and the results once an attempt ends (`onAttemptFinished`) |
| `GameScene.loadGame` (the beatmap) | `PlayLoader` → `LoadedPlay` (`game/loading/`), reused while the same beatmap and mods are retried |
| `GameScene.loadGame` (the attempt), `start`, `update`, pause, fail, skip, seek | `GameplayAttempt` (`game/session/`), one per attempt: `load`, `start`, `step`, then `leave`, or `release` when retried |
| `GameScene.prepareScene`, what's shown over the gameplay | `GameplayScene` (`game/session/`), the attempt's `GameplayView`: the HUD, the intro, the countdown, the break screen, the skip button, the pause menu and the fail animation |
| The scene's layers, the playfield size | `GameplaySceneTree` |
| The background, its dimming, the video and the playfield border | `GameplayBackground` |
| The judgement callbacks | `SessionJudgements`, the attempt's `JudgementListener` |
| The player's touches | `PlayerInput` |
| The pp counter | `LivePerformance` |
| Pausing | `PauseController` |
| Running out of health, mods' fail conditions, the game over | `FailController` |
| The fail animation | `FailAnimation` |
| The spawning and follow points of `update`, the objects alive, their expiry and the one that can be hit | `HitObjectLifetimeController` |
| The replay playback of `update` | `ReplayInputSource` |
| Cursor sprites, autoplay's cursor, Flashlight | `CursorPresenter` |
| Timing and effect points | `ControlPointTracker` |
| Breaks | `BreakController` |
| Video | `VideoController` |
| Live score, skip request, leaving a match | `MultiplayerSync` |
| `reconstructStatAtTime`, `apply*Result` (seeking a replay) | `ScoreReconstruction` |
| `registerHit`, the hit windows, HP drain and Easy's lives | `ScoreProcessor`, `HitJudging`, `HealthProcessor` (`game/rules/`) |
| `GameHelper` (mods, OD/HP, rate, beat, kiai, replay version) | `GameplayContext` and its `GameplayTiming` (`game/`), one per play, given to the objects by their listener |
| `GameHelper.createRenderPath`, `convertSliderPath`, `SliderPath` | `createSliderRenderPath`, `convertSliderPath`, `SliderPath` (`game/SliderPaths.kt`) |
| `GameObject`, `GameplayHitCircle`, `GameplaySlider`, `GameplaySpinner`, `GameObjectPool`, `GameObjectListener` (`ru/nsu/ccfit/zuev/osu/game/`) | The same classes in `com/osudroid/game/objects/`, `GameObjectPool` being `PiecePool`, which pools the pieces rather than the objects, one of a play's `GameplayPools`; the listener is `JudgementListener`, with typed judgements (`JudgementResult`, `SliderPart`), and what else the objects were given (the cursors, the samples, the playfield) is in the `GameplayContext` they're made with; their clock is their own (`timing.time`) |
| `StatisticV2` (`ru/nsu/ccfit/zuev/osu/scoring/`) | `Statistic` (`com/osudroid/scoring/`) |
| The HUD reading `GameScene` | `GameplayState` (`ui/v2/hud/`), which the attempt implements |

What's left:

- `GameplayAttempt` is still the largest class (about 1,000 lines): it builds the attempt from its parts and
  drives them.
- The package `game/session/` holds the attempt and its parts, while `GameplaySession` is in `game/`.
- The gameplay objects (`GameplaySlider` is about 1,500 lines) were moved, not restructured.
