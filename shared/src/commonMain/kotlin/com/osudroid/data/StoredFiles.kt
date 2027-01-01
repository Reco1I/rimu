package com.osudroid.data

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Transaction

// What the file store holds (com.osudroid.library.store.FileStore) is only contents: these tables
// say which beatmap set or skin each file belongs to, and by which name.

/**
 * A beatmap set kept in the file store, by its [directory]: the name its beatmaps refer to (as
 * [BeatmapInfo.setDirectory]), unique, though there's no folder anymore.
 */
@Entity(indices = [Index(name = "storedSetContentIdx", value = ["contentHash"])])
data class StoredBeatmapSet(

    @PrimaryKey
    val directory: String,

    /**
     * The SHA-256 of its files' names and hashes, see [com.osudroid.library.store.contentHash]:
     * an archive imported again with the same files is the same set.
     */
    val contentHash: String,

    /**
     * When it was imported, in milliseconds since the epoch.
     */
    val dateImported: Long
)

/**
 * A file of a beatmap set: its [filename] in the set, with `/` between folders, and the [hash] of
 * its content in the file store.
 */
@Entity(
    primaryKeys = ["setDirectory", "filenameLower"],
    indices = [Index(name = "setFileHashIdx", value = ["hash"])]
)
data class BeatmapSetFile(
    val setDirectory: String,
    val filename: String,

    /**
     * [filename] in lowercase, which it's looked up by: osu! file names are case-insensitive.
     */
    val filenameLower: String,
    val hash: String
)

/**
 * A skin kept in the file store, by its [name], unique.
 */
@Entity(indices = [Index(name = "storedSkinContentIdx", value = ["contentHash"])])
data class StoredSkin(

    @PrimaryKey
    val name: String,

    /**
     * As [StoredBeatmapSet.contentHash].
     */
    val contentHash: String,

    val dateImported: Long
)

/**
 * A file of a skin, as [BeatmapSetFile] is of a beatmap set.
 */
@Entity(
    primaryKeys = ["skinName", "filenameLower"],
    indices = [Index(name = "skinFileHashIdx", value = ["hash"])]
)
data class SkinFile(
    val skinName: String,
    val filename: String,
    val filenameLower: String,
    val hash: String
)

/**
 * A beatmap set or skin of osu!droid's folder (a folder or an archive, by its [path]) that was
 * imported, as it was last [modified][lastModified]: it's only offered again once it changes.
 */
@Entity
data class OsuDroidImportRecord(

    @PrimaryKey
    val path: String,

    val lastModified: Long
)


@Dao
abstract class IStoredFilesDAO {

    // Beatmap sets

    @Query("SELECT * FROM BeatmapSetFile")
    abstract suspend fun getAllBeatmapSetFiles(): List<BeatmapSetFile>

    @Query("SELECT * FROM BeatmapSetFile WHERE setDirectory = :directory")
    abstract suspend fun getBeatmapSetFiles(directory: String): List<BeatmapSetFile>

    @Query("SELECT * FROM StoredBeatmapSet WHERE directory = :directory")
    abstract suspend fun getBeatmapSet(directory: String): StoredBeatmapSet?

    @Query("SELECT directory FROM StoredBeatmapSet WHERE contentHash = :contentHash LIMIT 1")
    abstract suspend fun findBeatmapSetByContent(contentHash: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertBeatmapSet(set: StoredBeatmapSet)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertBeatmapSetFiles(files: List<BeatmapSetFile>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertBeatmaps(beatmaps: List<BeatmapInfo>)

    @Query("DELETE FROM StoredBeatmapSet WHERE directory = :directory")
    abstract suspend fun deleteBeatmapSetRow(directory: String)

    @Query("DELETE FROM BeatmapSetFile WHERE setDirectory = :directory")
    abstract suspend fun deleteBeatmapSetFiles(directory: String)

    @Query("DELETE FROM BeatmapInfo WHERE setDirectory = :directory")
    abstract suspend fun deleteBeatmaps(directory: String)

    @Query("DELETE FROM BeatmapSetFile WHERE setDirectory = :directory AND filenameLower = :filenameLower")
    abstract suspend fun deleteBeatmapSetFile(directory: String, filenameLower: String)

    @Query("DELETE FROM BeatmapInfo WHERE setDirectory = :directory AND filename = :filename")
    abstract suspend fun deleteBeatmapRow(directory: String, filename: String)

    /**
     * Adds a beatmap set with its files and beatmaps, replacing the one of the same directory.
     */
    @Transaction
    open suspend fun putBeatmapSet(set: StoredBeatmapSet, files: List<BeatmapSetFile>, beatmaps: List<BeatmapInfo>) {
        deleteBeatmapSet(set.directory)
        insertBeatmapSet(set)
        insertBeatmapSetFiles(files)
        insertBeatmaps(beatmaps)
    }

    /**
     * Adds a beatmap to a set, or replaces the one of the same file, with [files], its own and those added with it: [set]
     * has the hash of its contents with them.
     */
    @Transaction
    open suspend fun putBeatmap(set: StoredBeatmapSet, files: List<BeatmapSetFile>, beatmap: BeatmapInfo) {
        insertBeatmapSet(set)
        insertBeatmapSetFiles(files)
        insertBeatmaps(listOf(beatmap))
    }

    /**
     * Deletes a beatmap of a set and its [file], `null` if the set doesn't have it: [set] has the hash of its contents
     * without it, `null` if it isn't stored.
     */
    @Transaction
    open suspend fun deleteBeatmap(set: StoredBeatmapSet?, file: BeatmapSetFile?, beatmap: BeatmapInfo) {
        set?.let { insertBeatmapSet(it) }
        file?.let { deleteBeatmapSetFile(it.setDirectory, it.filenameLower) }
        deleteBeatmapRow(beatmap.setDirectory, beatmap.filename)
    }

    /**
     * Takes [files] out of a set, whose hash in [set] is of its contents without them.
     */
    @Transaction
    open suspend fun deleteFiles(set: StoredBeatmapSet, files: List<BeatmapSetFile>) {
        insertBeatmapSet(set)
        files.forEach { deleteBeatmapSetFile(it.setDirectory, it.filenameLower) }
    }

    /**
     * Deletes a beatmap set, its files and its beatmaps. The files stay in the store until it's
     * cleaned up.
     */
    @Transaction
    open suspend fun deleteBeatmapSet(directory: String) {
        deleteBeatmaps(directory)
        deleteBeatmapSetFiles(directory)
        deleteBeatmapSetRow(directory)
    }


    // Skins

    @Query("SELECT * FROM StoredSkin ORDER BY name COLLATE NOCASE")
    abstract suspend fun getSkins(): List<StoredSkin>

    @Query("SELECT * FROM SkinFile WHERE skinName = :name")
    abstract suspend fun getSkinFiles(name: String): List<SkinFile>

    @Query("SELECT name FROM StoredSkin WHERE contentHash = :contentHash LIMIT 1")
    abstract suspend fun findSkinByContent(contentHash: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertSkin(skin: StoredSkin)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertSkinFiles(files: List<SkinFile>)

    @Query("DELETE FROM StoredSkin WHERE name = :name")
    abstract suspend fun deleteSkinRow(name: String)

    @Query("DELETE FROM SkinFile WHERE skinName = :name")
    abstract suspend fun deleteSkinFiles(name: String)

    /**
     * Adds a skin with its files, replacing the one of the same name.
     */
    @Transaction
    open suspend fun putSkin(skin: StoredSkin, files: List<SkinFile>) {
        deleteSkin(skin.name)
        insertSkin(skin)
        insertSkinFiles(files)
    }

    /**
     * Deletes a skin and its files. The files stay in the store until it's cleaned up.
     */
    @Transaction
    open suspend fun deleteSkin(name: String) {
        deleteSkinFiles(name)
        deleteSkinRow(name)
    }


    // The store

    /**
     * The hashes of every file a beatmap set or a skin uses.
     */
    @Query("SELECT hash FROM BeatmapSetFile UNION SELECT hash FROM SkinFile")
    abstract suspend fun getUsedHashes(): List<String>


    // osu!droid's folder

    @Query("SELECT * FROM OsuDroidImportRecord")
    abstract suspend fun getOsuDroidImports(): List<OsuDroidImportRecord>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertOsuDroidImport(import: OsuDroidImportRecord)
}
