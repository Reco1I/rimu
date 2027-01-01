package com.osudroid.ui.scenes.settings

import com.osudroid.OsuGame
import com.osudroid.data.StoredSkin
import com.osudroid.library.store.LibraryFiles
import com.osudroid.resources.Res
import com.osudroid.skinning.Skins
import com.osudroid.skinning.config.LegacySkinIni
import com.osudroid.skinning.config.SkinConfiguration
import com.osudroid.skinning.config.SkinConfigurationLoader
import com.osudroid.ui.scenes.ScaffoldScene
import com.osudroid.ui.skin.default.DefaultCursorPiece
import com.osudroid.ui.skin.default.DefaultMainCirclePiece
import com.osudroid.ui.skin.default.SkinDimensions
import com.osudroid.utils.formatFileSize
import com.reco1l.verktex.Platform
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ClipMode
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Color4
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.input.InputEvent
import com.reco1l.verktex.input.KeyboardEvent
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.texture.Textures
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Badge
import com.reco1l.verktex.ui.Button
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.FAIcon
import com.reco1l.verktex.ui.IconButton
import com.reco1l.verktex.ui.LoadingIndicator
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.RecyclableComponent
import com.reco1l.verktex.ui.container.RecyclerContainer
import com.reco1l.verktex.ui.dialog.ConfirmDialog
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.faSolidIcon
import com.reco1l.verktex.ui.textButton
import com.reco1l.verktex.ui.themed
import com.reco1l.verktex.ui.transformSequence
import kotlin.time.Instant
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.format
import kotlinx.datetime.format.char
import kotlinx.datetime.toLocalDateTime
import okio.IOException
import okio.Path.Companion.toPath

/**
 * The skins of the library in a list, the default skin first, each previewed by its hit circle and cursor:
 * pressing one makes it the skin in use, and its button at the right removes it from the library.
 *
 * The rows are recycled as the list scrolls, and a skin's preview is loaded the first time its row is shown,
 * then kept until the scene is left.
 *
 * The skins previewed aren't the one in use, so their textures aren't looked up through
 * [com.osudroid.skinning.SkinTextures]: they're loaded from each skin's files into a store of their own,
 * unloaded as the scene is left.
 *
 * @param skins The skins to show after the default one, the library's by default. Another list is shown as soon
 * as it gives one.
 * @param onSelected Called with the name of the skin picked (empty for the default skin). It's what applies it.
 * @param onRemoved Called with the skin to remove, once confirmed. It's what removes it.
 */
class SkinSelectScene(
    private val skins: () -> List<StoredSkin> = { Skins.all },
    private val onSelected: (name: String) -> Unit = { loadSkin(it) },
    private val onRemoved: (skin: StoredSkin) -> Unit = ::removeSkin,
) : ScaffoldScene() {

    // Previews load in the background, cancelled as the scene is left.
    private val scope = OsuGame.createScope()

    // The previews loaded and the skins whose preview is loading, on the update thread.
    private val previews = mutableMapOf<StoredSkin, SkinPreview>()
    private val loading = mutableSetOf<StoredSkin>()

    // Changes as the scene is left: a preview that was loading before isn't shown after.
    private var visit = 0

    private var shownSkins: List<StoredSkin>? = null

    private val list = RecyclerContainer<StoredSkin, SkinRow>(8).apply {
        width = fill()
        height = fill()
        clipping = ClipMode.Bounds
        padding = Padding(16f.dip)
        spacing = 6f.dip
        onCreateComponent = { SkinRow() }
    }


    init {
        background = Background.Color(themed { palette.surface })

        topBar {
            textButton {
                text = "Back"
                leadingIcon = faSolidIcon(FAIcon.ArrowLeft)
                onActionUp = { back() }
            }
        }

        body { +list }
    }


    override fun onEnter() {
        super.onEnter()
        // The skin in use may be another one, and the previews were unloaded.
        showSkins()

        // Entrance: the top bar slides down, the list rises.
        topBar {
            clearTransforms()
            alpha = 0f
            translationY = (-20f).dip
            transformSequence {
                fadeIn(0.4f, Easing.OutCubic)
                translateToY(0f, 0.55f, Easing.OutCubic)
            }
        }

        body {
            clearTransforms()
            alpha = 0f
            translationY = 32f.dip
            transformSequence(0.05f) {
                fadeIn(0.4f, Easing.OutCubic)
                translateToY(0f, 0.55f, Easing.OutCubic)
            }
        }
    }

    // Also as a skin loads, whose loader covers this: they load again as it ends.
    override fun onLeave() {
        super.onLeave()
        visit++
        scope.coroutineContext.cancelChildren()
        loading.clear()
        previews.clear()
        Verktex.scheduleOnDraw { store.unloadAll() }
    }

    // The library's change as one is removed, or as an import ends.
    override fun onUpdate(clock: FrameClock) {
        if (skins() !== shownSkins) {
            showSkins()
        }
        super.onUpdate(clock)
    }

    // Back leaves the list, once no component consumed it.
    override fun onInputEvent(event: InputEvent): Boolean {
        if (super.onInputEvent(event)) {
            return true
        }

        if (event is KeyboardEvent && event.isBackPress) {
            back()
            return true
        }
        return false
    }

    private fun back() {
        Verktex.withTreeLock { Verktex.popScene() }
    }

    private fun showSkins() {
        val current = skins()
        shownSkins = current
        list.data = listOf(DEFAULT_SKIN) + current
    }

    private fun confirmRemoval(skin: StoredSkin) {
        ConfirmDialog().apply {
            title = Res.string.skin_remove
            text = Res.string.skin_remove_message.format(skin.name)
            onConfirm = { onRemoved(skin) }
        }.show()
    }


    /**
     * Loads the preview of [skin], unless it's loaded or loading, and shows it on its row if it's still shown
     * then.
     */
    private fun requestPreview(skin: StoredSkin) {
        if (skin in previews || !loading.add(skin)) {
            return
        }

        if (skin == DEFAULT_SKIN) {
            val comboColor = SkinConfiguration.Default.comboColors.resolved.first()
            onPreviewLoaded(skin, SkinPreview(comboColor, emptyMap(), listOf(Res.string.skin_default_summary)))
            return
        }

        val name = skin.name
        val currentVisit = visit

        scope.launch {
            LibraryFiles.loadSkin(name)

            val iniText = readText(name, SkinConfigurationLoader.INI_FILE)
            val configuration = SkinConfigurationLoader.decode(
                jsonText = readText(name, SkinConfigurationLoader.JSON_FILE),
                iniText = iniText,
            )
            val names = listOf(
                HIT_CIRCLE to "hitcircle",
                OVERLAY to "hitcircleoverlay",
                NUMBER to "${configuration.fonts.hitCirclePrefix}-1",
                CURSOR to "cursor",
            )
            val details = detailsOf(skin, iniText)

            // Decoded here, uploaded on the draw thread.
            val sources = names.mapNotNull { (part, texture) ->
                findTexture(name, texture)?.let { (path, density) ->
                    Platform.provider.createTextureSource(path, true)?.let { part to (it to density) }
                }
            }

            Verktex.scheduleOnDraw {
                // Left meanwhile, its store was unloaded.
                if (visit != currentVisit) {
                    return@scheduleOnDraw
                }
                val textures = sources.mapNotNull { (part, source) ->
                    store.load("${skin.contentHash}/$part", source.first, density = source.second)?.let { part to it }
                }.toMap()

                val preview = SkinPreview(configuration.comboColors.resolved.first(), textures, details)
                Verktex.scheduleOnUpdate {
                    if (visit == currentVisit) {
                        onPreviewLoaded(skin, preview)
                    }
                }
            }
        }
    }

    private fun onPreviewLoaded(skin: StoredSkin, preview: SkinPreview) {
        loading -= skin
        previews[skin] = preview
        list.boundComponents[skin]?.showPreview(preview)
    }

    // What's told of a skin under its name: who made it, what it takes and when it was imported.
    private fun detailsOf(skin: StoredSkin, iniText: String?): List<CharSequence> {
        // One that can't be read was logged as its configuration was decoded.
        val author = iniText?.let { runCatching { LegacySkinIni.decode(it).general.author }.getOrNull() }
        val files = LibraryFiles.skinFiles(skin.name).values
        val size = files.sumOf { Platform.fileSystem.metadataOrNull(it.toPath())?.size ?: 0L }
        val date = Instant.fromEpochMilliseconds(skin.dateImported).toLocalDateTime(TimeZone.currentSystemDefault())

        return listOfNotNull(
            author?.takeIf { it.isNotBlank() }?.let { Res.string.skin_author.format(it) },
            Res.string.skin_files.format(files.size, formatFileSize(size)),
            Res.string.skin_imported_on.format(date.format(dateFormat)),
        )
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
     * What a row shows of a skin: its first combo color, the textures it has of [HIT_CIRCLE], [OVERLAY],
     * [NUMBER] and [CURSOR], and its [details], shown one after another.
     */
    private class SkinPreview(
        val comboColor: Color4,
        val textures: Map<String, TextureReference>,
        val details: List<CharSequence>,
    )


    /**
     * A skin, previewed by its hit circle numbered 1 in its first combo color, with its cursor over it, beside
     * its name and details. The default skin's pieces are drawn in code, as in gameplay, and so are those a skin
     * has no textures for. The default skin can't be removed.
     */
    private inner class SkinRow : RecyclableComponent<StoredSkin>() {

        override val isRecyclable get() = true

        // Where the pieces are drawn, at the size of osu!stable's textures they're made for, scaled to
        // the row.
        private val stage = PreviewStage()

        private val loadingIndicator = LoadingIndicator().apply {
            anchor = Anchor.Center
            origin = Anchor.Center
        }

        private val nameText = Text().apply {
            color = themed { palette.accent }
            width = fill()
            maxLines = 1
            fontSettings = themed { typography.body }
        }

        private val detailsText = Text().apply {
            color = themed { palette.accent }
            width = fill()
            maxLines = 1
            alpha = 0.7f
            fontSettings = themed { typography.smallCaption }
        }

        private val inUseBadge = Badge().apply {
            text = Res.string.skin_in_use
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
        }

        private val removeButton = IconButton().apply {
            icon = FAIcon.Trash
            color = Color3("#FFBFBF")
            variant = Button.Variant.Ghost
            anchor = Anchor.CenterLeft
            origin = Anchor.CenterLeft
            onActionUp = { boundData?.let(::confirmRemoval) }
        }

        private val button = Button().apply {
            width = fill()
            height = wrap()
            padding = Padding(12f.dip)
            variant = Button.Variant.Surface

            +LinearContainer().apply {
                orientation = Orientation.Horizontal
                width = fill()
                spacing = 16f.dip

                +Container().apply {
                    width = PREVIEW_BOX_SIZE.dip
                    height = PREVIEW_BOX_SIZE.dip
                    +stage
                    +loadingIndicator
                }

                +LinearContainer().apply {
                    orientation = Orientation.Vertical
                    width = fill()
                    spacing = 4f.dip
                    anchor = Anchor.CenterLeft
                    origin = Anchor.CenterLeft
                    +nameText
                    +detailsText
                }

                +inUseBadge
                +removeButton
            }

            onActionUp = {
                val name = boundData?.name
                if (name != null && name != Skins.current) {
                    onSelected(name)
                }
            }
        }

        init {
            width = fill()
            +button
        }


        override fun onBind(data: StoredSkin) {
            val isInUse = data.name == Skins.current

            nameText.text = data.name.ifEmpty { "Default" }
            button.isSelected = isInUse
            inUseBadge.isVisible = isInUse
            removeButton.isVisible = data != DEFAULT_SKIN

            if (data !in previews) {
                stage.clearChildren()
                detailsText.text = ""
                loadingIndicator.isVisible = true
                requestPreview(data)
            }

            // The default skin's is ready right away, before this row counts as bound to it.
            previews[data]?.let(::showPreview)
        }

        // A skin missing the circle's textures is drawn as the default skin draws it, likewise its cursor.
        fun showPreview(preview: SkinPreview) {
            loadingIndicator.isVisible = false
            detailsText.text = preview.details.joinToString("  •  ")
            stage.clearChildren()
            stage.scale = PREVIEW_SIZE.dip.toPixels() / SkinDimensions.HIT_CIRCLE.width

            // Centred on the stage's centre, moved by the offset.
            fun Component.placeAt(offsetX: Float = 0f, offsetY: Float = 0f) = apply {
                anchor = Anchor.Center
                origin = Anchor.Center
                setPosition(offsetX, offsetY)
            }

            val textures = preview.textures
            val circle = textures[HIT_CIRCLE]

            if (circle != null) {
                stage += Sprite(circle).placeAt().apply { color = preview.comboColor.rgb }
                textures[NUMBER]?.let { stage += Sprite(it).placeAt() }
                textures[OVERLAY]?.let { stage += Sprite(it).placeAt() }
            } else {
                stage += DefaultMainCirclePiece(hasNumber = true).apply {
                    placeAt()
                    setCircleColor(preview.comboColor)
                    setComboNumber(1)
                }
            }

            // Placed at the circle's lower right, as if aiming at it.
            val cursor = textures[CURSOR]?.let { Sprite(it) } ?: DefaultCursorPiece()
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

        // The default skin isn't in the library: its name is empty, as Skins.current is for it.
        val DEFAULT_SKIN = StoredSkin(name = "", contentHash = "", dateImported = 0L)

        val dateFormat = LocalDateTime.Format {
            year(); char('/'); monthNumber(); char('/'); day()
        }

        // The size of the hit circle in a row and of the space it's in, in dip.
        const val PREVIEW_SIZE = 56f
        const val PREVIEW_BOX_SIZE = 64f

        const val HIT_CIRCLE = "hitcircle"
        const val OVERLAY = "overlay"
        const val NUMBER = "number"
        const val CURSOR = "cursor"
    }
}

// Removes a skin from the library, going back to the default skin first if it's the one in use.
private fun removeSkin(skin: StoredSkin) {
    OsuGame.scope.launch {
        if (Skins.current == skin.name) {
            loadSkin("").join()
        }
        Skins.delete(skin.name)
    }
}
