package com.osudroid.ui.scenes.settings

import com.osudroid.OsuGame
import com.osudroid.library.store.LibraryFiles
import com.osudroid.skinning.Skins
import com.osudroid.skinning.config.SkinConfiguration
import com.osudroid.skinning.config.SkinConfigurationLoader
import com.osudroid.ui.FadingEdges
import com.osudroid.ui.skin.DefaultCursorPiece
import com.osudroid.ui.skin.DefaultMainCirclePiece
import com.osudroid.ui.skin.SkinDimensions
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.graphics.Texture
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.texture.Textures
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.LoadingIndicator
import com.reco1l.verktex.ui.Modal
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.RecyclableComponent
import com.reco1l.verktex.ui.container.RecyclerContainer
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import com.reco1l.verktex.ui.themed
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okio.IOException
import okio.Path.Companion.toPath

/**
 * Chooses the skin in use from cards previewing each skin's hit circle and cursor, the default skin
 * first.
 *
 * Its backdrop is a static capture of the window, not blurred: the scene behind isn't drawn while it's
 * shown. The cards are recycled as the grid scrolls, and a skin's preview is loaded the first time its
 * card is shown, then kept until the modal hides.
 *
 * The skins previewed aren't the one in use, so their textures aren't looked up through
 * [com.osudroid.skinning.SkinTextures]: they're loaded from each skin's files into a store of their own,
 * unloaded once the modal hides.
 *
 * @param skins The names of the skins to show after the default one, the library's by default.
 * @param onSelected Called with the name of the skin picked (empty for the default skin), once the
 * modal started hiding. It's what applies it.
 */
class SkinSelectModal(
    skins: List<String> = Skins.all.map { it.name },
    private val onSelected: (String) -> Unit,
) : Modal(card = LinearContainer().apply {
    orientation = Orientation.Vertical
    width = fill(0.8f)
    height = fill(0.85f)
    anchor = Anchor.Center
    origin = Anchor.Center
    clipping = ClipMode.Bounds
    background = Background.Color(themed { palette.surface })
    radius = themed { CornerRadius(radius.xl) }
    border = themed { cardStyle.elevation.border }
    shadow = themed { cardStyle.elevation.shadow }
}) {

    // Previews load in the background, cancelled as the modal hides.
    private val scope = OsuGame.createScope()

    // The previews loaded and the skins whose preview is loading, on the update thread.
    private val previews = mutableMapOf<String, SkinPreview>()
    private val loading = mutableSetOf<String>()

    private val grid = RecyclerContainer<String, SkinPreviewCard>(12).apply {
        width = fill()
        height = fill()
        clipping = ClipMode.Bounds
        padding = Padding(12f.dip)
        minColumnWidth = CARD_WIDTH.dip
        columnSpacing = 8f.dip
        spacing = 8f.dip
        fadingEdge = FadingEdges.Vertical
        onCreateComponent = { SkinPreviewCard() }
    }


    init {
        detachOnHide = true

        // What's behind is frozen and dimmed, as the default backdrop dims it.
        background = Background.Blur(0f.dip, static = true, color = Color4.Black.alpha(0.5f))

        card.apply {
            text {
                width = fill()
                text = "Skin"
                alignment = Anchor.Center
                fontSettings = themed { typography.caption }
                color = themed { palette.accent }
                padding = themed { Padding(gap.md) }
            }
            +grid
        }

        grid.data = listOf("") + skins
    }


    override fun onHidden() {
        super.onHidden()
        scope.cancel()
        Verktex.scheduleOnDraw { store.unloadAll() }
    }

    // The back key closes it, as pressing outside of the card does.
    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event is KeyboardEvent && event.isBackPress) {
            hide()
            return true
        }
        return false
    }


    /**
     * Loads the preview of the skin [name], unless it's loaded or loading, and shows it on its card if
     * it's still shown then.
     */
    private fun requestPreview(name: String) {
        if (name in previews || !loading.add(name)) {
            return
        }

        if (name.isEmpty()) {
            onPreviewLoaded(name, SkinPreview(SkinConfiguration.Default.comboColors.resolved.first(), emptyMap()))
            return
        }

        scope.launch {
            LibraryFiles.loadSkin(name)

            val configuration = SkinConfigurationLoader.decode(
                jsonText = readText(name, SkinConfigurationLoader.JSON_FILE),
                iniText = readText(name, SkinConfigurationLoader.INI_FILE),
            )
            val textures = listOf(
                HIT_CIRCLE to "hitcircle",
                OVERLAY to "hitcircleoverlay",
                NUMBER to "${configuration.fonts.hitCirclePrefix}-1",
                CURSOR to "cursor",
            )

            // Decoded here, uploaded on the draw thread.
            val sources = textures.mapNotNull { (part, texture) ->
                findTexture(name, texture)?.let { (path, density) ->
                    Platform.provider.createTextureSource(path, true)?.let { part to (it to density) }
                }
            }

            Verktex.scheduleOnDraw {
                // Hidden meanwhile, its store was unloaded.
                if (!isShown) {
                    return@scheduleOnDraw
                }
                val regions = sources.mapNotNull { (part, source) ->
                    store.load("$name/$part", source.first, density = source.second)?.let { part to it }
                }.toMap()

                val preview = SkinPreview(configuration.comboColors.resolved.first(), regions)
                Verktex.scheduleOnUpdate { onPreviewLoaded(name, preview) }
            }
        }
    }

    private fun onPreviewLoaded(name: String, preview: SkinPreview) {
        loading -= name
        previews[name] = preview
        grid.boundComponents[name]?.showPreview(preview)
    }

    // The path of the texture [name] of the skin [skin] and its density, preferring its @2x version.
    private fun findTexture(skin: String, name: String): Pair<String, Float>? {
        LibraryFiles.skinFile(skin, "$name@2x.png")?.let { return it to 2f }
        LibraryFiles.skinFile(skin, "$name.png")?.let { return it to 1f }
        return null
    }

    private fun readText(skin: String, filename: String): String? {
        val path = LibraryFiles.skinFile(skin, filename) ?: return null

        return try {
            Platform.fileSystem.read(path.toPath()) { readUtf8() }
        } catch (_: IOException) {
            null
        }
    }


    /**
     * What a card shows of a skin: its first combo color and the textures it has of [HIT_CIRCLE],
     * [OVERLAY], [NUMBER] and [CURSOR].
     */
    private class SkinPreview(val comboColor: Color4, val regions: Map<String, Texture.Region>)


    /**
     * A skin, previewed by its hit circle numbered 1 in its first combo color, with its cursor over
     * it, and its name. The default skin's pieces are drawn in code, as in gameplay, and so are those
     * a skin has no textures for.
     */
    private inner class SkinPreviewCard : RecyclableComponent<String>() {

        override val isRecyclable get() = true

        // Where the pieces are drawn, at the size of osu!stable's textures they're made for, scaled to
        // the card.
        private val stage = PreviewStage()

        private val loadingIndicator = LoadingIndicator().apply {
            anchor = Anchor.Center
            origin = Anchor.Center
        }

        private val nameText = Text().apply {
            color = themed { palette.accent }
            width = fill()
            alignment = Anchor.Center
            maxLines = 1
            fontSettings = themed { typography.body }
            padding = themed { Padding(top = gap.xs) }
        }

        private val button = Button().apply {
            width = fill()
            height = fill()
            padding = themed { Padding(gap.sm) }
            variant = Button.Variant.Surface

            +LinearContainer().apply {
                orientation = Orientation.Vertical
                width = fill()
                height = fill()

                +Container().apply {
                    width = fill()
                    height = fill()
                    +stage
                    +loadingIndicator
                }
                +nameText
            }

            // Picking the skin in use again only closes it.
            onActionUp = {
                val name = boundData
                hide()
                if (name != null && name != Skins.current) {
                    onSelected(name)
                }
            }
        }

        init {
            width = fill()
            height = CARD_HEIGHT.dip
            +button
        }


        override fun onBind(data: String) {
            nameText.text = data.ifEmpty { "Default" }
            button.isSelected = data == Skins.current

            if (data !in previews) {
                stage.clearChildren()
                loadingIndicator.isVisible = true
                requestPreview(data)
            }

            // The default skin's is ready right away, before this card counts as bound to it.
            previews[data]?.let(::showPreview)
        }

        // A skin missing the circle's textures is drawn as the default skin draws it, likewise its cursor.
        fun showPreview(preview: SkinPreview) {
            loadingIndicator.isVisible = false
            stage.clearChildren()
            stage.scale = PREVIEW_SIZE.dip.toPixels() / SkinDimensions.HIT_CIRCLE.width

            // Centred on the stage's centre, moved by the offset.
            fun Component.placeAt(offsetX: Float = 0f, offsetY: Float = 0f) = apply {
                anchor = Anchor.Center
                origin = Anchor.Center
                setPosition(offsetX, offsetY)
            }

            val regions = preview.regions
            val circle = regions[HIT_CIRCLE]

            if (circle != null) {
                stage += Sprite(circle).placeAt().apply { color = preview.comboColor.rgb }
                regions[NUMBER]?.let { stage += Sprite(it).placeAt() }
                regions[OVERLAY]?.let { stage += Sprite(it).placeAt() }
            } else {
                stage += DefaultMainCirclePiece(hasNumber = true).apply {
                    placeAt()
                    setCircleColor(preview.comboColor)
                    setComboNumber(1)
                }
            }

            // Placed at the circle's lower right, as if aiming at it.
            val cursor = regions[CURSOR]?.let { Sprite(it) } ?: DefaultCursorPiece()
            stage += cursor.placeAt(SkinDimensions.HIT_CIRCLE.width * 0.35f, SkinDimensions.HIT_CIRCLE.height * 0.35f)
        }
    }


    /**
     * A square of the size of a hit circle's texture, centred in its parent and scaled as a whole. Its
     * pieces keep their sizes whatever the size of the card, as a spinner's do in gameplay: measured
     * within it, they'd be squeezed before being scaled.
     */
    private class PreviewStage : Container() {

        init {
            width = SkinDimensions.HIT_CIRCLE.width.px
            height = SkinDimensions.HIT_CIRCLE.height.px
            anchor = Anchor.Center
            origin = Anchor.Center
            scaleOrigin = Anchor.Center
        }

        override fun adjustParentConstraints(constraints: LayoutConstraints) =
            LayoutConstraints(0f, Float.POSITIVE_INFINITY, 0f, Float.POSITIVE_INFINITY)
    }


    private companion object {

        val store get() = Textures.store("skin-preview")

        // In dip.
        const val CARD_WIDTH = 160f
        const val CARD_HEIGHT = 150f

        // The size of the hit circle in a card, in dip.
        const val PREVIEW_SIZE = 84f

        const val HIT_CIRCLE = "hitcircle"
        const val OVERLAY = "overlay"
        const val NUMBER = "number"
        const val CURSOR = "cursor"
    }
}
