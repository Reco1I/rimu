package com.osudroid.settings

import com.reco1l.verktex.settings.Settings
import okio.Path.Companion.toOkioPath
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Without a platform the settings are only kept in memory, which is enough for these.
 */
class OsuSettingsTest {

    private val folder = Files.createTempDirectory("osu-settings").toFile()

    @Before
    fun setUp() {
        GameFolders.rootOverride = folder.path
    }

    @After
    fun tearDown() {
        GameFolders.rootOverride = null
        folder.deleteRecursively()
        OsuSettings.all.values.forEach { Settings.remove(it) }
    }


    @Test
    fun `backups leave out sensitive settings and keep numbers in range`() {
        Settings[OsuSettings.OnlinePassword] = "secret"
        Settings[OsuSettings.CursorSize] = 80
        val backup = folder.resolve("rimu.cfg")
        assertTrue(SettingsBackup.export(backup.toOkioPath()))

        assertFalse("secret" in backup.readText())

        // A backup of the old preferences, with a value out of range and one of the wrong type.
        backup.writeText("""{ "cursorSize": 1000, "playfieldSize": "big", "onlinePassword": "other", "bgmvolume": 30 }""")
        assertTrue(SettingsBackup.import(backup.toOkioPath()))

        assertEquals(300, Settings[OsuSettings.CursorSize])
        assertEquals(100, Settings[OsuSettings.PlayfieldSize])
        assertEquals("secret", Settings[OsuSettings.OnlinePassword])
        assertEquals(30f, Settings[OsuSettings.MusicVolume])
    }

    @Test
    fun `the background's brightness becomes its dim`() {
        Settings[OsuSettings.all.getValue("bgbrightness") as OsuSettingKey<Float>] = 40f
        OsuSettings.migrateBackgroundDim()

        assertEquals(60f, Settings[OsuSettings.BackgroundDim])
        assertFalse(Settings.contains(OsuSettings.all.getValue("bgbrightness")))
        assertEquals(0.4f, OsuSettings.backgroundBrightness, 1e-6f)

        // A backup made before, which has the brightness alone.
        val backup = folder.resolve("rimu.cfg")
        backup.writeText("""{ "bgbrightness": 10 }""")
        assertTrue(SettingsBackup.import(backup.toOkioPath()))

        assertEquals(90f, Settings[OsuSettings.BackgroundDim])
        assertFalse(Settings.contains(OsuSettings.all.getValue("bgbrightness")))
    }

    @Test
    fun `folders end with a slash`() {
        assertEquals(folder.path + "/", GameFolders.osuDroidPath)
        assertEquals(folder.path + "/Songs/", GameFolders.osuDroidBeatmapPath)
        assertEquals(folder.path + "/Skin/", GameFolders.osuDroidSkinPath)
        assertEquals(folder.path + "/replays/", GameFolders.scorePath)
    }
}
