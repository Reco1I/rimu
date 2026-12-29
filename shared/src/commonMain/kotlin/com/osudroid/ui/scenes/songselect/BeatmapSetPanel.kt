package com.osudroid.ui.scenes.songselect

import com.reco1l.verktex.data.Colors
import com.reco1l.verktex.data.Color3
import com.reco1l.verktex.data.Border
import com.reco1l.verktex.data.Background
import com.reco1l.verktex.data.ScaleType
import com.reco1l.verktex.data.CornerRadius
import com.reco1l.verktex.Logger
import com.osudroid.OsuGame
import com.osudroid.UpdateDispatcher
import com.osudroid.beatmaplisting.BeatmapStatusChecker
import com.osudroid.data.BeatmapInfo
import com.osudroid.data.BeatmapSetStatus
import com.osudroid.ui.BeatmapSetStatusBadges
import com.osudroid.ui.OsuColors
import com.reco1l.verktex.Verktex
import com.reco1l.verktex.data.Anchor
import com.reco1l.verktex.data.LayoutConstraints
import com.reco1l.verktex.data.Shadow
import com.reco1l.verktex.data.Padding
import com.reco1l.verktex.data.dip
import com.reco1l.verktex.data.fill
import com.reco1l.verktex.data.px
import com.reco1l.verktex.data.wrap
import com.reco1l.verktex.math.Easing
import com.reco1l.verktex.texture.TextureReference
import com.reco1l.verktex.ui.animatableColor
import com.reco1l.verktex.ui.animatableFloat
import com.reco1l.verktex.ui.animate
import com.reco1l.verktex.ui.animateColor
import com.reco1l.verktex.ui.transitionSlot
import com.reco1l.verktex.time.FrameClock
import com.reco1l.verktex.ui.Component
import com.reco1l.verktex.ui.InteractionState
import com.reco1l.verktex.ui.fadeTo
import com.reco1l.verktex.ui.clearTransforms
import com.reco1l.verktex.ui.Sprite
import com.reco1l.verktex.ui.container.RecyclableComponent
import com.reco1l.verktex.ui.container.Container
import com.reco1l.verktex.ui.container.ClickableContainer
import com.reco1l.verktex.ui.container.LinearContainer
import com.reco1l.verktex.ui.container.LinearContainer.Orientation
import com.reco1l.verktex.ui.container.clickableContainer
import com.reco1l.verktex.ui.container.linearContainer
import com.reco1l.verktex.ui.shape.Box
import com.reco1l.verktex.ui.shape.box
import com.reco1l.verktex.ui.sprite
import com.reco1l.verktex.ui.text.Text
import com.reco1l.verktex.ui.text.text
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.random.*
import com.reco1l.verktex.ui.themed


class BeatmapSetPanel(val beatmapCarrousel: BeatmapCarrousel) : RecyclableComponent<BeatmapSetModel>(), IPanelContainer<BeatmapPanel> {

    override val isRecyclable: Boolean
        get() = !button.isPressed && !isExpanded && !isTransitioning


    /**
     * The component the carrousel scrolls to: the selected beatmap panel, or the button while none.
     */
    val scrollTarget: Component
        get() = selectedPanel ?: button


    /**
     * The currently selected beatmap panel.
     */
    override var selectedPanel: BeatmapPanel? = null
        set(value) {
            if (field != value) {
                field = value

                if (beatmapCarrousel.selectedPanel == this) {
                    beatmapCarrousel.onBeatmapSelected?.invoke(value?.beatmapInfo)
                }

                panelsContainer.forEach { panel ->
                    panel as BeatmapPanel
                    if (panel != value) {
                        panel.collapse()
                    } else {
                        panel.expand()
                    }
                }

                if (value != null) {
                    beatmapCarrousel.scrollToSelectedPanel(instant = false)
                }
            }
        }

    /**
     * Whether the panel is expanded or not.
     */
    var isExpanded = false
        private set(value) {
            if (field != value) {
                field = value
                animateExpansion(value)
            }
        }


    /**
     * The container for the beatmap panels.
     */
    lateinit var panelsContainer: LinearContainer

    /**
     * The button itself.
     */
    lateinit var button: ClickableContainer


    /**
     * The horizontal offset of the button given by the curve of the [beatmapCarrousel].
     */
    var curveOffset = 0f
        set(value) {
            field = value
            updateTranslation()
        }


    private var isTransitioning = false

    /**
     * Whether the panel is expanding or collapsing: the place of its difficulties still changes.
     */
    val isExpanding
        get() = isTransitioning

    private var buttonExtraWidth = 0f
    private var buttonGlow = 0f
    private var panelsExpansion = 0f

    private lateinit var cover: Sprite

    // What the cover hides once it's opaque, see setCoverOpaque.
    private lateinit var coverSurface: Component
    private lateinit var coverDim: Component
    private var isCoverOpaque = false

    // The background the cover shows, null without one.
    private var coverPath: String? = null
    private lateinit var titleText: Text
    private lateinit var artistText: Text
    private lateinit var statusBadges: BeatmapSetStatusBadges
    private var statusJob: Job? = null
    private lateinit var difficultyIndicators: LinearContainer


    init {
        width = fill()

        linearContainer {
            orientation = Orientation.Vertical
            width = fill()
            spacing = 2f.dip

            button = clickableContainer {
                width = fill()
                anchor = Anchor.TopRight
                origin = Anchor.TopRight
                onActionLongPress = { beatmapCarrousel.onBeatmapSetLongPress?.invoke(this@BeatmapSetPanel) }
                onActionUp = { select() }
                border = Border(1f.dip, themed { palette.accent.alpha(BORDER_ALPHA) })
                radius = themed { CornerRadius(radius.xl) }

                // The cover is the button's background, laid out to its size: as a child, the texture's size would
                // count in the button's own. The surface shows without a cover, and under one fading in.
                background = Background.Component(Container().apply {
                    coverSurface = box {
                        width = fill()
                        height = fill()
                        color = themed { palette.surfaceRaised }
                        alpha = 0.5f
                    }

                    cover = sprite {
                        width = fill()
                        height = fill()
                        scaleType = ScaleType.Crop
                    }
                })

                coverDim = box {
                    width = fill()
                    height = fill()
                    color = Colors.Black
                    alpha = COVER_DIM
                    radius = themed { CornerRadius(radius.xl) }
                }

                // The highlight of a button, over the cover, which hides the button's own background.
                val highlight = box {
                    width = fill()
                    height = fill()
                    color = themed { palette.accent }
                    alpha = 0f
                    radius = themed { CornerRadius(radius.xl) }
                }

                interaction.onStateChange = { state ->
                    val style = Verktex.theme.highlightStyle
                    val target = when (state) {
                        InteractionState.Hovered -> style.hoveredAlpha
                        InteractionState.Pressed -> style.pressedAlpha
                        else -> 0f
                    }
                    highlight.fadeTo(target, style.duration, Easing.OutQuint)
                }

                linearContainer {
                    orientation = Orientation.Vertical
                    width = fill()
                    padding = Padding(10f.dip, 8f.dip)
                    spacing = 2f.dip

                    linearContainer {
                        orientation = Orientation.Vertical
                        width = fill()

                        artistText = text {
                            text = "Unknown"
                            fontSettings = themed { typography.caption }
                            fontSize = themed { typography.caption.size }
                            color = themed { palette.contentSecondary }
                        }

                        titleText = text {
                            color = themed { palette.accent }
                            text = "Unknown"
                            fontSettings = themed { typography.h3 }
                            fontSize = themed { typography.body.size }
                        }
                    }

                    linearContainer {
                        orientation = Orientation.Horizontal
                        spacing = 6f.dip
                        padding = Padding(0f.dip, 2f.dip)

                        statusBadges = BeatmapSetStatusBadges(isCompact = true)
                        +statusBadges

                        // A line for each difficulty, from the easiest. As tall as the badges, so the panel's
                        // height doesn't change as they show.
                        difficultyIndicators = linearContainer {
                            height = BeatmapSetStatusBadges.COMPACT_HEIGHT
                            orientation = Orientation.Horizontal
                            spacing = 2f.dip
                        }
                    }
                }
            }

            panelsContainer = linearContainer {
                orientation = Orientation.Vertical
                width = fill()
                height = wrap(0f)
                alpha = 0f
                spacing = 2f.dip
                // The gap below the last difficulty, as the button has below it: it grows with the expansion.
                padding = Padding(bottom = 2f.dip)
            }
        }
    }


    override fun onBind(data: BeatmapSetModel) {
        titleText.text = data.beatmapSetInfo.beatmaps.getOrNull(0)?.titleText ?: "Unknown"
        val firstBeatmap = data.beatmapSetInfo.beatmaps.getOrNull(0)
        val artist = firstBeatmap?.artistText ?: "Unknown"
        val creator = firstBeatmap?.creator ?: "Unknown"

        artistText.text = if (data.isDifficulty && firstBeatmap != null) "$artist · ${firstBeatmap.version} · ${firstBeatmap.creator}" else "$artist · $creator"
        acquireCover(data)
        acquireStatus()

        difficultyIndicators.clearChildren()
        data.beatmapSetInfo.beatmaps.sortedBy { it.getStarRating() }.forEach { beatmap ->
            difficultyIndicators += Box().apply {
                width = 4f.dip
                // Shorter than the badges: as tall, they look taller.
                height = 12f.dip
                anchor = Anchor.CenterLeft
                origin = Anchor.CenterLeft
                radius = CornerRadius(2f.dip)
                color = OsuColors.getStarRatingColorOnDark(beatmap.getStarRating().toDouble())
            }
        }

        beatmapCarrousel.entrance.onBind(this)
    }


    fun select(beatmapIndex: Int = 0) {
        beatmapCarrousel.selectedPanel = this
        selectedPanel = panelsContainer[beatmapIndex.coerceIn(0, panelsContainer.childCount - 1)] as BeatmapPanel
    }

    /**
     * Selects the panel of the given beatmap, or the first one if it isn't in this set.
     */
    fun select(beatmapInfo: BeatmapInfo) {
        beatmapCarrousel.selectedPanel = this
        selectedPanel = panelsContainer.firstOrNull { (it as BeatmapPanel).beatmapInfo.isSameFile(beatmapInfo) } as? BeatmapPanel
            ?: panelsContainer.firstOrNull() as? BeatmapPanel
    }

    fun selectRandom() {
        beatmapCarrousel.selectedPanel = this
        selectedPanel = panelsContainer[Random.nextInt(panelsContainer.childCount)] as BeatmapPanel
    }


    override fun onUpdate(clock: FrameClock) {
        // The overhang of the carrousel can change while scrolling.
        updateTranslation()
        super.onUpdate(clock)
    }

    private val expansion = transitionSlot()

    private val buttonExtraWidthProperty = animatableFloat({ buttonExtraWidth }, {
        buttonExtraWidth = it
        updateTranslation()
    })

    private val buttonGlowProperty = animatableFloat({ buttonGlow }, {
        buttonGlow = it
        val accent = Verktex.theme.palette.accent
        button.shadow = if (it > 0f) Shadow(accent.alpha(GLOW_ALPHA * it), blur = GLOW_BLUR.dip, cutout = true) else Shadow.None
    })

    private val buttonBorderColorProperty by lazy { animatableColor({ button.border.color }, { button.border = button.border.withColor(it) }) }

    // A fraction of the height of the content, measuring it with a fixed height would limit the panels to that height.
    private val panelsExpansionProperty = animatableFloat({ panelsExpansion }, {
        panelsExpansion = it
        panelsContainer.height = wrap(it)
    })

    private val panelsAlphaProperty = animatableFloat({ panelsContainer.alpha }, { panelsContainer.alpha = it })

    private fun animateExpansion(expanded: Boolean) {
        val accent = Verktex.theme.palette.accent
        val target = if (expanded) 1f else 0f

        isTransitioning = true

        expansion.run {
            animate(buttonExtraWidthProperty, if (expanded) EXPANDED_EXTRA_WIDTH.dip.toPixels() else 0f, EXPANSION_DURATION, Easing.OutQuint)
            animate(buttonGlowProperty, target, EXPANSION_DURATION, Easing.OutQuint)
            animateColor(buttonBorderColorProperty, accent.alpha(if (expanded) 1f else BORDER_ALPHA), EXPANSION_DURATION, Easing.OutQuint)
            animate(panelsAlphaProperty, target, EXPANSION_DURATION, Easing.OutQuint)
            animate(panelsExpansionProperty, target, EXPANSION_DURATION, Easing.OutQuint).after {
                isTransitioning = false

                if (!isExpanded) {
                    panelsContainer.clearChildren()
                }
            }
        }
    }

    fun expand() {
        val data = boundData

        if (data == null) {
            Logger.w("BeatmapSetPanel", "Cannot expand panel without bound data!")
            return
        }

        if (!isExpanded) {
            isExpanded = true

            // The difficulties of a collapse that didn't finish yet.
            panelsContainer.clearChildren()

            data.beatmapSetInfo.beatmaps.sortedBy { it.getStarRating() }.forEachIndexed { index, beatmap ->
                panelsContainer += BeatmapPanel(this@BeatmapSetPanel, beatmap).apply {
                    playEntrance(index * DIFFICULTY_STAGGER)
                }
            }
        }
    }

    fun collapse() {
        if (isExpanded) {
            isExpanded = false
            selectedPanel = null
        }
    }


    // Wider than the carrousel, so the panels popping out to the left still go past the screen.
    override fun adjustParentConstraints(constraints: LayoutConstraints): LayoutConstraints {
        val overflow = OVERFLOW.dip.toPixels()

        return constraints.copy(
            minWidth = constraints.minWidth + overflow,
            maxWidth = constraints.maxWidth + overflow
        )
    }

    private fun updateTranslation() {
        button.translationX = (curveOffset + beatmapCarrousel.panelOverhang - buttonExtraWidth).px
    }


    // The cover loaded after the panel was bound to it, faded in. A panel bound to another set meanwhile released it.
    private val onCoverLoaded: (TextureReference?) -> Unit = { texture ->
        if (texture != null) {
            cover.texture = texture
            cover.alpha = 0f
            setCoverOpaque(false)
            cover.fadeTo(1f, COVER_FADE_DURATION, Easing.OutQuad).after { setCoverOpaque(true) }
        }
    }

    private fun acquireCover(data: BeatmapSetModel) {
        val path = data.beatmapSetInfo.beatmaps.getOrNull(0)?.backgroundPath?.takeIf { SongSelectCovers.isEnabled } ?: return
        coverPath = path

        val texture = SongSelectCovers.acquire(path, onCoverLoaded)
        if (texture != null) {
            cover.texture = texture
            cover.alpha = 1f
            setCoverOpaque(true)
        }
    }

    // An opaque cover hides the surface under it, and is darkened by its own color rather than by the
    // black box over it: the same pixels, without filling the panel twice more.
    private fun setCoverOpaque(opaque: Boolean) {
        if (opaque == isCoverOpaque) return
        isCoverOpaque = opaque
        coverSurface.isVisible = !opaque
        coverDim.isVisible = !opaque
        cover.color = if (opaque) COVER_TINT else Colors.White
    }

    /**
     * Stops showing the cover, releasing it.
     */
    fun releaseCover() {
        coverPath?.let { SongSelectCovers.release(it, onCoverLoaded) }
        coverPath = null
        cover.texture = null
        cover.clearTransforms()
        cover.alpha = 0f
        setCoverOpaque(false)
    }

    /**
     * Shows the cover again, after it was released or the settings changed.
     */
    fun refreshCover() {
        releaseCover()
        boundData?.let(::acquireCover)
    }


    /**
     * Shows the ranked status of the set, once it's known.
     */
    fun acquireStatus() {
        releaseStatus()

        val beatmaps = boundData?.beatmapSetInfo?.beatmaps ?: return
        val checker = BeatmapStatusChecker.shared
        statusBadges.status = BeatmapSetStatus.of(beatmaps, checker.known(beatmaps))

        statusJob = OsuGame.scope.launch {
            checker.statusesOf(beatmaps).collect { statuses ->
                withContext(UpdateDispatcher) { statusBadges.status = BeatmapSetStatus.of(beatmaps, statuses) }
            }
        }
    }

    /**
     * Stops showing the status, nor waiting for it.
     */
    fun releaseStatus() {
        statusJob?.cancel()
        statusJob = null
        statusBadges.status = null
    }


    override fun onRecycle() {
        releaseCover()
        releaseStatus()
        isExpanded = false
        selectedPanel = null

        // Collapsed at once: the next beatmap set must not show the difficulties of this one, even for a frame.
        expansion.cancel()
        isTransitioning = false
        panelsContainer.clearChildren()
        panelsAlphaProperty.value = 0f
        panelsExpansionProperty.value = 0f
        buttonExtraWidthProperty.value = 0f
        buttonGlowProperty.value = 0f
        buttonBorderColorProperty.value = Verktex.theme.palette.accent.alpha(BORDER_ALPHA)

        beatmapCarrousel.entrance.onRecycle(this)
    }


    companion object {

        /**
         * How much wider the panels are than the carrousel, more than the selected ones are moved
         * to the left.
         */
        const val OVERFLOW = 128f

        private const val EXPANDED_EXTRA_WIDTH = 48f
        private const val GLOW_ALPHA = 0.15f
        private const val GLOW_BLUR = 24f
        private const val EXPANSION_DURATION = 0.25f
        private const val COVER_FADE_DURATION = 0.2f

        // How much the black box over the cover darkens it, and the color an opaque cover takes instead.
        private const val COVER_DIM = 0.6f
        private const val BORDER_ALPHA = 0.3f
        private val COVER_TINT = Color3(1f - COVER_DIM, 1f - COVER_DIM, 1f - COVER_DIM)

        /**
         * The delay between the entrances of the difficulties as the set expands, in seconds.
         */
        private const val DIFFICULTY_STAGGER = 0.03f
    }
}
