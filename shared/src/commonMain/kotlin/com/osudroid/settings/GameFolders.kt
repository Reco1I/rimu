package com.osudroid.settings

import com.reco1l.verktex.Platform
import kotlin.jvm.JvmStatic

/**
 * The folders of the game, each a path ending with `/`. They can't be chosen: what's rimu!'s (its
 * database, its settings, its beatmap sets and skins in the file store, its replays) is in
 * [Platform.storage]'s data directory, and osu!droid's folder is only read, to import from it.
 */
object GameFolders {

    /**
     * The folder the others are in instead of the platform's, for the tests: osu!droid's folder is
     * it, and the replays are in its `replays/`.
     */
    internal var rootOverride: String? = null

    /**
     * osu!droid's folder: `osu!droid` in the storage the user sees, or in the private folder of the
     * application without one. rimu! only reads it, to import osu!droid's beatmaps and skins when
     * asked to ([com.osudroid.library.OsuDroidImport]).
     */
    @JvmStatic
    val osuDroidPath: String
        get() = folder(rootOverride ?: "${Platform.storage.externalDirectory ?: Platform.storage.dataDirectory}/osu!droid")

    /**
     * osu!droid's folder with its beatmap sets, each in a folder of its own. rimu! keeps its own in
     * the file store ([com.osudroid.library.store.LibraryFiles]).
     */
    @JvmStatic
    val osuDroidBeatmapPath: String
        get() = osuDroidPath + "Songs/"

    /**
     * osu!droid's folder with its skins, each in a folder of its own, those at its root its own
     * skin.
     */
    @JvmStatic
    val osuDroidSkinPath: String
        get() = osuDroidPath + "Skin/"

    /**
     * The folder with the replays of the scores, in the data directory.
     */
    @JvmStatic
    val scorePath: String
        get() = folder(rootOverride?.let { "${it.trimEnd('/')}/replays" } ?: "${Platform.storage.dataDirectory}/replays")

    /**
     * The folder for files that can be deleted, such as downloaded avatars.
     */
    @JvmStatic
    val cachePath: String
        get() = Platform.storage.cacheDirectory.toString()


    // [path] with a trailing `/`.
    private fun folder(path: String) = if (path.endsWith('/')) path else "$path/"
}
