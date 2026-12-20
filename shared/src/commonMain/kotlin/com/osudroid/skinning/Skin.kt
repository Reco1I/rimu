package com.osudroid.skinning

import kotlin.jvm.JvmStatic
import com.osudroid.data.DatabaseManager
import com.osudroid.data.SkinFile
import com.osudroid.library.store.LibraryFiles
import com.osudroid.skinning.config.SkinJson
import com.osudroid.utils.LenientJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.osudroid.skinning.config.HexColorSerializer
import com.reco1l.verktex.data.Color4
import com.osudroid.skinning.config.OsuSkin
import com.osudroid.skinning.config.SkinConfiguration
import com.osudroid.skinning.config.SkinConfigurationLoader
import com.reco1l.verktex.Logger
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.ui.Theme
import okio.IOException
import okio.Path.Companion.toPath

/**
 * Loads the skin in use: its files from the library and its configuration. Its textures and sounds
 * are looked up through [SkinTextures] and [SkinSounds].
 */
object Skin {

    /**
     * Makes [name] the skin in use (empty for the default skin), loading its files and its
     * configuration.
     */
    @JvmStatic
    suspend fun load(name: String = Skins.current) {
        if (name.isNotEmpty()) {
            LibraryFiles.loadSkin(name)
        }
        Skins.current = name

        val configuration = if (name.isEmpty()) {
            // The default skin's own skin.json only holds the HUD's layout, when it was edited.
            readDefaultJson()?.let { SkinConfigurationLoader.decode(jsonText = it, iniText = null) } ?: SkinConfiguration.Default
        } else {
            SkinConfigurationLoader.decode(
                jsonText = readText(SkinConfigurationLoader.JSON_FILE),
                iniText = readText(SkinConfigurationLoader.INI_FILE)
            )
        }
        OsuSkin.current = configuration
        applyTheme()
    }

    /**
     * Applies the accent color of the skin in use to the theme of the UI, lightened when it's too dark to read (see
     * [com.osudroid.skinning.config.ThemeConfiguration.readable]): every color of the theme is the accent darkened.
     */
    fun applyTheme() {
        Verktex.theme = Theme(palette = Theme.ColorPalette(OsuSkin.current.theme.readableAccentColor.rgb))
    }

    /**
     * Makes [color] the accent color of the skin in use, applied to the UI right away and saved to the skin's
     * skin.json (`Theme.accentColor`), the rest of the file kept as it is.
     */
    fun setAccentColor(color: Color4) {
        OsuSkin.current = OsuSkin.current.copy(theme = OsuSkin.current.theme.copy(accentColor = color))
        applyTheme()
    }

    /**
     * Saves the accent color of the skin in use to its skin.json, see [setAccentColor].
     */
    suspend fun saveAccentColor() = jsonMutex.withLock {
        val color = OsuSkin.current.theme.accentColor
        val json = readJson() ?: JsonObject(emptyMap())
        val theme = json["Theme"] as? JsonObject ?: JsonObject(emptyMap())
        val accent = SkinJson.encodeToJsonElement(HexColorSerializer, color)

        writeJson(JsonObject(json + ("Theme" to JsonObject(theme + ("accentColor" to accent)))))
    }

    // One change of the skin.json at a time: each reads the file the last wrote.
    private val jsonMutex = Mutex()

    /**
     * The skin.json of the skin in use as it is, `null` when it has none or it isn't valid.
     */
    fun readJson(): JsonObject? {
        val text = if (Skins.isDefault) readDefaultJson() else readText(SkinConfigurationLoader.JSON_FILE)
        return text?.let { runCatching { LenientJson.parseToJsonElement(it).jsonObject }.getOrNull() }
    }

    /**
     * Replaces the skin.json of the skin in use with [json]: a new file in the file store, which the skin's files
     * now name instead of its old one. The default skin's is kept in the application's private folder.
     */
    suspend fun writeJson(json: JsonObject) {
        val text = SkinJson.encodeToString(JsonObject.serializer(), json)
        val name = Skins.current

        if (name.isEmpty()) {
            Platform.fileSystem.write(defaultJsonFile) { writeUtf8(text) }
            return
        }

        val stored = LibraryFiles.store.add(text.encodeToByteArray())
        val filename = SkinConfigurationLoader.JSON_FILE
        DatabaseManager.storedFilesTable.insertSkinFiles(listOf(SkinFile(name, filename, filename, stored.hash)))

        LibraryFiles.setSkinFiles(name, DatabaseManager.storedFilesTable.getSkinFiles(name))
    }

    // Where the default skin's skin.json is kept, made by the HUD editor.
    private val defaultJsonFile
        get() = Platform.storage.dataDirectory / "default-skin.json"

    private fun readDefaultJson(): String? = try {
        Platform.fileSystem.read(defaultJsonFile) { readUtf8() }
    } catch (e: IOException) {
        null
    }

    // The text of the skin's file, null if it has none or it can't be read.
    private fun readText(filename: String): String? {
        val path = Skins.file(filename) ?: return null

        return try {
            Platform.fileSystem.read(path.toPath()) { readUtf8() }
        } catch (e: IOException) {
            Logger.e("Skin", "The skin's $filename can't be read", e)
            null
        }
    }
}
