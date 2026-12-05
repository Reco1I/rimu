# The game on the web

rimu! runs in a browser through Kotlin/Wasm: `:shared` has a `wasmJs` target, over Verktex's web
platform (`verktex/docs/web-platform.md`), and `:webApp` is its page.

```bash
# The game, served by webpack's development server (http://localhost:8080/)
./gradlew :webApp:wasmJsBrowserDevelopmentRun
# The UI test browser: the same page with ?uitests (and ?test=osu!/Hit circles to open a test),
# which -PwebUITests opens
./gradlew :webApp:wasmJsBrowserDevelopmentRun -PwebUITests
# A folder to serve as it is
./gradlew :webApp:wasmJsBrowserDistribution
```

The **Web** workflow (`.github/workflows/web.yml`) builds the distribution on every push to `main` and
publishes it to GitHub Pages, at https://reco1i.github.io/rimu/ (`?uitests` for the UI test browser).

The run configurations **rimu!: Game (Web)** and **rimu!: UI Tests (Web)** run these, with
`--continuous` to rebuild on changes.

- `OsuWeb` (`webApp/src/wasmJsMain/`) is the game's host, as `OsuDesktop` is on desktop, and
  `OsuUITestsWeb` the UI test browser. The page serves Verktex's assets, the game's and its strings,
  listed in `assets/assets.txt` (`webAssets` in `webApp/build.gradle.kts`).
- Files dropped on the page are opened as Android opens what the game was opened with
  (`OsuWeb.onFilesDropped`): replays are watched, beatmap sets and skins imported.
- Everything runs on the page's thread: what's long has to suspend now and then.
- The database is Room's, over `WebWorkerSQLiteDriver`: SQLite WASM in a worker,
  `shared/web/sqlite-worker/worker.js`, an npm package of `:shared` that webpack bundles. It's kept in
  memory, as the file store's files are (Verktex's `Platform.fileSystem` is in memory on the web).
  The worker can keep databases in the origin private file system (the `opfs-sahpool` VFS, which
  doesn't need COOP/COEP headers) once the files are kept there too.
- Zip archives and gzip replays go through Verktex's `Compression` (`openZipArchive`, `gunzipped`,
  `gzipped`, `inflatedRaw`), as zlib isn't there.

Not yet: keeping the library and settings between visits, videos, and the online parts, which need the servers to allow the page's origin (CORS).
