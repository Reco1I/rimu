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

As in Verktex, what a test lets the user do goes in its steps sidebar, never in buttons inside the
test, and the steps act through emulated input (`input.click(...)`, `input.type(...)`…) on the
components, found by reference or with `findComponent`, never through their functions. A test of
several variants of a scene (the mod menu with and without mods, the results of each kind of play)
has a subsection each.

The steps tell apart what the player does from what the game or the server does:

- **The player**: pressing, dragging, typing, through `input`. Steps grouped under a "The player"
  label when the test has both.
- **The game or the server**: what happens to the component without the player (a notification
  posted, a player joining the room, a message in the chat), by calling the game as it would, under
  "The game" or "The server".

`TestInput.kt` has what the game's steps share:

- `findComponents<T>(root)`: every component of a type, e.g. the nth difficulty button.
- `clickButton(text) { root }`: clicks the text button showing a text, e.g. a dialog's "No".
- `clickBackdrop { modal }`: presses outside of a modal's card, which hides it.
- `findOverlay<T>()`: finds a dialog or a modal shown over the stage, such as the exit dialog.

Gameplay objects are played by the harness (`GameplayObjectHarness`), not by emulated input: its
"Played by" step chooses Autoplay, a miss or a spin, and its "Effects" steps turn the bursts and the
hit lighting on and off.

To check a test's steps without watching them, run them with `--run`, which exits once they ran, four times faster
with `--rate 4`, on a virtual display so the window stays off the screen:

```bash
env -u WAYLAND_DISPLAY xvfb-run -a -s "-screen 0 1600x900x24" \
    ./gradlew :desktopApp:runUITests --args="--test 'Scenes/Mod menu/No mods' --run --rate 4 --screenshot build/mods.png --delay 60"
```
