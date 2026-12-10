package com.osudroid.ui.scenes.mainmenu

import com.reco1l.verktex.texture.reference
import com.osudroid.skinning.CachedTextures
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.CornerRadius
import com.osudroid.skinning.skinTexture
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.container.ClickableContainer
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.sprite
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import com.osudroid.OsuGame
import com.osudroid.online.OnlineServer
import com.osudroid.online.SessionState
import com.osudroid.settings.OsuSettings
import com.reco1l.verktex.Platform
import com.osudroid.resources.Res
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import kotlin.math.roundToInt
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.localization.formatString

class PlayerButton : ClickableContainer() {

    private val online = OsuGame.online

    private var avatarUri = ""
    private var avatarLoaded = false

    private lateinit var nameText: Text
    private lateinit var informationText: Text
    private lateinit var avatarSprite: Sprite


    init {
        onActionUp = {
            // Like the old online panel, the profile is only reachable while logged in.
            val profile = online.session.profile
            if (profile != null) {
                ConfirmDialog().apply {
                    title = profile.username
                    text = Res.string.dialog_visit_osudroid_profile_page
                    onConfirm = {
                        Platform.openWebPage(online.server.profileUrl(profile.userId), OnlineServer.PROFILE_USER_AGENT)
                    }
                }.show()
            }
        }

        linearContainer {
            orientation = LinearContainer.Orientation.Horizontal
            minWidth = 208f.dip
            padding = Padding(9f.dip)
            spacing = 8f.dip
            radius = themed { CornerRadius(radius.xl) }
            background = Background.Color(themed { palette.surfaceRaised.alpha(0.2f) })

            avatarSprite = sprite {
                width = 48f.dip
                height = 48f.dip
                background = Background.Color(themed { palette.surfaceRaised.alpha(0.3f) })
                radius = themed { CornerRadius(radius.xl) }
                scaleType = ScaleType.Crop
                texture = skinTexture("emptyavatar")
            }

            linearContainer {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                orientation = LinearContainer.Orientation.Vertical

                nameText = text {
                    text = "Player"
                    color = themed { palette.accent }
                }

                informationText = text {
                    text = "Loading..."
                    fontSize = themed { typography.smallCaption.size }
                    color = themed { palette.contentSecondary }
                }
            }
        }
    }

    override fun onUpdate(clock: FrameClock) {
        val state = online.session.state.value
        val profile = (state as? SessionState.LoggedIn)?.profile

        nameText.text = profile?.username ?: OsuSettings.onlineUsername

        // Logged in it shows the player's statistics, otherwise why it isn't.
        informationText.text = when (state) {
            is SessionState.LoggedIn -> formatString("#%,d · %,dpp · %.2f%%", state.profile.rank,
                state.profile.pp.roundToInt(),
                state.profile.accuracy * 100f
            )
            is SessionState.LoggingIn -> "Logging in..."
            is SessionState.Failed -> state.error.message
            is SessionState.LoggedOut -> "Offline"
        }

        val avatarUrl = profile?.avatarUrl.orEmpty()
        val isAvatarLoaded = online.isAvatarLoaded.value

        if (avatarUri != avatarUrl || avatarLoaded != isAvatarLoaded) {
            avatarUri = avatarUrl
            avatarLoaded = isAvatarLoaded

            avatarSprite.texture = if (!avatarLoaded || avatarUri.isEmpty()) {
                skinTexture("emptyavatar")
            } else {
                CachedTextures[avatarUri]?.reference ?: skinTexture("emptyavatar")
            }
        }

        super.onUpdate(clock)
    }
}
