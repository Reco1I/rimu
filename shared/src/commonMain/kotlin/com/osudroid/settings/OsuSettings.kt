package com.osudroid.settings

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import com.osudroid.online.OnlineServer
import com.osudroid.resources.Languages
import com.reco1l.verktex.settings.VerktexSettings
import com.reco1l.verktex.settings.SettingKey
import com.reco1l.verktex.settings.Settings
import kotlin.jvm.JvmField
import kotlin.jvm.JvmStatic
import kotlin.uuid.Uuid
import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import com.osudroid.difficulty.DifficultyAlgorithm
import com.osudroid.scoring.BeatmapLeaderboardScoringMode

/**
 * A setting of the game, see [OsuSettings].
 *
 * @param bounds The range a whole number setting must be in, which values from a backup are kept in.
 * @param isSensitive Whether the setting is private to this installation (e.g. the account), so it's
 * left out of backups.
 */
class OsuSettingKey<T>(
    name: String,
    default: T,
    serializer: KSerializer<T>,
    val bounds: IntRange? = null,
    val isSensitive: Boolean = false,
) : SettingKey<T>(name, default, serializer)

/**
 * The settings of the game, stored by Verktex's [Settings] under the names the game's preferences
 * always had, so older values and backups keep working.
 *
 * Read one with `Settings[OsuSettings.X]`, or with the properties below for the ones read in another
 * unit than they're stored in.
 */
object OsuSettings {

    private val keys = LinkedHashMap<String, OsuSettingKey<*>>()

    private inline fun <reified T> key(name: String, default: T, bounds: IntRange? = null, isSensitive: Boolean = false) =
        OsuSettingKey(name, default, serializer<T>(), bounds, isSensitive).also {
            // Settings are stored, and their values cached, by name: two keys of one name would read each other's.
            check(keys.put(name, it) == null) { "Two settings are named \"$name\"" }
        }

    /**
     * Every setting of the game, by name.
     */
    @JvmStatic
    val all: Map<String, OsuSettingKey<*>>
        get() = keys


    //region Graphics

    @JvmField val UseCustomSkins = key("skin", false)
    @JvmField val UseBeatmapSounds = key("beatmapSounds", true)
    @JvmField val ShowFps = key("fps", true)
    @JvmField val ShowFirstApproachCircle = key("showfirstapproachcircle", false)
    @JvmField val EnableVideo = key("enableVideo", false)
    @JvmField val EnableStoryboard = key("enableStoryboard", true)
    @JvmField val NoChangeDimInBreaks = key("noChangeDimInBreaks", false)
    @JvmField val PlayfieldSize = key("playfieldSize", 100, bounds = 50..100)
    @JvmField val PlayfieldHorizontalPosition = key("playfieldHorizontalPosition", 50, bounds = 0..100)
    @JvmField val PlayfieldVerticalPosition = key("playfieldVerticalPosition", 50, bounds = 0..100)
    @JvmField val DisplayPlayfieldBorder = key("displayPlayfieldBorder", false)
    @JvmField val SnakingInSliders = key("snakingInSliders", true)
    @JvmField val SnakingOutSliders = key("snakingOutSliders", true)
    @JvmField val BackgroundDim = key("bgdim", 75f, bounds = 0..100)
    // The background's brightness, as it was stored before its dim replaced it: the dim's opposite.
    private val LegacyBackgroundBrightness = key("bgbrightness", 25f, bounds = 0..100)
    @JvmField val BackgroundBlur = key("bgblur", 0, bounds = 0..100)
    @JvmField val CursorSize = key("cursorSize", 50, bounds = 25..300)
    @JvmField val BurstEffects = key("bursts", true)
    @JvmField val HitLighting = key("hitlighting", false)
    @JvmField val ShowCursor = key("showcursor", false)
    @JvmField val HideInGameUI = key("hideInGameUI", false)
    @JvmField val ShowScoreboard = key("showscoreboard", true)
    @JvmField val SafeBeatmapBackground = key("safebeatmapbg", false)

    /**
     * The resolution scale, as a percentage, which the engine's own setting follows (see
     * [VerktexSettings.ResolutionScale]).
     */
    @JvmField val ResolutionScale = key("resolutionScale", 100)

    /**
     * The scale of the menus, as a percentage, see [uiScale].
     */
    @JvmField val UIScale = key("uiScale", 100, bounds = 80..150)

    /**
     * The [ResolutionScale] the game last suggested lowering, see
     * [FrameRateMonitor][com.osudroid.game.FrameRateMonitor]: it's suggested again only once the
     * resolution is lower than this one. Above 100 if it was never suggested.
     */
    @JvmField val LowerResolutionSuggestedAt = key("lowerResolutionSuggestedAt", 101)

    //endregion

    //region Audio

    @JvmField val MusicVolume = key("bgmvolume", 100f, bounds = 0..100)
    @JvmField val SoundVolume = key("soundvolume", 100f, bounds = 0..100)
    @JvmField val Offset = key("offset", 0, bounds = -750..750)
    @JvmField val MetronomeSwitch = key("metronomeswitch", "1")
    @JvmField val ShiftPitchInRateChange = key("shiftPitchInRateChange", false)
    @JvmField val PlayMusicPreview = key("musicpreview", true)

    //endregion

    //region Library

    // The skin in use, by name, empty for the default skin, see Skins.
    @JvmField val SkinName = key("skinName", "")
    @JvmField val ForceRomanized = key("forceromanized", false)
    @JvmField val PreferNoVideoDownloads = key("preferNoVideoDownloads", false)
    @JvmField val BeatmapMirror = key("beatmapMirror", 0)
    @JvmField val SongSelectSortOrder = key("songSelectSortOrder", 0)
    // Whether song select's panels show their beatmaps' backgrounds.
    @JvmField val SongSelectCovers = key("songSelectCovers", true)
    @JvmField val SongSelectGrouping = key("songSelectGrouping", 0)
    @JvmField val SongSelectSortDescending = key("songSelectSortDescending", false)

    //endregion

    //region Gameplay and input

    @JvmField val BackButtonPressTime = key("back_button_press_time", 300, bounds = 0..300)

    //endregion

    //region Online and multiplayer

    @JvmField val OnlineUsername = key("onlineUsername", "", isSensitive = true)
    /** What the session is resumed with, empty when logged out. */
    @JvmField val OnlineToken = key("onlineToken", "", isSensitive = true)
    // The password of the game's old server: only forgotten, see forgetPassword.
    private val LegacyOnlinePassword = key("onlinePassword", "", isSensitive = true)
    /** Plays without connecting, keeping the account, unlike signing out. */
    @JvmField val OfflineMode = key("offlineMode", false)
    @JvmField val DifficultyAlgorithmSetting = key("difficultyAlgorithm", "0")
    @JvmField val BeatmapLeaderboardScoringModeSetting = key("beatmapLeaderboardScoringMode", "0")
    @JvmField val UseNightcoreOnMultiplayer = key("player_nightcore", false)
    @JvmField val SubmitScoreOnMultiplayer = key("player_submitScore", true)
    @JvmField val PreferModAcronymInMultiplayer = key("player_preferModAcronym", false)

    //endregion

    //region Application

    @JvmField val Language = key("appLanguage", "system")
    @JvmField val InstallId = key("installID", "", isSensitive = true)
    @JvmField val DroidStarRatingVersion = key("droidStarRatingVersion", 0L, isSensitive = true)
    @JvmField val StandardStarRatingVersion = key("standardStarRatingVersion", 0L, isSensitive = true)

    /** Whether the setup guide was shown, which shows on the first run. Not backed up: a new installation shows it. */
    @JvmField val SetupGuideShown = key("setupGuideShown", false, isSensitive = true)

    //endregion


    //region Values in other units

    /**
     * The volume of the music, from 0 to 1.
     */
    @JvmStatic
    val musicVolume: Float
        get() = Settings[MusicVolume] / 100f

    /**
     * The scale of the menus, from 0.8 to 1.5, which the engine's [Verktex.uiScale][com.reco1l.verktex.Verktex.uiScale]
     * follows.
     */
    @JvmStatic
    val uiScale: Float
        get() = Settings[UIScale] / 100f

    /**
     * The volume of the sound effects, from 0 to 1.
     */
    @JvmStatic
    val soundVolume: Float
        get() = Settings[SoundVolume] / 100f

    /**
     * The brightness of the background during gameplay, from 0 to 1.
     */
    @JvmStatic
    val backgroundBrightness: Float
        get() = 1f - Settings[BackgroundDim] / 100f

    /**
     * The audio offset, in milliseconds.
     */
    @JvmStatic
    val offset: Float
        get() = Settings[Offset].toFloat()

    /**
     * The size of the cursor, 1 being its normal size.
     */
    @JvmStatic
    val cursorSize: Float
        get() = Settings[CursorSize] / 100f

    /**
     * The size of the playfield, from 0.5 to 1 of the screen.
     */
    @JvmStatic
    val playfieldSize: Float
        get() = Settings[PlayfieldSize] / 100f

    /**
     * Where the playfield is horizontally, from 0 (left) to 1 (right).
     */
    @JvmStatic
    val playfieldHorizontalPosition: Float
        get() = Settings[PlayfieldHorizontalPosition] / 100f

    /**
     * Where the playfield is vertically, from 0 (top) to 1 (bottom).
     */
    @JvmStatic
    val playfieldVerticalPosition: Float
        get() = Settings[PlayfieldVerticalPosition] / 100f

    /**
     * When the metronome plays.
     */
    @JvmStatic
    val metronomeMode: MetronomeMode
        get() = MetronomeMode.parse(Settings[MetronomeSwitch])

    /**
     * Whether to be logged in: an account is remembered and offline mode is off, only possible in a game built
     * for a server.
     */
    @JvmStatic
    val isOnline: Boolean
        get() = hasAccount && !Settings[OfflineMode] && OnlineServer.current.isAvailable

    /**
     * Whether an account is remembered: logged in once and not signed out since. Offline
     * mode keeps it without connecting.
     */
    @JvmStatic
    val hasAccount: Boolean
        get() = Settings[OnlineToken].isNotEmpty()

    /**
     * The name of the account, or "Guest" without one.
     */
    @JvmStatic
    val onlineUsername: String
        get() = Settings[OnlineUsername].ifEmpty { "Guest" }

    @JvmStatic
    var difficultyAlgorithm: DifficultyAlgorithm
        get() = if (Settings[DifficultyAlgorithmSetting] == "1") DifficultyAlgorithm.standard else DifficultyAlgorithm.droid
        set(value) {
            Settings[DifficultyAlgorithmSetting] = if (value == DifficultyAlgorithm.standard) "1" else "0"
        }

    @JvmStatic
    var beatmapLeaderboardScoringMode: BeatmapLeaderboardScoringMode
        get() = BeatmapLeaderboardScoringMode.parse(Settings[BeatmapLeaderboardScoringModeSetting].toIntOrNull() ?: 0)
        set(value) {
            Settings[BeatmapLeaderboardScoringModeSetting] = value.ordinal.toString()
        }

    /**
     * The identifier of this installation, created the first time it's needed.
     */
    @JvmStatic
    val installId: String
        get() = Settings[InstallId].ifEmpty {
            Uuid.random().toHexString().substring(0, 32).also { Settings[InstallId] = it }
        }

    //endregion


    /**
     * Prepares the settings on start: a new installation gets its identifier, then the language
     * follows the settings.
     */
    @JvmStatic
    fun load() {
        installId
        migrateBackgroundDim()
        forgetPassword()

        Languages.apply(Settings[Language])
    }

    // The background's brightness became its dim, its opposite, which the setting stored before keeps.
    internal fun migrateBackgroundDim() {
        if (Settings.contains(LegacyBackgroundBrightness)) {
            if (!Settings.contains(BackgroundDim)) {
                Settings[BackgroundDim] = 100f - Settings[LegacyBackgroundBrightness]
            }
            Settings.remove(LegacyBackgroundBrightness)
        }
    }

    // The game kept the password of its account on osu!droid's server.
    internal fun forgetPassword() {
        Settings.remove(LegacyOnlinePassword)
    }

    /**
     * Converts the settings of a backup made before the background's brightness became its dim.
     */
    internal fun migrateBackup(values: MutableMap<String, JsonElement>) {
        val brightness = values.remove(LegacyBackgroundBrightness.name) ?: return
        val value = (brightness as? JsonPrimitive)?.content?.toFloatOrNull() ?: return
        if (BackgroundDim.name !in values) {
            values[BackgroundDim.name] = JsonPrimitive(100f - value)
        }
    }
}
