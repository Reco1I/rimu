package com.osudroid.ui.scenes.mainmenu

import com.reco1l.verktex.texture.reference
import com.osudroid.skinning.CachedTextures
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.ClipMode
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
import com.osudroid.online.SessionState
import com.osudroid.settings.OsuSettings
import kotlin.math.roundToInt
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.localization.formatString

class PlayerButton : ClickableContainer() {

    private val online = OsuGame.online

    private var avatarUri = ""
    private var avatarLoaded = false

    private lateinit var nameText: Text
    private lateinit var informationText: Text
    private lateinit var rankText: Text
    private lateinit var avatarSprite: Sprite

    // Made when first opened, then kept: it follows the session by itself.
    private var panel: PlayerPanel? = null


    init {
        minWidth = 232f.dip
        padding = Padding(9f.dip)
        radius = themed { CornerRadius(radius.xl) }
        background = Background.Color(themed { palette.surfaceRaised.alpha(0.2f) })
        // The rank is clipped to the button's rounded shape.
        clipping = ClipMode.Bounds

        onActionUp = {
            (panel ?: PlayerPanel(this).also { panel = it }).show()
        }

        // A big label behind everything, as the multiplayer room's player cards show the rank.
        rankText = text {
            anchor = Anchor.BottomRight
            origin = Anchor.BottomRight
            fontSettings = themed { typography.h1 }
            fontSize = 40f.dip
            color = themed { palette.accent }
            alpha = 0.2f
        }

        linearContainer {
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            orientation = LinearContainer.Orientation.Horizontal
            spacing = 10f.dip

            avatarSprite = sprite {
                width = 48f.dip
                height = 48f.dip
                background = Background.Color(themed { palette.surfaceRaised.alpha(0.3f) })
                radius = themed { CornerRadius(radius.lg) }
                // A radius alone rounds the background, the texture is only rounded by the clip.
                clipping = ClipMode.Bounds
                scaleType = ScaleType.Crop
                texture = skinTexture("emptyavatar")
            }

            linearContainer {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                orientation = LinearContainer.Orientation.Vertical
                spacing = 2f.dip

                nameText = text {
                    text = "Player"
                    fontSettings = themed { typography.h3 }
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
        rankText.text = if (profile != null) formatString("#%,d", profile.rank) else ""

        informationText.text = when (state) {
            is SessionState.LoggedIn -> formatString("%,dpp · %.2f%%", state.profile.pp.roundToInt(), state.profile.accuracy * 100f)
            is SessionState.LoggingIn -> "Logging in..."
            is SessionState.Failed -> state.error.message
            is SessionState.LoggedOut -> "Offline · Tap to log in"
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
