package com.osudroid.settings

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
 * The settings of the game, stored by Verktex's [Settings] under their names.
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

    /**
     * The names of the settings other applications mustn't read, which stay in the application's private folder wherever
     * the others are ([Settings.privateNames], [DataFolder]). Not every [sensitive][OsuSettingKey.isSensitive] one: the
     * others go with the data, e.g. the versions its star ratings are of.
     */
    val privateNames: Set<String>
        get() = setOf(OnlineUsername.name, OnlineToken.name, InstallId.name)


    //region Graphics

    @JvmField val UseCustomSkins = key("useCustomSkins", false)
    @JvmField val UseBeatmapSounds = key("useBeatmapSounds", true)
    @JvmField val ShowFps = key("showFPS", true)
    @JvmField val ShowFirstApproachCircle = key("showFirstApproachCircle", false)
    @JvmField val EnableVideo = key("enableVideo", false)
    @JvmField val EnableStoryboard = key("enableStoryboard", true)
    @JvmField val NoChangeDimInBreaks = key("noChangeDimInBreaks", false)
    @JvmField val PlayfieldSize = key("playfieldSize", 100, bounds = 50..100)
    @JvmField val PlayfieldHorizontalPosition = key("playfieldHorizontalPosition", 50, bounds = 0..100)
    @JvmField val PlayfieldVerticalPosition = key("playfieldVerticalPosition", 50, bounds = 0..100)
    @JvmField val DisplayPlayfieldBorder = key("displayPlayfieldBorder", false)
    @JvmField val SnakingInSliders = key("snakingInSliders", true)
    @JvmField val SnakingOutSliders = key("snakingOutSliders", true)
    @JvmField val BackgroundDim = key("backgroundDim", 75f, bounds = 0..100)
    @JvmField val BackgroundBlur = key("backgroundBlur", 0, bounds = 0..100)
    @JvmField val CursorSize = key("cursorSize", 50, bounds = 25..300)
    @JvmField val HitExplosion = key("hitExplosion", true)
    @JvmField val HitLighting = key("hitLighting", false)
    @JvmField val ShowCursor = key("showCursor", false)
    @JvmField val HideHUD = key("hideHUD", false)
    @JvmField val ShowScoreboard = key("showScoreboard", true)
    @JvmField val SafeBeatmapBackground = key("safeBeatmapBackground", false)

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
     * [FrameRateMonitor][com.osudroid.FrameRateMonitor]: it's suggested again only once the
     * resolution is lower than this one. Above 100 if it was never suggested.
     */
    @JvmField val LowerResolutionSuggestedAt = key("lowerResolutionSuggestedAt", 101)

    //endregion

    //region Audio

    @JvmField val MusicVolume = key("musicVolume", 100f, bounds = 0..100)
    @JvmField val SoundVolume = key("soundVolume", 100f, bounds = 0..100)
    @JvmField val Offset = key("offset", 0, bounds = -750..750)
    @JvmField val MetronomeSwitch = key("metronomeSwitch", "1")
    @JvmField val ShiftPitchInRateChange = key("shiftPitchInRateChange", false)
    @JvmField val PlayMusicPreview = key("playMusicPreview", true)

    //endregion

    //region Library

    // The skin in use, by name, empty for the default skin, see Skins.
    @JvmField val SkinName = key("skinName", "")
    @JvmField val ForceRomanizedMetadata = key("forceRomanizedMetadata", false)
    @JvmField val PreferNoVideoDownloads = key("preferNoVideoDownloads", false)
    @JvmField val BeatmapMirror = key("beatmapMirror", 0)
    @JvmField val SongSelectSortOrder = key("songSelectSortOrder", 0)
    // Whether song select's panels show their beatmaps' backgrounds.
    @JvmField val SongSelectCovers = key("songSelectCovers", true)
    @JvmField val SongSelectGrouping = key("songSelectGrouping", 0)
    @JvmField val SongSelectSortDescending = key("songSelectSortDescending", false)

    //endregion

    //region Beatmap editor

    // The size of the placement grid, in osu!pixels.
    @JvmField val EditorGridSize = key("editorGridSize", 16)
    @JvmField val EditorBeatDivisor = key("editorBeatDivisor", 4)
    // Whether the time goes to the next snap once an object is placed.
    @JvmField val EditorAdvancesAfterPlacing = key("editorAdvancesAfterPlacing", true)
    @JvmField val EditorPlaysHitSounds = key("editorPlaysHitSounds", true)
    // Whether objects are as large as osu!standard's in the editor and its tests, rather than as in gameplay.
    @JvmField val EditorUsesStandardCircleSize = key("editorUsesStandardCircleSize", false)
    // How far objects are placed from the one before, times what the time between them gives, 0 to place them on the grid.
    @JvmField val EditorDistanceSpacing = key("editorDistanceSpacing", 0f)
    // Whether what's on the beats of a timing change follows it as it's changed.
    @JvmField val EditorMovesObjectsWithTiming = key("editorMovesObjectsWithTiming", true)
    @JvmField val EditorShowsWaveform = key("editorShowsWaveform", true)

    //endregion

    //region Gameplay and input

    @JvmField val BackButtonPressTime = key("backButtonPressTime", 300, bounds = 0..300)

    //endregion

    //region Online and multiplayer

    @JvmField val OnlineUsername = key("onlineUsername", "", isSensitive = true)
    /** What the session is resumed with, empty when logged out. */
    @JvmField val OnlineToken = key("onlineToken", "", isSensitive = true)
    /** Plays without connecting, keeping the account, unlike signing out. */
    @JvmField val OfflineMode = key("offlineMode", false)
    @JvmField val DifficultyAlgorithmSetting = key("difficultyAlgorithm", "0")
    @JvmField val BeatmapLeaderboardScoringModeSetting = key("beatmapLeaderboardScoringMode", "0")
    @JvmField val UseNightcoreOnMultiplayer = key("useNightcoreOnMultiplayer", false)
    @JvmField val SubmitScoreOnMultiplayer = key("submitScoreOnMultiplayer", true)
    @JvmField val PreferModAcronymInMultiplayer = key("preferModAcronymInMultiplayer", false)

    //endregion

    //region Application

    @JvmField val Language = key("language", "system")
    /** Whether the game looks for a newer release as it starts, see [GameUpdater][com.osudroid.update.GameUpdater]. */
    @JvmField val CheckForUpdates = key("checkForUpdates", true)
    /**
     * Whether the game sends reports of its crashes, see [CrashReports][com.osudroid.CrashReports]. Backed up, so that
     * a player who turned them off doesn't have to again.
     */
    @JvmField val SendCrashReports = key("sendCrashReports", true)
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
        Languages.apply(Settings[Language])
    }

}
