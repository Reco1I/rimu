package com.osudroid.ui.scenes.settings

import com.osudroid.ui.scenes.calibration.CalibrationScene
import com.osudroid.library.pickAndImportArchives
import com.osudroid.library.pickAndImportReplays
import com.osudroid.OsuGame
import com.osudroid.OsuGameHost
import com.osudroid.online.OnlineServer
import com.reco1l.verktex.ui.dialog.MessageDialog
import com.osudroid.BeatmapSelection
import com.osudroid.game.play.PlayerLoader
import com.osudroid.game.loading.PlayRequest
import com.osudroid.settings.SettingsBackup
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.Skins
import com.osudroid.skinning.config.OsuSkin
import com.osudroid.skinning.config.ThemeConfiguration
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.ui.form.FormColorPicker
import com.osudroid.library.OsuDroidImport
import com.osudroid.resources.Languages
import com.reco1l.verktex.FileFilter
import com.reco1l.verktex.Platform
import com.osudroid.ui.BeatmapBackground
import com.osudroid.ui.scenes.songselect.SongSelectCovers
import com.osudroid.ui.scenes.LoaderScene
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import com.reco1l.verktex.audio.AudioBackend
import com.reco1l.verktex.graphics.FrameSync
import com.reco1l.verktex.graphics.GPUBackend
import com.reco1l.verktex.settings.VerktexSettings
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.TextButton
import kotlin.math.max
import com.reco1l.verktex.ui.form.FormSeekBar
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.form.FormControl
import com.reco1l.verktex.ui.form.FormCheckbox
import com.osudroid.multiplayer.api.model.WinCondition
import com.osudroid.multiplayer.api.model.RoomTeam
import com.osudroid.multiplayer.api.model.TeamMode
import com.osudroid.multiplayer.api.LobbyAPI
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.skinning.SkinSounds
import com.osudroid.data.DatabaseManager
import com.osudroid.resources.Res
import com.osudroid.ui.scenes.setup.SetupGuide
import com.osudroid.update.GameUpdater
import com.osudroid.skinning.Skin
import com.osudroid.skinning.SkinTextures
import com.osudroid.ui.scenes.settings.SettingsOption.Type
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.ui.control.Select
import kotlinx.coroutines.Job
import com.osudroid.library.LibraryManager
import com.reco1l.verktex.ui.toast.Toasts
import com.osudroid.skinning.BeatmapSkinManager
import com.reco1l.verktex.localization.formatString
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.osudroid.UpdateDispatcher


/**
 * Called when the size or position of the playfield change.
 */
internal var onPlayfieldChanged: (() -> Unit)? = null


val playerSection = listOf(
    SettingsCategory(
        title = Res.string.mp_room_category_lobby,
        options = listOf(
            SettingsOption(
                type = Type.Select,
                key = "player_team",
                title = Res.string.mp_room_category_teams_title,
                summary = Res.string.mp_room_category_teams_summary,
                entries = Res.array.mp_team_names,
                entryValues = Res.array.mp_team_values,
                initialValue = { OsuGame.multiplayer?.player?.team?.ordinal?.toString() ?: "" },
                onAttach = { (it as FormControl<*, *>).isEnabled = OsuGame.multiplayer?.room?.teamMode == TeamMode.TeamVS },
                onChange = { value ->
                    @Suppress("UNCHECKED_CAST")
                    val team = (value as List<String>).firstOrNull()?.toIntOrNull()?.let { RoomTeam.entries.getOrNull(it) }
                    if (team != null) {
                        RoomAPI.setPlayerTeam(team)
                    }
                }
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.PreferModAcronymInMultiplayer.name,
                setting = OsuSettings.PreferModAcronymInMultiplayer,
                title = Res.string.mp_room_prefer_mod_acronym_title,
                summary = Res.string.mp_room_prefer_mod_acronym_summary,
            )
        )
    ),

    SettingsCategory(
        title = Res.string.mp_room_category_in_game,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.SubmitScoreOnMultiplayer.name,
                setting = OsuSettings.SubmitScoreOnMultiplayer,
                title = Res.string.mp_room_enable_score_submission_title,
                summary = Res.string.mp_room_enable_score_submission_summary,
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.UseNightcoreOnMultiplayer.name,
                setting = OsuSettings.UseNightcoreOnMultiplayer,
                title = Res.string.mp_room_nightcore_title,
                summary = Res.string.mp_room_nightcore_summary,
                onChange = {
                    OsuGame.multiplayer?.room?.let { OsuGame.multiplayer?.roomScene?.onRoomModsChange(it.mods) }
                }
            )
        )
    )
)

// Settings of the room, only for its host. They're the room's current values, not preferences.
val roomSection = listOf(
    SettingsCategory(
        title = Res.string.mp_room_category_details,
        options = listOf(
            SettingsOption(
                type = Type.Input,
                key = "room_name",
                title = Res.string.mp_room_name_title,
                summary = Res.string.mp_room_name_summary,
                initialValue = { OsuGame.multiplayer?.room?.name ?: "" },
                // Applied once confirmed with the keyboard, not on every typed character.
                onAttach = {
                    val input = (it as FormInput).control
                    input.onConfirm = {
                        if (input.value.isNotBlank()) {
                            RoomAPI.setRoomName(input.value)
                        }
                    }
                }
            ),
            SettingsOption(
                type = Type.Input,
                key = "room_password",
                title = Res.string.mp_room_password_title,
                summary = Res.string.mp_room_password_summary,
                // The current password isn't known, only whether there's one.
                initialValue = { "" },
                // Applied once confirmed with the keyboard, not on every typed character.
                onAttach = {
                    val input = (it as FormInput).control
                    input.isPassword = true
                    input.onConfirm = { RoomAPI.setRoomPassword(input.value) }
                }
            ),
            SettingsOption(
                type = Type.Slider,
                key = "room_max_players",
                title = Res.string.mp_room_max_players_title,
                summary = Res.string.mp_room_max_players_summary,
                max = 16f,
                step = 1f,
                initialValue = { OsuGame.multiplayer?.room?.maxPlayers ?: 2 },
                onAttach = {
                    // Not fewer than the players already in the room.
                    (it as FormSeekBar).control.min = max(2, OsuGame.multiplayer?.room?.activePlayers?.size ?: 0).toFloat()
                },
                onChange = { value -> RoomAPI.setRoomMaxPlayers((value as Float).toInt()) }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.mp_room_category_variables,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = "room_free_mods",
                title = Res.string.mp_room_free_mods_title,
                summary = Res.string.mp_room_free_mods_summary,
                initialValue = { OsuGame.multiplayer?.room?.gameplaySettings?.isFreeMod ?: false },
                onChange = { value -> RoomAPI.setRoomFreeMods(value as Boolean) }
            ),
            SettingsOption(
                type = Type.Select,
                key = "room_versus_mode",
                title = Res.string.mp_room_versus_mode_title,
                summary = Res.string.mp_room_versus_mode_summary,
                entries = Res.array.mp_team_versus_names,
                entryValues = Res.array.mp_team_versus_values,
                initialValue = { OsuGame.multiplayer?.room?.teamMode?.ordinal?.toString() ?: "" },
                onChange = { value ->
                    @Suppress("UNCHECKED_CAST")
                    val mode = (value as List<String>).firstOrNull()?.toIntOrNull()?.let { TeamMode.entries.getOrNull(it) }
                    if (mode != null) {
                        RoomAPI.setRoomTeamMode(mode)
                    }
                }
            ),
            SettingsOption(
                type = Type.Select,
                key = "room_win_condition",
                title = Res.string.mp_room_win_condition_title,
                summary = Res.string.mp_room_win_condition_summary,
                entries = Res.array.mp_win_condition_names,
                entryValues = Res.array.mp_win_condition_values,
                initialValue = { OsuGame.multiplayer?.room?.winCondition?.ordinal?.toString() ?: "" },
                onChange = { value ->
                    @Suppress("UNCHECKED_CAST")
                    val condition = (value as List<String>).firstOrNull()?.toIntOrNull()?.let { WinCondition.entries.getOrNull(it) }
                    if (condition != null) {
                        RoomAPI.setRoomWinCondition(condition)
                    }
                }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.mp_room_category_share,
        options = listOf(
            SettingsOption(
                type = Type.Button,
                key = "room_link",
                title = Res.string.mp_room_link_title,
                summary = Res.string.mp_room_link_summary,
                onClick = {
                    val room = OsuGame.multiplayer?.room
                    if (room != null) {
                        Platform.copyToClipboard("${LobbyAPI.INVITE_HOST}/${room.id}/", label = room.name)
                        Toasts.show("Link copied to clipboard. If the room has a password, you can write it at the end of the link.")
                    }
                }
            )
        )
    )
)

val generalSection = listOf(
    SettingsCategory(
        title = "Setup",
        options = listOf(
            SettingsOption(
                type = Type.Button,
                key = "setupGuide",
                title = "Run setup guide",
                summary = "Go through the first run's setup again: language, beatmaps, audio and offset.",
                // Not from a multiplayer room.
                onAttach = { it.isVisible = OsuGame.multiplayer == null },
                onClick = { Verktex.withTreeLock { Verktex.pushScene(SetupGuide()) } }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_online,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.OfflineMode.name,
                setting = OsuSettings.OfflineMode,
                title = "Offline mode",
                summary = "Play without connecting to the server. Your account is kept, and scores aren't submitted.",
                // Always on in a game built without a server, leaving the setting as it is.
                initialValue = if (OnlineServer.current.isAvailable) null else ({ true }),
                onAttach = { (it as FormControl<*, *>).isEnabled = OnlineServer.current.isAvailable },
                onChange = {
                    // Headless (e.g. in the UI test browser) it never logs in.
                    if (!OsuGame.isHeadless) {
                        OsuGame.online.loginFromSettings()
                    }
                }
            ),
            SettingsOption(
                type = Type.Select,
                key = OsuSettings.DifficultyAlgorithmSetting.name,
                setting = OsuSettings.DifficultyAlgorithmSetting,
                title = Res.string.difficulty_algorithm_title,
                summary = Res.string.difficulty_algorithm_summary,
                entries = Res.array.difficulty_algorithm_names,
                entryValues = Res.array.difficulty_algorithm_values,
                onChange = { value ->
                    if (OsuGame.multiplayer != null) {
                        @Suppress("UNCHECKED_CAST")
                        val newValue = (value as List<String>)[0]
                        OsuGame.multiplayer?.roomScene?.updateBeatmapInfo()
                    }
                }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_updates,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.CheckForUpdates.name,
                setting = OsuSettings.CheckForUpdates,
                title = Res.string.opt_check_updates_on_start_title,
                summary = Res.string.opt_check_updates_on_start_summary,
            ),
            SettingsOption(
                type = Type.Button,
                key = "checkForUpdatesNow",
                title = Res.string.opt_update_title,
                summary = Res.string.opt_update_summary,
                onClick = { GameUpdater.check() }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_config_backup,
        options = listOf(
            SettingsOption(
                type = Type.Button,
                key = "backup",
                title = Res.string.opt_config_backup_title,
                summary = Res.string.opt_config_backup_summary,
                // To the downloads folder, with access to the storage it's in.
                onClick = {
                    OsuGame.scope.launch {
                        val file = SettingsBackup.defaultFile
                        val success = OsuGameHost.current.requestStorageAccess() && SettingsBackup.export(file)

                        withContext(UpdateDispatcher) {
                            Toasts.showLong(if (success) Res.string.config_backup_exported_to.format(file.toString()) else Res.string.config_backup_info_fail)
                        }
                    }
                }
            ),
            SettingsOption(
                type = Type.Button,
                key = "restore",
                title = Res.string.opt_config_backup_restore_title,
                summary = Res.string.opt_config_backup_restore_summary,
                // From a backup the player picks, or the one exported where the platform can't pick files.
                onClick = {
                    if (Platform.canPickFiles) {
                        Platform.pickFiles(FileFilter(extensions = listOf("cfg"))) { files ->
                            val success = files.firstOrNull()?.let { SettingsBackup.import(it) } ?: false
                            files.forEach { Platform.fileSystem.delete(it, mustExist = false) }
                            Verktex.scheduleOnUpdate { onBackupRestored(success) }
                        }
                    } else {
                        onBackupRestored(SettingsBackup.import())
                    }
                }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_localization,
        options = listOf(
            SettingsOption(
                type = Type.Select,
                key = OsuSettings.Language.name,
                setting = OsuSettings.Language,
                title = Res.string.opt_language_title,
                summary = Res.string.opt_language_summary,
                entries = Res.array.placeholder_array,
                entryValues = Res.array.placeholder_array,
                onAttach = {
                    (it as PreferenceSelect).options = listOf(Select.Option(Languages.SYSTEM, "System Default")) +
                        Languages.names.map { (tag, name) -> Select.Option(tag, name) }
                },
                onChange = { value ->
                    // The text of the game follows it right away.
                    @Suppress("UNCHECKED_CAST")
                    Languages.apply((value as List<String>).firstOrNull() ?: Languages.SYSTEM)
                }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_miscellaneous,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.SafeBeatmapBackground.name,
                setting = OsuSettings.SafeBeatmapBackground,
                title = Res.string.opt_safe_beatmap_bg_title,
                summary = Res.string.opt_safe_beatmap_bg_summary,
                onChange = {
                    BeatmapBackground.refresh()
                    SongSelectCovers.refresh()
                },
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.SongSelectCovers.name,
                setting = OsuSettings.SongSelectCovers,
                title = Res.string.opt_song_select_covers_title,
                summary = Res.string.opt_song_select_covers_summary,
                onChange = { SongSelectCovers.refresh() },
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.SendCrashReports.name,
                setting = OsuSettings.SendCrashReports,
                title = Res.string.opt_send_crash_reports_title,
                summary = Res.string.opt_send_crash_reports_summary,
                onAttach = { it.isVisible = OsuGameHost.current.canReportCrashes },
            )
        )
    )
)

val skinSection = listOf(
    SettingsCategory(
        title = Res.string.opt_category_skin,
        options = listOf(
            SettingsOption(
                type = Type.Button,
                key = "skinPath",
                title = Res.string.opt_skinpath_title,
                summary = Res.string.opt_skinpath_summary,
                // The button names the skin in use and opens the list of the skins, to pick another
                // or remove them.
                // The settings show the section again as the list is left, so the button is made again with the
                // new skin.
                onAttach = { button ->
                    button as TextButton
                    button.text = "${Res.string.opt_skinpath_title}: ${Skins.current.ifEmpty { "Default" }}"
                    button.onActionUp = { Verktex.withTreeLock { Verktex.pushScene(SkinSelectScene()) } }
                }
            ),
            SettingsOption(
                type = Type.Color,
                key = "accentColor",
                title = "Accent color",
                summary = "The color of the menus, saved to the skin in use. Colors too dark to read the menus in are lightened.",
                initialValue = { OsuSkin.current.theme.accentColor },
                onAttach = { component ->
                    val picker = component as FormColorPicker
                    picker.showAlpha = false
                    // The default skin's, to reset it to.
                    picker.defaultValue = ThemeConfiguration().accentColor
                    picker.showResetButton = true

                    // Shown right away, saved once the color stops changing: every value would be a new file of
                    // the skin while dragging. A color too dark to read the menus in is shown lightened while
                    // dragging, and the picker takes the lightened one once it stops, so it's the one saved.
                    var isDragging = false
                    var isSnapping = false

                    fun commit() {
                        val readable = ThemeConfiguration.readable(picker.value)

                        if (ThemeConfiguration.luminance(picker.value) < ThemeConfiguration.MIN_ACCENT_LUMINANCE) {
                            isSnapping = true
                            picker.value = readable
                            isSnapping = false
                        }
                        Skin.setAccentColor(readable)
                        saveAccentColor()
                    }

                    picker.control.onStartDragging = { isDragging = true }
                    picker.control.onStopDragging = {
                        isDragging = false
                        commit()
                    }
                    picker.onValueChanged = { value ->
                        when {
                            isSnapping -> Unit
                            isDragging -> Skin.setAccentColor(value as Color4)
                            else -> commit()
                        }
                    }
                }
            ),
            SettingsOption(
                type = Type.Button,
                key = "hud_editor",
                title = Res.string.opt_hudEditor_title,
                summary = Res.string.opt_hudEditor_summary,
                // It plays the beatmap, which can't be done from a multiplayer room.
                onAttach = { (it as Button).isEnabled = OsuGame.multiplayer == null },
                onClick = {
                    val selectedBeatmap = BeatmapSelection.beatmap

                    if (OsuGame.isHeadless) {
                        Toasts.showLong("The HUD editor needs the game running")
                    } else if (LibraryManager.getSizeOfBeatmaps() == 0 || selectedBeatmap == null) {
                        Toasts.showLong("Cannot enter HUD editor with empty beatmap library!")
                    } else {
                        // The editor returns to the menu, as the settings closed before it.
                        (Verktex.scene as? SettingsMenu)?.back()

                        PlayerLoader().start(PlayRequest.hudEditor(selectedBeatmap))
                    }
                }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_cursor,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.ShowCursor.name,
                setting = OsuSettings.ShowCursor,
                title = Res.string.opt_showcursor_title,
                summary = Res.string.opt_showcursor_summary,
            ),
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.CursorSize.name,
                setting = OsuSettings.CursorSize,
                title = Res.string.opt_cursor_size,
                summary = Res.string.opt_cursor_size_summary,
                min = 25f,
                max = 300f,
                step = 1f,
                valueFormatter = { "${it / 100f}x" }
            ),
        )
    ),

    SettingsCategory(
        title = "Beatmap",
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.UseCustomSkins.name,
                setting = OsuSettings.UseCustomSkins,
                title = Res.string.opt_skin_title,
                summary = Res.string.opt_skin_summary,
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.UseBeatmapSounds.name,
                setting = OsuSettings.UseBeatmapSounds,
                title = Res.string.opt_sound_title,
                summary = Res.string.opt_sound_summary,
            )
        )
    )
)

val gameplaySection = listOf(
    SettingsCategory(
        title = Res.string.opt_category_animations,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.SnakingInSliders.name,
                setting = OsuSettings.SnakingInSliders,
                title = Res.string.opt_snakingInSliders_title,
                summary = Res.string.opt_snakingInSliders_summary,
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.SnakingOutSliders.name,
                setting = OsuSettings.SnakingOutSliders,
                title = Res.string.opt_snakingOutSliders_title,
                summary = Res.string.opt_snakingOutSliders_summary,
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.NoChangeDimInBreaks.name,
                setting = OsuSettings.NoChangeDimInBreaks,
                title = Res.string.opt_noChangeDimInBreaks_title,
                summary = Res.string.opt_noChangeDimInBreaks_summary,
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.HitExplosion.name,
                setting = OsuSettings.HitExplosion,
                title = Res.string.opt_bursts_title,
                summary = Res.string.opt_bursts_summary,
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.HitLighting.name,
                setting = OsuSettings.HitLighting,
                title = Res.string.opt_hitlighting_title,
                summary = Res.string.opt_hitlighting_summary,
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_hit_objects,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.ShowFirstApproachCircle.name,
                setting = OsuSettings.ShowFirstApproachCircle,
                title = Res.string.opt_show_first_approach_circle_title,
                summary = Res.string.opt_show_first_approach_circle_summary,
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_background,
        options = listOf(
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.BackgroundDim.name,
                setting = OsuSettings.BackgroundDim,
                title = Res.string.opt_bgdim_title,
                summary = Res.string.opt_bgdim_summary,
                min = 0f,
                max = 100f,
                step = 0.1f,
                valueFormatter = { formatString("%.1f%%", it) }
            ),
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.BackgroundBlur.name,
                setting = OsuSettings.BackgroundBlur,
                title = Res.string.opt_bgblur_title,
                summary = Res.string.opt_bgblur_summary,
                min = 0f,
                max = 100f,
                step = 1f,
                valueFormatter = { "${it.toInt()}%" }
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.EnableVideo.name,
                setting = OsuSettings.EnableVideo,
                title = Res.string.opt_video_title,
                summary = Res.string.opt_video_summary,
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.EnableStoryboard.name,
                setting = OsuSettings.EnableStoryboard,
                title = Res.string.opt_enableStoryboard_title,
                summary = Res.string.opt_enableStoryboard_summary,
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_playfield,
        options = listOf(
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.PlayfieldSize.name,
                setting = OsuSettings.PlayfieldSize,
                title = Res.string.opt_setplayfield_title,
                summary = Res.string.opt_setplayfield_summary,
                min = 50f,
                max = 100f,
                step = 1f,
                valueFormatter = { "${it.toInt()}%" },
                onChange = {
                    onPlayfieldChanged?.invoke()
                }
            ),
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.PlayfieldHorizontalPosition.name,
                setting = OsuSettings.PlayfieldHorizontalPosition,
                title = Res.string.opt_playfieldHorizontalPosition_title,
                summary = Res.string.opt_playfieldHorizontalPosition_summary,
                min = 0f,
                max = 100f,
                step = 1f,
                valueFormatter = { "${it.toInt()}%" },
                onChange = {
                    onPlayfieldChanged?.invoke()
                }
            ),
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.PlayfieldVerticalPosition.name,
                setting = OsuSettings.PlayfieldVerticalPosition,
                title = Res.string.opt_playfieldVerticalPosition_title,
                summary = Res.string.opt_playfieldVerticalPosition_summary,
                min = 0f,
                max = 100f,
                step = 1f,
                valueFormatter = { "${it.toInt()}%" },
                onChange = {
                    onPlayfieldChanged?.invoke()
                }
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.DisplayPlayfieldBorder.name,
                setting = OsuSettings.DisplayPlayfieldBorder,
                title = Res.string.opt_display_playfield_border_title,
                summary = Res.string.opt_display_playfield_border_summary,
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_hud,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.HideHUD.name,
                setting = OsuSettings.HideHUD,
                title = Res.string.opt_hide_ingame_ui_title,
                summary = Res.string.opt_hide_ingame_ui_summary,
            )
        )
    )
)

/**
 * The lowest resolution the game can render at, as the length of the short side of the screen.
 */
private const val MIN_RESOLUTION = 720

/**
 * The lowest resolution scale the settings offer, as a percentage, the one giving [MIN_RESOLUTION].
 * Null if the display isn't larger than that, the resolution then can't be lowered.
 */
fun minResolutionScale(): Int? {
    val display = Platform.currentDisplay
    val shortSide = min(display.width, display.height)

    if (shortSide <= MIN_RESOLUTION) {
        return null
    }
    return ceil(MIN_RESOLUTION * 100f / shortSide).toInt()
}

/**
 * The resolution scale option, from [minResolutionScale] up to the resolution of the display. Null
 * where the platform can't scale the resolution or the display isn't larger than [MIN_RESOLUTION].
 */
private fun resolutionScaleOption(): SettingsOption? {
    if (!Platform.canScaleResolution) {
        return null
    }

    val display = Platform.currentDisplay
    val minPercentage = minResolutionScale()?.toFloat() ?: return null

    // Applied once the slider is released, every value would make the surface again while dragging.
    var isDragging = false
    fun apply(percentage: Float) {
        Settings[VerktexSettings.ResolutionScale] = percentage / 100f
    }

    return SettingsOption(
        type = Type.Slider,
        key = OsuSettings.ResolutionScale.name,
        setting = OsuSettings.ResolutionScale,
        title = Res.string.opt_resolution_scale_title,
        summary = Res.string.opt_resolution_scale_summary,
        min = minPercentage,
        max = 100f,
        step = 1f,
        valueFormatter = { percentage ->
            val width = (display.width * percentage / 100f).roundToInt()
            val height = (display.height * percentage / 100f).roundToInt()
            "${percentage.roundToInt()}% (${max(width, height)}x${min(width, height)})"
        },
        onChange = { value -> if (!isDragging) apply((value as Number).toFloat()) },
        onAttach = { component ->
            val slider = component as FormSeekBar
            slider.control.onStartDragging = { isDragging = true }
            slider.control.onStopDragging = {
                isDragging = false
                apply(slider.value)
            }
        }
    )
}

private fun graphicsBackendOption(): SettingsOption? {
    val backends = Platform.availableGraphicsBackends
    if (backends.size < 2) {
        return null
    }

    // The experimental Vulkan backend is only offered where the device reports Vulkan 1.1. Desktop's
    // backends are OpenGL and Vulkan, it lists anything only where Vulkan can be used.
    val withVulkan = GPUBackend.Vulkan in backends
    val isDesktop = GPUBackend.OpenGL in backends

    return SettingsOption(
        type = Type.Select,
        key = "graphicsBackend",
        // The engine's own setting, read when it starts.
        setting = VerktexSettings.GPUBackend,
        title = Res.string.opt_graphics_backend_title,
        summary = Res.string.opt_graphics_backend_summary,
        entries = when {
            isDesktop -> Res.array.opt_graphics_backend_names_desktop
            withVulkan -> Res.array.opt_graphics_backend_names_with_vulkan
            else -> Res.array.opt_graphics_backend_names
        },
        entryValues = when {
            isDesktop -> Res.array.opt_graphics_backend_values_desktop
            withVulkan -> Res.array.opt_graphics_backend_values_with_vulkan
            else -> Res.array.opt_graphics_backend_values
        },
        onChange = { value ->
            val selected = (value as? List<*>)?.firstOrNull() ?: value

            // The engine keeps the backend it was initialized with until the game restarts.
            if (selected == GPUBackend.Vulkan.name) {
                askToRestart(Res.string.opt_graphics_backend_vulkan_experimental)
            } else {
                askToRestart(Res.string.opt_graphics_backend_restart)
            }
        }
    )
}

/**
 * The multisampling of the window, the engine's own setting ([VerktexSettings.AntiAliasing]), read as it creates the
 * graphics context. A device without the chosen samples uses the closest it has.
 */
private fun antiAliasingOption() = SettingsOption(
    type = Type.Select,
    key = "antiAliasing",
    setting = VerktexSettings.AntiAliasing,
    title = Res.string.opt_anti_aliasing_title,
    summary = Res.string.opt_anti_aliasing_summary,
    entries = Res.array.opt_anti_aliasing_names,
    entryValues = Res.array.opt_anti_aliasing_values,
    onChange = { askToRestart(Res.string.opt_anti_aliasing_restart) }
)

/**
 * Whether the game's data is kept in the shared storage, on the hosts where it can be ([OsuGameHost.dataFolder]). It isn't
 * a setting, as it tells where the settings are: changing it moves the data and restarts the game, see [SharedStorage].
 */
private fun sharedStorageOption(): SettingsOption {
    var checkbox: FormCheckbox? = null

    return SettingsOption(
        type = Type.Checkbox,
        key = "sharedStorage",
        title = Res.string.opt_shared_storage_title,
        summary = Res.string.opt_shared_storage_summary,
        initialValue = { OsuGameHost.current.dataFolder?.isShared ?: false },
        onAttach = {
            checkbox = it as FormCheckbox
            // Not from a multiplayer room, which the restart would leave.
            it.isVisible = OsuGameHost.current.dataFolder != null && OsuGame.multiplayer == null
        },
        onChange = { value ->
            val folder = OsuGameHost.current.dataFolder
            val changed = checkbox

            // Set back to what it is when nothing changed, which comes here too.
            if (folder != null && value != folder.isShared) {
                SharedStorage.change(folder, toShared = value as Boolean) { changed?.value = folder.isShared }
            }
        }
    )
}

/**
 * Asks to restart the game for a setting the engine only reads when it starts, telling [message] (why, what the change
 * does). The game restarts right away when confirmed, the change waits for the next start otherwise. Hosts that can't
 * restart the game ([OsuGameHost.canRestart]) only tell it.
 */
private fun askToRestart(message: CharSequence) {
    val host = OsuGameHost.current
    if (!host.canRestart) {
        Toasts.showLong(message)
        return
    }

    MessageDialog().apply {
        title = Res.string.restart_dialog_title
        text = message
        addButton {
            text = Res.string.restart_dialog_restart
            variant = Button.Variant.Solid
            onActionUp = {
                hide()
                host.restart()
            }
        }
        addButton {
            text = Res.string.restart_dialog_later
            onActionUp = { hide() }
        }
    }.show()
}

/**
 * The frame limiter, the engine's own setting ([VerktexSettings.FrameSync]), applied right away. Offered with the modes
 * the platform has ([Verktex.supportedFrameSyncs]): null where there's only vsync (the web).
 */
private fun frameLimiterOption(): SettingsOption? {
    val supported = Verktex.supportedFrameSyncs
    if (supported.size <= 1) {
        return null
    }
    val withLowLatency = FrameSync.LowLatencyVSync in supported

    return SettingsOption(
        type = Type.Select,
        key = "frameLimiter",
        setting = VerktexSettings.FrameSync,
        title = Res.string.opt_frame_limiter_title,
        summary = Res.string.opt_frame_limiter_summary,
        entries = if (withLowLatency) Res.array.opt_frame_limiter_names_with_low_latency else Res.array.opt_frame_limiter_names,
        entryValues = if (withLowLatency) Res.array.opt_frame_limiter_values_with_low_latency else Res.array.opt_frame_limiter_values,
    )
}

/**
 * The UI scale, as a percentage, which scales the menus (what a density independent pixel is worth, see
 * [Verktex.uiScale]) but not gameplay nor the HUD.
 */
private fun uiScaleOption(): SettingsOption {
    // Applied once the slider is released, the settings would be laid out again under the finger while dragging.
    var isDragging = false

    return SettingsOption(
        type = Type.Slider,
        key = OsuSettings.UIScale.name,
        setting = OsuSettings.UIScale,
        title = Res.string.opt_ui_scale_title,
        summary = Res.string.opt_ui_scale_summary,
        min = OsuSettings.UIScale.bounds!!.first.toFloat(),
        max = OsuSettings.UIScale.bounds!!.last.toFloat(),
        step = 5f,
        valueFormatter = { "${it.roundToInt()}%" },
        onChange = { value -> if (!isDragging) Verktex.uiScale = (value as Number).toFloat() / 100f },
        onAttach = { component ->
            val slider = component as FormSeekBar
            slider.control.onStartDragging = { isDragging = true }
            slider.control.onStopDragging = {
                isDragging = false
                Verktex.uiScale = slider.value / 100f
            }
        }
    )
}

// The backend, the frame limiter and the resolution scale are left out where the platform has no choice of them.
val graphicsSection = listOf(
    SettingsCategory(title = Res.string.opt_category_interface, options = listOf(uiScaleOption())),
    SettingsCategory(
        title = Res.string.opt_category_rendering,
        options = listOfNotNull(graphicsBackendOption(), antiAliasingOption(), frameLimiterOption(), resolutionScaleOption())
    ),
)

private fun audioBackendOption(): SettingsOption? {
    // Oboe is Android's, desktop has BASS alone.
    if (Platform.availableAudioBackends.size < 2) {
        return null
    }

    return SettingsOption(
        type = Type.Select,
        key = "audioBackend",
        // The engine's own setting, read when it starts.
        setting = VerktexSettings.AudioBackend,
        title = Res.string.opt_audio_backend_title,
        summary = Res.string.opt_audio_backend_summary,
        entries = Res.array.opt_audio_backend_names,
        entryValues = Res.array.opt_audio_backend_values,
        onChange = { value ->
            val selected = (value as? List<*>)?.firstOrNull() ?: value

            // The engine keeps the backend it was initialized with until the game restarts.
            if (selected == AudioBackend.Oboe.name) {
                askToRestart(Res.string.opt_audio_backend_oboe_experimental)
            } else {
                askToRestart(Res.string.opt_audio_backend_restart)
            }
        }
    )
}

val audioSection = listOfNotNull(
    audioBackendOption()?.let {
        SettingsCategory(
            title = Res.string.opt_category_audio_output,
            options = listOf(it)
        )
    },

    SettingsCategory(
        title = Res.string.opt_category_volume,
        options = listOf(
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.MusicVolume.name,
                setting = OsuSettings.MusicVolume,
                title = Res.string.opt_bgm_volume_title,
                summary = Res.string.opt_bgm_volume_summary,
                min = 0f,
                max = 100f,
                step = 0.1f,
                valueFormatter = { formatString("%.1f%%", it) },
                onChange = { value ->
                    OsuGame.music.volume = value as Float / 100f
                }
            ),
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.SoundVolume.name,
                setting = OsuSettings.SoundVolume,
                title = Res.string.opt_sound_volume_title,
                summary = Res.string.opt_sound_volume_summary,
                min = 0f,
                max = 100f,
                step = 0.1f,
                valueFormatter = { formatString("%.1f%%", it) },
                onChange = {
                    // Use the sound when the osu! cookie is clicked since it is guaranteed to be available and not
                    // skinnable (which means the player cannot silence it via skins).
                    SkinSounds.getDefault("menuhit")?.play()
                }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_offset,
        options = listOf(
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.Offset.name,
                setting = OsuSettings.Offset,
                title = Res.string.opt_offset_title,
                summary = Res.string.opt_offset_summary,
                min = -750f,
                max = 750f,
                step = 1f,
                valueFormatter = { "${it.toInt()}ms" }
            ),
            SettingsOption(
                type = Type.Button,
                key = "offset_calibration",
                title = Res.string.opt_offset_calibration_title,
                summary = Res.string.opt_offset_calibration_summary,
                onClick = {
                    CalibrationScene(offsetMin = -750, offsetMax = 750).show()
                }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_effect,
        options = listOf(
            SettingsOption(
                type = Type.Select,
                key = OsuSettings.MetronomeSwitch.name,
                setting = OsuSettings.MetronomeSwitch,
                title = Res.string.opt_metronome_switch_title,
                summary = Res.string.opt_metronome_switch_summary,
                entries = Res.array.metronome_switch_names,
                entryValues = Res.array.metronome_switch_values
            ),
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.ShiftPitchInRateChange.name,
                setting = OsuSettings.ShiftPitchInRateChange,
                title = Res.string.opt_shiftPitchInRateChange_title,
                summary = Res.string.opt_shiftPitchInRateChange_summary,
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_miscellaneous,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.PlayMusicPreview.name,
                setting = OsuSettings.PlayMusicPreview,
                title = Res.string.opt_musicpreview_title,
                summary = Res.string.opt_musicpreview_summary,
            )
        )
    )
)

val librarySection = listOf(
    SettingsCategory(
        title = Res.string.opt_category_import,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.PreferNoVideoDownloads.name,
                setting = OsuSettings.PreferNoVideoDownloads,
                title = Res.string.opt_prefer_no_video_downloads_title,
                summary = Res.string.opt_prefer_no_video_downloads_summary,
            ),
            SettingsOption(
                type = Type.Button,
                key = "importArchives",
                title = Res.string.opt_import_archives_title,
                summary = Res.string.opt_import_archives_summary,
                onAttach = { it.isVisible = Platform.canPickFiles },
                onClick = { pickAndImportArchives() }
            ),
            SettingsOption(
                type = Type.Button,
                key = "importOsuDroid",
                title = Res.string.opt_import_osudroid_title,
                summary = Res.string.opt_import_osudroid_summary,
                onClick = { OsuDroidImport.importAll() }
            ),
            SettingsOption(
                type = Type.Button,
                key = "importReplay",
                title = Res.string.opt_import_replay_title,
                summary = Res.string.opt_import_replay_summary,
                onAttach = { it.isVisible = Platform.canPickFiles },
                onClick = { pickAndImportReplays() }
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_metadata,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.ForceRomanizedMetadata.name,
                setting = OsuSettings.ForceRomanizedMetadata,
                title = Res.string.force_romanized,
                summary = Res.string.force_romanized_summary,
            )
        )
    ),

    SettingsCategory(
        title = Res.string.opt_category_storage,
        options = listOf(
            sharedStorageOption(),
            SettingsOption(
                type = Type.Button,
                key = "clear_beatmap_cache",
                title = Res.string.opt_clear_title,
                summary = Res.string.opt_clear_summary,
                onClick = {
                    OsuGame.scope.launch {
                        LibraryManager.clearDatabase()
                        Toasts.showLong(Res.string.library_cleared)
                    }
                }
            ),
            SettingsOption(
                type = Type.Button,
                key = "clear_properties",
                title = Res.string.opt_clearprops_title,
                summary = Res.string.opt_clearprops_summary,
                onClick = {
                    OsuGame.scope.launch { DatabaseManager.beatmapOptionsTable.deleteAll() }
                }
            )
        )
    )
)

val inputSection = listOf(
    SettingsCategory(
        title = Res.string.opt_category_gameplay,
        options = listOf(
            SettingsOption(
                type = Type.Slider,
                key = OsuSettings.BackButtonPressTime.name,
                setting = OsuSettings.BackButtonPressTime,
                title = Res.string.opt_backButtonPressTime_title,
                summary = Res.string.opt_backButtonPressTime_summary,
                min = 0f,
                max = 300f,
                step = 1f,
                valueFormatter = { "${it.toInt()}ms" }
            )
        )
    )
)

val advancedSection = listOf(
    SettingsCategory(
        title = Res.string.opt_category_miscellaneous,
        options = listOf(
            SettingsOption(
                type = Type.Checkbox,
                key = OsuSettings.ShowFps.name,
                setting = OsuSettings.ShowFps,
                title = Res.string.opt_fps_title,
                summary = Res.string.opt_fps_summary,
                // Shows the engine's performance overlay.
                onChange = { value -> Settings[VerktexSettings.ShowPerformanceOverlay] = value as Boolean }
            )
        )
    )
)

// Constants


// Helper functions

// Applies the settings a backup restored, or tells it couldn't be.
private fun onBackupRestored(success: Boolean) {
    if (!success) {
        Toasts.showLong(Res.string.config_backup_restore_info_fail)
        return
    }

    OsuGame.music.volume = OsuSettings.musicVolume
    Verktex.uiScale = OsuSettings.uiScale

    loadSkin(Skins.current).invokeOnCompletion {
        Toasts.showLong(Res.string.config_backup_restore_info_success)
    }
}

// Saves the accent color of the skin in use, see Skin.setAccentColor.
private fun saveAccentColor() {
    OsuGame.scope.launch { Skin.saveAccentColor() }
}

fun loadSkin(name: String): Job {
    val loading = LoaderScene()
    loading.show()

    return OsuGame.scope.launch {
        try {
            BeatmapSkinManager.getInstance().clearSkin()
            Skin.load(name)
            SkinSounds.onSkinChanged()
            Verktex.withTreeLock { SkinTextures.onSkinChanged() }
            // The skin's menu-background may be the one shown.
            BeatmapBackground.refresh()
        } finally {
            Verktex.withTreeLock {
                if (Verktex.scene == loading) {
                    Verktex.popScene()
                }
            }
        }

        Toasts.show(Res.string.message_loaded_skin)
    }
}
