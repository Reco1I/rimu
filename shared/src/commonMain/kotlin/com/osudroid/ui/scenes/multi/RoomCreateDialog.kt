package com.osudroid.ui.scenes.multi

import com.osudroid.BeatmapSelection
import com.osudroid.multiplayer.api.*
import com.osudroid.multiplayer.api.data.*
import com.osudroid.online.OnlineManager
import com.osudroid.online.SecurityUtils
import com.osudroid.resources.Res.string
import com.osudroid.ui.scenes.LoaderScene
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Axis
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Dimension
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.pct
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.ScrollableContainer
import com.reco1l.verktex.ui.dialog.Dialog
import com.reco1l.verktex.ui.form.*
import com.reco1l.verktex.ui.toast.Toasts
import com.osudroid.OsuGame
import kotlinx.coroutines.launch

class RoomCreateDialog(lobbyScene: LobbyScene) : Dialog<ScrollableContainer>(
    ScrollableContainer().apply {
    scrollAxes = Axis.Y
    width = Dimension.FillAvailable
    clipping = ClipMode.Bounds
    padding = Padding(8f.dip, 0f.dip)
    maxHeight = 0.55f.pct
}) {
    init {

        val form = FormContainer().apply {
            width = Dimension.FillAvailable
            orientation = LinearContainer.Orientation.Vertical
            padding = Padding(0f.dip, 16f.dip)

            onSubmit = { data ->
                OsuGame.scope.launch {
                    LoaderScene().show()

                    val name = data["name"]?.toString() ?: string.multiplayer_lobby_create_room_name_default.format(OnlineManager.getInstance().username).toString()
                    val password = data["password"]?.toString().orEmpty().takeUnless(String::isBlank)
                    val capacity = (data["capacity"] as Number).toInt()

                    val beatmap = BeatmapSelection.beatmap?.let {

                        RoomBeatmap(
                            md5 = it.md5,
                            title = it.title,
                            artist = it.artist,
                            creator = it.creator,
                            version = it.version
                        )
                    }

                    var signStr = "${OnlineManager.getInstance().userId}_${name}_${capacity}"
                    if (password != null) {
                        signStr += "_${password}"
                    }
                    signStr += "_${RoomAPI.API_VERSION}_${OnlineManager.getInstance().sessionId}"

                    try {

                        val roomId = LobbyAPI.createRoom(
                            name = name,
                            beatmap = beatmap,
                            hostUID = OnlineManager.getInstance().userId,
                            sessionId = OnlineManager.getInstance().sessionId,
                            sign = SecurityUtils.signRequest(signStr),
                            password = password,
                            maxPlayers = capacity
                        )

                        RoomAPI.connectToRoom(
                            roomId = roomId,
                            userId = OnlineManager.getInstance().userId,
                            gameSessionId = OnlineManager.getInstance().sessionId,
                            roomPassword = password
                        )

                    } catch (e: Exception) {
                        // Removes the loader scene, leaving the lobby.
                        Verktex.withTreeLock { Verktex.popScene() }
                        Toasts.showLong("Failed to create a room: ${e.message}")
                        e.printStackTrace()
                    }

                }
            }

            +FormInput(string.multiplayer_lobby_create_room_name_default.format(OnlineManager.getInstance().username).toString()).apply {
                key = "name"
                width = Dimension.FillAvailable
                label = string.multiplayer_lobby_room_name
            }

            +FormInput().apply {
                key = "password"
                width = Dimension.FillAvailable
                label = string.multiplayer_lobby_room_password
            }

            +FormSeekBar(8f).apply {
                key = "capacity"
                width = Dimension.FillAvailable
                label = string.multiplayer_lobby_room_capacity
                control.max = 16f
                control.min = 2f
                control.step = 1f
                valueFormatter = { it.toInt().toString() }
            }

        }

        innerContent += form

        title = string.multiplayer_lobby_create_room

        addButton(TextButton().apply {
            text = string.multiplayer_lobby_create_room_accept
            variant = Button.Variant.Solid
            onActionUp = {
                form.submit()
            }
        })

        addButton(TextButton().apply {
            text = string.multiplayer_lobby_create_room_cancel
            onActionUp = { hide() }
        })
    }
}
