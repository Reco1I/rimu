package com.osudroid.ui.hud

import com.osudroid.ui.skin.default.DefaultNumberText
import com.osudroid.ui.skin.default.SkinDimensions
import com.osudroid.resources.Res.string
import com.osudroid.ui.skin.NumberText
import com.osudroid.ui.skin.SkinComponent
import com.osudroid.ui.skin.SkinPieces
import com.reco1l.verktex.BuiltIn
import com.reco1l.verktex.fonts.FontFamily

/**
 * A font the numbers of the HUD can be shown in: one of the skin's (its textures, or the default skin's text), or one
 * of the engine's, by the [serialName] it has in skins.
 */
enum class HUDFont(val serialName: String, val label: CharSequence) {
    Score("score", string.hudEditor_font_score),
    Combo("combo", string.hudEditor_font_combo),
    Anta("anta", "Anta"),
    Nunito("nunito", "Nunito"),
    Fredoka("fredoka", "Fredoka"),
    System("system", string.hudEditor_font_system);

    /**
     * A number in this font.
     */
    fun createText(): NumberText = when (this) {
        Score -> SkinPieces.current.create(SkinComponent.ScoreFont)
        Combo -> SkinPieces.current.create(SkinComponent.ComboFont)
        else -> DefaultNumberText(SkinDimensions.SCORE_DIGIT_HEIGHT, family)
    }

    private val family: FontFamily
        get() = when (this) {
            Nunito -> BuiltIn.Fonts.Default
            Fredoka -> BuiltIn.Fonts.Fredoka
            System -> BuiltIn.Fonts.System
            else -> BuiltIn.Fonts.Anta
        }

    companion object {

        /**
         * The font of the numbers in the skin's score font by default: the score, the accuracy, the pp, the statistics.
         */
        val ScoreProperty by lazy { property(Score) }

        /**
         * The font of the numbers in the skin's combo font by default: the combo.
         */
        val ComboProperty by lazy { property(Combo) }

        /**
         * The property of the font of an element's numbers, [default] unless the skin says otherwise.
         */
        fun property(default: HUDFont) = HUDElementProperty.Choice(
            key = "font",
            label = string.hudEditor_property_font,
            default = default,
            options = entries.map { HUDElementProperty.Choice.Option(it, it.serialName, it.label) },
        )
    }
}

/**
 * A number of the HUD in a [font] that can change: the text of the font, rebuilt as it changes with what it was given.
 */
class HUDNumberText(font: HUDFont) : NumberText() {

    var font = font
        set(value) {
            if (field != value) {
                field = value
                rebuild()
            }
        }

    private var inner = font.createText()

    private var isFixedDigitWidth = false

    override var text = ""
        set(value) {
            field = value
            inner.text = value
        }

    override var spacing = 0f
        set(value) {
            field = value
            inner.spacing = value
        }

    override var measureText: String? = null
        set(value) {
            field = value
            inner.measureText = value
        }

    override var textAlign = inner.textAlign
        set(value) {
            field = value
            inner.textAlign = value
        }

    override var isAdditive = false
        set(value) {
            field = value
            inner.isAdditive = value
        }

    override val digitHeight
        get() = inner.digitHeight

    init {
        +inner
    }

    override fun useFixedDigitWidth() {
        isFixedDigitWidth = true
        inner.useFixedDigitWidth()
    }

    private fun rebuild() {
        inner.removeSelf()
        inner = font.createText().also {
            it.spacing = spacing
            it.measureText = measureText
            it.textAlign = textAlign
            it.isAdditive = isAdditive
            if (isFixedDigitWidth) it.useFixedDigitWidth()
            it.text = text
        }
        +inner
    }
}
