package com.osudroid.ui.skin.legacy

import com.osudroid.skinning.config.SkinFont
import com.osudroid.skinning.SkinTextures
import com.osudroid.skinning.SpriteFont
import com.osudroid.ui.skin.NumberText
import com.reco1l.verktex.graphics.BlendMode
import com.reco1l.verktex.ui.text.TextAlign

/**
 * A number in a texture skin's font [skinFont], its textures named with its prefix (`score-0`, `score-comma`…).
 */
class LegacyNumberText(private val skinFont: SkinFont) : NumberText() {

    private val font = SpriteFont(skinFont)

    init {
        +font
    }

    override var text: String
        get() = font.text.toString()
        set(value) {
            font.text = value
        }

    override var spacing: Float
        get() = font.spacing
        set(value) {
            font.spacing = value
        }

    override var measureText: String?
        get() = font.measureText
        set(value) {
            font.measureText = value
        }

    override var textAlign: TextAlign
        get() = font.textAlign
        set(value) {
            font.textAlign = value
        }

    override var isAdditive: Boolean
        get() = font.blendMode == BlendMode.Additive
        set(value) {
            font.blendMode = if (value) BlendMode.Additive else BlendMode.Alpha
        }

    override fun useFixedDigitWidth() = font.useFixedDigitWidth()

    override val digitHeight: Float
        get() = SkinTextures[skinFont, "0"]?.region?.displayHeight ?: 0f
}
