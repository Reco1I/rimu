package com.osudroid.skinning

import com.osudroid.data.DatabaseManager
import com.osudroid.data.StoredSkin
import com.osudroid.library.LibraryImport
import com.osudroid.library.store.LibraryFiles
import com.osudroid.library.store.StoreImporter
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import kotlin.concurrent.Volatile
import kotlin.jvm.JvmStatic

/**
 * The skins of the library, kept in the file store, and the one in use, by name: none is the
 * default skin, drawn from the game's own assets and in code.
 */
object Skins {

    /**
     * The name of the skin in use, empty for the default skin. Its files are looked up once it's
     * loaded, see [Skin.load].
     */
    @JvmStatic
    var current: String
        get() = Settings[OsuSettings.SkinName]
        set(value) {
            Settings[OsuSettings.SkinName] = value
        }

    /**
     * Whether the skin in use is the default skin.
     */
    @JvmStatic
    val isDefault: Boolean
        get() = current.isEmpty()

    /**
     * The skins of the library, by name, as [load] found them.
     */
    @Volatile
    @JvmStatic
    var all: List<StoredSkin> = emptyList()
        private set


    /**
     * Finds the skins of the library. A skin in use that isn't anymore is replaced by the default
     * one.
     */
    suspend fun load() {
        all = DatabaseManager.storedFilesTable.getSkins()

        if (!isDefault && all.none { it.name == current }) {
            current = ""
        }
    }

    /**
     * Deletes the skin [name] from the library. Its files leave the file store unless a beatmap set or another
     * skin uses them. The skin in use has to be changed first, as its textures and configuration are loaded.
     */
    suspend fun delete(name: String) {
        StoreImporter.removeSkin(name)
        load()
        LibraryImport.cleanUpStore()
    }

    /**
     * The path of the file [filename] of the skin in use (`/` between folders), whatever its case,
     * `null` if it has none or it's the default skin.
     */
    @JvmStatic
    fun file(filename: String): String? = if (isDefault) null else LibraryFiles.skinFile(current, filename)

    /**
     * Whether the skin in use has the file [filename], see [file].
     */
    @JvmStatic
    fun hasFile(filename: String): Boolean = !isDefault && LibraryFiles.hasSkinFile(current, filename)
}
