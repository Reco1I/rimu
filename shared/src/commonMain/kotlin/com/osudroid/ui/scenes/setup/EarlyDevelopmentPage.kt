package com.osudroid.ui.scenes.setup

import com.osudroid.resources.Res
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.OsuColors
import com.osudroid.ui.scenes.settings.PreferenceCheckbox
import com.reco1l.verktex.Platform
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.Icon

/**
 * The guide's first page: rimu! is in early development, and what that means for the player.
 *
 * @param showsCrashReports Whether the page has the setting to send crash reports, see [com.osudroid.CrashReports].
 */
class EarlyDevelopmentPage(showsCrashReports: Boolean) : SetupPage() {

    override val title = "Welcome"


    init {
        +Icon(FAIcon.TriangleExclamation).apply {
            iconSize = 48f.dip
            color = OsuColors.yellow
            anchor = Anchor.TopLeft
        }

        heading("rimu! is in early development")

        paragraph(
            "Thanks for trying rimu! It's still young: expect bugs, rough edges and things that change " +
                "between versions without notice."
        )
        paragraph(
            "Some features are missing or unfinished: there are no online features (leaderboards, score " +
                "submission, multiplayer) for now. A bug could also affect the scores and replays you set in rimu!"
        )
        paragraph(
            "rimu! is its own game, separate from osu!droid: nothing you play here is submitted anywhere, and " +
                "your osu!droid account, scores and files aren't affected."
        )
        paragraph(
            "If something breaks or feels wrong, please tell us: reports are what make the game better."
        )

        actionButton("Report an issue", FAIcon.Bug) { Platform.openUrl(ISSUES_URL) }

        if (showsCrashReports) {
            +PreferenceCheckbox(OsuSettings.SendCrashReports).apply {
                width = fill()
                key = "setupSendCrashReports"
                label = Res.string.opt_send_crash_reports_title
            }
            paragraph(Res.string.opt_send_crash_reports_summary)
        }

        paragraph("The next steps set up the essentials. You can run this guide again from the settings.")
    }


    companion object {
        const val ISSUES_URL = "https://github.com/Reco1I/rimu/issues"
    }
}
