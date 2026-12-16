package com.osudroid.ui.scenes.setup

import com.osudroid.resources.Languages
import com.osudroid.resources.Res
import com.osudroid.settings.OsuSettings
import com.osudroid.ui.scenes.settings.PreferenceSelect
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.ui.control.Select

/**
 * The language of the game, applied right away, as the settings' (General → Language).
 */
class LanguagePage : SetupPage() {

    override val title = Res.string.opt_language_title


    init {
        heading(Res.string.opt_language_title)
        paragraph(Res.string.opt_language_summary)

        +PreferenceSelect(OsuSettings.Language).apply {
            width = fill()
            key = "setupLanguage"
            label = Res.string.opt_language_title
            options = listOf(Select.Option(Languages.SYSTEM, "System Default")) +
                Languages.names.map { (tag, name) -> Select.Option(tag, name) }

            onValueChanged = { value -> Languages.apply(value.firstOrNull() ?: Languages.SYSTEM) }
        }
    }
}
