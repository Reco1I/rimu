# The game's UI tests

The UI tests are Verktex's: how the browser works, how a test is written, its steps and the input
they emulate are explained in [`verktex/docs/ui-tests.md`](../verktex/docs/ui-tests.md). Read that
first. This page covers what the game adds.

## Where they are

The game's suites are in `:shared`, in `shared/src/commonMain/kotlin/com/osudroid/ui/test/`:

- `OsuUITests` ("osu!"): the game's components, from mod icons to hit objects.
- `OsuSceneUITests` ("Scenes"): whole scenes, such as the main menu or song select.
- `OsuGameplayUITests` ("Gameplay"): gameplay and its parts.

The game's browsers show them after Verktex's own suite:

| Browser | Run it with |
| --- | --- |
| Desktop | `./gradlew :desktopApp:runUITests` (**rimu!: UI Tests (Desktop)**) |
| Android | `OsuUITestActivity` (**rimu!: UI Tests (Android)**), debug and profile builds only |
| Web | `./gradlew :webApp:wasmJsBrowserDevelopmentRun -PwebUITests` (**rimu!: UI Tests (Web)**) |

```bash
./gradlew :desktopApp:runUITests --args="--test 'osu!/Hit circles' --screenshot build/hit-circles.png"
adb shell am start -S -n com.reco1l.rimu.debug/com.osudroid.ui.test.OsuUITestActivity --es test "'osu!/Hit circles'"
```

A new test goes in the suite it belongs to. A new suite is added to the `createSuites()` of each
browser: `OsuUITestsDesktop`, `OsuUITestActivity` and the web's (`OsuWeb`).

## The game without the game

A test shows a component of the game without the game running: no library, no scores, no server.
`TestGameContext` stands in for it. Each browser installs it once, before any test is built:

- the database is an empty one in memory, seeded with `TestData`'s made up beatmap sets, scores and
  mod presets, so the player's own is never touched;
- the beatmaps are copies of one real beatmap, written to the cache folder, so they can be played;
- songs are played by a `FakeMusicService`, silently;
- multiplayer goes through the mock socket of debug builds.

Nothing goes online, and no file of the game changes but the settings, which are shared with the
game.

A test that changes the game's shared state (the beatmap selected, the music, the mods) calls
`useGameContext()` first, which restores it once the test is closed:

```kotlin
test("Main menu") {
    useGameContext()
    scene(MainScene())
}
```

`TestData` also makes the rest a test may need: `beatmapSets()`, `scores(beatmap)`,
`roomPlayer(id)`, `roomBeatmap(beatmap)` and the beatmap listing's `listingSets()`.

## Steps

As in Verktex, what a test lets the user do goes in its steps sidebar, and the steps act through
emulated input (`input.click(...)`, `input.type(...)`…) on the components, found by reference or with
`findComponent`, never through their functions. The game's suites are still being moved to steps
that emulate input.
