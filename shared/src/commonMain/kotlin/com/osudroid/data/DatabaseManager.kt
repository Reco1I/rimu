package com.osudroid.data

import com.reco1l.verktex.Platform
import kotlin.jvm.JvmStatic
import okio.Path.Companion.toPath

/**
 * The osu!droid database manager.
 */
object DatabaseManager {

    /**
     * Get the beatmaps table DAO.
     */
    @JvmStatic
    val beatmapInfoTable
        get() = database.getBeatmapInfoTable()

    /**
     * Get the beatmap options table DAO.
     */
    @JvmStatic
    val beatmapOptionsTable
        get() = database.getBeatmapOptionsTable()

    /**
     * Get the beatmap collections table DAO.
     */
    @JvmStatic
    val beatmapCollectionsTable
        get() = database.getBeatmapCollectionsTable()

    /**
     * Get the score table DAO.
     */
    @JvmStatic
    val scoreInfoTable
        get() = database.getScoreInfoTable()

    /**
     * Get the mod preset table DAO.
     */
    @JvmStatic
    val modPresetTable
        get() = database.getModPresetTable()

    /**
     * Get the table of the file store's beatmap sets, skins and their files.
     */
    @JvmStatic
    val storedFilesTable
        get() = database.getStoredFilesTable()

    /**
     * Get the table of the ranked statuses the mirrors told.
     */
    @JvmStatic
    val beatmapStatusTable
        get() = database.getBeatmapStatusTable()

    /**
     * The name of the database file of a build of [buildType].
     */
    fun fileName(buildType: String) = "room-$buildType.db"

    /**
     * The path to the database file, in the data directory.
     */
    @JvmStatic
    val databasePath: String
        get() = (Platform.storage.dataDirectory / "databases" / fileName(Platform.application.buildType)).toString()

    /**
     * The database, set once it's open, see [open].
     */
    @JvmStatic
    lateinit var database: OsuDatabase

    /**
     * Opens the database file at [path], migrated if it's of an older version. One from before
     * [FIRST_MIGRATED_VERSION] is recreated, and so is one of a newer version (a downgrade, which
     * only debug builds do).
     */
    fun open(path: String = databasePath) {
        path.toPath().parent?.let { Platform.fileSystem.createDirectories(it) }

        database = osuDatabaseBuilder(path)
            .setDriver(osuDatabaseDriver())
            .fallbackToDestructiveMigrationFrom(true, *(1 until FIRST_MIGRATED_VERSION).toList().toIntArray())
            .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
            .build()
        isInMemory = false
    }

    /**
     * Opens an empty database kept in memory instead of the database file, so the real one is never
     * touched, e.g. in tests and the UI test browsers.
     */
    fun openInMemory() {
        database = osuDatabaseBuilder(null).setDriver(osuDatabaseDriver()).build()
        isInMemory = true
    }

    /**
     * Whether the database is one kept in memory, see [openInMemory].
     */
    @JvmStatic
    var isInMemory = false
        private set

}
