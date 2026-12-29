package com.osudroid.ui.scenes.multiplayer

import com.reco1l.verktex.ui.themed
import com.osudroid.multiplayer.logMultiplayer

import com.reco1l.verktex.data.Background
import com.osudroid.multiplayer.api.RoomAPI
import com.osudroid.multiplayer.api.model.Room
import com.osudroid.multiplayer.api.model.RoomStatus
import com.osudroid.multiplayer.api.model.TeamMode
import com.osudroid.multiplayer.api.model.WinCondition
import com.osudroid.resources.Res.string
import com.osudroid.ui.scenes.LoaderScene
import com.osudroid.ui.ModsIndicator
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.*
import com.reco1l.verktex.ui.*
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.dialog.Dialog
import com.reco1l.verktex.ui.form.FormContainer
import com.reco1l.verktex.ui.form.FormInput
import com.reco1l.verktex.ui.text.spans
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.toast.Toasts
import com.osudroid.OsuGame
import kotlinx.coroutines.launch

class RoomButton(val lobbyScene: LobbyScene, val room: Room) : Button() {

    init {
        width = fill()
        height = wrap()
        background = Background.Color(themed { palette.border.alpha(0.4f) })
        padding = Padding(12f.dip)

        linearContainer {
            orientation = LinearContainer.Orientation.Vertical
            width = fill()
            spacing = 4f.dip

            linearContainer {
                width = fill()
                spacing = 8f.dip

                text {
                    color = themed { palette.accent }
                    width = fill()
                    spans {
                        icon(if (room.isLocked) FAIcon.Lock else FAIcon.LockOpen)
                        space(8f.dip)
                        +room.name
                    }
                }

                text {
                    color = themed { palette.accent }
                    scale = 0.85f
                    fontSize = themed { typography.smallBody.size }
                    text = when (room.status) {
                        RoomStatus.ChangingBeatmap -> string.multiplayer_room_status_changing_beatmap
                        RoomStatus.Playing -> string.multiplayer_room_status_playing
                        else -> string.multiplayer_room_status_idle
                    }
                }
            }

            text {
                text = room.playerNames.takeUnless { it.isEmpty() }
                    ?: if (room.playerCount > 0) "${room.playerCount} player${if (room.playerCount != 1) "s" else ""}"
                       else string.multiplayer_room_no_players
                fontSize = themed { typography.smallCaption.size }
                color = themed { palette.accent }
                alpha = 0.95f
            }

            linearContainer {
                spacing = 8f.dip

                badge {
                    density = Badge.Density.Small
                    text = when (room.teamMode) {
                        TeamMode.HeadToHead -> string.multiplayer_room_head_to_head
                        TeamMode.TeamVS -> string.multiplayer_room_team_versus
                    }
                }

                badge {
                    density = Badge.Density.Small
                    text = when (room.winCondition) {
                            WinCondition.ScoreV1 -> string.multiplayer_room_score_v1
                            WinCondition.ScoreV2 -> string.multiplayer_room_score_v2
                            WinCondition.Accuracy -> string.multiplayer_room_highest_accuracy
                            WinCondition.MaxCombo -> string.multiplayer_room_maximum_combo
                        }
                }

                labeledBadge {
                    density = Badge.Density.Small
                    label = string.multiplayer_room_players
                    value = "${room.playerCount}/${room.maxPlayers}"
                }

                if (room.gameplaySettings.isFreeMod) {
                    badge {
                        density = Badge.Density.Small
                        variant = Badge.Variant.Solid
                        text = string.multiplayer_room_free_mods
                    }
                }
            }

            if (room.mods.isNotEmpty()) {
                +ModsIndicator().apply {
                    mods = room.mods.values
                    iconSize = 24f.px
                    spacing = (-5f).px
                }
            }
        }

        onActionUp = {
            if (room.isLocked) {

                val form: FormContainer

                object : Dialog<FormContainer>(FormContainer().apply {
                    width = fill()
                    padding = themed { Padding(gap.md) }
                    form = this

                    +FormInput().apply {
                        key = "password"
                        width = fill()
                        label = string.multiplayer_lobby_room_password
                    }

                    onSubmit = {
                        connectToRoom(it["password"]?.toString().orEmpty())
                    }
                }) {
                    init {
                        title = string.multiplayer_lobby_join_room

                        addButton(TextButton().apply {
                            text = string.multiplayer_lobby_join_room_accept
                            variant = Variant.Solid
                            onActionUp = { form.submit() }
                        })

                        addButton(TextButton().apply {
                            text = string.multiplayer_lobby_join_room_cancel
                            onActionUp = { hide() }
                        })
                    }
                }.show()
            } else {
                connectToRoom()
            }
        }
    }


    fun connectToRoom(password: String? = null) {

        logMultiplayer("Trying to connect socket...")
        LoaderScene().show()

        OsuGame.scope.launch {

            try {
                RoomAPI.connectToRoom(
                    roomId = room.id,
                    roomPassword = password
                )
            } catch (e: Exception) {
                Toasts.showLong("Failed to connect to the room: ${e::class.simpleName} - ${e.message}")
                logMultiplayer(e)

                // Removes the loader scene, leaving the lobby.
                Verktex.withTreeLock { Verktex.popScene() }
            }
        }

    }

}