package com.osudroid.skinning

import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.data.Color4

import com.osudroid.library.store.LibraryFiles
import com.reco1l.verktex.Platform
import kotlin.jvm.JvmStatic
import okio.Path.Companion.toPath


class BeatmapSkinManager private constructor() {

    val sliderColor = Color4(1f, 1f, 1f)
    private var skinname = ""

    /**
     * Loads the beatmap skin of the beatmap set [setDirectory]: the files at its root that replace a
     * skin's textures or sounds.
     */
    fun loadBeatmapSkin(setDirectory: String) {
        if (!Settings[OsuSettings.UseCustomSkins] && !Settings[OsuSettings.UseBeatmapSounds]) {
            clearSkin()
            return
        }
        skinEnabled = true
        if (skinname == setDirectory) {
            return
        }
        clearSkin()
        skinname = setDirectory

        for ((fileName, path) in filesOf(setDirectory)) {
            val name = fileName.lowercase()

            // Only the files at the set's root, as osu!stable reads them.
            if ('/' in name) {
                continue
            }

            val extension = name.substringAfterLast('.', "")

            if (Settings[OsuSettings.UseBeatmapSounds] && extension in SkinElements.SOUND_EXTENSIONS) {
                // Tiny sounds are placeholders for silence in some sets, which the game's own silence handles.
                val size = Platform.fileSystem.metadataOrNull(path.toPath())?.size ?: 0L
                if (size >= 1024) {
                    SkinSounds.loadBeatmapSound(fileName, path)
                }
            } else if (Settings[OsuSettings.UseCustomSkins] && (extension == "png" || extension == "jpg")) {
                SkinTextures.loadBeatmapTexture(fileName, path)
            }
        }
    }

    // The files of a beatmap set, their paths by their names: in the file store, or in the folder the UI test
    // browsers give as the set.
    private fun filesOf(setDirectory: String): Map<String, String> {
        val folder = setDirectory.toPath()

        if (!folder.isAbsolute) {
            return LibraryFiles.beatmapSetFiles(setDirectory)
        }

        val fileSystem = Platform.fileSystem
        return (fileSystem.listOrNull(folder) ?: emptyList())
            .filter { fileSystem.metadataOrNull(it)?.isRegularFile == true }
            .associate { it.name to it.toString() }
    }

    fun clearSkin() {
        if (skinname.isEmpty()) {
            return
        }
        skinname = ""
        SkinSounds.clearBeatmapSounds()
        SkinTextures.clearBeatmapTextures()
    }

    companion object {
        private val instance = BeatmapSkinManager()
        private var skinEnabled = true

        @JvmStatic
        fun getInstance(): BeatmapSkinManager {
            return instance
        }

        @JvmStatic
        fun isSkinEnabled(): Boolean {
            return skinEnabled
        }

        @JvmStatic
        fun setSkinEnabled(skinEnabled: Boolean) {
            if (this.skinEnabled != skinEnabled) {
                this.skinEnabled = skinEnabled
                SkinTextures.onBeatmapSkinToggled()
            }
        }
    }
}
