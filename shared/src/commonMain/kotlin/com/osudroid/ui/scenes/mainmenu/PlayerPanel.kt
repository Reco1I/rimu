package com.osudroid.ui.scenes.mainmenu

import com.osudroid.OsuGame
import com.osudroid.online.SessionState
import com.osudroid.online.api.model.OnlineProfile
import com.osudroid.resources.Res
import com.osudroid.settings.OsuSettings
import com.osudroid.skinning.CachedTextures
import com.osudroid.skinning.skinTexture
import com.osudroid.ui.OsuColors
import com.reco1l.verktex.Platform
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.localization.formatString
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.TextButton
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.container
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.control.Dropdown
import com.reco1l.verktex.ui.control.TextInput
import com.reco1l.verktex.ui.control.textInput
import com.reco1l.verktex.ui.form.FormCheckbox
import com.reco1l.verktex.ui.sprite
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import kotlin.math.roundToInt

/**
 * The panel the main menu's [PlayerButton] opens below itself: the player's profile and a sign out button while
 * logged in, otherwise the login form. It follows the session while it's open, switching to the profile once a login
 * succeeds and back to the form once signed out. In a game built without a server it only tells that it's offline.
 */
class PlayerPanel(trigger: PlayerButton) {

    private val content = Content()

    private val dropdown = Dropdown(trigger).apply {
        width = 296f.dip
        addItem(content)
    }

    fun show() = dropdown.show()

    // An account that isn't connected: in offline mode, or because of [error].
    private data class Offline(val username: String, val error: String?)

    private companion object {
        val FORM = Any()
        val NO_SERVER = Any()
    }


    private inner class Content : LinearContainer() {

        private val online = OsuGame.online

        // What's shown: the profile and whether its avatar was loaded, the account that isn't connected (an Offline),
        // FORM, or NO_SERVER. Null before the first update.
        private var shown: Any? = null

        // The form's parts, updated as the login goes.
        private var usernameInput: TextInput? = null
        private var passwordInput: TextInput? = null
        private var loginButton: TextButton? = null
        private var statusText: Text? = null

        // What the form tells of its own, such as a field left empty, until the next login.
        private var formMessage: String? = null

        init {
            width = fill()
            orientation = Orientation.Vertical
            padding = Padding(12f.dip)
            spacing = 10f.dip
        }

        override fun onUpdate(clock: FrameClock) {
            val state = online.session.state.value

            // The profile is built again when it changes (a score's submission updates it) or its avatar loads.
            val toShow: Any = when {
                !online.server.isAvailable -> NO_SERVER
                state is SessionState.LoggedIn -> state.profile to online.isAvatarLoaded.value
                Settings[OsuSettings.OfflineMode] && OsuSettings.hasAccount -> Offline(Settings[OsuSettings.OnlineUsername], null)
                state is SessionState.Failed && OsuSettings.hasAccount -> Offline(Settings[OsuSettings.OnlineUsername], state.error.message)
                else -> FORM
            }

            if (shown != toShow) {
                shown = toShow
                clearChildren()

                when (toShow) {
                    is Offline -> buildOffline(toShow.username, toShow.error)
                    FORM -> buildForm()
                    NO_SERVER -> buildNoServer()
                    else -> buildProfile((state as SessionState.LoggedIn).profile)
                }
            }

            if (toShow == FORM) {
                updateForm(state)
            }

            super.onUpdate(clock)
        }

        //region Profile

        private fun clearFormParts() {
            usernameInput = null
            passwordInput = null
            loginButton = null
            statusText = null
        }

        private fun buildProfile(profile: OnlineProfile) {
            clearFormParts()

            linearContainer {
                width = fill()
                orientation = Orientation.Horizontal
                spacing = 12f.dip

                sprite {
                    width = 64f.dip
                    height = 64f.dip
                    radius = themed { CornerRadius(radius.lg) }
                    clipping = ClipMode.Bounds
                    background = Background.Color(themed { palette.surfaceRaised })
                    scaleType = ScaleType.Crop

                    val avatarUrl = profile.avatarUrl
                    texture = if (avatarUrl != null && online.isAvatarLoaded.value) {
                        CachedTextures[avatarUrl] ?: skinTexture("emptyavatar")
                    } else {
                        skinTexture("emptyavatar")
                    }
                }

                linearContainer {
                    anchor = Anchor.CenterLeft
                    origin = Anchor.CenterLeft
                    orientation = Orientation.Vertical
                    spacing = 2f.dip

                    text {
                        text = profile.username
                        fontSettings = themed { typography.h3 }
                        color = themed { palette.accent }
                    }

                    text {
                        text = formatString("#%,d", profile.rank)
                        fontSize = themed { typography.caption.size }
                        color = themed { palette.contentSecondary }
                    }
                }
            }

            linearContainer {
                width = fill()
                orientation = Orientation.Vertical
                padding = Padding(10f.dip)
                spacing = 6f.dip
                radius = themed { CornerRadius(radius.md) }
                background = Background.Color(themed { palette.surfaceRaised })

                statistic("Global rank", formatString("#%,d", profile.rank))
                statistic("Performance", formatString("%,dpp", profile.pp.roundToInt()))
                statistic("Accuracy", formatString("%.2f%%", profile.accuracy * 100f))
                statistic("Ranked score", formatString("%,d", profile.rankedScore))
            }

            textButton {
                width = fill()
                text = "View profile"
                leadingIcon = faSolidIcon(FAIcon.User)
                variant = Button.Variant.Soft
                onActionUp = {
                    Platform.openWebPage(online.server.profileUrl(profile.id))
                }
            }

            offlineModeToggle()
            signOutButton()
        }

        private fun Container.statistic(label: String, value: String) = container {
            width = fill()

            text {
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                text = label
                fontSize = themed { typography.caption.size }
                color = themed { palette.contentMuted }
            }

            text {
                anchor = Anchor.CenterRight
                origin = Anchor.CenterRight
                text = value
                fontSize = themed { typography.caption.size }
                color = themed { palette.contentPrimary }
            }
        }

        //endregion

        //region Offline mode

        private fun buildOffline(username: String, error: String?) {
            clearFormParts()

            text {
                text = username
                fontSettings = themed { typography.h3 }
                color = themed { palette.accent }
            }

            text {
                width = fill()
                text = "You're playing offline: scores are saved on this device but aren't submitted."
                fontSize = themed { typography.caption.size }
                color = themed { palette.contentSecondary }
            }

            if (error != null) {
                text {
                    width = fill()
                    text = error
                    fontSize = themed { typography.caption.size }
                    color = OsuColors.redLight
                }

                textButton {
                    width = fill()
                    text = "Try again"
                    variant = Button.Variant.Solid
                    onActionUp = { online.loginFromSettings() }
                }
            }

            offlineModeToggle()
            signOutButton()
        }

        private fun buildNoServer() {
            clearFormParts()

            text {
                text = "Offline"
                fontSettings = themed { typography.h3 }
                color = themed { palette.accent }
            }

            text {
                width = fill()
                text = "rimu! doesn't have an online server yet, so you can't log in. Your scores are saved on this device."
                fontSize = themed { typography.caption.size }
                color = themed { palette.contentSecondary }
            }
        }

        // Shown while an account is remembered, turning it off logs in again with it.
        private fun Container.offlineModeToggle() = +FormCheckbox(Settings[OsuSettings.OfflineMode]).apply {
            width = fill()
            label = "Offline mode"
            onValueChanged = { online.setOfflineMode(it) }
        }

        private fun Container.signOutButton() = textButton {
            width = fill()
            text = "Sign out"
            leadingIcon = faSolidIcon(FAIcon.RightFromBracket)
            variant = Button.Variant.Ghost
            color = OsuColors.redLight
            onActionUp = { online.logout() }
        }

        //endregion

        //region Login form

        private fun buildForm() {
            formMessage = null

            text {
                text = "Log in"
                fontSettings = themed { typography.h3 }
                color = themed { palette.accent }
            }

            usernameInput = textInput {
                width = fill()
                value = Settings[OsuSettings.OnlineUsername]
                placeholder = Res.string.opt_login_summary
                leadingIcon = faSolidIcon(FAIcon.User)
                onConfirm = { passwordInput?.focus() }
            }

            passwordInput = textInput {
                width = fill()
                isPassword = true
                placeholder = Res.string.opt_password_title
                leadingIcon = faSolidIcon(FAIcon.Lock)
                onConfirm = { login() }
            }

            statusText = text {
                width = fill()
                fontSize = themed { typography.caption.size }
                color = OsuColors.redLight
                isVisible = false
            }

            loginButton = textButton {
                width = fill()
                text = "Log in"
                variant = Button.Variant.Solid
                onActionUp = { login() }
            }

            textButton {
                width = fill()
                text = Res.string.opt_register_title
                variant = Button.Variant.Ghost
                onActionUp = { Platform.openUrl(online.server.registerUrl) }
            }
        }

        private fun updateForm(state: SessionState) {
            val isLoggingIn = state is SessionState.LoggingIn

            loginButton?.apply {
                isEnabled = !isLoggingIn
                text = if (isLoggingIn) "Logging in..." else "Log in"
            }

            statusText?.apply {
                val message = formMessage ?: (state as? SessionState.Failed)?.error?.message
                isVisible = !message.isNullOrBlank()
                text = message.orEmpty()
            }
        }

        private fun login() {
            if (online.session.state.value is SessionState.LoggingIn) {
                return
            }

            val username = usernameInput?.value?.trim().orEmpty()
            val password = passwordInput?.value.orEmpty()

            if (username.isEmpty() || password.isEmpty()) {
                formMessage = "Enter your username and password."
                return
            }

            formMessage = null
            online.login(username, password)
        }

        //endregion
    }
}
