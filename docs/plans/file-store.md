# The file store

rimu! keeps its beatmap sets and skins the way osu!lazer does: not as folders, but as files kept once
in a content-addressed store, which the database names.

## The store

`FileStore` (`com/osudroid/library/store/`) keeps each file once, named by the SHA-256 of its content,
at `files/<h0>/<h0h1>/<hash>` in the data directory (Android's `filesDir`, `~/.local/share/rimu`,
`%APPDATA%\rimu`), without an extension. A file is written to `files/.tmp/` while it's hashed and
moved to its hash atomically, so a file at its hash is always whole.

SHA-256 rather than MD5: in a shared store two files with the same hash are the same file, and MD5
collisions can be made at will, so an archive could replace another set's or skin's file. Hashing
costs little next to unzipping and writing (the JVM's `MessageDigest` uses the CPUs' SHA
instructions), and the hashes are lazer's. MD5 stays where osu!'s servers need it: a beatmap's
checksum (`BeatmapInfo.md5`).

## The database

| Table | What it holds |
| --- | --- |
| `StoredBeatmapSet` | A set, by its `directory` (the `BeatmapInfo.setDirectory` of its beatmaps), with its `contentHash` |
| `BeatmapSetFile` | A set's file: its name in the set, in lowercase too, and its hash |
| `StoredSkin`, `SkinFile` | The same for skins |
| `OsuDroidImportRecord` | A folder or archive of osu!droid's folder imported, with when it was modified |

`contentHash` is the SHA-256 of the sorted `name:hash` pairs: an archive imported again with the same
files is the set (or skin) already there. One with the same name and other files replaces it.

A file no set or skin names is deleted by `StoreImporter.cleanup()`, after each refresh and
deletion; there's no reference count to drift.

Since the database is now the only record of which files make up a set, it's migrated rather than
recreated: each version's schema is exported to `shared/schemas/`, and a schema change bumps
`DATABASE_VERSION` and adds an `AutoMigration` (or a `Migration`) to `OsuDatabase`. Databases from
before `FIRST_MIGRATED_VERSION` (7) are recreated.

## Reading files

`LibraryFiles` keeps the sets' file names in memory (loaded with the library, updated as sets are
imported and deleted) and the loaded skins', so that a file is found by name, whatever its case,
without the database, which suspends: `BeatmapInfo.path`, `audioPath`, `backgroundPath`,
`setFilePath` (videos), `BeatmapSkinManager` and `Skins.file`. The UI test browsers' made-up sets are
folders, an absolute `setDirectory`, read as such.

The HUD editor's skin.json is a new file of the store the skin then names (`Skin.writeJson`); the
default skin's is `default-skin.json` in the data directory.

## What's imported

`ImportFilter` decides which files of an archive or folder are stored:

- A skin keeps what `SkinElements` lists: its textures (`name.png`, `@2x`, animations' frames, the
  icons of mods), its fonts' glyphs under the prefixes its configuration gives (which may be in a
  folder), its sounds and its skin.ini and skin.json. `SkinTextures` and `SkinSounds` look names up
  from the same lists, and debug builds warn of a name looked up that isn't there.
- A beatmap set keeps its `.osu` files (every mode's), its `.osb`, the audio, backgrounds, videos and
  hit sample files they name, custom hit sounds (`soft-hitclap2.wav`) and its beatmap skin, under the
  skin's rule.
- Storyboards aren't drawn yet, but their files are kept: `StoryboardFiles` reads the `[Events]` of
  the `.osu` and `.osb` files, with the `.osb`'s `[Variables]`, and collects every sprite, animation
  frame, sample and video. When it can't read a storyboard fully, the set keeps every image, sound and
  video.

## osu!droid's folder

The game's folder is still osu!droid's (`osu!droid/`), for the replays. Its `Songs/` and `Skin/` are
only read: `OsuDroidImport` copies their beatmap sets and skins (folders and archives, and osu!droid's
own skin at the root of `Skin/`, as `osu!droid`) through the filter, only when the player asks: the
first refresh posts a notification when there's something new, with a button that imports it, and
the settings (Library → Import from osu!droid) do it at any time. Nothing of osu!droid's is moved or
deleted, and each folder or archive is offered again only once it changes.

## Left to do

- Export a set or skin back to `.osz`/`.osk`, as lazer does: players can't browse their files anymore.
- Videos are stored without an extension: FFmpeg probes their content, ExoPlayer's extractors sniff
  it; check the formats beatmaps use on a device.
